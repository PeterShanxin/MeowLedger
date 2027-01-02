package paw;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import org.json.*;

public final class Ledger {
  public interface Store {
    void run(String sql, String... args) throws Exception;

    List<String[]> query(String sql, String... args) throws Exception;

    void begin() throws Exception;

    void end(boolean commit) throws Exception;
  }

  final Store db;
  final boolean migrationLinks;
  static final String F =
      "id,kind,day,account,dest,category,amount,received,note,link,pic,stamp,origin";
  static final String[] fields = F.split(",");
  static final String lite = F.replace(",pic,", ",length(pic),");
  private static String liveRow(String alias) {
    return " " + alias + ".kind!='void' AND NOT EXISTS(SELECT 1 FROM records v WHERE v.kind='void' AND v.link=" + alias + ".id) ";
  }
  static final String active = liveRow("r");
  static final String tx = " kind IN ('expense','income','transfer','refund') ";

  public Ledger(Store db) throws Exception {
    this(db, true);
  }

  Ledger(Store db, boolean initialize) throws Exception {
    this.db = db;
    migrationLinks = initialize;
    if (!initialize) return;
    db.run(
        "CREATE TABLE IF NOT EXISTS records(id TEXT PRIMARY KEY,kind TEXT,day TEXT,account"
            + " TEXT,dest TEXT,category TEXT,amount INTEGER,received INTEGER,note TEXT,link"
            + " TEXT,pic TEXT,stamp TEXT,origin TEXT)");
    db.run("CREATE INDEX IF NOT EXISTS dates ON records(day)");
    db.run("CREATE INDEX IF NOT EXISTS links ON records(link,kind)");
    db.run("CREATE INDEX IF NOT EXISTS kinds ON records(kind,account)");
    db.run("CREATE TABLE IF NOT EXISTS pending(id TEXT PRIMARY KEY,body TEXT)");
    Migration.schema(db);
    // Keep network state out of paw/1. The trigger covers imports and approved proposals too.
    db.run("CREATE TABLE IF NOT EXISTS sync_state(vault TEXT PRIMARY KEY,endpoint TEXT,n INTEGER,"+
        "tip TEXT,enabled INTEGER,problem TEXT,incoming TEXT,seed INTEGER)");
    db.run("CREATE TABLE IF NOT EXISTS sync_queue(id TEXT PRIMARY KEY,packet TEXT)");
    db.run("CREATE TRIGGER IF NOT EXISTS queue_record AFTER INSERT ON records "+
        "WHEN EXISTS(SELECT 1 FROM sync_state) BEGIN INSERT INTO sync_queue(id) VALUES(NEW.id); END");
    // Rebuildable projection. Updates and reversals share the journal transaction.
    db.begin();
    boolean ok = false;
    try {
      if (num("SELECT count(*) FROM sqlite_master WHERE type='table' AND name='balances'") == 0) {
        db.run("CREATE TABLE balances(id TEXT PRIMARY KEY,value INTEGER NOT NULL)");
        for (String[] r : db.query("SELECT " + lite + " FROM records ORDER BY rowid")) project(r);
      }
      if (num("SELECT count(*) FROM sqlite_master WHERE type='table' AND name='capacity'") == 0) {
        db.run("CREATE TABLE capacity(used INTEGER)");
        db.run("INSERT INTO capacity VALUES(512)");
        for (String[] r : db.query("SELECT " + F + " FROM records ORDER BY rowid")) reserve(r);
      }
      ok = true;
    } finally {
      db.end(ok);
    }
  }

  // Leave room for reversing entries even near the preview's portable backup limit.
  static long backupSize(String[] r) throws Exception {
    String json = obj(r).toString();
    return 1L + Math.max(
        json.getBytes(StandardCharsets.UTF_8).length,
        csv(r).getBytes(StandardCharsets.UTF_8).length);
  }

  void reserve(String[] r) throws Exception {
    long total = Math.addExact(num("SELECT used FROM capacity"), backupSize(r));
    check(total <= LIMIT - (r[1].equals("void") ? 0 : 512 * 1024), "已达预览版容量上限，请导出备份。此笔未保存。");
    db.run("UPDATE capacity SET used=?", "" + total);
  }

