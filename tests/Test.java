package paw;

import java.nio.file.*;
import java.time.*;
import java.util.*;
import org.json.*;

public class Test {
  static int count;

  static JSONObject j(Object... kv) {
    JSONObject p = new JSONObject();
    for (int i = 0; i < kv.length; i += 2) p.put((String) kv[i], kv[i + 1]);
    return p;
  }

  static void check(boolean x) {
    if (!x) throw new AssertionError("check " + (count + 1));
    count++;
  }

  interface Work {
    void run() throws Exception;
  }

  static void reject(Work w) throws Exception {
    try {
      w.run();
    } catch (IllegalArgumentException e) {
      count++;
      return;
    }
    throw new AssertionError("unexpected acceptance at " + count);
  }

  static JSONObject add(String id, String kind, String account, String category, String amount) {
    return j(
        "id",
        id,
        "kind",
        kind,
        "account",
        account,
        "category",
        category,
        "amount",
        amount,
        "day",
        "2026-01-31");
  }

  static JSONObject account(String id, String currency) {
    return add(id, "account", "", currency, "100").put("note", id);
  }

  static JSONObject view(Ledger l) throws Exception {
    return l.call("view", j("month", "2026-01", "currency", "SGD"));
  }

  static JSONObject undo(String id) {
    return j("kind", "void", "link", id, "amount", "0", "confirm", true);
  }

  static void walletTransfers() throws Exception {
    try (Local db = new Local(":memory:")) {
      Ledger l = new Ledger(db);
      l.call("add", account("sg", "SGD"));
      l.call("add", account("my", "MYR"));
      l.call("add", account("other", "SGD"));
      l.call("add", add("food", "expense", "sg", "餐饮", "4.11"));
      l.call("add", add("bus", "expense", "my", "交通", "8.22"));
      l.call("add", add("wage", "income", "my", "工资", "30.81"));
      l.call("add", add("bsg", "budget", "", "SGD", "300").put("confirm", true));
      l.call("add", add("bmy", "budget", "", "MYR", "500").put("confirm", true));
      l.call("add", add("out", "transfer", "sg", "换汇", "12.34").put("dest", "my")
          .put("note", "Ticket").put("received", "39.67").put("day", "2026-01-15"));
      l.call("add", add("back", "transfer", "my", "换汇", "18.29").put("dest", "sg")
          .put("received", "5.73").put("day", "2026-01-16"));
      l.call("add", add("local", "transfer", "other", "转账", "0.01").put("dest", "sg"));
      JSONObject sg = j("month", "2026-01", "currency", "SGD", "account", "sg");
      JSONObject my = j("month", "2026-01", "currency", "MYR", "account", "my");
      for (JSONObject wallet : Arrays.asList(sg, my)) {
        boolean s = wallet == sg;
        JSONObject v = l.call("view", wallet);
        check(v.getString("spent").equals(s ? "411" : "822"));
        check(v.getString("income").equals(s ? "0" : "3081"));
        check(v.getString("budget").equals(s ? "30000" : "50000"));
        check(v.getJSONObject("categories").length() == 1
            && v.getJSONObject("categories").has(s ? "餐饮" : "交通"));
        check(v.getJSONObject("days").length() == 1 && v.getJSONObject("days").has("2026-01-31"));
        JSONArray rows = l.call("view", wallet.put("kind", "transfer")).getJSONArray("rows");
        check(rows.length() == (s ? 3 : 2));
        JSONObject back = rows.getJSONObject(rows.length() - 2), out = rows.getJSONObject(rows.length() - 1);
        check(back.getString("id").equals("back") && back.getString("amount").equals("1829")
            && back.getString("received").equals("573"));
        check(out.getString("id").equals("out") && out.getString("amount").equals("1234")
            && out.getString("received").equals("3967") && out.getString("category").equals("换汇"));
        check(l.call("view", wallet.put("q", "tick").put("day", "2026-01-15"))
            .getJSONArray("rows").length() == 1);
        check(l.call("view", wallet.put("offset", 1)).getJSONArray("rows").length() == 0);
        check(l.call("view", wallet.put("offset", 0).put("kind", "expense")).getJSONArray("rows").length() == 0);
      }
      check(l.call("view", j("month","2026-01","currency","MYR","kind","transfer"))
          .getJSONArray("rows").length() == 1);
      check(l.call("view", j("month","2026-01","currency","SGD","account","my"))
          .getJSONArray("rows").length() == 0);
      l.call("add", undo("out"));
      check(l.call("view", my.put("kind","transfer")).getJSONArray("rows").length() == 0);
      System.out.println("PASS SGD/MYR wallet legs, same-currency, filters, reversal, reports and budgets");
    }
  }

