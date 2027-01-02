package paw;

import java.nio.file.*;
import java.util.*;
import org.json.*;

/** Bound SQL crossings, including queue staging, without introducing a wall-clock assertion. */
public final class ImportCost {
  static class Counting implements Ledger.Store {
    final Ledger.Store db;
    int reads,writes;
    Counting(Ledger.Store db){this.db=db;}
    public void begin() throws Exception {db.begin();}
    public void end(boolean ok)throws Exception {db.end(ok);}
    public List<String[]> query(String sql,String... args)throws Exception {reads++;return db.query(sql,args);}
    public void run(String sql,String... args)throws Exception {
      Test.check(args.length<=999);
      writes++;db.run(sql,args);
    }
  }
  static void sessionTests() throws Exception {
    byte[] zip=Files.readAllBytes(Path.of("build/import/full.zip"));
    byte[] other=Files.readAllBytes(Path.of("build/import/later.zip"));
    try(Local db=new Local(":memory:")){
      Ledger l=new Ledger(db);
      l.call("add",Test.account("native","SGD"));
      db.run("INSERT INTO sync_state(vault,enabled) VALUES('synthetic',1)");
      Migration.Session session=new Migration.Session();
      JSONObject p=Test.j("currency","SGD","zone","Asia/Singapore");
      JSONObject preview=l.call("preview",p,zip,session);
      p.put("confirm",true).put("preview",preview.getString("preview"));
      Test.reject(()->l.call("import",p,other,session));
      l.call("preview",p,zip,session);
      Test.reject(()->l.call("import",p.put("zone","UTC"),zip,session));
      p.put("zone","Asia/Singapore");
      l.call("preview",p,zip,session);
      l.call("add",Test.add("extra","expense","native","Tea","2.10"));
      Test.reject(()->l.call("import",p,zip,session));
      Test.check(l.num("SELECT count(*) FROM records")==2);
      Test.check(l.num("SELECT count(*) FROM sync_queue")==1);
      long original=l.num("SELECT used FROM capacity");
      db.run("CREATE TRIGGER late_failure BEFORE INSERT ON migration_links WHEN NEW.uuid='record-4000' BEGIN SELECT RAISE(ABORT,'test'); END");
      p.put("preview",l.call("preview",p,zip,session).getString("preview"));
      try{l.call("import",p,zip,session);throw new AssertionError();}
      catch(java.sql.SQLException expected){}
      Test.check(l.num("SELECT count(*) FROM records")==2 && l.num("SELECT count(*) FROM migration_links")==0);
      Test.check(l.num("SELECT count(*) FROM sync_queue")==1 && l.num("SELECT used FROM capacity")==original);
      Test.check(l.num("SELECT count(*) FROM balances")==1 && l.num("SELECT value FROM balances")==9790);
      db.run("DROP TRIGGER late_failure");
      p.put("preview",l.call("preview",p,zip,session).getString("preview"));
      db.run("UPDATE capacity SET used=?", ""+(Ledger.LIMIT-512*1024-4096));
      Test.reject(()->l.call("import",p,zip,session));
      Test.check(l.num("SELECT count(*) FROM records")==2 && l.num("SELECT count(*) FROM migration_links")==0);
      Test.check(l.num("SELECT count(*) FROM sync_queue")==1 && l.num("SELECT count(*) FROM balances")==1);
      Test.reject(()->l.call("preview",p,zip,session));
      db.run("UPDATE capacity SET used=?", ""+original);
      p.put("preview",l.call("preview",p,zip,session).getString("preview"));
      Test.check(l.call("import",p,zip,session).getInt("added")==4041);
      Test.check(l.num("SELECT count(*) FROM sync_queue")==4043 && l.num("SELECT value FROM balances WHERE id='native'")==9790);
      System.out.println("PASS changed file, settings, edited ledger, row 4001 failure, capacity failure and retry");
    }
  }
  public static void main(String[] argv)throws Exception {
    sessionTests();
    try(Local local=new Local(":memory:")){
      Counting db=new Counting(local);
      Ledger l=new Ledger(db);
      l.call("add",Test.account("native","SGD"));
      l.call("add",Test.add("mine","expense","native","Cafe","0.11"));
      local.run("INSERT INTO sync_state(vault,enabled) VALUES('test',1)");
      byte[] zip=Files.readAllBytes(Path.of("build/import/full.zip"));
      JSONObject settings=Test.j("currency","SGD","zone","Asia/Singapore");
      db.reads=db.writes=0;
      Migration.Session input=new Migration.Session();
      JSONObject preview=l.call("preview",settings,zip,input);
      Test.check(db.writes==0 && db.reads<10 && l.num("SELECT count(*) FROM sync_queue")==0);
      settings.put("confirm",true).put("preview",preview.getString("preview"));
      db.reads=db.writes=0;
      JSONObject result=l.call("import",settings,zip,input);
      int reads=db.reads,writes=db.writes;
      System.out.printf("4041 rows: %d reads %d writes%n",reads,writes);
      Test.check(result.getInt("added")==4041 && l.num("SELECT count(*) FROM sync_queue")==4042);
      Test.check(l.num("SELECT count(*) FROM sync_queue WHERE packet IS NOT NULL")==0);
      Test.check(l.num("SELECT count(*) FROM records")==4044 && l.num("SELECT count(*) FROM migration_links")==4041);
      Test.check(l.num("SELECT value FROM balances WHERE id='native'")==9989);
      long cap=512;
      for(String[] row:db.query("SELECT "+Ledger.F+" FROM records")){
        cap+=1+Math.max(Ledger.csv(row).getBytes("UTF-8").length,Ledger.obj(row).toString().getBytes("UTF-8").length);
      }
      Test.check(l.num("SELECT used FROM capacity")==cap);
      Test.check(l.num("SELECT value FROM balances WHERE id!='native'")==
          Long.parseLong(result.getString("income"))-Long.parseLong(result.getString("expense")));
      System.out.println("PASS reference capacity, exact balances, unrelated native entry and atomic sync queue");
      Test.check(reads<24 && writes<240);
    }
  }
}
