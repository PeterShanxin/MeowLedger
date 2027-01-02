package paw;

import static org.junit.Assert.*;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.view.*;
import android.widget.*;
import java.nio.file.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** Every screen at 320 dp, drawn and measured in each theme. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "zh-rCN-w320dp-h640dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NarrowSmoke extends AndroidSmoke {
  String folder = "build/narrow/";
  int tall = 640;
  final List<String> faults = new ArrayList<>();

  void frame(String name) throws Exception {
    boolean sheet = top() != app.root;
    int w = app.getResources().getDisplayMetrics().widthPixels, h = app.dp(tall);
    app.insetTop = app.dp(24);
    app.insetBottom = app.dp(24);
    app.fit();
    View v = sheet ? ((ViewGroup) top().findViewById(android.R.id.content)).getChildAt(0) : app.root;
    for (int pass = 0; pass < 2; pass++) {
      v.measure(
          View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
          View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
      v.layout(0, 0, w, v.getMeasuredHeight());
      idle();
    }
    v.measure(
        View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, w, v.getMeasuredHeight());
    Bitmap bitmap = Bitmap.createBitmap(w, Math.max(1, v.getHeight()), Bitmap.Config.ARGB_8888);
    if (sheet) bitmap.eraseColor(0xff888888);
    v.draw(new Canvas(bitmap));
    Files.createDirectories(Path.of(folder));
    try (var image = Files.newOutputStream(Path.of(folder + name + ".png"))) {
      bitmap.compress(Bitmap.CompressFormat.PNG, 100, image);
    }
    bitmap.recycle();
    audit(name, v, v, false);
  }

  /** Controls keep a usable size, and no number or label loses a character. */
  void audit(String name, View screen, View v, boolean scrolls) {
    if (v.getVisibility() != View.VISIBLE) return;
    String what = v instanceof TextView ? "" + ((TextView) v).getText() : "" + v.getContentDescription();
    Rect box = new Rect(0, 0, v.getWidth(), v.getHeight());
    if (v != screen) ((ViewGroup) screen).offsetDescendantRectToMyCoords(v, box);
    // A field that scrolls its own text has not moved.
    box.offset(v.getScrollX(), v.getScrollY());
    if (v.isClickable() && v.getWidth() > 0) {
      if (v.getWidth() < app.dp(44) || v.getHeight() < app.dp(40)) faults.add(name + ": small target " + what + " " + v.getWidth() + "x" + v.getHeight());
      if (!scrolls && (box.left < 0 || box.right > screen.getWidth())) faults.add(name + ": outside the screen " + what);
    }
    if (v instanceof TextView && !(v instanceof EditText) && ((TextView) v).getLayout() != null) {
      TextView t = (TextView) v;
      android.text.Layout l = t.getLayout();
      int last = l.getLineCount() - 1;
      if (last >= 0 && l.getLineEnd(last) < t.length()) faults.add(name + ": cut text " + what);
      else if (last >= 0 && t.getEllipsize() == null && t.getMaxLines() != 1 && l.getLineBottom(last) > t.getHeight() + app.dp(1))
        faults.add(name + ": clipped text " + what);
      if (last >= 0 && what.matches("≈?[+−]?[0-9,]+([.][0-9]+)?[万亿kMB]?") && (last > 0 || l.getLineWidth(0) > t.getWidth() - t.getPaddingLeft() - t.getPaddingRight() + 1.1f))
        faults.add(name + ": amount does not fit " + what);
    }
    if (v instanceof ViewGroup)
      for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++)
        audit(name, screen, ((ViewGroup) v).getChildAt(i), scrolls || v instanceof HorizontalScrollView);
  }

  void fixture() throws Exception {
    wallet("a", "日常钱包", "SGD", "1280");
    wallet("b", "马币现金", "MYR", "300");
    String month = app.month.toString();
    String[][] rows = {
      {"餐饮", "6.80", "燕麦拿铁", "01"}, {"交通", "2.30", "地铁", "01"}, {"购物", "136.90", "文具与手账", "02"},
      {"工资", "12800", "项目收入", "03"}, {"餐饮", "12.50", "午间简餐", "04"}, {"居家", "1249.00", "客厅台灯和书架，分两次送到", "05"},
      {"宠物", "42.50", "", "06"}};
    for (String[] r : rows)
      app.ledger.call("add", Main.json("kind", r[0].equals("工资") ? "income" : "expense", "account", "a",
          "amount", r[1], "category", r[0], "note", r[2], "day", month + "-" + r[3]));
    app.ledger.call("add", Main.json("kind", "transfer", "account", "a", "dest", "b", "amount", "100", "received", "328",
        "category", "转账", "day", month + "-07"));
    app.ledger.call("add", Main.json("kind", "budget", "amount", "1580", "category", "SGD", "confirm", true));
    app.ledger.call("add", Main.json("kind", "rule", "account", "a", "amount", "20", "category", "通讯", "note", "话费", "day", month + "-10"));
    app.usual = null;
    app.refresh();
    idle();
  }

  void screens(String key) throws Exception {
    frame(key + "-home");
    tap(app.monthName(app.month) + "，日历");
    frame(key + "-calendar");
    back();
    tap("日常钱包 → 马币现金");
    frame(key + "-detail");
    app.dialog.dismiss();
    tap("搜索");
    frame(key + "-search");
    app.dialog.dismiss();
    tap("记一笔");
    fill("金额", "12345.67");
    frame(key + "-entry");
    app.dialog.dismiss();
    tap("账户");
    tap("日常钱包 · SGD");
    tap("转账");
    frame(key + "-transfer");
    app.dialog.dismiss();
    tap("统计");
    frame(key + "-stats");
    tap("账户");
    frame(key + "-wallets");
    tap("添加账户");
    frame(key + "-wallet-form");
    app.dialog.dismiss();
    back();
    tap("设置");
    frame(key + "-settings");
    tap("外观");
    frame(key + "-look");
    back();
    back();
    tap("每月账单");
    frame(key + "-bills");
    back();
    tap("设置");
    tap("关于妙记");
    frame(key + "-about");
    back();
    back();
  }

  void style(int skin, boolean dark) throws Exception {
    app.skin = skin;
    app.auto = false;
    app.dark = dark;
    app.go(Main.HOME, "", 0);
    idle();
  }

  /** The widths where seven columns are tightest, with small, awkward and very large days. */
  @Test @Config(qualifiers = "zh-rCN-w360dp-h800dp-440dpi")
  public void calendarAt360() throws Exception { calendarKeepsEveryDigit(); }

  @Test @Config(qualifiers = "zh-rCN-w392dp-h800dp-440dpi")
  public void calendarAt392() throws Exception { calendarKeepsEveryDigit(); }

  void calendarKeepsEveryDigit() throws Exception {
    try (var controller = Robolectric.buildActivity(Main.class).setup()) {
      app = controller.get();
      begin("QA");
      wallet("big", "大额", "SGD", "0");
      String[] days = {"8.90", "22.70", "61.50", "35", "1234.56", "9999.99", "10000", "12345.67", "88888.88", "123456.78",
          "999999.99", "1234567.89", "8888888.88", "99999999.99", "100000000", "888888888.88"};
      for (int i = 0; i < days.length; i++)
        app.ledger.call("add", Main.json("kind", i % 2 == 0 ? "expense" : "income", "account", "big", "amount", days[i],
            "category", "QA", "note", "", "day", app.month + String.format("-%02d", i + 1)));
      app.calendarOpen = true;
      app.refresh();
      for (boolean english : new boolean[] {false, true})
        for (int skin = 0; skin < 3; skin++) {
          app.english = english;
          style(skin, false);
          frame("money-" + skin + english);
        }
      assertTrue(String.join("\n", faults), faults.isEmpty());
      if (!app.large()) get("+22.70");
    }
  }

  private int actionBottom(String label) {
    View v = get(label);
    assertSame(app.welcomeActions, v.getParent());
    int[] at = new int[2];
    v.getLocationOnScreen(at);
    return at[1] + v.getHeight();
  }

  @Test
  public void welcomeAcrossThemes() throws Exception {
    try (var controller = Robolectric.buildActivity(Main.class).setup()) {
      app = controller.get();
      idle();
      for (int skin = 0; skin < 3; skin++) {
        for (boolean dark : new boolean[]{false, true}) {
          style(skin, dark);
          app.go(Main.HOME, "", 0);
          idle();
          String key = "guide-" + skin + "-" + dark;
          frame(key + "-hello");
          int bottom = actionBottom("下一步");
          tap("下一步");
          frame(key + "-entry");
          assertEquals(bottom, actionBottom("下一步"));
          tap("下一步");
          frame(key + "-stats");
          assertEquals(bottom, actionBottom("下一步"));
          tap("下一步");
          frame(key + "-done");
          assertEquals(bottom, actionBottom("新建账本"));
          tap("新建账本");
          frame(key + "-setup");
          assertEquals(bottom, actionBottom("开始记账"));
        }
      }
      assertTrue(String.join("\n", faults), faults.isEmpty());
    }
  }

  @Test
  public void everyScreen() throws Exception {
    try (var controller = Robolectric.buildActivity(Main.class).setup()) {
      app = controller.get();
      idle();
      frame("welcome");
      tap("下一步");
      frame("welcome-entry");
      tap("下一步");
      frame("welcome-stats");
      tap("下一步");
      frame("welcome-done");
      tap("新建账本");
      frame("first-wallet");
      back();
      tap("先看看");
      frame("empty-home");
      tap("账户");
      frame("empty-wallets");
      back();
      fixture();
      for (int skin = 0; skin < 3; skin++) {
        style(skin, false);
        screens("" + skin);
        style(skin, true);
        frame(skin + "-dark-home");
      }
      assertTrue(String.join("\n", faults), faults.isEmpty());
      System.out.println("PASS 320dp, every screen in three themes: target size, edges and whole amounts");
    }
  }
}
