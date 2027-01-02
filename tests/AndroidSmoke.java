package paw;

import static org.junit.Assert.*;

import android.app.Dialog;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, qualifiers = "zh-rCN")
public class AndroidSmoke {
  Main app;

  /** Match what a person sees or hears: the accessible name, the text or the hint. */
  View find(View parent, String target) {
    if (parent.getVisibility() != View.VISIBLE) return null;
    if (target.contentEquals(String.valueOf(parent.getContentDescription()))) return parent;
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

  View top() {
    for (Dialog d : new Dialog[] {app.picker, app.dialog})
      if (d != null && d.isShowing()) return d.getWindow().getDecorView();
    return app.root;
  }

  boolean shown(String t) { return find(top(), t) != null; }

  View get(String t) {
    View v = find(top(), t);
    assertNotNull("missing " + t + ", toast: " + ShadowToast.getTextOfLatestToast(), v);
    return v;
  }

  void idle() throws Exception {
    for (int i = 0; i < 3; i++) {
      app.worker.submit(() -> {}).get(20, TimeUnit.SECONDS);
      Shadows.shadowOf(Looper.getMainLooper()).idleFor(400, TimeUnit.MILLISECONDS);
    }
  }

  void tap(String text) throws Exception {
    View v = get(text);
    while (!v.isClickable()) v = (View) v.getParent();
    assertTrue(v.performClick());
    idle();
  }

  void fill(String name, String value) { ((EditText) get(name)).setText(value); }

  void keys(String digits) throws Exception {
    for (char c : digits.toCharArray()) {
      assertTrue(find(app.footer, "" + c).performClick());
      idle();
    }
  }

  ListView options(View v) {
    if (v instanceof ListView) return (ListView) v;
    if (v instanceof ViewGroup)
      for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
        ListView found = options(((ViewGroup) v).getChildAt(i));
        if (found != null) return found;
      }
    return null;
  }

  void option(String name) throws Exception {
    ListView list = options(top());
    for (int i = 0; i < list.getCount(); i++)
      if (name.equals(list.getItemAtPosition(i))) {
        list.performItemClick(null, i, i);
        idle();
        return;
      }
    fail("missing option " + name);
  }

  void back() throws Exception {
    app.onBackPressed();
    idle();
  }

  boolean secure(Window w) {
    return (w.getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) != 0;
  }

  /** From the welcome page to an empty book with one wallet. */
  void begin(String name) throws Exception {
    idle();
    tap("跳过");
    tap("新建账本");
    fill("账户名称", name);
    tap("开始记账");
  }

  void wallet(String id, String name, String currency, String amount) throws Exception {
    app.ledger.call("add", Main.json("kind", "account", "id", id, "category", currency, "amount", amount, "note", name));
  }

  @Test
  public void exactAmounts() {
    assertEquals("90071992547409.93", Main.cash(Main.json("amount", "9007199254740993"), "amount"));
    assertEquals(
        "-90071992547409.93", Main.cash(Main.json("amount", "-9007199254740993"), "amount"));
    assertEquals("90,071,992,547,409.93", Main.grouped(9007199254740993L));
    assertEquals("−1,234.50", Main.grouped(-123450));
    assertEquals("999.99", Main.grouped(99999));
    assertEquals("0.00", Main.grouped(0));
    assertEquals(9007199254740993L, Main.minor(Main.json("v", "9007199254740993"), "v"));
  }

  @Test
  public void calendarAmountsAreNeverCut() {
    // Exact while it fits. The cell of an ordinary phone holds about eight characters.
    String[][] zh = {{"1", "+0.01"}, {"-99", "−0.99"}, {"-890", "−8.90"}, {"-2270", "−22.70"}, {"-6150", "−61.50"},
        {"-4600", "−46"}, {"278500", "+2785"}, {"-123456", "−1234.56"}, {"0", "0"}, {"999999", "+9999.99"},
        {"1000000", "+10000"}, {"-1234567", "≈−12346"}, {"123456789", "≈+123.5万"}, {"200000000", "+2000000"},
        {"12345678900", "≈+12346万"}, {"9999999999", "≈+10000万"}, {"123456789012", "≈+12.3亿"}};
    for (String[] c : zh) assertEquals(c[1], Home.brief(Long.parseLong(c[0]), false, t -> t.length() <= 8));
    assertEquals("≈+10000", Home.brief(999999, false, t -> t.length() <= 7));
    assertEquals("≈−123k", Home.brief(-12345678, true, t -> t.length() <= 7));
    assertEquals("+20k", Home.brief(2000000, true, t -> t.length() <= 5));
    assertEquals("≈+1.2M", Home.brief(123456789, true, t -> t.length() <= 6));
  }