  void delta(String id, long amount) throws Exception {
    long value = Math.addExact(num("SELECT value FROM balances WHERE id=?", id), amount);
    db.run("UPDATE balances SET value=? WHERE id=?", "" + value, id);
  }

  void project(String[] entry) throws Exception {
    boolean reverse = entry[1].equals("void");
    String[] r = reverse ? get(entry[9]) : entry;
    String k = r[1];
    long sign = reverse ? -1 : 1;
    if (k.equals("account")) db.run("INSERT INTO balances VALUES(?,?)", r[0], r[6]);
    if (!isTxn(k)) return;
    delta(r[3], sign * (k.equals("expense") || k.equals("transfer") ? -1 : 1) * minor(r[6]));
    if (k.equals("transfer")) delta(r[4], sign * minor(r[7]));
  }

  static void check(boolean ok, String msg) {
    if (!ok) throw new IllegalArgumentException(msg);
  }

  static String req(JSONObject p, String k) throws Exception {
    Object o = p.get(k);
    check(o instanceof String, "字段应为字符串 " + k);
    return (String) o;
  }

  private static final java.util.regex.Pattern MONEY =
      java.util.regex.Pattern.compile("-?(0|[1-9][0-9]{0,10})([.][0-9]{1,2})?");

  public static long cents(String s) {
    check(MONEY.matcher(s).matches(), "请输入金额，最多两位小数");
    return new BigDecimal(s).movePointRight(2).longValueExact();
  }

  public static String money(long n) {
    return BigDecimal.valueOf(n, 2).toPlainString();
  }

  static JSONObject obj(String[] row) throws Exception {
    JSONObject p = new JSONObject();
    for (int i = 0; i < fields.length; i++) p.put(fields[i], row[i]);
    return p;
  }

  static String[] row(JSONObject p) throws Exception {
    String[] r = new String[fields.length];
    for (int i = 0; i < r.length; i++) r[i] = req(p, fields[i]);
    return r;
  }

  String[] get(String id) throws Exception {
    List<String[]> a = db.query("SELECT " + F + " FROM records WHERE id=?", id);
    return a.isEmpty() ? null : a.get(0);
  }

  String[] ref(String id) throws Exception {
    String[] r = get(id);
    check(
        r != null && db.query("SELECT 1 FROM records WHERE kind='void' AND link=?", id).isEmpty(),
        "关联记录无效");
    return r;
  }

  String currency(String account) throws Exception {
    String[] a = ref(account);
    check(a[1].equals("account"), "账户无效");
    return a[5];
  }

  long num(String sql, String... params) throws Exception {
    List<String[]> a = db.query(sql, params);
    return a.isEmpty() || a.get(0)[0] == null ? 0 : Long.parseLong(a.get(0)[0]);
  }

  // The journal remains immutable; the newest name event is a display projection.
  static final String walletName = "COALESCE((SELECT n.note FROM records n WHERE n.kind='rename'"
      + " AND n.account=r.id ORDER BY n.rowid DESC LIMIT 1),r.note)";

  void uniqueWalletName(String currency, String name, String except) throws Exception {
    check(num("SELECT count(*) FROM records r WHERE r.kind='account' AND r.category=? AND r.id<>? AND "
        + walletName + "=?", currency, except, name) == 0, "账户名重复");
  }

  static boolean isTxn(String k) {
    return Arrays.asList("expense", "income", "refund", "transfer").contains(k);
  }

  static long minor(String n) {
    long v = Long.parseLong(n);
    check(v >= -9999999999999L && v <= 9999999999999L && n.equals("" + v), "金额超出范围或非整数");
    return v;
  }

  static boolean code(String c) {
    return c.matches("SGD|MYR|CNY|USD|EUR|GBP|HKD|AUD|CAD|NZD|THB");
  }

  private static final java.util.regex.Pattern ID = java.util.regex.Pattern.compile("[a-zA-Z0-9_-]{1,80}");
  private static final java.util.regex.Pattern ORIGIN = java.util.regex.Pattern.compile("local|agent|template");

  void validate(String[] r) throws Exception {
    validate(r, null, null, null);
  }