  static void walletRename() throws Exception {
    try (Local db = new Local(":memory:"); Local restored = new Local(":memory:")) {
      Ledger l = new Ledger(db), copy = new Ledger(restored);
      l.call("add", account("a", "SGD"));
      l.call("add", account("b", "SGD"));
      l.call("add", add("food", "expense", "a", "Food", "4.11"));
      JSONObject rename = add("rename1", "rename", "a", "", "0").put("note", "Everyday");
      l.call("add", rename);
      check(!l.call("add", rename).getBoolean("added"));
      JSONObject a = view(l).getJSONArray("accounts").getJSONObject(0);
      check(a.getString("id").equals("a") && a.getString("note").equals("Everyday"));
      check(a.getString("balance").equals("9589") && view(l).getString("spent").equals("411"));
      check(l.get("a")[8].equals("a"));
      reject(() -> l.call("add", add("rename2", "rename", "a", "", "0").put("note", "b")));
      reject(() -> l.call("add", add("rename3", "rename", "missing", "", "0").put("note", "Name")));
      reject(() -> l.call("add", add("rename4", "rename", "a", "", "1").put("note", "Name")));
      reject(() -> l.call("add", account("Everyday", "SGD")));
      l.call("add", add("rename5", "rename", "a", "", "0").put("note", "Home"));
      for (String format : Arrays.asList("json", "csv")) {
        String data = l.call("export", j("format", format)).getString("data");
        copy.call("import", j("data", data, "confirm", true));
        JSONObject result = view(copy);
        check(result.getJSONArray("accounts").getJSONObject(0).getString("note").equals("Home"));
        check(result.getString("spent").equals("411"));
        check(result.getJSONArray("accounts").getJSONObject(0).getString("balance").equals("9589"));
      }
      check(view(l).getJSONArray("rows").length() == 1);
    }
  }