  @Test
  public void firstRun() throws Exception {
    try (var controller = Robolectric.buildActivity(Main.class).setup()) {
      app = controller.get();
      idle();
      assertFalse(app.nav.shown());
      assertFalse(shown("导入旧账本"));
      assertFalse(shown("先看看"));
      tap("下一步");
      get("记一笔");
      assertFalse(shown("导入旧账本"));
      tap("下一步");
      get("收支统计");
      back();
      get("记一笔");
      tap("下一步");
      tap("下一步");
      get("导入旧账本");
      tap("新建账本");
      get("先建一个账户");
      back();
      tap("先看看");
      assertTrue(app.nav.shown());
      get("这个月还没有记录");
      tap("账户");
      get("还没有账户");
      get("导入旧账本");
      // Looking around first must not lock the person out of the next step.
      tap("记一笔");
      fill("账户名称", "QA");
      tap("添加");
      tap("明细");
      tap("记一笔");
      keys("6.8");
      tap("保存");
      assertEquals("680", app.data.getString("spent"));
    }
  }

  @Test
  public void addShortcutsDoNotChangeEverydayEntry() throws Exception {
    try (var controller = Robolectric.buildActivity(Main.class).setup()) {
      app = controller.get();
      begin("QA");
      assertTrue(app.nav.add.performLongClick());
      idle();
      get("每月账单");
      assertFalse(shown("转账"));
      app.picker.dismiss();
      wallet("travel", "Travel", "MYR", "20");
      app.refresh();
      idle();
      assertTrue(app.nav.add.performLongClick());
      idle();
      tap("转账");
      String name = app.name(app.list("accounts").get(0));
      option(name);
      get("转账");
      app.dialog.dismiss();
      tap("记一笔");
      get("支出");
      get("收入");
      assertFalse(shown("转账"));
    }
  }

  @Test
  public void existingBookSkipsWelcomeAndKeepsItsLook() throws Exception {
    android.content.Context context = RuntimeEnvironment.getApplication();
    Store store = new Store(context);
    new Ledger(store).call("add", Main.json("kind", "account", "note", "旧钱包", "category", "MYR", "amount", "12"));
    store.db.close();
    context.getSharedPreferences("ui", 0).edit().putBoolean("dark", true).putInt("skin", 1).putString("currency", "MYR").commit();
    try (var controller = Robolectric.buildActivity(Main.class).setup()) {
      app = controller.get();
      idle();
      assertFalse(app.starting());
      assertTrue(app.nav.shown());
      assertTrue(app.dark);
      assertFalse(app.auto);
      assertEquals(1, app.skin);
      assertEquals("MYR", app.currency);
      assertFalse(app.english);
    }
  }

  /** A restored book can hold only a currency the phone did not guess. */
  @Test
  public void showsTheCurrencyTheBookHolds() throws Exception {
    android.content.Context context = RuntimeEnvironment.getApplication();
    Store store = new Store(context);
    Ledger book = new Ledger(store);
    book.call("add", Main.json("kind", "account", "id", "only", "note", "旧钱包", "category", "MYR", "amount", "12"));
    store.db.close();
    context.getSharedPreferences("ui", 0).edit().putString("currency", "USD").commit();
    try (var controller = Robolectric.buildActivity(Main.class).setup()) {
      app = controller.get();
      idle();
      assertEquals("MYR", app.currency);
      tap("记一笔");
      keys("2");
      tap("保存");
      assertEquals("200", app.data.getString("spent"));
    }
  }