  private void validate(String[] r, Map<String,String> knownCurrencies,
      LocalDate parsedDay, Instant parsedTime) throws Exception {
    String id = r[0],
        k = r[1],
        d = r[2],
        a = r[3],
        b = r[4],
        c = r[5],
        n = r[8],
        l = r[9],
        pic = r[10];
    long v = minor(r[6]), w = minor(r[7]);
    check(ID.matcher(id).matches() && ORIGIN.matcher(r[12]).matches(), "ID 或来源无效");
    LocalDate day = parsedDay == null ? LocalDate.parse(d) : parsedDay;
    check(day.toString().equals(d) && d.length() == 10, "日期无效");
    if (parsedTime == null) Instant.parse(r[11]);
    else check(parsedTime.toString().equals(r[11]), "时间无效");
    check(
        n.length() <= 300 && c.length() <= 24 && !n.contains("\0") && !c.contains("\0"), "文字过长或无效");
    if (!pic.isEmpty()) {
      check(
          isTxn(k)
              && pic.length() <= 700000
              && (pic.startsWith("data:image/jpeg;base64,")
                  || pic.startsWith("data:image/png;base64,")),
          "只支持 500 KB 以内的 JPG、PNG");
      byte[] data = Base64.getDecoder().decode(pic.substring(pic.indexOf(',') + 1));
      check(
          data.length > 8
              && data.length <= 512000
              && (pic.contains("jpeg")
                  ? data[0] == -1 && data[1] == -40
                  : data[0] == -119 && data[1] == 80 && data[2] == 78 && data[3] == 71),
          "图片格式错误");
    }
    if (!k.equals("transfer")) check(b.isEmpty() && w == 0, "非转账不能指定收款");
    if (k.equals("void")) {
      String[] t = ref(l);
      check((isTxn(t[1]) || t[1].equals("rule")) && a.isEmpty() && c.isEmpty() && v == 0, "无法撤销");
      if (t[1].equals("expense"))
        check(
            num(
                    "SELECT count(*) FROM records r WHERE "
                        + active
                        + " AND kind='refund' AND link=?",
                    l)
                == 0,
            "请先撤销关联退款");
      return;
    }
    if (!k.equals("refund") && !k.equals("expense")) check(l.isEmpty(), "关联类型不匹配");
    if (k.equals("account")) {
      check(code(c) && !n.trim().isEmpty() && n.length() <= 30 && a.isEmpty(), "请填写账户名称和支持的币种");
      uniqueWalletName(c, n, id);
      return;
    }
    if (k.equals("rename")) {
      check(v == 0 && c.isEmpty() && !n.trim().isEmpty() && n.length() <= 30, "请填写账户名称");
      uniqueWalletName(currency(a), n, a);
      return;
    }
    check(v > 0, "金额必须大于零");
    if (k.equals("budget")) {
      check(code(c) && a.isEmpty(), "预算币种无效");
      return;
    }
    String cur = knownCurrencies == null ? null : knownCurrencies.get(a);
    if (cur == null) {
      cur = currency(a);
      if (knownCurrencies != null) knownCurrencies.put(a, cur);
    }
    check(isTxn(k) || k.equals("rule"), "类型无效");
    check(!c.trim().isEmpty(), "请填写分类");
    if (k.equals("transfer")) {
      check(!a.equals(b) && w > 0 && (!currency(b).equals(cur) || v == w), "检查转入账户和金额，同币种须相等");
    }
    if (k.equals("refund")) {
      String[] t = ref(l);
      check(
          t[1].equals("expense") && t[3].equals(a) && t[5].equals(c) && d.compareTo(t[2]) >= 0,
          "退款需关联原支出，且日期不能早于原单");
      long used =
          num(
              "SELECT sum(amount) FROM records r WHERE " + active + " AND kind='refund' AND link=?",
              l);
      check(used + v <= minor(t[6]), "退款超过剩余可退金额");
    }
    if (k.equals("expense") && !l.isEmpty()) {
      String[] t = ref(l);
      check(
          t[1].equals("rule")
              && a.equals(t[3])
              && c.equals(t[5])
              && v == minor(t[6])
              && d.compareTo(t[2]) >= 0,
          "周期账单不匹配");
      check(
          num(
                  "SELECT count(*) FROM records r WHERE "
                      + active
                      + " AND kind='expense' AND link=? AND substr(day,1,7)=?",
                  l,
                  d.substring(0, 7))
              == 0,
          "本月已记");
    }
  }