  static void verify() throws Exception {
    walletTransfers();
    walletRename();
    try (Local db = new Local(":memory:")) {
      Ledger l = new Ledger(db);
      check(Ledger.cents("0.10") + Ledger.cents("0.20") == 30);
      for (String s : new String[] {"1.999", "NaN", "1e6", "00.00", "0.", "999999999999.99"})
        reject(() -> Ledger.cents(s));
      l.call("add", account("a", "SGD"));
      l.call("add", account("b", "MYR"));
      l.call("add", account("c", "SGD"));
      JSONObject e =
          add("e", "expense", "a", "餐饮", "10.03")
              .put("note", "中文, \"abc\"\r\nline")
              .put(
                  "pic",
                  "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=");
      l.call("add", e);
      JSONObject zoom = l.call("view", j("month","2026-01","currency","SGD","day","2026-01-02"));
      check(zoom.getJSONArray("rows").length() == 0 && zoom.getString("spent").equals("1003"));
      reject(() -> l.call("view", j("month","2026-01","currency","SGD","day","2026-02-01")));
      check(!l.call("add", e).getBoolean("added"));
      reject(() -> l.call("add", add("e", "expense", "a", "餐饮", "10.04")));
      reject(() -> l.call("add", add("n", "expense", "a", "餐饮", "-9")));
      reject(() -> l.call("add", add("n", "expense", "missing", "餐饮", "9")));
      l.call("add", add("i", "income", "a", "工资", "15"));
      l.call("add", add("f", "refund", "a", "餐饮", "4.02").put("link", "e"));
      JSONObject weekly = l.call("view", j("month","2026-02","currency","SGD","period","week","anchor","2026-02-01"));
      check(weekly.getString("start").equals("2026-01-26"));
      check(weekly.getString("spent").equals("601"));
      check(weekly.getJSONObject("earnings").getString("2026-01-31").equals("1500"));
      check(weekly.getJSONObject("sources").getString("工资").equals("1500"));
      check(l.call("view",j("month","2026-04","currency","SGD","period","year"))
          .getJSONObject("days").getString("2026-01").equals("601"));
      reject(() -> l.call("add", add("x", "refund", "a", "餐饮", "6.02").put("link", "e")));
      reject(() -> l.call("add", add("x", "refund", "c", "餐饮", "1").put("link", "e")));
      reject(() -> l.call("add", undo("e")));
      reject(
          () ->
              l.call(
                  "add",
                  add("no-rate", "transfer", "a", "转账", "10.01")
                      .put("dest", "b")
                      .put("received", "")));
      check(l.get("no-rate") == null);
      check(
          l.make(add("equal", "transfer", "a", "转账", "10.01").put("dest", "c"), "local")[7].equals(
              "1001"));
      reject(() -> l.call("add", undo("i").put("confirm", "true")));
      JSONObject transfer = add("t", "transfer", "a", "转账", "20").put("received", "61.20");
      reject(() -> l.call("add", transfer.put("dest", "a")));
      reject(() -> l.call("add", transfer.put("dest", "c")));
      l.call("add", transfer.put("dest", "b"));
      JSONObject out = view(l);
      check(out.getLong("spent") == 601 && out.getLong("income") == 1500);
      check(
          out.getJSONObject("totals").getLong("SGD") == 18899
              && out.getJSONObject("totals").getLong("MYR") == 16120);
      l.call("add", undo("t"));
      check(view(l).getJSONObject("totals").getLong("MYR") == 10000);
      reject(() -> l.call("add", undo("t")));
      l.call("add", add("rule", "rule", "a", "房租", "23"));
      check(
          l.call("view", j("month", "2026-02", "currency", "SGD"))
              .getJSONArray("rules")
              .getJSONObject(0)
              .getString("due")
              .equals("2026-02-28"));
      l.call("add", add("rent", "expense", "a", "房租", "23").put("link", "rule"));
      reject(() -> l.call("add", add("rent2", "expense", "a", "房租", "23").put("link", "rule")));
      l.call("add", add("budget", "budget", "", "SGD", "300").put("confirm", true));
      check(view(l).getLong("budget") == 30000);
      String proposal =
          l.call("propose", add("tmp", "income", "a", "补贴", "4")).getString("pending");
      check(view(l).getLong("income") == 1500);
      reject(() -> l.call("decide", j("id", proposal, "approve", true)));
      l.call("decide", j("id", proposal, "approve", true, "confirm", true));
      check(view(l).getLong("income") == 1900);
      for (String f : List.of("csv", "json")) {
        JSONObject backup = l.call("export", j("format", f));
        String data = backup.getString("data");
        try (Local second = new Local(":memory:")) {
          Files.createDirectories(Path.of("build"));
          Files.writeString(Path.of("build/test." + f), data);
          Ledger dest = new Ledger(second);
          reject(() -> dest.call("import", j("confirm", true, "data", data.replace("中文", "篡改"))));
          JSONObject p = j("confirm", true, "data", data);
          check(dest.call("preview", p).getInt("added") == 12);
          check(view(dest).getJSONArray("accounts").length() == 0);
          check(dest.call("import", p).getInt("added") == 12);
          check(dest.call("import", p).getInt("added") == 0);
          check(dest.call("export", j("format", f)).getString("data").equals(data));
          check(dest.call("detail", j("id", "e")).getString("pic").equals(e.getString("pic")));
        }
      }
      String template = Files.readString(Path.of("tests/template.csv"));
      reject(() -> l.call("import", j("confirm", true, "data", template)));
      reject(
          () ->
              l.call(
                  "import",
                  j("confirm", true, "template", true, "data", template.replace("12.50", "-1"))));
      check(l.get("sample_cash") == null);
      String snapshot = l.call("export", j("format", "json")).getString("data");
      reject(
          () ->
              l.call(
                  "import",
                  j(
                      "confirm",
                      true,
                      "template",
                      true,
                      "data",
                      template + "late,expense,2026-01-02,sample_cash,,食品,-0.01,,invalid,\n")));
      check(l.call("export", j("format", "json")).getString("data").equals(snapshot));
      check(l.num("SELECT count(*) FROM balances WHERE id='sample_cash'") == 0);
      check(l.get("sample_lunch") == null);
      JSONObject args = j("confirm", true, "template", true, "data", template);
      check(l.call("import", args).getInt("added") == 2);
      check(l.call("import", args).getInt("added") == 0);
      db.run("UPDATE capacity SET used=?", Integer.toString(Ledger.LIMIT));
      reject(() -> l.call("add", add("beyond", "expense", "a", "food", "0.01")));
      check(l.get("beyond") == null);
    }
    System.out.println("PASS " + count + " core checks");
  }

