package paw;

import static paw.Test.*;
import java.nio.file.*;
import java.util.*;

public class SyncBench {
  public static void main(String[] args) throws Exception {
    Path path=Files.createTempFile("synthetic-sync", ".db");
    try(Local db=new Local(path.toString())) {
      Ledger ledger=new Ledger(db);
      ledger.call("add",account("cash","SGD"));
      if(args[0].equals("queued")) {
        db.run("INSERT INTO sync_state VALUES('test','',0,'',1,'','',0)");
      }
      long[] t=new long[300];
      for(int i=-25;i<t.length;i++) {
        long start=System.nanoTime();
        ledger.call("add",add("row"+(25+i),"expense","cash","meal","0.01"));
        if(i>=0)t[i]=(System.nanoTime()-start)/1000;
      }
      Arrays.sort(t);
      if(args[0].equals("queued") && ledger.num("SELECT count(*) FROM sync_queue")!=325)
        throw new AssertionError();
      System.out.println(args[0]+" 300 committed writes in us P50="+t[149]+" P95="+t[284]+" max="+t[299]);
    } finally { Files.deleteIfExists(path); }
  }
}