  String[] make(JSONObject p, String origin) throws Exception {
    String k = req(p, "kind"), id = p.optString("id", UUID.randomUUID().toString());
    String received = p.has("received") ? req(p, "received") : "";
    if (received.isEmpty()) {
      if (k.equals("transfer")) {
        check(!p.optString("dest", "").isEmpty(), "请选择转入账户");
        check(currency(req(p, "account")).equals(currency(req(p, "dest"))), "请填写跨币转账的实际到账金额");
        received = req(p, "amount");
      } else received = "0";
    }
    return new String[] {
      id,
      k,
      p.optString("day", LocalDate.now().toString()),
      p.optString("account", ""),
      p.optString("dest", ""),
      p.optString("category", ""),
      "" + cents(req(p, "amount")),
      "" + cents(received),
      p.optString("note", "").trim(),
      p.optString("link", ""),
      p.optString("pic", ""),
      Instant.now().toString(),
      origin
    };
  }

  static final class ImportLimit extends IllegalArgumentException {
    final boolean capacity;
    ImportLimit(boolean capacity) {
      super(capacity ? "备份容量不足" : "账户余额超出范围");
      this.capacity = capacity;
    }
  }

  // Only for new, independent income/expense rows in the current import transaction.
  // The primary key rejects any collision. Every inserted row fires queue_record.
  final class ImportBatch {
    private final boolean write;

    ImportBatch(boolean write) { this.write = write; }

    private final Map<String,String> currencies = new HashMap<>();
    private final Map<String,Long> values = new LinkedHashMap<>();
    private final Inserts records = new Inserts("records(" + F + ")", fields.length);
    private final Inserts links = new Inserts(
        "migration_links(source,record,uuid,book,category,stamp,signature,zone)", 8);
    private long size;

    void wallet(String[] row) throws Exception {
      // Preserve original journal order and the queue trigger's order across books.
      if (write) {
        records.flush();
        insert(row, false);
      } else {
        // Make a prospective wallet visible only to this simulation.
        validate(row);
        currencies.put(row[0], row[5]);
        values.put(row[0], minor(row[6]));
        size = Math.addExact(size, backupSize(row));
      }
    }

    void entry(Migration.Entry entry, String code) throws Exception {
      String[] row = entry.row;
      check(("expense".equals(row[1]) || "income".equals(row[1])) && row[9].isEmpty()
          && row[10].isEmpty() && "template".equals(row[12]), "导入类型无效");
      validate(row, currencies, entry.day, entry.posted);
      String id = row[3];
      check(code.equals(currencies.get(id)), "币种不匹配");
      Long value = values.get(id);
      if (value == null) value = num("SELECT value FROM balances WHERE id=?", id);
      long delta = minor(row[6]);
      try {
        values.put(id, Math.addExact(value, "expense".equals(row[1]) ? -delta : delta));
      } catch (ArithmeticException overflow) {
        throw new ImportLimit(false);
      }
      size = Math.addExact(size, entry.backupSize());
      if (write) records.add(row);
    }

    void link(String... fields) throws Exception { links.add(fields); }

    void finish() throws Exception {
      records.flush();
      links.flush();
      if (size == 0) return;
      // On write the wallet already reserved its bytes. On preview they are part of size.
      long used = num("SELECT used FROM capacity");
      if (used > LIMIT - 512 * 1024 - size) throw new ImportLimit(true);
      if (!write) return;
      long total = Math.addExact(used, size);
      db.run("UPDATE capacity SET used=?", "" + total);
      for (Map.Entry<String,Long> e : values.entrySet())
        db.run("UPDATE balances SET value=? WHERE id=?", e.getValue().toString(), e.getKey());
    }

