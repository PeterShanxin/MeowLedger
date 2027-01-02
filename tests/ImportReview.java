package paw;

import org.json.*;

public final class ImportReview {
  static String purchase(String time) {
    return "Main,-2.30,SGD,Bus,,2024-01-02 "+time+",false,null,Travel,,,,,,";
  }

  static JSONObject table(String... times) {
    StringBuilder text=new StringBuilder(ImportTable.CASHEW);
    for(String time:times)text.append('\n').append(purchase(time));
    return MigrationTest.text(text.toString());
  }

  static JSONObject merge(Ledger l,JSONObject p,int expected) throws Exception {
    JSONObject v=l.call("preview",p);
    if(v.getInt("changed")!=0 || v.getInt("added")!=expected)
      throw new AssertionError("expected new="+expected+" got new="+v.getInt("added")+" changed="+v.getInt("changed"));
    JSONObject r=l.call("import",p.put("preview",v.getString("preview")).put("confirm",true));
    Test.check(r.getInt("added")==expected);
    return v;
  }

  static void cashew() throws Exception {
    String a="10:30:00.000001",b="10:30:00.000002";
    try(Local db=new Local(":memory:")){
      Ledger l=new Ledger(db);
      merge(l,table(a,b),2);
      merge(l,table(b,a),0);
      merge(l,table(b),0);
      merge(l,table("10:30:00.0000010"),0);
      Test.check(merge(l,table(b,a,b),1).getInt("repeats")==1);
      merge(l,table(b,b),0);
      Test.check(l.num("SELECT count(*) FROM records WHERE kind='expense'")==3);
      Test.check(l.num("SELECT sum(amount) FROM records WHERE kind='expense'")==690);
    }
    try(Local db=new Local(":memory:")){
      Ledger l=new Ledger(db);
      merge(l,table(b),1);
      merge(l,table(a,b),1);
      merge(l,table(a),0);
    }
    System.out.println("PASS Cashew reordering, partial overlap, normalized microseconds and multiplicity");
  }

  static void capacity() throws Exception {
    long ceiling=Ledger.LIMIT-512*1024;
    for(boolean existing:new boolean[]{false,true}){
      long delta;
      try(Local db=new Local(":memory:")){
        Ledger l=new Ledger(db);
        if(existing)merge(l,table("08:00:00"),1);
        long start=l.num("SELECT used FROM capacity");
        merge(l,table("10:30:00"),1);
        delta=l.num("SELECT used FROM capacity")-start;
      }
      try(Local db=new Local(":memory:")){
        Ledger l=new Ledger(db);
        if(existing)merge(l,table("08:00:00"),1);
        long n=l.num("SELECT count(*) FROM records");
        db.run("UPDATE capacity SET used=?",Long.toString(ceiling-delta+1));
        JSONObject p=table("10:30:00");
        Test.reject(()->l.call("preview",p));
        Test.check(l.num("SELECT count(*) FROM records")==n && l.num("SELECT used FROM capacity")==ceiling-delta+1);
        db.run("UPDATE capacity SET used=?",Long.toString(ceiling-delta));
        JSONObject v=l.call("preview",p);
        p.put("confirm",true).put("preview",v.getString("preview"));
        Test.check(l.num("SELECT count(*) FROM records")==n && l.num("SELECT used FROM capacity")==ceiling-delta);
        db.run("UPDATE capacity SET used=used+1");
        Test.reject(()->l.call("import",p));
        Test.check(l.num("SELECT count(*) FROM records")==n);
        db.run("UPDATE capacity SET used=used-1");
        merge(l,table("10:30:00"),1);
        Test.check(l.num("SELECT used FROM capacity")==ceiling);
        merge(l,table("10:30:00"),0);
      }
    }
    System.out.println("PASS capacity exact fit, one byte over, stale commit, replay, new and existing wallets");
  }

  static void balance() throws Exception {
    try(Local db=new Local(":memory:")){
      Ledger l=new Ledger(db);
      merge(l,table("08:00:00"),1);
      db.run("UPDATE balances SET value=?",Long.toString(Long.MIN_VALUE+229));
      Test.reject(()->l.call("preview",table("09:00:00")));
      Test.check(l.num("SELECT value FROM balances")==Long.MIN_VALUE+229);
      db.run("UPDATE balances SET value=?",Long.toString(Long.MIN_VALUE+230));
      merge(l,table("09:00:00"),1);
      Test.check(l.num("SELECT value FROM balances")==Long.MIN_VALUE);
    }
    System.out.println("PASS balance checked at preview and exact lower boundary");
  }

  static void legacyCashew() throws Exception {
    // Simulate the previous draft's occurrence keys without changing the payload.
    try(Local db=new Local(":memory:")){
      Ledger l=new Ledger(db);
      String a="08:00:00",b="09:00:00";
      merge(l,table(a,b),2);
      Migration m=new Migration(l,new JSONObject(),false);
      int n=0;
      for(String[] row:db.query("SELECT "+Ledger.F+" FROM records WHERE kind='expense' ORDER BY rowid")){
        String old="mc_"+m.hash(m.hash("Cashew","Main",m.fingerprint("SGD",row)),Integer.toString(n++));
        db.run("UPDATE records SET id=? WHERE id=?",old,row[0]);
        db.run("UPDATE migration_links SET source=?,record=? WHERE source=?",old,old,row[0]);
      }
      merge(l,table(b,a),0);
      merge(l,table(b),0);
      merge(l,table(b,a,b),1);
      merge(l,table(b,b),0);
      Test.check(l.num("SELECT count(*) FROM records WHERE kind='expense'")==3);
    }
    System.out.println("PASS previous draft Cashew IDs remain idempotent");
  }

  static void overlaps() throws Exception {
    try(Local db=new Local(":memory:")){
      Ledger l=new Ledger(db);
      merge(l,MigrationTest.file("small.zip"),12);
      db.run("UPDATE capacity SET used=?",Long.toString(Ledger.LIMIT-512*1024));
      JSONObject p=MigrationTest.file("small.csv");
      JSONObject v=l.call("preview",p);
      Test.check(v.getString("unavailable").equals("keep") && v.getInt("overlaps")==12);
      Test.reject(()->l.call("preview",p.put("choice","keep")));
      Test.check(l.call("preview",p.put("choice","match")).getInt("added")==0);
      p.put("confirm",true).put("preview",v.getString("preview"));
      Test.reject(()->l.call("import",p.put("choice","keep")));
      Test.check(l.num("SELECT count(*) FROM migration_links")==12);
      Test.check(l.call("import",p.put("choice","match")).getInt("added")==0);
      Test.check(l.num("SELECT count(*) FROM migration_links")==24);
      Test.check(l.num("SELECT count(*) FROM records")==13);
    }
    System.out.println("PASS exact-capacity overlap can link while keep-both is disabled");
  }

  public static void main(String[] args) throws Exception {
    if(args.length==0 || args[0].equals("cashew"))cashew();
    if(args.length==0 || args[0].equals("capacity"))capacity();
    if(args.length==0 || args[0].equals("balance"))balance();
    if(args.length==0){legacyCashew();overlaps();}
    System.out.println("PASS "+Test.count+" review checks");
  }
}
