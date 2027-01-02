package paw;

import static org.junit.Assert.*;

import android.os.*;
import android.view.*;
import android.widget.*;
import java.nio.file.*;
import java.util.concurrent.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE)
public class AndroidSmoke {
  Main app;

  View find(View parent, String target) {
    if (parent instanceof TextView) {
      TextView v = (TextView) parent;
      if (target.contentEquals(v.getText()) || target.equals(String.valueOf(v.getHint()))) return v;
    }
    if (parent instanceof ViewGroup) {
      ViewGroup g = (ViewGroup) parent;
      for (int i = 0; i < g.getChildCount(); i++) {
        View match = find(g.getChildAt(i), target);
        if (match != null) return match;
      }
    }
    return null;
  }

  View get(String t) {
    View container =
        app.dialog != null && app.dialog.isShowing()
            ? app.dialog.getWindow().getDecorView()
            : app.root;
    View v = find(container, t);
    assertNotNull("missing " + t + ", toast: " + ShadowToast.getTextOfLatestToast(), v);
    return v;
  }

  void idle() throws Exception {
    for (int i = 0; i < 3; i++) {
      app.worker.submit(() -> {}).get(20, TimeUnit.SECONDS);
      Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
  }

  void tap(String text) throws Exception {
    assertTrue(get(text).performClick());
    idle();
  }

  @Test
  public void exactAmounts() {
    assertEquals("90071992547409.93", Main.cash(Main.json("amount", "9007199254740993"), "amount"));
    assertEquals(
        "-90071992547409.93", Main.cash(Main.json("amount", "-9007199254740993"), "amount"));
  }

  @Test
  public void launchCreateAndRecord() throws Exception {
    try (var controller = Robolectric.buildActivity(Main.class).setup()) {
      app = controller.get();
      idle();
      tap("新建账户");
      ((EditText) get("账户名称")).setText("Example");
      tap("创建账户");
      tap("记一笔");
      ((EditText) get("0.00")).setText("15.35");
      tap("交通");
      tap("保存并再记");
      ((EditText) get("0.00")).setText("1.20");
      tap("保存");
      assertEquals("1655", app.data.getString("spent"));
      assertEquals(2, app.data.getJSONArray("rows").length());
      View title = get("交通");
      View row = (View) title.getParent().getParent().getParent();
      assertTrue(row.performClick());
      idle();
      tap("原单退款");
      ((EditText) get("0.00")).setText("1.20");
      tap("保存");
      assertEquals("1535", app.data.getString("spent"));
      tap("统计");
      get("每日净支出");
      tap("账户");
      get("SGD　-15.35");
      tap("更多");
      tap("妙绘");
      tap("深色");
      tap("极简");
      tap("经典");
      tap("明细");
      get("15.35");
      for (String f : new String[] {"json", "csv"}) {
        String portable = Files.readString(Path.of("build/test." + f));
        JSONObject input = Main.json("data", portable, "confirm", true);
        int expected = f.equals("json") ? 12 : 0;
        assertEquals(expected, app.ledger.call("import", input).getInt("added"));
        assertEquals(0, app.ledger.call("import", input).getInt("added"));
        String dump = app.ledger.call("export", Main.json("format", f)).getString("data");
        assertEquals(0, app.ledger.call("preview", Main.json("data", dump)).getInt("added"));
      }
    }
  }

  @Test
  public void transferRequiresActualReceived() throws Exception {
    try (var controller = Robolectric.buildActivity(Main.class).setup()) {
      app = controller.get();
      idle();
      tap("新建账户");
      ((EditText) get("账户名称")).setText("QA-A");
      tap("创建账户");
      tap("账户");
      tap("＋ 新建账户");
      ((EditText) get("账户名称")).setText("QA-B");
      tap("SGD");
      android.app.AlertDialog selector = ShadowAlertDialog.getLatestAlertDialog();
      assertTrue(selector.isShowing());
      assertTrue(
          (selector.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE)
              != 0);
      assertEquals("MYR", selector.getListView().getItemAtPosition(1));
      Shadows.shadowOf(selector).clickOnItem(1);
      idle();
      tap("创建账户");
      tap("记一笔");
      tap("收入");
      ((EditText) get("0.00")).setText("42.10");
      ((EditText) get("备注 · 可选")).setText("QA-Income");
      tap("保存");
      assertEquals("4210", app.data.getString("income"));
      tap("记一笔");
      tap("转账");
      get("QA-B · MYR");
      get("QA-A · SGD");
      ((EditText) get("0.00")).setText("32.00");
      tap("保存");
      assertTrue(ShadowToast.getTextOfLatestToast().contains("请填写跨币转账的实际到账金额"));
      assertTrue(app.dialog.isShowing());
      assertEquals("4210", app.data.getJSONObject("totals").getString("MYR"));
      ((EditText) get("到账金额 · 同币种可留空")).setText("10.00");
      tap("保存");
      assertEquals("1010", app.data.getJSONObject("totals").getString("MYR"));
      assertEquals("1000", app.data.getJSONObject("totals").getString("SGD"));
      assertEquals("4210", app.data.getString("income"));
      assertEquals("0", app.data.getString("spent"));
      System.out.println("PASS native income, note, secure currency selector and MYR to SGD");
    }
  }

  void openWallet(String label) throws Exception {
    tap("账户");
    View row = get(label + "  ›");
    while (!row.isClickable()) row = (View) row.getParent();
    assertTrue(row.performClick());
    idle();
  }

  @Test
  public void walletTransferLegs() throws Exception {
    try (var controller = Robolectric.buildActivity(Main.class).setup()) {
      app = controller.get();
      idle();
      String sg = app.ledger.call("add", Main.json("kind", "account", "category", "SGD", "amount", "100", "note", "SG")).getString("id");
      String my = app.ledger.call("add", Main.json("kind", "account", "category", "MYR", "amount", "100", "note", "MY")).getString("id");
      app.ledger.call("add", Main.json("kind", "transfer", "category", "换汇", "account", sg, "dest", my, "amount", "12.34", "received", "39.67"));
      app.ledger.call("add", Main.json("kind", "transfer", "category", "换汇", "account", my, "dest", sg, "amount", "18.29", "received", "5.73"));
      app.refresh();
      idle();
      for (boolean ringgit : new boolean[]{true, false}) {
        openWallet(ringgit ? "MY · MYR" : "SG · SGD");
        assertEquals(ringgit ? "MYR" : "SGD", app.currency);
        assertEquals(2, app.list("rows").size());
        get("SGD → MYR");
        get("MYR → SGD");
        get("换汇");
        get(ringgit ? "+39.67" : "+5.73");
        get(ringgit ? "−18.29" : "−12.34");
        assertEquals("0", app.data.getString("income"));
        assertEquals("0", app.data.getString("spent"));
      }
      System.out.println("PASS Android both wallet entry points, currency, category and signed amounts");
    }
  }

  @Test
  public void calendarAndDraft() throws Exception {
    assertEquals(9007199254740993L, Main.minor(Main.json("v","9007199254740993"),"v"));
    try (var controller = Robolectric.buildActivity(Main.class).setup()) {
      app=controller.get();
      idle();
      tap("新建账户");
      ((EditText)get("账户名称")).setText("QA");
      tap("创建账户");
      tap("日历");
      tap("全部日期");
      tap("统计");
      tap("周");
      assertTrue(app.weekly());
      tap("年");
      assertTrue(app.yearly());
      tap("月");
      tap("更多");
      tap("English");
      tap("Ledger");
      tap("Add");
      ((EditText)get("0.00")).setText("3.70");
      ((EditText)get("Note")).setText("Draft");
      tap("Income");
      assertEquals("3.70",((EditText)get("0.00")).getText().toString());
      assertEquals("Draft",((EditText)get("Note")).getText().toString());
      tap("Close");
      assertEquals(0,app.list("rows").size());
      System.out.println("PASS native calendar, ranges, English, draft and exact minor units");
    }
  }
}