    private final class Inserts {
      final String prefix, tuple;
      final List<String> bindings = new ArrayList<>();
      int count;
      Inserts(String table, int columns) {
        prefix = "INSERT INTO " + table + " VALUES";
        tuple = "(" + String.join(",", Collections.nCopies(columns, "?")) + ")";
      }
      void add(String[] row) throws Exception {
        Collections.addAll(bindings, row);
        // 64 x 13 = 832 parameters, below the older Android limit of 999.
        if (++count == 64) flush();
      }
      void flush() throws Exception {
        if (count == 0) return;
        db.run(prefix + String.join(",", Collections.nCopies(count, tuple)), bindings.toArray(new String[0]));
        bindings.clear();
        count = 0;
      }
    }
  }

  boolean insert(String[] r, boolean retry) throws Exception {
    String[] old = get(r[0]);
    if (old != null) {
      if (retry) r[11] = old[11];
      check(Arrays.equals(old, r), "同一 ID 的内容冲突 " + r[0]);
      return false;
    }
    validate(r);
    reserve(r);
    project(r);
    db.run("INSERT INTO records(" + F + ") VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)", r);
    return true;
  }

  JSONArray list(String sql, String... args) throws Exception {
    JSONArray a = new JSONArray();
    for (String[] r : db.query(sql, args)) a.put(obj(r));
    return a;
  }

  private static void accumulate(JSONObject map, String key, long value) throws Exception {
    map.put(key, "" + Math.addExact(Long.parseLong(map.optString(key, "0")), value));
  }

