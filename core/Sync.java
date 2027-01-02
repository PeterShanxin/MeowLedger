package paw;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.Callable;
import org.json.*;

// One sync session per UI. Serialise network jobs, never hold SQLite over I/O.
final class Sync {
  private final Ledger ledger;
  private final Ledger.Store db;
  private Relay relay;
  final Auto auto=new Auto(this);
  private boolean automatic;
  Runnable revoked=()->{};
  private long checked;

  private String result = "";

  Sync(Ledger ledger) { this.ledger=ledger; db=ledger.db; ledger.committed=auto::write; }

  private <T> T tx(Callable<T> job) throws Exception {
    synchronized (ledger) {
      db.begin();
      boolean ok=false;
      try {
        T answer=job.call();
        ok=true;
        return answer;
      } finally { db.end(ok); }
    }
  }

  private String[] state() throws Exception {
    List<String[]> rows=db.query("SELECT vault,endpoint,n,tip,enabled,problem FROM sync_state");
    return rows.isEmpty()?null:rows.get(0);
  }

  private static String description(String mode) {
    switch(mode) {
      case "unverified": return "已解锁 · 本次尚未核对";
      case "off": return "未启用 · 仅本机";
      case "pending": return "本机有新记录";
      case "locked": return "已锁定";
      case "checked": return "上次核对完成";
      case "more": return "本批完成 · 仍需继续核对";
      case "offline": return "连接中断 · 记录已保留";
      case "denied": return "授权失败 · 请核对设备权限和恢复密钥";
      case "existing": return "已有账本不能直接合并 · 请使用空账本";
      case "integrity": return "验证失败 · 请检查服务地址、密钥和历史";
      case "invalid": return "请检查服务地址和两项 64 位凭据";
      case "conflict": return "冲突暂停 · 先分别导出两端备份";
      case "full": return "容量不足 · 保留本机数据并导出备份";
      case "busy": return "请求过多 · 请稍后重试";
      default: return "未完成 · 请检查服务后重试";
    }
  }

  private JSONObject status() throws Exception {
    String[] s=state();
    boolean on=s!=null && s[4].equals("1");
    int count=(int)ledger.num("SELECT count(*) FROM sync_queue");
    String mode=!on?"off":!s[5].isEmpty()?"conflict":relay==null?"locked":
        count>0?"pending":"checked";
    if(!result.isEmpty() && !mode.equals("conflict")) mode=result;
    return auto.info(new JSONObject().put("automatic",automatic).put("checkedAt",checked).put("state",mode).put("message",description(mode)).put("enabled",on)
        .put("pinned",s!=null).put("ready",relay!=null)
        .put("pending",count).put("n",s==null?"0":s[2])
        .put("endpoint",s==null?"":s[1]).put("problem",s==null?"":s[5])
        .put("records",ledger.num("SELECT count(*) FROM records")));
  }

  // Android restores a previously authenticated, endpoint-bound local envelope only.
  synchronized void restore(JSONObject saved) throws Exception {
    String[] pin=tx(this::state);
    if(pin==null || !pin[4].equals("1") || !pin[5].isEmpty()) return;
    Relay r=new Relay(saved.getString("endpoint"),saved.getString("key"),saved.getString("token"));
    if(!r.vault.equals(pin[0]) || !r.endpoint.equals(pin[1])) throw new Relay.Refused(409);
    relay=r;
    automatic=saved.getBoolean("auto");
    result="unverified";
    auto.completed(new JSONObject().put("ready",true).put("state","checked"),automatic);
  }

  synchronized JSONObject call(JSONObject args) throws Exception {
    return handle(args,false);
  }

  JSONObject check() throws Exception {
    return handle(new JSONObject().put("op","run").put("confirm",true),true);
  }

  private JSONObject handle(JSONObject args,boolean scheduled) throws Exception {
    String op=args.optString("op","status");
    if(op.equals("status")) return tx(this::status);
    if(!Boolean.TRUE.equals(args.opt("confirm"))) throw new Relay.Refused(400);
    if(!scheduled) auto.pause();
    if(op.equals("auto") && relay!=null) {
      automatic=Boolean.TRUE.equals(args.opt("auto"));
      JSONObject st=tx(this::status);
      auto.completed(st,automatic);
      if(automatic) auto.foregroundRefresh();
      return tx(this::status);
    }
    result="";
    try {
      if(op.equals("lock")) {
        automatic=false;
        relay=null;
        return tx(this::status);
      }
      if(op.equals("off")) {
        automatic=false;
        relay=null;
        tx(()->{ db.run("UPDATE sync_state SET enabled=0"); return null; });
        return tx(this::status);
      }
      if(op.equals("pair")) {
        automatic=false;
        relay=null;
        Relay candidate=new Relay(args.optString("endpoint"),args.optString("key"),args.optString("token"));
        String[] old=tx(this::state);
        if(old!=null && (!old[0].equals(candidate.vault)||!old[1].equals(candidate.endpoint)))
          throw new Relay.Refused(409);
        JSONObject check=candidate.step("next",old==null?0:Long.parseLong(old[2]),
            old==null?candidate.vault:old[3],null);
        String kind=check.getString("state");
        if(!Arrays.asList("blocked","end","event").contains(kind)) throw new Relay.Refused(409);
        tx(()->{
          if(old==null) {
            if(state()!=null || kind.equals("blocked")) throw new Relay.Refused(409);
            boolean seed=ledger.num("SELECT count(*) FROM records")>0;
            if(seed && (!kind.equals("end") || !Boolean.TRUE.equals(args.opt("seed"))))
              throw new Relay.Refused(412);
            db.run("INSERT INTO sync_state VALUES(?,?,0,?,1,'','',?)",
                candidate.vault,candidate.endpoint,candidate.vault,seed?"1":"0");
            db.run("INSERT INTO sync_queue(id) SELECT id FROM records ORDER BY rowid");
          } else db.run("UPDATE sync_state SET enabled=1");
          return null;
        });
        relay=candidate;
        automatic=Boolean.TRUE.equals(args.opt("auto"));
      } else if(!op.equals("run") || relay==null) throw new Relay.Refused(400);
      run(scheduled);
    } catch(Relay.Refused denied) {
      switch(denied.code) {
        case 400: result="invalid"; break;
        case 401: case 403: automatic=false; relay=null; result="denied"; break;
        case 409: result="integrity"; break;
        case 412: result="existing"; break;
        case 413: result="full"; break;
        case 429: result="busy"; break;
        case 408: case 500: case 502: case 503: case 504: result="offline"; break;
        default: result="error";
      }
    } catch(IOException e) { result="offline"; }
    catch(Exception e) { result="error"; }
    JSONObject st=tx(this::status);
    if(terminal(st.optString("state"))) revoked.run();
    auto.completed(st,automatic);
    return auto.info(st);
  }

