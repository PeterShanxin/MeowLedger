package paw;

import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

public class MigrationTest {
  static JSONObject file(String name) throws Exception {
    return Test.j("file",Base64.getEncoder().encodeToString(Files.readAllBytes(Path.of("build/import",name))),
        "currency","SGD","zone","Asia/Singapore");
  }
  static JSONObject text(String s) {
    return Test.j("file",Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8)));
  }
  static JSONObject merge(Ledger l,JSONObject p,int expected,int overlap) throws Exception {
    long start=System.nanoTime();
    JSONObject v=l.call("preview",p);
    long mid=System.nanoTime();
    if(v.getInt("overlaps")!=overlap) throw new AssertionError("overlap "+v.getInt("overlaps"));
    p.put("preview",v.getString("preview")).put("confirm",true);
    if(overlap>0) {
      Test.reject(()->l.call("import",p));
      p.put("choice","match");
    }
    JSONObject w=l.call("import",p);
    Test.check(w.getInt("added")==expected);
    System.out.printf("%s count=%d new=%d overlap=%d preview_ms=%d write_ms=%d%n",v.getString("format"),
        v.getInt("count"),expected,overlap,(mid-start)/1000000,(System.nanoTime()-mid)/1000000);
    return w;
  }
  static void order(String first,String second,int n) throws Exception {
    try(Local db=new Local(":memory:")){
      Ledger l=new Ledger(db);
      l.call("add",Test.account("native","SGD"));
      l.call("add",Test.add("mine","income","native","分类0","1.01").put("day","2025-01-02").put("note","模拟 0"));
      JSONObject before=l.call("export",Test.j("format","json"));
      JSONObject v=l.call("preview",file(first));
      Test.check(v.getInt("added")==n && v.getInt("repeats")== (n==4041?40:0));
      Test.check(l.call("export",Test.j("format","json")).getString("data").equals(before.getString("data")));
      JSONObject a=merge(l,file(first),n,0);
      merge(l,file(first),0,0);
      JSONObject b=merge(l,file(second),0,n);
      merge(l,file(second),0,0);
      Test.check(a.getInt("missing")+b.getInt("missing")==6);
      Test.check(a.getString("income").equals(b.getString("income")) && a.getString("expense").equals(b.getString("expense")));
      Test.check(l.num("SELECT count(*) FROM records WHERE kind IN ('income','expense')")==n+1);
      Test.check(l.num("SELECT count(*) FROM migration_links WHERE uuid!=''")==n);
      Test.check(l.num("SELECT count(*) FROM records WHERE note='=SUM(3,4)'")==1);
      Test.check(l.num("SELECT count(*) FROM records WHERE note=?","  咖啡, \"茶\"\n午餐  ")==1);
      Test.check(l.num("SELECT count(*) FROM records WHERE pic!=''")==0);
      JSONObject view=l.call("view",Test.j("month","2025-01","currency","SGD","day","2025-01-02"));
      JSONArray list=view.getJSONArray("rows");
      JSONObject exact=l.call("detail",Test.j("id",list.getJSONObject(1).getString("id")));
      Test.check(!exact.optBoolean("dateOnly") && exact.getString("stamp").equals(list.getJSONObject(1).getString("stamp")));
      Test.check(list.length()==Math.min(24,n)+1);
      Test.check(list.getJSONObject(1).getString("note").equals("模拟 "+(Math.min(24,n)-1)));
      Test.check(list.getJSONObject(list.length()-1).getString("stamp").equals("2025-01-01T16:00:00Z"));
      if(n==12){
        merge(l,file("later.zip"),6,0);
        merge(l,file("later.csv"),0,6);
        JSONObject changed=file("edited.zip");
        JSONObject x=l.call("preview",changed);
        Test.check(x.getInt("changed")==1);
        Test.reject(()->l.call("import",changed.put("preview",x.getString("preview")).put("confirm",true)));
      }
      for(String f:new String[]{"csv","json"})try(Local blank=new Local(":memory:")){
        Ledger dest=new Ledger(blank);
        JSONObject copy=l.call("export",Test.j("format",f));
        dest.call("import",Test.j("data",copy.getString("data"),"confirm",true));
        Test.check(dest.call("export",Test.j("format",f)).getString("sha256").equals(copy.getString("sha256")));
      }
    }
  }
  public static void main(String[] args) throws Exception {
    order("small.zip","small.csv",12);order("small.csv","small.zip",12);
    try(Local db=new Local(":memory:")){
      Ledger l=new Ledger(db);
      for(String f:new String[]{"bad-categoryunknown.zip","bad-bbad.zip","bad-recordTime-5.zip","bad-amount0.001.zip","bad-amount0.zip","path.zip","badcrc.zip","oversize.zip","badjson.zip","sample.xlsx"})
        Test.reject(()->l.call("preview",file(f)));
      JSONObject bad=file("other.zip"), v=l.call("preview",bad);
      Test.check(v.getString("unsupported").equals("budget"));
      bad.put("confirm",true).put("preview",v.getString("preview"));Test.reject(()->l.call("import",bad));
      JSONObject p=file("books.zip");v=l.call("preview",p);
      Test.check(v.getInt("wallets")==2);
      db.run("CREATE TRIGGER fail_last BEFORE INSERT ON records WHEN NEW.note='模拟 15' BEGIN SELECT RAISE(ABORT,'fixture'); END");
      try {l.call("import",p.put("preview",v.getString("preview")).put("confirm",true));throw new AssertionError();}
      catch(java.sql.SQLException expected){}
      Test.check(l.num("SELECT count(*) FROM records")==0 && l.num("SELECT count(*) FROM migration_links")==0);
      db.run("DROP TRIGGER fail_last");
      merge(l,p,16,0);
      Test.check(l.num("SELECT count(*) FROM records WHERE kind='account'")==2);
      JSONObject map=text("When,Label,Price,Memo\n2024-02-29,Lunch,-0.02,hello\n");
      Test.check(l.call("preview",map).getJSONArray("headers").length()==4);
      map.put("mapping",Test.j("day",0,"category",1,"amount",2,"note",3));
      merge(l,map,1,0);
      Test.reject(()->l.call("preview",map.put("mapping",Test.j("day",0,"amount",1,"category",1))));
      merge(l,text(ImportTable.MONEY+"\n2024-01-01,Cash,Fruit,-2.12,SGD,-2.12,SGD,orange"),1,0);
      merge(l,text(ImportTable.REAL+"\n2024-01-01,Bank,Food,,Tea,1.45,Expense,,"),1,0);
      merge(l,text(ImportTable.CASHEW+"\nMain,-2.3,SGD,Bus,,2024-01-02 10:30:00.000,false,null,Travel,,,,,,"),1,0);
      Test.reject(()->l.call("preview",text(ImportTable.OLD+"\n支出,饭,1.20,2024-02-30,,")));
    }
    try(Local db=new Local(":memory:")){
      Ledger l=new Ledger(db);
      JSONObject input=file("small.csv");
      JSONObject stale=l.call("preview",input);
      l.call("add",Test.account("active","SGD"));
      Test.reject(()->l.call("import",input.put("confirm",true).put("preview",stale.getString("preview"))));
      merge(l,file("small.csv"),12,0);
      JSONObject item=l.call("view",Test.j("month","2025-01","currency","SGD")).getJSONArray("rows").getJSONObject(0);
      Test.check(item.getBoolean("dateOnly") && item.getString("stamp").equals("2025-01-01T16:00:00Z"));
      JSONObject z=file("small.zip"), preview=l.call("preview",z);
      Test.check(preview.getInt("overlaps")==12);
      z.put("preview",preview.getString("preview")).put("confirm",true).put("choice","keep");
      Test.check(l.call("import",z).getInt("added")==12);
      merge(l,file("small.csv"),0,0);merge(l,file("small.zip"),0,0);
      Test.check(l.num("SELECT count(*) FROM records WHERE kind IN ('income','expense')")==24);
      Test.reject(()->l.call("preview",text("")));
      Test.reject(()->l.call("preview",text(ImportTable.MONEY+"\n2024-02-01,Cash,Fruit,-2.12,MYR,-2.12,SGD,orange")));
      Test.reject(()->l.call("preview",text("A,B,C\n2024-02-01,X,1").put("mapping",Test.j("day",0,"category",1,"amount",2,"script",0))));
    }
    if(args.length>0) {
      try(Local db=new Local(":memory:")){
        Ledger l=new Ledger(db);
        for(String f:new String[]{"short.xls","formula.xls"})Test.reject(()->l.call("preview",file(f)));
      }
      order("full.zip","full-mislabelled.csv",4041);
      order("full-mislabelled.csv","full.zip",4041);
    }
    System.out.println("PASS "+Test.count+" migration checks");
  }
}