  JSONObject view(JSONObject p) throws Exception {
    YearMonth m = YearMonth.parse(req(p, "month"));
    String cur = req(p, "currency"),
        first = m.atDay(1).toString(),
        last = m.atEndOfMonth().toString();
    check(code(cur), "币种无效");
    JSONObject out = new JSONObject(), totals = new JSONObject();
    // Fetch each projection with its parent, without an extra cursor per account or rule.
    JSONArray accounts = new JSONArray();
    String live = " FROM records r INDEXED BY dates WHERE " + active + " AND " + tx;
    for (String[] row : db.query(
        "SELECT " + lite + ",coalesce((SELECT value FROM balances b WHERE b.id=r.id),0)," + walletName
            + " FROM records r WHERE kind='account' ORDER BY rowid")) {
      JSONObject a = obj(row);
      a.put("note", row[fields.length + 1]);
      accounts.put(a);
      String c = a.getString("category");
      long balance = Long.parseLong(row[fields.length]);
      a.put("balance", "" + balance);
      totals.put(c, "" + Math.addExact(Long.parseLong(totals.optString(c, "0")), balance));
    }
    out.put("accounts", accounts).put("totals", totals);
    String dated = live + " AND day BETWEEN ? AND ?";
    String inCurrency = " IN (SELECT id FROM records WHERE kind='account' AND category=?)";
    String month = dated + " AND account" + inCurrency;
    String period = p.optString("period", "month");
    LocalDate start = m.atDay(1), end = m.atEndOfMonth();
    if ("week".equals(period)) {
      LocalDate anchor = LocalDate.parse(req(p, "anchor"));
      check(m.equals(YearMonth.from(anchor)), "日期不在所选月份");
      start = anchor.with(DayOfWeek.MONDAY);
      end = start.plusDays(6);
    } else if ("year".equals(period)) {
      start = m.withMonth(1).atDay(1);
      end = m.withMonth(12).atEndOfMonth();
    } else check("month".equals(period), "统计周期无效");
    out.put("start", start.toString()).put("end", end.toString());
    long income = 0, spent = 0;
    JSONObject sources = new JSONObject(), earnings = new JSONObject();
    JSONObject cats = new JSONObject(), days = new JSONObject();
    for (String[] r :
        db.query(
            "SELECT kind,day,category,sum(amount)"
                + month
                + " AND kind!='transfer' GROUP BY kind,day,category",
            start.toString(),
            end.toString(),
            cur)) {
      long v = Long.parseLong(r[3]);
      boolean earned = r[0].equals("income");
      if (r[0].equals("refund")) v = -v;
      if (earned) income = Math.addExact(income, v);
      else spent = Math.addExact(spent, v);
      String bucket = "year".equals(period) ? r[1].substring(0, 7) : r[1];
      accumulate(earned ? earnings : days, bucket, v);
      accumulate(earned ? sources : cats, r[2], v);
    }
    out.put("earnings", earnings).put("sources", sources);
    out.put("income", "" + income)
        .put("spent", "" + spent)
        .put("categories", cats)
        .put("days", days)
        .put(
            "budget",
            ""
                + num(
                    "SELECT amount FROM records WHERE kind='budget' AND category=? AND day BETWEEN"
                        + " ? AND ? ORDER BY rowid DESC LIMIT 1",
                    cur,
                    first,
                    last));
    String q = p.optString("q", ""),
        filter = p.optString("kind", ""),
        acc = p.optString("account", "");
    int offset = p.optInt("offset", 0);
    check(offset >= 0, "分页无效");
    // Keep user values bound. The common unfiltered page needs no text folding.
    List<String> args = new ArrayList<>(Arrays.asList(first, last));
    String search;
    if (acc.isEmpty()) {
      search = month;
    } else {
      // Check the wallet currency, not the sender's. Keep amounts in their original legs.
      search = dated + " AND (account=? OR (kind='transfer' AND dest=?)) AND ?" + inCurrency;
      Collections.addAll(args, acc, acc, acc);
    }
    args.add(cur);
    String day = p.optString("day", "");
    if (!day.isEmpty()) {
      check(YearMonth.from(LocalDate.parse(day)).equals(m), "日期不在所选月份");
      search += " AND day=?";
      args.add(day);
    }
    if (!q.isEmpty()) {
      search += " AND (instr(lower(note),lower(?)) OR instr(lower(category),lower(?)))";
      args.add(q);
      args.add(q);
    }
    if (!filter.isEmpty()) {
      search += " AND kind=?";
      args.add(filter);
    }
    args.add("" + offset);
    // A subsequently matched ZIP supplies the original instant for a date-only
    // spreadsheet without rewriting the immutable, possibly synced journal.
    String matched = migrationLinks
        ? "CASE WHEN substr(r.id,1,3)='mt_' THEN (SELECT m.stamp FROM migration_links m"
            + " WHERE m.record=r.id AND m.uuid!='' LIMIT 1) END"
        : "NULL";
    JSONArray rows = new JSONArray();
    for (String[] r : db.query("SELECT " + lite + "," + matched + " AS matched" + search
        + " ORDER BY day DESC,julianday(coalesce(matched,stamp)) DESC,rowid DESC LIMIT 50 OFFSET ?",
        args.toArray(new String[0]))) {
      rows.put(present(r, r[fields.length]));
    }
    out.put("rows", rows);
    JSONArray rules = new JSONArray();
    String paid = "EXISTS(SELECT 1 FROM records e WHERE e.link=r.id AND e.kind='expense'"
        + " AND e.day BETWEEN ? AND ? AND " + liveRow("e") + ")";
    for (String[] row : db.query(
        "SELECT " + lite + "," + paid + " FROM records r WHERE " + active
            + " AND kind='rule' AND day<=? AND account IN (SELECT id FROM records WHERE"
            + " kind='account' AND category=?) ORDER BY rowid", first, last, last, cur)) {
      JSONObject r = obj(row);
      rules.put(r);
      r.put("due", m.atDay(Math.min(m.lengthOfMonth(),
          LocalDate.parse(r.getString("day")).getDayOfMonth())).toString());
      r.put("paid", "1".equals(row[fields.length]));
    }
    return out.put("rules", rules);
  }

  JSONObject present(String[] row, String matched) throws Exception {
    JSONObject item = obj(row);
    if (row[0].startsWith("mt_") && "template".equals(row[12])) {
      if (matched == null || matched.isEmpty()) item.put("dateOnly", true);
      else item.put("stamp", matched);
    }
    return item;
  }

  static String csv(String[] values) {
    StringBuilder line = new StringBuilder();
    for (String s : values) {
      if (line.length() > 0) line.append(',');
      line.append('"').append(s.replace("\"", "\"\"")).append('"');
    }
    return line.append('\n').toString();
  }

  static List<String[]> parse(String input) {
    return parse(input,Integer.MAX_VALUE,Integer.MAX_VALUE);
  }