  /** Choosing a category redraws the form. The picture still on its way must reach the draft. */
  @Test
  public void pictureSurvivesARedrawnForm() throws Exception {
    Robolectric.setupContentProvider(Pictures.class, "qa.pictures");
    try (var controller = Robolectric.buildActivity(Main.class).setup()) {
      app = controller.get();
      begin("QA-A");
      tap("记一笔");
      keys("4");
      CountDownLatch slow = new CountDownLatch(1);
      app.worker.submit(() -> slow.await(20, TimeUnit.SECONDS));
      android.net.Uri picture = android.net.Uri.parse("content://qa.pictures/receipt");
      Shadows.shadowOf(app.getContentResolver()).registerInputStream(picture,
          new java.io.ByteArrayInputStream(new byte[] {(byte) 0x89, 'P', 'N', 'G', 0, 0, 0, 0, 0, 0}));
      app.onActivityResult(11, android.app.Activity.RESULT_OK, new android.content.Intent().setData(picture));
      get("读取中…");
      get("交通").performClick();
      get("读取中…");
      slow.countDown();
      idle();
      assertFalse(app.loadingPhoto);
      get("移除图片");
      tap("保存");
      // Lists carry the length of a picture, not the picture.
      assertEquals("38", app.list("rows").get(0).getString("pic"));
    }
  }

  /** A book being written cannot be walked away from, and its result always arrives. */
  @Test
  public void pagingNeverEndsOnAnEmptyPage() throws Exception {
    try (var controller = Robolectric.buildActivity(Main.class).setup()) {
      app = controller.get();
      begin("钱包");
      String wallet = Main.s(app.list("accounts").get(0), "id");
      for (int i = 0; i < 50; i++)
        app.ledger.call("add", Main.json("kind", "expense", "category", "餐饮", "account", wallet, "amount", "1"));
      app.refresh();
      idle();
      // Exactly one full page. Next finds nothing, so the page stays and stops offering it.
      tap("下一页");
      assertEquals(50, app.list("rows").size());
      assertEquals(0, app.offset);
      View page = app.getWindow().getDecorView();
      assertNull(find(page, "下一页"));
      assertNull(find(page, "上一页"));

      app.ledger.call("add", Main.json("kind", "expense", "category", "餐饮", "account", wallet, "amount", "2"));
      app.refresh();
      idle();
      tap("下一页");
      assertEquals(1, app.list("rows").size());
      assertNull(find(app.getWindow().getDecorView(), "下一页"));
      // Removing the only entry on the last page goes back to the one before.
      app.ledger.call("add", Main.json("kind", "void", "amount", "0", "link", Main.s(app.list("rows").get(0), "id"),
          "confirm", true));
      app.refresh();
      idle();
      assertEquals(50, app.list("rows").size());
      assertEquals(0, app.offset);
    }
  }

  @Test
  public void importCannotBeClosedHalfway() throws Exception {
    try (var controller = Robolectric.buildActivity(Main.class).setup()) {
      app = controller.get();
      idle();
      for (String file : new String[] {"small.zip", "later.zip"}) {
        int before = app.list("rows").size();
        app.onActivityResult(13, android.app.Activity.RESULT_OK, new android.content.Intent()
            .setData(android.net.Uri.fromFile(new java.io.File("build/import/" + file))));
        idle();
        CountDownLatch slow = new CountDownLatch(1);
        app.worker.submit(() -> slow.await(20, TimeUnit.SECONDS));
        get("确认导入").performClick();
        Dialog busy = app.dialog;
        get("正在导入…");
        View sheet = busy.getWindow().getDecorView();
        assertNull(find(sheet, "关闭"));
        busy.onBackPressed();
        ((ViewGroup) busy.findViewById(android.R.id.content)).getChildAt(0).performClick();
        assertTrue(busy.isShowing());
        // Even if the system takes the sheet away, the page must show what was written.
        if (file.equals("later.zip")) busy.dismiss();
        slow.countDown();
        idle();
        assertFalse(busy.isShowing());
        assertFalse(app.starting());
        assertTrue(ShadowToast.getTextOfLatestToast(), ShadowToast.getTextOfLatestToast().startsWith("已新增 "));
        assertTrue(file, app.list("rows").size() > 0);
        if (before > 0) assertNotEquals(before, app.list("rows").size());
        ShadowToast.reset();
      }
    }
  }