  static boolean terminal(String state) {
    return Arrays.asList("full","integrity","error","conflict","denied").contains(state);
  }

  private static class Step {
    long n;
    String prev,packet,problem;
  }

  private Step prepare() throws Exception {
    String[] s=state();
    if(s==null || !s[0].equals(relay.vault) || !s[4].equals("1"))
      throw new Relay.Refused(409);
    Step t=new Step();
    t.n=Long.parseLong(s[2]);
    t.prev=s[3];
    t.problem=s[5];
    if(t.problem.isEmpty()) {
      List<String[]> q=db.query("SELECT id,packet FROM sync_queue ORDER BY rowid LIMIT 1");
      if(!q.isEmpty()) {
        String[] head=q.get(0);
        t.packet=head[1];
        if(t.packet==null) {
          t.packet=relay.seal(ledger.get(head[0]),t.n+1,t.prev);
          db.run("UPDATE sync_queue SET packet=? WHERE id=?",t.packet,head[0]);
        }
      }
    }
    return t;
  }

  private void current(Step t) throws Exception {
    String[] s=state();
    if(!s[2].equals(""+t.n)||!s[3].equals(t.prev)||!s[4].equals("1")||!s[5].isEmpty())
      throw new Relay.Refused(409);
  }

  private void apply(Step t,String body,String[] row) throws Exception {
    current(t);
    String[] local=ledger.get(row[0]);
    if(!body.equals(t.packet) && !Arrays.equals(local,row)) {
      if(t.n==0 && ledger.num("SELECT seed FROM sync_state")==1)
        throw new IllegalArgumentException("另一设备已先建立账本");
      // Row-order-dependent values must not diverge after an offline race.
      if(row[1].equals("budget"))
        Ledger.check(ledger.num("SELECT count(*) FROM records r JOIN sync_queue q ON q.id=r.id "+
            "WHERE kind='budget' AND category=? AND substr(day,1,7)=?",row[5],row[2].substring(0,7))==0,
            "同月预算冲突");
      if(row[1].equals("rename"))
        Ledger.check(ledger.num("SELECT count(*) FROM records r JOIN sync_queue q ON q.id=r.id "+
            "WHERE kind='rename' AND account=?",row[3])==0,"账户名称冲突");
      if(row[1].equals("void"))
        Ledger.check(ledger.num("SELECT count(*) FROM records r JOIN sync_queue q ON q.id=r.id "+
            "WHERE r.link=? AND kind='expense'",row[9])==0,"账单停用与入账冲突");
      Ledger.check(local==null,"相同记录标识，内容不同");
      ledger.insert(row,false);
    } else Ledger.check(Arrays.equals(local,row),"本机记录变化");
    db.run("DELETE FROM sync_queue WHERE id=?",row[0]);
    db.run("UPDATE sync_queue SET packet=NULL WHERE rowid=(SELECT min(rowid) FROM sync_queue) AND packet IS NOT NULL");
    db.run("UPDATE sync_state SET n=n+1,tip=?",Relay.hash(body));
  }

  private void run(boolean scheduled) throws Exception {
    for(int i=0;i<(scheduled?8:128);i++) {
      if(Thread.currentThread().isInterrupted()) throw new IOException();
      if(scheduled && !auto.active()) break;
      Step t=tx(this::prepare);
      if(scheduled && (!auto.active() || !t.problem.isEmpty())) break;
      String op=!t.problem.isEmpty()?"block":t.packet==null?"next":"append";
      JSONObject r=relay.step(op,t.n,t.prev,t.packet);
      String kind=r.getString("state");
      if(kind.equals("blocked")) {
        tx(()->{
          db.run("UPDATE sync_state SET problem='另一设备报告冲突' WHERE problem=''");
          return null;
        });
        return;
      }
      if(kind.equals("end") && op.equals("next") && r.getLong("head")==t.n) { checked=System.currentTimeMillis(); return; }
      if(!kind.equals("event") || !t.problem.isEmpty()) throw new Relay.Refused(409);
      String body=r.getString("body");
      String[] row;
      try { row=relay.open(body,t.n+1,t.prev); }
      catch(Exception e) { throw new Relay.Refused(409); }
      try {
        tx(()->{apply(t,body,row);return null;});
      } catch(IllegalArgumentException e) {
        tx(()->{
          current(t);
          String reason=e.getMessage();
          if(reason==null || reason.length()>100) reason="记录校验失败";
          db.run("UPDATE sync_state SET problem=?,incoming=?",reason+" · 第 "+(t.n+1)+" 条",body);
          return null;
        });
        if(!scheduled || auto.active()) relay.step("block",t.n,t.prev,null);
        return;
      }
    }
    result="more";
  }
}
