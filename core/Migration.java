package paw;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import org.json.*;

/** A transaction-local, additive import plan. No paths, remote resources or executable mappings. */
final class Migration {
  final Ledger ledger;
  final JSONObject p;
  final boolean en, commit;
  final ZoneId zone;
  final String currency;
  String format="", family="";
  int line, missing, repeats;
  long income, expense;
  final List<String> unsupported=new ArrayList<>();
  final List<Entry> entries=new ArrayList<>();
  final Map<String,Integer> multiplicity=new HashMap<>();
  final Map<String,String> walletIds=new HashMap<>();
  private MessageDigest digest;
  private static final char[] HEX="0123456789abcdef".toCharArray();
  static final class Entry {
    String key, uuid, book, name, cat, fingerprint, sig, match, wallet;
    String[] row;
    LocalDate day;
    Instant posted;
    private String sizedWallet;
    private long bytes;

    // Only the wallet can vary across plans for this parsed row. Reuse its
    // serialized size, never the ledger capacity or a projected balance.
    long backupSize() throws Exception {
      if(!row[3].equals(sizedWallet)){
        bytes=Ledger.backupSize(row);
        sizedWallet=row[3];
      }
      return bytes;
    }
  }
  String tr(String zh,String english){return en?english:zh;}
  void check(boolean ok,String zh,String english){
    if(!ok) throw new Problem((line==0?"":tr("第 "+line+" 行 · ","Row "+line+" · "))+tr(zh,english));
  }
  static final class Problem extends IllegalArgumentException { Problem(String msg){super(msg);} }
  // Confined to one parsing invocation. Preserve the exact quoted CSV hash input.
  String hash(String... values) throws Exception {
    if(digest==null)digest=MessageDigest.getInstance("SHA-256");
    byte[] bytes=digest.digest(Ledger.csv(values).getBytes(StandardCharsets.UTF_8));
    char[] out=new char[bytes.length*2];
    int i=0;
    for(byte b:bytes){out[i++]=HEX[(b&255)>>>4];out[i++]=HEX[b&15];}
    return new String(out);
  }
  static void schema(Ledger.Store db) throws Exception {
    db.run("CREATE TABLE IF NOT EXISTS migration_links(source TEXT PRIMARY KEY,record TEXT NOT NULL,"+
        "uuid TEXT,book TEXT,category TEXT,stamp TEXT,signature TEXT,zone TEXT)");
    db.run("CREATE INDEX IF NOT EXISTS migration_record ON migration_links(record)");
  }
  Migration(Ledger l,JSONObject args,boolean write){
    ledger=l;p=args;commit=write;en=p.optBoolean("en");
    currency=p.optString("currency","SGD");
    check(Ledger.code(currency),"请选择币种","Choose a currency");
    try{zone=ZoneId.of(p.optString("zone","Asia/Singapore"));}
    catch(Exception e){throw new Problem(tr("请选择时区","Choose a time zone"));}
  }
  JSONObject run() throws Exception {
    byte[] bytes;
    try {
      String encoded=Ledger.req(p,"file");
      if(encoded.length()>Ledger.LIMIT*4/3)throw new IllegalArgumentException();
      bytes=Base64.getDecoder().decode(encoded);
    } catch(Exception e){throw new Problem(tr("文件过大或无法读取","File too large or unreadable"));}
    return read(bytes,null);
  }
  // One dialog, one validated input, one use. There is no global file or ledger cache.
  static final class Session {
    private Migration parsed;
    private String identity;
  }