  static void time(String name, int n, Work op) throws Exception {
    long[] t = new long[n];
    for (int i = 0; i < n; i++) {
      long start = System.nanoTime();
      op.run();
      t[i] = System.nanoTime() - start;
    }
    Arrays.sort(t);
    System.out.printf(
        Locale.ROOT,
        "%s n=%d p50 %.3f ms p95 %.3f ms%n",
        name,
        n,
        t[n / 2] / 1e6,
        t[(int) Math.ceil(n * .95) - 1] / 1e6);
  }

  static void bench() throws Exception {
    Path path = Files.createTempFile("meow-bench", ".db");
    try (Local db = new Local(path.toString())) {
      Ledger l = new Ledger(db);
      l.call("add", account("a", "SGD"));
      l.call("add", account("b", "MYR"));
      time("empty view", 20, () -> view(l));
      long start = System.nanoTime();
      db.begin();
      try {
        for (int i = 0; i < 50000; i++) {
          JSONObject p =
              add("s" + i, "expense", "a", "food", "1.29")
                  .put("day", LocalDate.of(2026, 1, 31).minusDays(i % 1095).toString());
          l.insert(l.make(p, "local"), false);
        }
      } finally {
        db.end(true);
      }
      System.out.printf(
          Locale.ROOT,
          "50000 writes, one transaction %.1f ms%n",
          (System.nanoTime() - start) / 1e6);
      check(view(l).getJSONObject("totals").getLong("SGD") == 10000 - 50000 * 129);
      time(
          "single committed write",
          40,
          () -> l.call("add", add(UUID.randomUUID().toString(), "expense", "a", "food", "1.29")));
      time("one detail", 50, () -> l.call("detail", j("id", "s24999")));
      time("paged 50 rows + monthly stats + all balances", 25, () -> view(l));
      time(
          "paged SQL only",
          40,
          () ->
              l.list(
                  "SELECT "
                      + Ledger.lite
                      + " FROM records r INDEXED BY dates WHERE "
                      + Ledger.active
                      + " AND "
                      + Ledger.tx
                      + " AND day BETWEEN ? AND ? ORDER BY day DESC,rowid DESC LIMIT 50",
                  "2026-01-01",
                  "2026-01-31"));
      System.out.println("db bytes " + Files.size(path));
    } finally {
      Files.deleteIfExists(path);
    }
  }

  public static void main(String[] args) throws Exception {
    verify();
    if (args.length > 0) bench();
  }
}