  static List<String[]> parse(String input,int limit,int columns) {
    List<String[]> rows = new ArrayList<>();
    ArrayList<String> a = new ArrayList<>();
    StringBuilder cell = new StringBuilder();
    boolean quoted = false, closed = false;
    if (!input.endsWith("\n")) input += "\n";
    for (int i = 0; i < input.length(); i++) {
      char c = input.charAt(i);
      if (quoted) {
        if (c == '"') {
          if (i + 1 < input.length() && input.charAt(i + 1) == '"') {
            cell.append('"');
            i++;
          } else {
            quoted = false;
            closed = true;
          }
        } else cell.append(c);
      } else if (c == ',' || c == '\n' || c == '\r') {
        check(a.size()<columns && rows.size()<limit,"表格过大");
        a.add(cell.toString());
        cell.setLength(0);
        closed = false;
        if (c != ',') {
          rows.add(a.toArray(new String[0]));
          a.clear();
          if (c == '\r' && i + 1 < input.length() && input.charAt(i + 1) == '\n') i++;
        }
      } else if (c == '"' && cell.length() == 0 && !closed) quoted = true;
      else {
        check(!closed && c != '"', "CSV 引号错误");
        cell.append(c);
      }
    }
    check(!quoted, "CSV 缺少结束引号");
    return rows;
  }

  static String digest(List<String[]> items) throws Exception {
    MessageDigest md = MessageDigest.getInstance("SHA-256");
    for (String[] r : items) md.update(csv(r).getBytes(StandardCharsets.UTF_8));
    StringBuilder hex = new StringBuilder();
    for (byte b : md.digest()) hex.append(String.format(Locale.ROOT, "%02x", b & 255));
    return hex.toString();
  }

  static final String template = "id,kind,day,account,dest,category,amount,received,note,link";

  JSONObject backup(String format) throws Exception {
    check(format.equals("csv") || format.equals("json"), "未知格式");
    List<String[]> items = db.query("SELECT " + F + " FROM records ORDER BY rowid");
    String hash = digest(items), data;
    if (format.equals("json")) {
      StringBuilder b =
          new StringBuilder("{\"format\":\"paw/1\",\"sha256\":\"" + hash + "\",\"records\":[");
      boolean first = true;
      for (String[] r : items) {
        if (!first) b.append(',');
        first = false;
        b.append(obj(r).toString());
      }
      data = b.append("]}").toString();
    } else {
      StringBuilder b = new StringBuilder(F + "\n");
      for (String[] r : items) b.append(csv(r));
      data = b.append("paw/1,").append(hash).append('\n').toString();
    }
    check(data.getBytes(StandardCharsets.UTF_8).length <= LIMIT, "备份超过 24 MiB，请勿清除原账本");
    return new JSONObject().put("data", data).put("sha256", hash);
  }

  public static final int LIMIT = 24 * 1024 * 1024;

  JSONObject restore(String data, boolean allowTemplate) throws Exception {
    check(data.getBytes(StandardCharsets.UTF_8).length <= LIMIT, "文件超过 24 MiB");
    if (data.startsWith("\ufeff")) data = data.substring(1);
    List<String[]> items = new ArrayList<>();
    String expected;
    if (data.trim().startsWith("{")) {
      JSONObject p = new JSONObject(data);
      check(req(p, "format").equals("paw/1") && p.length() == 3, "未知版本");
      expected = req(p, "sha256");
      JSONArray a = p.getJSONArray("records");
      for (int i = 0; i < a.length(); i++) {
        JSONObject x = a.getJSONObject(i);
        check(x.length() == fields.length, "字段数量错误");
        items.add(row(x));
      }
    } else {
      items = parse(data);
      String h = String.join(",", items.remove(0));
      if (h.equals(template) && allowTemplate) {
        for (int i = 0; i < items.size(); i++) {
          String[] r = items.get(i);
          check(r.length == 10, "模板列数错误");
          String[] t = Arrays.copyOf(r, 13);
          t[6] = "" + cents(r[6]);
          t[7] = "" + cents(r[7].isEmpty() ? "0" : r[7]);
          t[10] = "";
          t[11] = r[2] + "T00:00:00Z";
          t[12] = "template";
          items.set(i, t);
        }
        expected = digest(items);
      } else {
        check(h.equals(F) && !items.isEmpty(), "请使用完整备份或单独选择模板导入");
        String[] seal = items.remove(items.size() - 1);
        check(seal.length == 2 && seal[0].equals("paw/1"), "缺少校验尾行");
        expected = seal[1];
      }
    }
    check(digest(items).equals(expected), "校验失败，文件可能损坏");
    int n = 0;
    Set<String> seen = new HashSet<>();
    for (String[] r : items) {
      check(r.length == fields.length && seen.add(r[0]), "字段错误或重复 ID");
      if (insert(r, false)) n++;
    }
    return new JSONObject()
        .put("added", n)
        .put("skipped", items.size() - n)
        .put("sha256", expected);
  }