  public static final class Pictures extends android.content.ContentProvider {
    @Override public boolean onCreate() { return true; }
    @Override public String getType(android.net.Uri uri) { return "image/png"; }
    @Override public android.database.Cursor query(android.net.Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public android.net.Uri insert(android.net.Uri u, android.content.ContentValues v) { return null; }
    @Override public int delete(android.net.Uri u, String s, String[] a) { return 0; }
    @Override public int update(android.net.Uri u, android.content.ContentValues v, String s, String[] a) { return 0; }
  }

  @Test
  public void createRecordAndRefund() throws Exception {
    try (var controller = Robolectric.buildActivity(Main.class).setup()) {
      app = controller.get();
      begin("Example");
      tap("记一笔");
      keys("15.35");
      tap("交通");
      tap("保存并再记一笔");
      assertEquals("", ((EditText) get("金额")).getText().toString());
      keys("1.2");
      tap("保存");
      assertEquals("1655", app.data.getString("spent"));
      assertEquals(2, app.data.getJSONArray("rows").length());
      tap("−1.20");
      tap("退款");
      keys("1.2");
      tap("保存");
      assertEquals("1535", app.data.getString("spent"));
      tap("统计");
      get("支出 15.35");
      tap("账户");
      get("−15.35");
      back();
      tap("设置");
      tap("外观");
      for (String t : new String[] {"妙绘", "深色", "极简", "经典", "浅色", "跟随系统"}) tap(t);
      back();
      back();
      get("−1.20");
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
  public void keypadAcceptsOnlyAmounts() throws Exception {
    try (var controller = Robolectric.buildActivity(Main.class).setup()) {
      app = controller.get();
      begin("QA");
      tap("记一笔");
      EditText amount = (EditText) get("金额");
      assertFalse(amount.getShowSoftInputOnFocus());
      String[][] cases = {{".5", "0.5"}, {"007", "7"}, {"1.234", "1.23"}, {"1..2", "1.2"}, {"12345678901", "12345678901"}, {"123456789012", "12345678901"}};
      for (String[] c : cases) {
        amount.setText("");
        keys(c[0]);
        assertEquals(c[1], amount.getText().toString());
      }
      amount.setText("");
      keys("5");
      tap("00");
      assertEquals("500", amount.getText().toString());
      tap("退格");
      assertEquals("50", amount.getText().toString());
      assertTrue(get("退格").performLongClick());
      assertEquals("", amount.getText().toString());
      tap("保存");
      assertTrue(app.dialog.isShowing());
      assertEquals(0, app.list("rows").size());
    }
  }

  @Test
  public void editReplacesInOneStep() throws Exception {
    try (var controller = Robolectric.buildActivity(Main.class).setup()) {
      app = controller.get();
      begin("QA");
      tap("记一笔");
      keys("9");
      fill("备注", "早餐");
      tap("保存");
      String first = app.list("rows").get(0).getString("id");
      tap("早餐");
      tap("编辑");
      assertEquals("9.00", ((EditText) get("金额")).getText().toString());
      fill("金额", "7.5");
      tap("购物");
      tap("保存");
      assertEquals(1, app.list("rows").size());
      JSONObject edited = app.list("rows").get(0);
      assertNotEquals(first, edited.getString("id"));
      assertEquals("购物", edited.getString("category"));
      assertEquals("早餐", edited.getString("note"));
      assertEquals("750", app.data.getString("spent"));

      // A rejected new amount must leave the old entry exactly where it was.
      tap("早餐");
      tap("编辑");
      fill("金额", "0");
      tap("保存");
      assertTrue(app.dialog.isShowing());
      app.dialog.dismiss();
      app.refresh();
      idle();
      assertEquals(edited.getString("id"), app.list("rows").get(0).getString("id"));
      assertEquals("750", app.data.getString("spent"));

      // An entry with a refund keeps its link, so the change is refused as a whole.
      tap("早餐");
      tap("退款");
      keys("1");
      tap("保存");
      app.entry("expense", Main.json("replace", edited.getString("id"), "account", edited.getString("account"),
          "amount", "750", "category", "购物", "note", "早餐", "day", edited.getString("day")));
      idle();
      fill("金额", "3");
      tap("保存");
      assertEquals("请先删除它的退款", ShadowToast.getTextOfLatestToast());
      app.dialog.dismiss();
      app.refresh();
      idle();
      assertEquals("650", app.data.getString("spent"));
      assertEquals(2, app.list("rows").size());
    }
  }

  @Test
  public void transferRequiresActualReceived() throws Exception {
    try (var controller = Robolectric.buildActivity(Main.class).setup()) {
      app = controller.get();
      begin("QA-A");
      tap("账户");
      tap("添加账户");
      fill("账户名称", "QA-B");
      tap(app.currency);
      option("MYR");
      tap("添加");
      assertEquals("MYR", app.currency);
      tap("记一笔");
      tap("收入");
      keys("42.1");
      fill("备注", "QA-Income");
      tap("保存");
      assertEquals("4210", app.data.getString("income"));
      tap("记一笔");
      assertFalse(shown("转账"));
      app.dialog.dismiss();
      tap("QA-B · MYR");
      tap("转账");
      get("QA-B · MYR");
      get("QA-A · SGD");
      keys("32");
      tap("保存");
      assertTrue(ShadowToast.getTextOfLatestToast().contains("请填写跨币转账的实际到账金额"));
      assertTrue(app.dialog.isShowing());
      assertEquals("4210", app.data.getJSONObject("totals").getString("MYR"));
      fill("到账金额", "10.00");
      tap("保存");
      assertEquals("1010", app.data.getJSONObject("totals").getString("MYR"));
      assertEquals("1000", app.data.getJSONObject("totals").getString("SGD"));
      assertEquals("4210", app.data.getString("income"));
      assertEquals("0", app.data.getString("spent"));
      System.out.println("PASS native income, note, currency choice and MYR to SGD");
    }
  }

  @Test
  public void customCategoryAppearance() throws Exception {
    try (var controller = Robolectric.buildActivity(Main.class).setup()) {
      app = controller.get();
      begin("QA");
      tap("记一笔");
      keys("12.3");
      tap("自定义");
      fill("分类名称", "摄影");
      tap("图标 图片");
      tap("颜色 紫色");
      tap("使用");
      assertEquals("12.3", ((EditText) get("金额")).getText().toString());
      tap("保存");
      assertEquals("摄影", Main.s(app.list("rows").get(0), "category"));
      CategoryStyle style = CategoryStyle.get(app, "摄影");
      assertEquals(Look.PICTURE, style.symbol("摄影", false));
      assertEquals(3, style.hue);
      assertEquals("1230", app.data.getString("spent"));
      tap("记一笔");
      assertTrue(get("摄影").performLongClick());
      idle();
      tap("颜色 蓝色");
      tap("使用");
      assertEquals(1, CategoryStyle.get(app, "摄影").hue);
      app.dialog.dismiss();
      assertEquals("1230", app.data.getString("spent"));
      assertEquals("摄影", Main.s(app.list("rows").get(0), "category"));
    }
  }

  @Test
  public void renameWalletWithoutMovingEntries() throws Exception {
    try (var controller = Robolectric.buildActivity(Main.class).setup()) {
      app = controller.get();
      begin("Cash");
      String id = Main.s(app.list("accounts").get(0), "id");
      app.ledger.call("add", Main.json("kind", "expense", "account", id, "category", "Food", "amount", "2"));
      app.refresh();
      idle();
      tap("账户");
      View title = get("Cash");
      View card = title;
      while (!card.isClickable()) card = (View) card.getParent();
      assertTrue(card.getBackground() instanceof android.graphics.drawable.RippleDrawable);
      assertEquals(0, ((View) card.getParent()).getPaddingLeft());
      assertEquals(0, ((View) card.getParent()).getPaddingRight());
      tap("Cash");
      assertFalse(shown("转账"));
      tap("编辑账户");
      fill("账户名称", "Everyday");
      tap("保存");
      assertEquals(id, app.accountFilter);
      assertEquals("Everyday", Main.s(app.acc(id), "note"));
      assertEquals("200", app.data.getString("spent"));
      tap("返回账户");
      get("Everyday");
    }
  }

  @Test
  public void walletTransferLegs() throws Exception {
    try (var controller = Robolectric.buildActivity(Main.class).setup()) {
      app = controller.get();
      idle();
      wallet("sg", "SG", "SGD", "100");
      wallet("my", "MY", "MYR", "100");
      app.ledger.call("add", Main.json("kind", "transfer", "category", "换汇", "account", "sg", "dest", "my", "amount", "12.34", "received", "39.67"));
      app.ledger.call("add", Main.json("kind", "transfer", "category", "换汇", "account", "my", "dest", "sg", "amount", "18.29", "received", "5.73"));
      app.refresh();
      idle();
      for (boolean ringgit : new boolean[] {true, false}) {
        tap("账户");
        tap(ringgit ? "MY · MYR" : "SG · SGD");
        assertEquals(ringgit ? "MYR" : "SGD", app.currency);
        assertEquals(2, app.list("rows").size());
        get("SG → MY");
        get("MY → SG");
        get(ringgit ? "+39.67" : "+5.73");
        get(ringgit ? "−18.29" : "−12.34");
        assertEquals("0", app.data.getString("income"));
        assertEquals("0", app.data.getString("spent"));
      }
      System.out.println("PASS Android both wallet entry points, currency, wallets and signed amounts");
    }
  }

  @Test
  public void calendarSearchAndDraft() throws Exception {
    try (var controller = Robolectric.buildActivity(Main.class).setup()) {
      app = controller.get();
      begin("QA");
      tap(app.monthName(app.month) + "，日历");
      String first = app.month.atDay(1).toString();
      String weekday = "一 二 三 四 五 六 日".split(" ")[app.month.atDay(1).getDayOfWeek().getValue() - 1];
      tap(first + " 周" + weekday);
      assertEquals(first, app.selectedDay);
      // The plus button opens on the chosen day.
      tap("记一笔");
      get("日期 " + first);
      tap("关闭");
      tap("清除筛选");
      assertEquals("", app.selectedDay);
      back();
      assertFalse(app.calendarOpen);
      tap("搜索");
      fill("分类或备注", "nothing");
      tap("查看结果");
      get("没有符合的记录");
      back();
      assertEquals("", app.query);
      tap("统计");
      tap("周");
      assertTrue(app.weekly());
      tap("年");
      assertTrue(app.yearly());
      tap("月");
      back();
      tap("设置");
      tap("语言");
      option("English");
      back();
      tap("Add");
      keys("3.7");
      fill("Note", "Draft");
      tap("Income");
      assertEquals("3.7", ((EditText) get("Amount")).getText().toString());
      assertEquals("Draft", ((EditText) get("Note")).getText().toString());
      tap("Close");
      assertEquals(0, app.list("rows").size());
      System.out.println("PASS native calendar, search, ranges, English and draft");
    }
  }

  @Test
  public void onlyCredentialsBlockScreenshots() throws Exception {
    try (var controller = Robolectric.buildActivity(Main.class).setup()) {
      app = controller.get();
      begin("QA");
      assertFalse(secure(app.getWindow()));
      tap("记一笔");
      assertFalse(secure(app.dialog.getWindow()));
      tap("关闭");
      tap("设置");
      tap("导出备份");
      assertFalse(secure(app.picker.getWindow()));
      app.picker.dismiss();
      app.syncPanel(Main.json("enabled", false), true);
      idle();
      get("恢复密钥");
      assertTrue(secure(app.dialog.getWindow()));
      app.syncPanel(Main.json("enabled", false, "state", "off"), false);
      idle();
      assertFalse(secure(app.dialog.getWindow()));
    }
  }

  @Test
  public void monthlyBill() throws Exception {
    try (var controller = Robolectric.buildActivity(Main.class).setup()) {
      app = controller.get();
      begin("QA");
      tap("每月账单");
      tap("添加账单");
      keys("20");
      tap("居家");
      fill("备注", "话费");
      tap("保存");
      assertEquals("0", app.data.getString("spent"));
      tap("本月入账");
      assertEquals("2000", app.data.getString("spent"));
      get("本月已入账");
      tap("停用");
      get("停用每月账单");
      app.picker.findViewById(android.R.id.content);
      tap("停用");
      get("添加账单");
      assertTrue(app.list("rules").isEmpty());
      assertEquals("2000", app.data.getString("spent"));
    }
  }
}
