package paw;

import java.io.*;
import java.nio.file.*;
import org.json.*;

/** Read-only preflight. Only counts leave the process. No existing DB is opened. */
public final class Reconcile {
  static JSONObject load(String file) throws Exception {
    Path path=Path.of(file);
    if(!Files.isRegularFile(path)||Files.size(path)>Ledger.LIMIT)throw new IOException();
    byte[] bytes;
    try(InputStream in=Files.newInputStream(path)){bytes=in.readNBytes(Ledger.LIMIT+1);}
    if(bytes.length>Ledger.LIMIT) throw new IOException();
    return Test.j("currency","SGD","zone","Asia/Singapore","file",java.util.Base64.getEncoder().encodeToString(bytes));
  }
  public static void main(String[] files) {
    int phase=0;
    try(Local db=new Local(":memory:")){
      if(files.length!=2) throw new Exception();
      Ledger l=new Ledger(db);
      JSONObject a=load(files[0]),b=load(files[1]);
      for(JSONObject p:new JSONObject[]{a,b}){
        phase++;
        JSONObject v=l.call("preview",p);
        System.out.printf("file=%d format=%s rows=%d repeated=%d missing=%d overlaps=%d changed=%d unsupported=%s%n",
            phase,v.getString("format"),v.getInt("count"),v.getInt("repeats"),v.getInt("missing"),
            v.getInt("overlaps"),v.getInt("changed"),!v.getString("unsupported").isEmpty());
        if(!v.getString("unsupported").isEmpty() || v.getInt("changed")!=0 ||
            (phase==2 && (v.getInt("overlaps")!=v.getInt("count") || l.num("SELECT count(*) FROM records WHERE kind IN ('income','expense')")!=v.getInt("count"))))throw new Exception();
        JSONObject r=l.call("import",p.put("preview",v.getString("preview")).put("choice","match").put("confirm",true));
        if(phase==2 && r.getInt("added")!=0)throw new Exception();
      }
      System.out.println("PASS one-to-one multiset reconciliation");
    } catch(Exception e){
      System.err.println("Unable to reconcile at step "+phase+(e instanceof Migration.Problem?" · "+e.getMessage():""));
      System.exit(1);
    }
  }
}