  JSONObject read(byte[] bytes, Session session) throws Exception {
    check(bytes.length>0 && bytes.length<=Ledger.LIMIT,"文件为空或超过 24 MiB","Empty file or over 24 MiB");
    String fileHash=hashBytes(bytes);
    String identity=hash(fileHash,currency,zone.getId(),p.optString("mapping"),
        p.optString("dateFormat"),""+p.optBoolean("template"));
    if(session!=null){
      Migration cached=session.parsed;
      session.parsed=null;
      if(commit && cached!=null){
        check(cached.ledger==ledger && identity.equals(session.identity),
            "文件或选项有变化，请重新预览","File or options changed. Preview again.");
        format=cached.format;family=cached.family;
        income=cached.income;expense=cached.expense;missing=cached.missing;repeats=cached.repeats;
        unsupported.addAll(cached.unsupported);
        entries.addAll(cached.entries);
        // Matches, routes, capacity, balances and conflicts depend on the current transaction.
        for(Entry e:entries){e.match=null;e.row[3]="";}
        return plan(fileHash);
      }
    }
    boolean archive=bytes.length>=4 && LegacyXls.i32(bytes,0)==0x04034b50;
    boolean binary=bytes.length>=8 && LegacyXls.i32(bytes,0)==0xe011cfd0 && LegacyXls.i32(bytes,4)==0xe11ab1a1;
    List<String[]> table=null;
    if(!archive && !binary) {
      String text;
      try{text=LegacyZip.utf8(bytes);}catch(Exception e){throw new Problem(tr("请选择 UTF-8 CSV","Choose a UTF-8 CSV"));}
      if(p.optBoolean("template") || text.trim().startsWith("{") || text.startsWith(Ledger.F+"\n") ||
          text.startsWith(Ledger.F+"\r") || text.startsWith("\"id\",\"kind\",\"day\""))
        return ledger.restore(text,p.optBoolean("template"));
      check(bytes.length<=6000000 && text.indexOf(0)<0,"CSV 过大或编码错误","CSV too large or invalid encoding");
      try{table=Ledger.parse(text,10001,40);}catch(Exception e){throw new Problem(tr("检查 CSV 引号、行数和列数","Check CSV quotes, rows and columns"));}
    }
    check(bytes.length<=12582912,"导入文件超过 12 MiB","Import file over 12 MiB");
    try {
      if(archive) {
        format="ZIP";family="legacy";
        LegacyZip.read(bytes,this);
      } else {
        if(binary)table=new LegacyXls(bytes).read();
        JSONObject mapping=ImportTable.parse(this,table,binary);
        if(mapping!=null) {
          check(!commit,"请先设置列对应关系","Map the columns first");
          return mapping;
        }
      }
    } catch(Problem e){throw e;}
      catch(Exception e){
        check(false,archive?"旧账本 ZIP 格式、引用或数值无效":binary?"XLS 无效或含不支持的数据":"检查日期、金额和列值",
            archive?"Invalid backup, reference or number":binary?"Invalid or unsupported XLS":"Check dates, amounts and fields");
      }
    line=0;
    check(!entries.isEmpty(),"没有可导入的流水","No entries");
    entries.sort(Comparator.comparing((Entry e)->e.row[2]).thenComparing(e->e.posted).thenComparing(e->e.key));
    JSONObject result=plan(fileHash);
    if(session!=null && !commit && result.getInt("added")>0 && result.getInt("changed")==0){
      multiplicity.clear();
      walletIds.clear();
      session.identity=identity;
      session.parsed=this;
    }
    return result;
  }

  String fingerprint(String code,String[] r) throws Exception {
    return hash(code,r[2],r[1],r[6],r[5],r[8]);
  }
  void add(String uuid,String book,String name,String cat,String label,String kind,String value,
      LocalDate date,Instant instant,String note) throws Exception {
    check(entries.size()<10000 && !label.trim().isEmpty() && label.length()<=24 && note.length()<=300
        && label.indexOf(0)<0 && note.indexOf(0)<0 && name.length()<=160 && name.indexOf(0)<0,
        "检查分类、备注长度和行数","Check category, note length or row count");
    long amount=Ledger.cents(value);
    check(amount>0,"金额须大于零","Amount must be positive");
    String day=date.toString(),stamp=instant.toString();
    check(day.length()==10,"日期无效","Invalid date");
    Entry e=new Entry();e.day=date;e.posted=instant;
    e.uuid=uuid;e.book=book;e.name=name;e.cat=cat;
    e.row=new String[]{"",kind,day,"","",label,""+amount,"0",note,"","",stamp,"template"};
    e.fingerprint=fingerprint(currency,e.row);
    // A Cashew row carries a real instant. Only identical instants share an occurrence counter.
    String group=family.equals("Cashew")?hash(family,book,e.fingerprint,stamp):
        uuid.isEmpty()?hash(family,book,e.fingerprint):book+e.fingerprint;
    int occurrence=multiplicity.getOrDefault(group,0);
    multiplicity.put(group,occurrence+1);
    if(occurrence>0)repeats++;
    e.key=uuid.isEmpty() ? (family.equals("Cashew")?"mc_":"mt_")+hash(group,""+occurrence) : "mz_"+hash(uuid);
    e.sig=hash(e.fingerprint,book,cat,stamp);
    e.wallet=walletIds.get(book);
    if(e.wallet==null){
      e.wallet="ma_"+hash(family,currency,book);
      walletIds.put(book,e.wallet);
    }
    e.row[0]=e.key;
    if("income".equals(kind))income=Math.addExact(income,amount);
    else expense=Math.addExact(expense,amount);
    entries.add(e);
  }

