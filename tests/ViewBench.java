package paw;

import java.util.*;
import org.json.*;

// Run only on a disposable test ledger. All fixture changes are rolled back.
public final class ViewBench implements Ledger.Store {
  private final Ledger.Store db;
  private int queries;

  private ViewBench(Ledger.Store db) { this.db = db; }
  public void run(String sql, String... args) throws Exception { db.run(sql,args); }
  public List<String[]> query(String sql, String... args) throws Exception {
    queries++;
    return db.query(sql,args);
  }
  public void begin() throws Exception { db.begin(); }
  public void end(boolean commit) throws Exception { db.end(commit); }

  static String run(Ledger ledger) throws Exception {
    ViewBench store = new ViewBench(ledger.db);
    store.begin();
    try {
      Ledger l = new Ledger(store, false);
      // SQL seeding isolates monthly reads from import validation. Use the same page on both engines.
      String seq = "WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i+1 FROM n WHERE i<";
      String insert = ") INSERT INTO records SELECT ";
      store.run(seq+"24"+insert+"'b'||i,'account','','','','MYR',0,0,'wallet'||i,'','','','local' FROM n");
      store.run("INSERT INTO balances SELECT id,-5000 FROM records WHERE kind='account' AND category='MYR'");
      store.run(seq+"32"+insert+"'l'||i,'rule','2024-01-31','b'||(1+(i-1)%24),'','food',100,0,'rent','','','','local' FROM n");
      store.run(seq+"1200"+insert+"'x'||i,'expense','2024-02-09','b'||(1+(i-1)%24),'','food',100,0,'Test'||i,case when i<=16 then 'l'||i else '' end,'','','local' FROM n");
      JSONObject p=new JSONObject().put("month","2024-02").put("currency","MYR");
      long[] t=new long[11];
      JSONObject v=null;
      for(int k=-3;k<t.length;k++) {
        store.queries=0;
        long before=System.nanoTime();
        v=l.view(p);
        if(k>=0)t[k]=(System.nanoTime()-before)/1000;
      }
      Arrays.sort(t);
      int count=store.queries;
      if(v.getInt("spent")!=120000 || v.getJSONArray("rows").length()!=50 ||
          v.getJSONArray("accounts").length()!=25 || v.getJSONObject("totals").getInt("MYR")!=-120000 ||
          v.getJSONArray("rules").length()!=32) throw new AssertionError("view");
      for(int i=0;i<32;i++) {
        JSONObject r=v.getJSONArray("rules").getJSONObject(i);
        if(r.getBoolean("paid")!=(i<16) || !"2024-02-29".equals(r.getString("due")))
          throw new AssertionError("rule "+i);
      }
      store.run("INSERT INTO records SELECT 'z','void','2024-02-23','','','',0,0,'','x1','','','local'");
      if(l.view(p).getJSONArray("rules").getJSONObject(0).getBoolean("paid"))throw new AssertionError("void");
      p.put("q","test1200").put("account","b24").put("kind","expense");
      if(l.view(p).getJSONArray("rows").length()!=1)throw new AssertionError("filter");
      return "accounts=25 rules=32 expense=1200 queries="+count+" median_us="+t[5]+" samples="+Arrays.toString(t);
    } finally { store.end(false); }
  }
}
