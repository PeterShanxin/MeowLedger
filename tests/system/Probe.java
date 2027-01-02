package paw;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.*;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** Drives the installed app on a disposable emulator with real touches and synthetic entries. */
public class Probe extends Instrumentation {
  Main app;
  String stage, folder;
  int shots;

  public void onCreate(Bundle p) {
    super.onCreate(p);
    stage = p.getString("stage", "test");
    folder = p.getString("folder", stage);
    start();
  }

  void log(String txt) {
    Bundle b = new Bundle();
    b.putString("line", txt);
    sendStatus(1, b);
  }

  void idle() throws Exception {
    for (int i = 0; i < 3; i++) {
      app.worker.submit(() -> {}).get(60, TimeUnit.SECONDS);
      runOnMainSync(() -> {});
    }
    waitForIdleSync();
  }

  View find(View parent, String key) {
    if (parent.getVisibility() != View.VISIBLE) return null;
    if (key.contentEquals(String.valueOf(parent.getContentDescription()))) return parent;
    if (parent instanceof TextView) {
      TextView tv = (TextView) parent;
      if (key.contentEquals(tv.getText()) || key.equals(String.valueOf(tv.getHint()))) return tv;
    }
    if (parent instanceof ViewGroup) {
      ViewGroup g = (ViewGroup) parent;
      for (int i = 0; i < g.getChildCount(); i++) {
        View v = find(g.getChildAt(i), key);
        if (v != null) return v;
      }
    }
    return null;
  }

  View top() {
    for (Dialog d : new Dialog[] {app.picker, app.dialog})
      if (d != null && d.isShowing()) return d.getWindow().getDecorView();
    return app.root;
  }

  View get(String key) {
    View v = find(top(), key);
    if (v == null) throw new AssertionError("missing " + key);
    return v;
  }

  Throwable error;

  void ui(Runnable action) throws Exception {
    error = null;
    runOnMainSync(
        () -> {
          try {
            action.run();
          } catch (Throwable t) {
            error = t;
          }
        });
    if (error != null) throw new Exception(error);
    idle();
  }