  Runnable committed = () -> {};

  public JSONObject call(String op, JSONObject p) throws Exception {
    return call(op,p,null);
  }

  // Android can pass bounded bytes directly without a second Base64 copy.
  JSONObject call(String op, JSONObject p, byte[] input) throws Exception {
    return call(op,p,input,null);
  }

  synchronized JSONObject call(String op, JSONObject p, byte[] input, Migration.Session session)
      throws Exception {
    db.begin();
    boolean commit = false;
    try {
      JSONObject out;
      if (input == null) out = execute(op, p);
      else {
        check(op.equals("preview") || (op.equals("import") && Boolean.TRUE.equals(p.opt("confirm"))), "请确认导入");
        out = new Migration(this,p,op.equals("import")).read(input,session);
      }
      commit = !op.equals("preview");
      return out;
    } finally {
      db.end(commit);
      if(commit && (op.equals("add") || op.equals("decide") || op.equals("import")))
        committed.run();
    }
  }

  JSONObject execute(String op, JSONObject p) throws Exception {
    JSONObject out = new JSONObject();
    switch (op) {
      case "view":
        return view(p);
      case "detail":
        String[] row = ref(req(p, "id"));
        if (!migrationLinks || !row[0].startsWith("mt_")) return present(row, null);
        List<String[]> times = db.query("SELECT stamp FROM migration_links WHERE record=? AND uuid!='' LIMIT 1",row[0]);
        return present(row,times.isEmpty()?null:times.get(0)[0]);
      case "history":
        return out.put(
            "items", list("SELECT " + lite + " FROM records ORDER BY rowid DESC LIMIT 100"));
      case "export":
        return backup(req(p, "format"));
      case "preview":
      case "import":
        if (op.equals("import")) check(Boolean.TRUE.equals(p.opt("confirm")), "请确认导入");
        if (p.has("file")) return new Migration(this,p,op.equals("import")).run();
        return restore(req(p, "data"), p.optBoolean("template"));
      case "add":
        {
          String[] r = make(p, "local");
          if (r[1].equals("void") || r[1].equals("budget"))
            check(Boolean.TRUE.equals(p.opt("confirm")), "请确认变更");
          return out.put("added", insert(r, true)).put("id", r[0]);
        }
      case "propose":
        {
          check(Arrays.asList("expense", "income").contains(req(p, "kind")), "代理只能建议收支");
          p.remove("id");
          p.remove("link");
          p.remove("pic");
          String[] r = make(p, "agent");
          validate(r);
          check(num("SELECT count(*) FROM pending") < 50, "待审批队列已满");
          db.run("INSERT INTO pending VALUES(?,?)", r[0], obj(r).toString());
          return out.put("pending", r[0]);
        }
      case "pending":
        {
          JSONArray a = new JSONArray();
          for (String[] r : db.query("SELECT body FROM pending ORDER BY rowid"))
            a.put(new JSONObject(r[0]));
          return out.put("items", a);
        }
      case "decide":
        {
          check(Boolean.TRUE.equals(p.opt("confirm")), "请确认");
          String id = req(p, "id");
          List<String[]> a = db.query("SELECT body FROM pending WHERE id=?", id);
          check(!a.isEmpty(), "建议已处理");
          check(p.opt("approve") instanceof Boolean, "审批结果须为布尔值");
          if (p.getBoolean("approve")) {
            String[] r = row(new JSONObject(a.get(0)[0]));
            r[11] = Instant.now().toString();
            insert(r, false);
          }
          db.run("DELETE FROM pending WHERE id=?", id);
          return out.put("ok", true);
        }
      default:
        throw new IllegalArgumentException("未知操作");
    }
  }
}
