package paw;

import static paw.Test.*;
import java.util.*;
import java.nio.file.*;
import org.json.*;

public class SyncTest {
  static void require(boolean value) { if (!value) throw new AssertionError(); }

  static String read(String name) throws Exception {
    return Files.readString(Path.of("private",name));
  }

  interface Work { void run() throws Exception; }
  static void fails(Work work) throws Exception {
    try { work.run(); }
    catch (Exception e) { return; }
    throw new AssertionError("unexpected success");
  }

  public static void main(String[] args) throws Exception {
    String host="http://127.0.0.1:8787", recovery=read("recovery"), first=read("first");
    Relay relay=new Relay(host,recovery,first);
    Relay other=new Relay(host,read("second"),first);
    try(Local db=new Local(":memory:")) {
      Ledger l=new Ledger(db);
      Sync ui=new Sync(l);
      require(ui.call(new JSONObject()).getString("state").equals("off"));
      for(int i=0;i<50;i++) {
        long retry=Auto.delay(0,false);
        require(retry>=8000 && retry<12000 && Auto.delay(0,true)>=60000);
        require(Auto.delay(9,false)==900000);
      }
      ui.auto.foreground(50000);
      require(!ui.auto.active());
      for(String terminal:new String[]{"denied","conflict","full","integrity","error"}) {
        ui.auto.completed(j("state",terminal,"ready",true),true);
        ui.auto.write();
        ui.auto.foreground(50000);
        require(!ui.auto.active());
      }
      ui.auto.foreground(0);
      System.out.println("PASS jitter bounds, retry cap, rate floor, terminal states stay paused");
      JSONObject pair=j("op","pair","confirm",true,"token",first,"key",recovery,"endpoint",host);
      require(ui.call(pair).getString("state").equals("checked"));
      l.call("add",account("synthetic","SGD"));
      require(l.num("SELECT count(*) FROM sync_queue")==1);
      String[] row=l.get("synthetic");
      String prev=relay.vault, packet=relay.seal(row,1,prev);
      require(Arrays.equals(row,relay.open(packet,1,prev)));
      fails(()->relay.open(packet,2,prev));
      fails(()->relay.open(packet,1,other.vault));
      fails(()->other.open(packet,1,prev));
      String changed=(packet.startsWith("A")?"B":"A")+packet.substring(1);
      fails(()->relay.open(changed,1,prev));
      fails(()->other.step("next",0,other.vault,null));
      System.out.println("PASS authentication, altered bytes, sequence, vault and previous tip");

      // Simulate process death after an append, before processing the acknowledgement.
      db.run("UPDATE sync_queue SET packet=?",packet);
      relay.step("append",0,prev,packet);
      require(relay.step("append",0,prev,packet).getString("body").equals(packet));
      Sync restart=new Sync(l);
      JSONObject ready=restart.call(pair);
      require(ready.getInt("pending")==0 && ready.getInt("n")==1);
      require(Arrays.equals(row,l.get("synthetic")));
      require(l.num("SELECT count(*) FROM records")==1);
      fails(()->relay.step("append",1,Relay.hash(packet),packet));
      fails(()->relay.step("next",2,Relay.hash(packet),null));
      fails(()->relay.step("next",1,prev,null));
      System.out.println("PASS acknowledgement loss, identical retry, replay rejection and rollback");

      try(Local foreign=new Local(":memory:")) {
        Ledger source=new Ledger(foreign);
        source.call("add",account("newaccount","MYR"));
        String backup=source.call("export",j("format","json")).getString("data");
        l.call("preview",j("data",backup));
        require(l.num("SELECT count(*) FROM sync_queue")==0);
        l.call("import",j("data",backup,"confirm",true));
        require(l.num("SELECT count(*) FROM sync_queue")==1);
        db.run("CREATE TRIGGER inject BEFORE INSERT ON sync_queue BEGIN SELECT RAISE(ABORT,'fixture'); END");
        fails(()->l.call("add",account("abort","CNY")));
        require(l.get("abort")==null && l.num("SELECT count(*) FROM sync_queue")==1);
        db.run("DROP TRIGGER inject");
        System.out.println("PASS preview rollback, import queue and injected transactional failure");
      }

      String tip=Relay.hash(packet);
      relay.step("append",1,tip,changed);
      JSONObject bad=restart.call(j("op","run","confirm",true));
      require(bad.getString("state").equals("integrity") && bad.getInt("n")==1 && bad.getInt("pending")==1);
      System.out.println("PASS bad ciphertext does not advance progress or lose local changes");
    }
  }
}