  JSONObject plan(String fileHash) throws Exception {
    Ledger.Store db=ledger.db;
    Map<String,String[]> records=new HashMap<>(), accounts=new HashMap<>();
    Set<String> names=new HashSet<>();
    for(String[] r:db.query("SELECT id,category,"+Ledger.walletName+" FROM records r WHERE kind='account'")){
      accounts.put(r[0],r);
      if(currency.equals(r[1])) names.add(r[2]);
    }
    // Never use native transactions as overlap candidates. Only the two known
    // legacy formats have a shared multiset. Linked counterparts are consumed once.
    Map<String,String[]> links=new HashMap<>();
    Set<String> paired=new HashSet<>();
    Map<String,String> routes=new HashMap<>();
    for(String[] a:db.query("SELECT source,record,signature FROM migration_links")) {
      links.put(a[0],a);
      if(!a[0].equals(a[1]))paired.add(a[1]);
    }
    Map<String,Deque<String>> candidates=new HashMap<>();
    boolean zip=format.equals("ZIP"), cashew=family.equals("Cashew");
    Set<String> requested=new HashSet<>();
    Map<String,Integer> previous=new HashMap<>();
    if(cashew)for(Entry e:entries)requested.add(e.key);
    String legacyWallet="ma_"+hash("legacy",currency,"");
    for(String[] r:db.query("SELECT "+Ledger.lite+" FROM records WHERE origin='template' AND "+
        "substr(id,1,3) IN ('mz_','mt_','mc_') ORDER BY stamp,id")){
      records.put(r[0],r);
      String[] a=accounts.get(r[3]);
      // Older draft exports used order-based mc_ IDs. Consume only exact, unused
      // timestamped rows in the same imported wallet. Never rewrite the journal.
      if(cashew && r[0].startsWith("mc_") && !requested.contains(r[0]) &&
          a!=null && currency.equals(a[1])){
        String key=hash(r[3],fingerprint(currency,r),r[11]);
        previous.put(key,previous.getOrDefault(key,0)+1);
      }
      if(a==null || !currency.equals(a[1]) || paired.contains(r[0]) || !family.equals("legacy"))continue;
      if(zip ? r[0].startsWith("mt_") && r[3].equals(legacyWallet) : r[0].startsWith("mz_"))
        candidates.computeIfAbsent(fingerprint(currency,r),k->new ArrayDeque<>()).add(r[0]);
    }
    List<Entry> fresh=new ArrayList<>();
    int skipped=0, overlaps=0, changed=0;
    Set<String> books=new HashSet<>();
    for(Entry e:entries) {
      books.add(e.book);
      String[] link=links.get(e.key), old=records.get(link==null?e.key:link[1]);
      if(old!=null || link!=null) {
        boolean same=old!=null && (link!=null ? e.sig.equals(link[2]) :
            accounts.containsKey(old[3]) && currency.equals(accounts.get(old[3])[1]) &&
            e.fingerprint.equals(fingerprint(currency,old)) && e.row[11].equals(old[11]));
        if(same) {skipped++;routes.put(e.book,old[3]);} else changed++;
        continue;
      }
      if(cashew && !previous.isEmpty()){
        String key=hash(e.wallet,e.fingerprint,e.row[11]);
        int remaining=previous.getOrDefault(key,0);
        if(remaining>0){previous.put(key,remaining-1);skipped++;continue;}
      }
      Deque<String> pool=candidates.get(e.fingerprint);
      if(pool!=null && !pool.isEmpty() && (zip || e.book.isEmpty())){
        e.match=pool.removeFirst();overlaps++;
      }
      fresh.add(e);
    }
    boolean match="match".equals(p.optString("choice"));
    boolean keep="keep".equals(p.optString("choice"));
    String token=hash(fileHash,currency,zone.getId(),p.optString("mapping"),p.optString("dateFormat"),
        ""+ledger.num("SELECT count(*) FROM records"),""+links.size(),""+skipped,""+overlaps,""+changed);
    if(commit) {
      check(token.equals(p.optString("preview")),"账本或选项有变化，请重新预览","Ledger or options changed. Preview again.");
      check(changed==0,"原记录已修改，请核对后再导入","Source records changed. Review before importing.");
      check(overlaps==0 || match || keep,"请选择重叠处理方式","Choose how to handle overlaps");
      check(unsupported.isEmpty()||p.optBoolean("partial"),"请确认仅导入收支","Confirm entries only");
    }
    String unavailable="", reason="";
    int added=fresh.size();
    // A full ledger can still accept links. Test both user choices independently.
    if(!commit && overlaps>0 && !match && !keep){
      for(boolean matching:new boolean[]{true,false}){
        try {
          apply(fresh,books,records,accounts,new HashSet<>(names),new HashMap<>(routes),matching);
        } catch(Ledger.ImportLimit limit){
          if(!unavailable.isEmpty())throw new Problem(message(limit));
          unavailable=matching?"match":"keep";
          reason=message(limit);
        }
      }
    } else {
      try {
        added=apply(fresh,books,records,accounts,names,routes,match);
      } catch(Ledger.ImportLimit limit){
        throw new Problem(message(limit));
      }
    }
    JSONObject v=new JSONObject().put("migration",true).put("format",format).put("currency",currency)
        .put("zone",zone.getId()).put("count",entries.size()).put("added",added).put("skipped",skipped+(match?overlaps:0))
        .put("overlaps",overlaps).put("changed",changed).put("repeats",repeats).put("missing",missing)
        .put("unsupported",String.join(", ",unsupported)).put("wallets",books.size())
        .put("first",entries.get(0).row[2]).put("last",entries.get(entries.size()-1).row[2])
        .put("income",""+income).put("expense",""+expense).put("preview",token);
    if(!unavailable.isEmpty())v.put("unavailable",unavailable).put("reason",reason);
    return v;
  }