  void touch(float x, float y) throws Exception {
    // A sheet that is still arriving does not take touches yet.
    boolean[] ready = new boolean[1];
    for (int i = 0; i < 40 && !ready[0]; i++) {
      runOnMainSync(() -> ready[0] = top().hasWindowFocus());
      if (!ready[0]) SystemClock.sleep(100);
    }
    long at = SystemClock.uptimeMillis();
    for (int action : new int[] {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
      MotionEvent e = MotionEvent.obtain(at, SystemClock.uptimeMillis(), action, x, y, 0);
      e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
      if (!getUiAutomation().injectInputEvent(e, true)) throw new AssertionError("touch refused");
      e.recycle();
      SystemClock.sleep(40);
    }
    SystemClock.sleep(360);
    idle();
  }

  /** Scroll to a control, then touch the middle of the part a finger can reach. */
  void tap(String key) throws Exception {
    ui(() -> {
      View v = get(key);
      v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()), true);
    });
    Rect r = new Rect();
    int[] at = new int[2];
    ui(() -> {
      View v = get(key);
      if (top() == app.root && app.nav.shown() && inside(v, app.scroll)) {
        int[] spot = new int[2], bar = new int[2];
        v.getLocationOnScreen(spot);
        app.nav.add.getLocationOnScreen(bar);
        int over = spot[1] + v.getHeight() + app.dp(16) - bar[1];
        if (over > 0) app.scroll.scrollBy(0, over);
      }
    });
    // A keyboard on its way in or out moves the sheet, so wait until the control stays put.
    Rect before = new Rect();
    for (int still = 0, i = 0; still < 2 && i < 30; i++) {
      before.set(r);
      ui(() -> {
        View v = get(key);
        if (!v.getGlobalVisibleRect(r)) throw new AssertionError("out of reach " + key);
        v.getRootView().getLocationOnScreen(at);
      });
      still = before.equals(r) ? still + 1 : 0;
      SystemClock.sleep(120);
    }
    touch(r.exactCenterX() + at[0], r.exactCenterY() + at[1]);
  }

  static boolean inside(View v, View parent) {
    while (v != null && v != parent) v = v.getParent() instanceof View ? (View) v.getParent() : null;
    return v != null;
  }

  void keys(String digits) throws Exception {
    Rect r = new Rect();
    int[] at = new int[2];
    for (char c : digits.toCharArray()) {
      ui(() -> {
        View v = find(app.footer, "" + c);
        if (!v.getGlobalVisibleRect(r)) throw new AssertionError("key out of reach " + c);
        v.getRootView().getLocationOnScreen(at);
      });
      touch(r.exactCenterX() + at[0], r.exactCenterY() + at[1]);
    }
  }

  /** The label above a field may carry the same words, so look for the field itself. */
  EditText field(View v, String key) {
    if (v.getVisibility() != View.VISIBLE) return null;
    if (v instanceof EditText && (key.contentEquals(String.valueOf(v.getContentDescription()))
        || key.equals(String.valueOf(((EditText) v).getHint())))) return (EditText) v;
    if (v instanceof ViewGroup)
      for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
        EditText found = field(((ViewGroup) v).getChildAt(i), key);
        if (found != null) return found;
      }
    return null;
  }

  void fill(String k, String val) throws Exception {
    ui(() -> field(top(), k).setText(val));
  }

  void touchField(String key) throws Exception {
    Rect r = new Rect();
    int[] at = new int[2];
    ui(() -> {
      EditText v = field(top(), key);
      v.getGlobalVisibleRect(r);
      v.getRootView().getLocationOnScreen(at);
    });
    touch(r.exactCenterX() + at[0], r.exactCenterY() + at[1]);
    SystemClock.sleep(1200);
  }

  /** Where the keyboard starts, or the screen height without one. */
  int keyboardTop() {
    android.accessibilityservice.AccessibilityServiceInfo info = getUiAutomation().getServiceInfo();
    info.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
    getUiAutomation().setServiceInfo(info);
    for (int i = 0; i < 20; i++) {
      for (android.view.accessibility.AccessibilityWindowInfo w : getUiAutomation().getWindows())
        if (w.getType() == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
          Rect r = new Rect();
          w.getBoundsInScreen(r);
          if (r.height() > 300) return r.top;
        }
      SystemClock.sleep(250);
    }
    throw new AssertionError("no keyboard");
  }

  void aboveKeyboard(String key) throws Exception {
    int line = keyboardTop();
    int[] box = new int[2];
    ui(() -> {
      get(key).getLocationOnScreen(box);
      box[0] = box[1] + get(key).getHeight();
    });
    log("keyboard from " + line + ", " + key + " ends " + box[0]);
    check(box[0] <= line, key + " stays above the keyboard");
  }

  void back() throws Exception {
    sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
    SystemClock.sleep(400);
    idle();
  }

  void check(boolean ok, String s) {
    if (!ok) throw new AssertionError(s);
    log("PASS " + s);
  }

  // ---- What the screen really shows

  Bitmap screen() {
    SystemClock.sleep(500);
    return getUiAutomation().takeScreenshot();
  }

  void shot(String name) throws Exception {
    Bitmap b = screen();
    if (b == null) throw new AssertionError("no screenshot of " + name);
    File dir = new File(getTargetContext().getFilesDir(), "shots/" + folder);
    dir.mkdirs();
    try (OutputStream out = new FileOutputStream(new File(dir, String.format(Locale.ROOT, "%02d-%s.png", ++shots, name)))) {
      b.compress(Bitmap.CompressFormat.PNG, 100, out);
    }
  }

  /** Share of pixels that are pure black. A protected window comes back black or not at all. */
  double black() {
    Bitmap b = screen();
    if (b == null) return 1;
    b = b.copy(Bitmap.Config.ARGB_8888, false);
    int n = 0, all = 0;
    for (int y = b.getHeight() * 3 / 5; y < b.getHeight(); y += 7)
      for (int x = 0; x < b.getWidth(); x += 7) {
        all++;
        if ((b.getPixel(x, y) & 0xffffff) == 0) n++;
      }
    return n / (double) all;
  }

  /** Every control a screen reader can land on says what it is. */
  void named(String where) throws Exception {
    List<String> silent = new ArrayList<>();
    AccessibilityNodeInfo root = null;
    for (int i = 0; i < 50 && root == null; i++) {
      root = getUiAutomation().getRootInActiveWindow();
      if (root == null) SystemClock.sleep(200);
    }
    if (root == null) throw new AssertionError("no accessibility tree for " + where);
    walk(root, silent);
    check(silent.isEmpty(), where + " controls all have names " + silent);
  }

  String words(AccessibilityNodeInfo n) {
    String t = "" + (n.getContentDescription() == null ? "" : n.getContentDescription()) + (n.getText() == null ? "" : n.getText())
        + (Build.VERSION.SDK_INT >= 26 && n.getHintText() != null ? n.getHintText() : "");
    for (int i = 0; i < n.getChildCount(); i++) if (n.getChild(i) != null) t += words(n.getChild(i));
    return t;
  }

  void walk(AccessibilityNodeInfo n, List<String> silent) {
    if (n.isClickable() && n.isVisibleToUser() && words(n).trim().isEmpty()) {
      Rect r = new Rect();
      n.getBoundsInScreen(r);
      silent.add(n.getClassName() + r.toShortString());
    }
    for (int i = 0; i < n.getChildCount(); i++) if (n.getChild(i) != null) walk(n.getChild(i), silent);
  }

  /** The bar floats above the system area, and the page paints behind it. */
  void edges(String where) throws Exception {
    int[] box = new int[6];
    ui(() -> {
      int[] at = new int[2];
      app.nav.add.getLocationOnScreen(at);
      box[0] = at[1] + app.nav.add.getHeight();
      box[1] = app.root.getHeight();
      box[2] = app.insetBottom;
      box[3] = app.insetTop;
      app.head.getLocationOnScreen(at);
      box[4] = at[1];
      Point p = new Point();
      app.getWindowManager().getDefaultDisplay().getRealSize(p);
      box[5] = p.y;
    });
    log("edges " + where + " screen " + box[5] + " page " + box[1] + " top inset " + box[3] + " bottom inset " + box[2] + " button ends " + box[0]);
    check(box[1] == box[5], where + " page reaches the bottom edge");
    check(box[4] == 0 && box[3] > 0, where + " page reaches the top edge");
    if (Build.VERSION.SDK_INT < 29) {
      int id = app.getResources().getIdentifier("navigation_bar_height", "dimen", "android");
      check(box[2] >= app.getResources().getDimensionPixelSize(id), where + " knows the height of the buttons");
    }
    check(box[0] <= box[5] - box[2], where + " add button clears the system area");
    check(box[5] - box[2] - box[0] < app.dp(40), where + " no dead strip under the bar");
  }

  boolean containsReceipt(View view) {
    if (view instanceof ImageView)
      return ((ImageView) view).getDrawable() instanceof android.graphics.drawable.BitmapDrawable;
    if (view instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) view;
      for (int i = 0; i < group.getChildCount(); i++)
        if (containsReceipt(group.getChildAt(i))) return true;
    }
    return false;
  }

  void add(Object... fields) throws Exception {
    app.ledger.call("add", Main.json(fields));
  }

  /** A month of invented entries. Also runs against the previous release. */
  void seed() throws Exception {
    add("kind", "account", "id", "qa-a", "note", "日常钱包", "category", "SGD", "amount", "1280");
    add("kind", "account", "id", "qa-b", "note", "马币现金", "category", "MYR", "amount", "300");
    String month = java.time.YearMonth.now().toString();
    int today = java.time.LocalDate.now().getDayOfMonth();
    String[][] rows = {{"餐饮", "6.80", "燕麦拿铁"}, {"交通", "2.30", "地铁"}, {"购物", "36.90", "文具与手账"},
        {"餐饮", "12.50", "午间简餐"}, {"居家", "49.00", "客厅台灯"}, {"娱乐", "15.00", "电影"}, {"宠物", "42.50", "猫粮"},
        {"餐饮", "64.20", "和朋友吃饭"}, {"医疗", "28.00", ""}, {"通讯", "20.00", "话费"}, {"购物", "128.00", "跑鞋"}};
    for (int i = 0; i < rows.length; i++)
      add("kind", "expense", "id", "qa-" + i, "account", "qa-a", "amount", rows[i][1], "category", rows[i][0], "note", rows[i][2],
          "day", month + String.format(Locale.ROOT, "-%02d", Math.max(1, today - i)));
    add("kind", "income", "account", "qa-a", "amount", "2800", "category", "工资", "note", "");
    add("kind", "transfer", "account", "qa-a", "dest", "qa-b", "amount", "100", "received", "328", "category", "转账");
    add("kind", "budget", "amount", "900", "category", "SGD", "confirm", true);
  }

  static final String SPENT = "40520";

  /** How long a new process needs until the entries are on screen. An empty first frame does not count. */
  void content() throws Exception {
    long[] times = new long[2];
    ((Application) getTargetContext().getApplicationContext()).registerActivityLifecycleCallbacks(
        new Application.ActivityLifecycleCallbacks() {
          public void onActivityCreated(Activity a, Bundle b) {
            View decor = a.getWindow().getDecorView();
            decor.getViewTreeObserver().addOnDrawListener(() -> {
              if (times[1] == 0 && ((Main) a).data != null) times[1] = SystemClock.uptimeMillis();
            });
          }
          public void onActivityStarted(Activity a) {}
          public void onActivityResumed(Activity a) {}
          public void onActivityPaused(Activity a) {}
          public void onActivityStopped(Activity a) {}
          public void onActivitySaveInstanceState(Activity a, Bundle b) {}
          public void onActivityDestroyed(Activity a) {}
        });
    times[0] = SystemClock.uptimeMillis();
    getTargetContext().startActivity(new Intent(getTargetContext(), Main.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    for (int i = 0; i < 100 && times[1] == 0; i++) SystemClock.sleep(100);
    check(times[1] > 0, "the page appears");
    log("content " + (times[1] - times[0]));
  }

  void launch() throws Exception {
    Intent intent = new Intent(getTargetContext(), Main.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    app = (Main) startActivitySync(intent);
    idle();
    // The labels below are Chinese. A new install follows the emulator's own language first.
    if (stage.equals("first") || stage.equals("fill")) {
      boolean chinese = Locale.getDefault().getLanguage().equals("zh");
      check(app.english != chinese, "a new install follows the phone language");
      shot("phone-language");
      ui(() -> {
        app.prefs.edit().putBoolean("english", false).apply();
        app.readLanguage();
        app.draw();
      });
    }
  }

  // ---- Stages

  void first() throws Exception {
    check(app.list("accounts").isEmpty(), "isolated empty book");
    check(app.starting() && !app.nav.shown(), "a new install opens the welcome page");
    shot("welcome");
    named("welcome");
    tap("下一步");
    shot("welcome-entry");
    named("welcome-entry");
    SystemClock.sleep(3300); // Let the genuine tap/hold demonstration finish in the recorded tour.
    tap("下一步");
    shot("welcome-stats");
    named("welcome-stats");
    SystemClock.sleep(900);
    tap("下一步");
    shot("welcome-done");
    tap("新建账本");
    shot("first-wallet");
    tap("现金");
    // The system keyboard must leave the field and the button reachable.
    touchField("现在有多少");
    aboveKeyboard("开始记账");
    shot("first-wallet-keyboard");
    fill("现在有多少", "200");
    tap("开始记账");
    check(app.list("accounts").size() == 1, "first wallet");
    edges("home");
    shot("empty-home");
    tap("记一笔");
    keys("15.35");
    tap("交通");
    fill("备注", "MRT");
    shot("entry");
    named("entry");
    ui(() -> app.onActivityResult(11, Activity.RESULT_OK,
        new Intent().setData(Uri.parse("content://org.meow.fixture.photo/tiny"))));
    check(app.photo.length() > 30, "image URI read");
    tap("保存并再记一笔");
    keys("2.3");
    tap("餐饮");
    fill("备注", "Coffee");
    tap("保存");
    check(app.data.getString("spent").equals("1765"), "two consecutive expenses");
    tap("记一笔");
    tap("收入");
    keys("230");
    tap("保存");
    tap("Coffee");
    shot("detail");
    tap("退款");
    keys("1.1");
    tap("保存");
    check(app.data.getString("spent").equals("1655"), "linked refund");
    tap("MRT");
    tap("编辑");
    fill("备注", "MRT to work");
    tap("保存");
    check(app.data.getString("spent").equals("1655") && app.list("rows").size() == 4, "edit keeps the totals");
    tap("账户");
    tap("添加账户");
    fill("账户名称", "QA-Travel");
    ui(() -> ((TextView) get(app.currency)).setText(app.currency.equals("MYR") ? "SGD" : "MYR"));
    tap("添加");
    check(app.data.getJSONObject("totals").length() == 2, "second currency");
    tap("QA-Travel · " + app.currency);
    tap("转账");
    keys("10");
    touchField("到账金额");
    keys("32");
    shot("transfer");
    tap("保存");
    check(app.data.getString("income").equals("0") || app.data.getString("income").equals("23000"), "a transfer is not income");
  }

  void screens() throws Exception {
    edges("home");
    shot("home");
    named("home");
    tap(app.monthName(app.month) + "，日历");
    SystemClock.sleep(500);
    shot("calendar");
    named("calendar");
    back();
    check(!app.calendarOpen, "back closes the calendar");
    tap("搜索");
    tap("分类或备注");
    SystemClock.sleep(1500);
    shot("search-keyboard");
    aboveKeyboard("查看结果");
    back();
    if (app.dialog.isShowing()) back();
    tap("统计");
    edges("stats");
    shot("stats");
    named("stats");
    tap("账户");
    shot("wallets");
    tap("添加账户");
    shot("wallet-form");
    while (app.dialog.isShowing()) back();
    tap("明细");
    tap("设置");
    shot("settings");
    named("settings");
    tap("外观");
    shot("look");
    back();
    back();
    tap("每月账单");
    shot("bills-empty");
    back();
    tap("设置");
    tap("关于妙记");
    shot("about");
    back();
    back();
    check(app.page == Main.HOME, "back returns to the month");
  }

  void themes() throws Exception {
    for (int s = 0; s < 3; s++)
      for (int d = 0; d < 2; d++) {
        int skin = s;
        boolean dark = d == 1;
        ui(() -> {
          app.skin = skin;
          app.auto = false;
          app.dark = dark;
          app.go(Main.HOME, "", 0);
        });
        shot("theme-" + s + (dark ? "-dark" : "-light"));
      }
    ui(() -> {
      app.skin = 0;
      app.dark = false;
      app.auto = true;
      app.go(Main.HOME, "", 0);
    });
  }

  void protection() throws Exception {
    check(black() < .5, "an ordinary page can be captured");
    tap("记一笔");
    check(black() < .5, "an entry sheet can be captured");
    back();
    ui(() -> app.syncPanel(Main.json("enabled", false), true));
    check(black() > .9, "the page with a recovery key cannot be captured");
    ui(() -> app.dialog.dismiss());
    check(black() < .5, "capture works again after leaving it");
  }

  /** Turn the phone with a half-written entry open. */
  void rotate() throws Exception {
    tap("记一笔");
    keys("8.8");
    fill("备注", "draft");
    Main same = app;
    getUiAutomation().setRotation(UiAutomation.ROTATION_FREEZE_90);
    SystemClock.sleep(2500);
    idle();
    check(!same.isDestroyed(), "rotation keeps the same page");
    check(app.dialog.isShowing() && app.val((TextView) get("金额")).equals("8.8") && app.val((TextView) get("备注")).equals("draft"), "rotation keeps the draft");
    shot("landscape-entry");
    keys("8");
    check(app.val((TextView) get("金额")).equals("8.88"), "keys work in landscape");
    back();
    shot("landscape-home");
    tap("统计");
    shot("landscape-stats");
    getUiAutomation().setRotation(UiAutomation.ROTATION_FREEZE_0);
    SystemClock.sleep(2500);
    idle();
    back();
    edges("after rotation");
  }

  void restart() throws Exception {
    String[] orig = app.store.query("SELECT id,pic FROM records WHERE note=? ORDER BY rowid DESC", "MRT to work").get(0);
    check(orig[1].startsWith("data:image"), "receipt survives an edit and a restart");
    JSONObject item = app.ledger.call("detail", Main.json("id", orig[0]));
    ui(() -> app.detail(item));
    check(containsReceipt(top()), "receipt view after restart");
    ui(() -> app.dialog.dismiss());
    for (String fmt : new String[] {"csv", "json"}) {
      File out = new File(app.getCacheDir(), "qa." + fmt);
      ui(() -> {
        app.exportFormat = fmt;
        app.onActivityResult(12, Activity.RESULT_OK, new Intent().setData(Uri.fromFile(out)));
      });
      String data = new String(java.nio.file.Files.readAllBytes(out.toPath()), "UTF-8");
      check(data.contains("data:image") && data.contains("QA-"), fmt + " export including photo");
      Store fresh = new Store(new ContextWrapper(app) {
        public android.database.sqlite.SQLiteDatabase openOrCreateDatabase(
            String n, int m, android.database.sqlite.SQLiteDatabase.CursorFactory f) {
          return android.database.sqlite.SQLiteDatabase.create(null);
        }
      });
      Ledger restored = new Ledger(fresh);
      restored.call("import", Main.json("data", data, "confirm", true));
      JSONObject copy = restored.call("detail", Main.json("id", orig[0]));
      check(orig[1].equals(copy.getString("pic")), fmt + " fresh database restored exact bytes");
      fresh.db.close();
      check(app.ledger.call("import", Main.json("data", data, "confirm", true)).getInt("added") == 0, fmt + " idempotent import");
    }
  }

  void upgraded() throws Exception {
    check(!app.starting() && app.nav.shown(), "an update opens the book, not the welcome page");
    check(app.data.getString("spent").equals(SPENT), "spending is unchanged after the update");
    check(app.list("accounts").size() == 2, "wallets are unchanged after the update");
    check(app.data.getString("budget").equals("90000"), "budget is unchanged after the update");
    check(app.skin == 1 && app.dark && !app.auto, "theme choice is unchanged after the update");
    shot("upgraded");
    ui(() -> {
      app.skin = 0;
      app.dark = false;
      app.auto = true;
      app.go(Main.HOME, "", 0);
    });
  }

  /** Paced for a screen recording. */
  void tour() throws Exception {
    SystemClock.sleep(900);
    tap("统计");
    SystemClock.sleep(700);
    tap("账户");
    SystemClock.sleep(700);
    tap("明细");
    SystemClock.sleep(500);
    tap(app.monthName(app.month) + "，日历");
    SystemClock.sleep(900);
    back();
    tap("记一笔");
    SystemClock.sleep(400);
    keys("6.8");
    tap("餐饮");
    tap("保存");
    SystemClock.sleep(1800);
    tap("设置");
    SystemClock.sleep(600);
    tap("外观");
    SystemClock.sleep(900);
    back();
    back();
    SystemClock.sleep(900);
  }

  public void onStart() {
    try {
      if (!Build.HARDWARE.contains("ranchu") && !Build.HARDWARE.contains("goldfish"))
        throw new AssertionError("Disposable Android emulator required");
      if (stage.equals("content")) content();
      else launch();
      switch (stage) {
        case "content": break;
        case "seed":
          seed();
          getTargetContext().getSharedPreferences("ui", 0).edit().putInt("skin", 1).putBoolean("dark", true).commit();
          break;
        case "upgraded": upgraded(); break;
        case "first": first(); break;
        case "restart": restart(); break;
        case "fill": seed(); break;
        case "screens": screens(); break;
        case "themes": themes(); break;
        case "protection": protection(); break;
        case "rotate":
          try { rotate(); }
          finally {
            getUiAutomation().setRotation(UiAutomation.ROTATION_FREEZE_0);
            SystemClock.sleep(1500);
          }
          break;
        case "tour": tour(); break;
        default: throw new AssertionError("unknown stage " + stage);
      }
      log("DONE " + stage);
      finish(Activity.RESULT_OK, new Bundle());
    } catch (Throwable e) {
      log("FAIL " + android.util.Log.getStackTraceString(e));
      try { if (app != null) shot("failed"); } catch (Throwable ignored) { }
      finish(Activity.RESULT_CANCELED, new Bundle());
    }
  }
}
