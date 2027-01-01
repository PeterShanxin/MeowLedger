package paw;
import java.nio.file.*;
import org.json.*;
public class BenchWeb {
  public static void main(String[] args) throws Exception {
    Path path=Files.createTempFile("meow-bench-", ".db");
    try (Local db=new Local(path.toString())) {
      Ledger ledger=new Ledger(db);
      ledger.call("add",new JSONObject().put("kind","account").put("category","SGD").put("note","日常钱包").put("amount","1000"));
      String id=db.query("SELECT id FROM records WHERE kind='account'").get(0)[0];
      String[][] sample={{"餐饮","6.80","燕麦拿铁"},{"交通","2.30","地铁"},{"购物","36.90","文具与手账"},
          {"工资","2800","项目收入"},{"餐饮","12.50","午间简餐"},{"居家","49.00","台灯 Lamp"},{"餐饮","8.20","早餐 Café"}};
      for(String[] row:sample)ledger.call("add",new JSONObject().put("kind",row[0].equals("工资")?"income":"expense")
          .put("category",row[0]).put("amount",row[1]).put("note",row[2]).put("account",id));
      ledger.call("add",new JSONObject().put("kind","budget").put("category","SGD").put("day",java.time.LocalDate.now().toString()).put("amount","580").put("confirm",true));
      for(int i=0;i<4;i++) {
        String result=ViewBench.run(ledger);
        if(!result.contains("queries="+args[0]+" ") || ledger.num("SELECT count(*) FROM records")!=9)throw new AssertionError(result);
        System.out.println("block "+i+" "+result);
      }
    } finally { Files.deleteIfExists(path); }
  }
}