  String message(Ledger.ImportLimit limit){
    return limit.capacity?tr("备份容量不足","Not enough backup capacity"):
        tr("账户余额超出范围","Wallet balance out of range");
  }

  int apply(List<Entry> fresh,Set<String> books,Map<String,String[]> records,
      Map<String,String[]> accounts,Set<String> names,Map<String,String> routes,boolean match)
      throws Exception {
    if(match && books.size()==1) {
      Set<String> targets=new HashSet<>();
      for(Entry e:fresh)if(e.match!=null)targets.add(records.get(e.match)[3]);
      if(targets.size()==1)routes.putIfAbsent(entries.get(0).book,targets.iterator().next());
    }
    Ledger.ImportBatch batch=ledger.new ImportBatch(commit);
    int added=0;
    Set<String> wallets=new HashSet<>();
    for(Entry e:fresh) {
      boolean link=match && e.match!=null;
      String wallet=routes.getOrDefault(e.book,e.wallet);
      if(!link) {
        if(accounts.containsKey(wallet))check(currency.equals(accounts.get(wallet)[1]),"账户币种不一致","Wallet currency mismatch");
        if(!accounts.containsKey(wallet) && wallets.add(wallet)){
          String name=e.name.isEmpty()?tr("旧账本","Imported"):e.name;
          if(name.trim().isEmpty() || name.length()>30 || names.contains(name))name="Import "+wallet.substring(3,15);
          check(names.add(name),"导入账户名称冲突","Import account name conflict");
          batch.wallet(new String[]{wallet,"account","1970-01-01","","",currency,"0","0",name,"","","1970-01-01T00:00:00Z","template"});
        }
        e.row[3]=wallet;
        batch.entry(e,currency);
        added++;
      }
      if(commit)batch.link(
          e.key,link?e.match:e.key,e.uuid,e.book,e.cat,e.row[11],e.sig,zone.getId());
    }
    batch.finish();
    return added;
  }

  static String hashBytes(byte[] bytes) throws Exception {
    return Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(bytes));
  }
}
