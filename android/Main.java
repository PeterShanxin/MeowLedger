package paw;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import org.json.*;

/** Owns the ledger, theme tokens and shared controls. Each screen lives in its own class. */
public class Main extends Activity {
  static final int HOME = 0, CHARTS = 1, WALLETS = 3, SETTINGS = 4;
  final ExecutorService worker = Executors.newSingleThreadExecutor();
  final ExecutorService syncWorker = Executors.newSingleThreadExecutor();
  volatile Sync sync;
  DeviceKey device;
  Dialog syncDialog;
  String cursor="";
  boolean visible;

  Store store;
  Ledger ledger;
  SharedPreferences prefs;
  FrameLayout root, stage;
  private View foot;
  LinearLayout main, head, welcomeActions;
  ScrollView scroll;
  final NavBar nav = new NavBar(this);
  Dialog dialog, picker;
  Entry form;
  int bg, ink, paper, muted, accent, hero, heroInk, heroMuted, danger, page, offset, skin, serial;
  boolean dark, auto, saving, loadingPhoto, calendarOpen, syncing, more;
  int face, line, soft;
  // Screen insets. Backgrounds reach the edge, controls stay inside.
  int insetLeft, insetTop, insetRight, insetBottom, keyboard;
  String pane = "", fresh = "", drawn = "";
  // 1 deeper, -1 back, 2 sideways. Used once by the next draw.
  int motion;
  long closedAt;
  Map<String, List<String>> usual;
  boolean english;
  String u(String zh, String en) { return english ? en : zh; }

  String statusText(String message) {
    if("请先撤销关联退款".equals(message)) message="请先删除它的退款";
    if(!english || message==null) return message;
    switch(message){
      case "已解锁 · 本次尚未核对": return "Unlocked, awaiting check";
      case "未启用 · 仅本机": return "Local only";
      case "本机有新记录": return "New local entries";
      case "已锁定": return "Locked";
      case "上次核对完成": return "Last check complete";
      case "本批完成 · 仍需继续核对": return "Batch complete. Continue syncing.";
      case "连接中断 · 记录已保留": return "Offline. Entries kept.";
      case "授权失败 · 请核对设备权限和恢复密钥": return "Access denied. Check device access and recovery key.";
      case "已有账本不能直接合并 · 请使用空账本": return "Cannot merge existing ledgers. Use an empty ledger.";
      case "验证失败 · 请检查服务地址、密钥和历史": return "Verification failed. Check the server, key and history.";
      case "请检查服务地址和两项 64 位凭据": return "Check server and both 64-character credentials.";
      case "冲突暂停 · 先分别导出两端备份": return "Conflict. Back up both ledgers before continuing.";
      case "容量不足 · 保留本机数据并导出备份": return "Storage full. Keep the local ledger and export a backup.";
      case "请求过多 · 请稍后重试": return "Too many requests. Retry later.";
      case "未完成 · 请检查服务后重试": return "Check the server and retry.";
      case "请输入金额，最多两位小数": return "Enter an amount with up to two decimal places.";
      case "请填写跨币转账的实际到账金额": return "Enter the amount received in the destination currency.";
      case "账户名重复": return "Wallet name already exists.";
      case "请填写账户名称": return "Enter a wallet name (up to 30 characters).";
      case "请填写分类": return "Enter a category.";
      case "请先删除它的退款": return "Delete its refund first.";
      case "金额必须大于零": return "Amount must be positive.";
      case "退款超过剩余可退金额": return "Refund exceeds the remaining amount.";
      case "请填写账户名称和支持的币种": return "Enter a wallet name and a supported currency.";
      case "检查转入账户和金额，同币种须相等": return "Check the destination and amounts. Same-currency amounts must match.";
      case "退款需关联原支出，且日期不能早于原单": return "Choose the original expense and a refund date on or after it.";
      case "日期无效": return "Invalid date.";
      case "校验失败，文件可能损坏": return "Verification failed. File may be damaged.";
      default: return message;
    }
  }

  String[] faces;
  String[] styles;

  void readLanguage(){
    english=prefs.getBoolean("english",false);
    faces = new String[] {u("跟随主题", "Theme"), u("黑体", "Sans"), u("宋体", "Serif"), u("等宽", "Mono")};
    styles = new String[] {u("经典", "Classic"), u("妙绘", "Sketch"), u("极简", "Minimal")};
    labels = new String[] {u("全部", "All"), u("支出", "Expense"), u("收入", "Income"), u("转账", "Transfer"), u("退款", "Refund"), u("账户", "Wallets"), u("预算", "Budget"), u("每月账单", "Monthly bill"), u("删除", "Delete"), u("账户改名", "Wallet renamed")};
  }

  int family() {
    return face != 0 ? face : (skin == 2 ? 3 : 1);
  }

  Typeface journal;
  // Sketch headings use the bundled OFL subset when it holds every character.
  // User content always uses the full system faces. tests/check_titles.py compares the lists.
  static final String TITLES = "妙记支出收入转账退款明细统计户设置外观主题字体每月单数据关于语言同步添加编辑删除先建一个本预算导备份变更录选择日期今昨天分类筛币种型正在检查未匹配表格列览的新私人自服务解锁对恢复双向清凭闭年周总共还没有开始吧与、·0123456789.,+−-这笔定义机停用校验通过模板无码手二三四五六资产 ";

  Typeface journalFace() {
    if (journal == null) {
      try { journal = Typeface.createFromAsset(getAssets(), "journal.ttf"); }
      catch (RuntimeException missing) { journal = Typeface.SANS_SERIF; }
    }
    return journal;
  }

  boolean handwritten(CharSequence t) {
    if (skin != 1 || face != 0 || english) return false;
    for (int i = 0; i < t.length(); i++) if (TITLES.indexOf(t.charAt(i)) < 0) return false;
    return t.length() > 0;
  }

  private static final String[] FAMILIES = {"", "sans-serif", "serif", "monospace"};

  void headline(TextView v, int size) {
    v.setTextSize(english && skin == 2 ? size - 2 : size);
    if (handwritten(v.getText())) {
      v.setTypeface(journalFace());
      v.setTextSize(size + 3);
      v.setLetterSpacing(.03f);
    } else {
      v.setTypeface(type(true));
      v.setLetterSpacing(skin == 2 ? .02f : 0);
    }
  }

  Typeface type(boolean bold) { return typeface(family(), bold); }

  static Typeface typeface(int family, boolean bold) {
    return Typeface.create(FAMILIES[family], bold ? Typeface.BOLD : Typeface.NORMAL);
  }

  int palette(String light, String night) {
    return color(dark ? night : light);
  }

  View rule(LinearLayout parent, int c, int thickness) {
    View track = new View(this);
    track.setBackgroundColor(c);
    parent.addView(track, -1, Math.max(1, dp(thickness)));
    return track;
  }

  PocketArt icon(int k, int size, int color) {
    PocketArt a = new PocketArt(k, dark, color);
    a.setBounds(0, 0, dp(size), dp(size));
    return a;
  }

  /** Sketch has its own birds. The other themes show the app mark in their own ink. */
  void illustration(LinearLayout p, int index, int width) {
    ImageView img = new ImageView(this);
    int high = skin == 1 ? width * 5 / 6 : width * 3 / 5;
    img.setImageDrawable(skin == 1 ? new PocketArt(index, dark, ink) : mark(false));
    img.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(width), dp(high));
    lp.gravity = Gravity.CENTER;
    p.addView(img, lp);
  }

  Look.Mark mark(boolean tiled) {
    if (tiled) return new Look.Mark(color("0b5a4b"), color("fffaf0"), color("f2b94b"), 30);
    return skin == 2
        ? new Look.Mark(bg, ink, line, 0)
        : new Look.Mark(bg, palette("0b5a4b", "93e0c6"), palette("f2b94b", "d69742"), 0);
  }

  static final java.util.regex.Pattern MONEY =
      java.util.regex.Pattern.compile(".*[0-9]\\.[0-9][0-9].*");

  void moneyType(TextView v, boolean bold) {
    v.setTypeface(type(bold));
    v.setFontFeatureSettings("'tnum' 1, 'lnum' 1");
    v.setLetterSpacing(0);
  }

  boolean large() {
    return getResources().getConfiguration().fontScale >= 1.45f;
  }

  void moneyLine(TextView v) {
    v.setMaxLines(1);
    v.setAutoSizeTextTypeUniformWithConfiguration(
        10,
        Math.max(11, (int) (v.getTextSize() / getResources().getDisplayMetrics().scaledDensity)),
        1,
        android.util.TypedValue.COMPLEX_UNIT_SP);
    v.setFontFeatureSettings("'tnum' 1, 'lnum' 1");
  }

  String currency, query = "", filter = "", accountFilter = "";
  LocalDate anchor = LocalDate.now();
  String range = "month", selectedDay = "";
  boolean byIncome;
  YearMonth month = YearMonth.now();
  JSONObject data;
  final String[] currencies = "SGD MYR CNY USD EUR GBP HKD AUD CAD NZD THB".split(" ");
  final String[] kinds = {
    "", "expense", "income", "transfer", "refund", "account", "budget", "rule", "void", "rename"
  };
  String[] labels;
  String photo = "";
  TextView photoBtn;
  String exportFormat;

  String label(String k) {
    int i = Arrays.asList(kinds).indexOf(k);
    return i < 0 ? k : labels[i];
  }

  static JSONObject json(Object... args) {
    JSONObject p = new JSONObject();
    try {
      for (int i = 0; i < args.length; i += 2) p.put((String) args[i], args[i + 1]);
    } catch (JSONException e) {
      throw new IllegalArgumentException(e);
    }
    return p;
  }

  static String s(JSONObject r, String k) {
    return r.optString(k, "");
  }

  static long minor(JSONObject row, String key) {
    // Android JSONObject.optLong can round string values through double.
    return Long.parseLong(row.optString(key, "0"));
  }

  /** Editable form of an amount, without grouping. */
  static String cash(JSONObject r, String k) {
    return Ledger.money(minor(r,k));
  }

  /** Display form: grouped thousands and a real minus sign. */
  static String grouped(long value) {
    String plain = Ledger.money(value);
    boolean minus = plain.startsWith("-");
    if (minus) plain = plain.substring(1);
    int dot = plain.indexOf('.');
    StringBuilder out = new StringBuilder(plain);
    for (int i = dot - 3; i > 0; i -= 3) out.insert(i, ',');
    return (minus ? "−" : "") + out;
  }

  static String grouped(JSONObject r, String k) { return grouped(minor(r, k)); }

  void show(String t) {
    Toast.makeText(this, t, Toast.LENGTH_SHORT).show();
  }

  void async(Callable<JSONObject> work, Consumer<JSONObject> cb) {
    worker.execute(
        () -> {
          try {
            JSONObject result = work.call();
            runOnUiThread(
                () -> {
                  if (!isDestroyed() && !isFinishing()) cb.accept(result);
                });
          } catch (Exception e) {
            runOnUiThread(
                () -> {
                  saving = false;
                  if (loadingPhoto) {
                    loadingPhoto = false;
                    if (photoBtn != null) photoBtn.setText(u("图片", "Image"));
                  }
                  if (!isDestroyed()) show(statusText(e.getMessage()));
                });
          }
        });
  }

  void api(String op, JSONObject p, Consumer<JSONObject> cb) {
    async(() -> ledger.call(op, p), cb);
  }

  @Override
  public void onCreate(Bundle saved) {
    super.onCreate(saved);
    prefs = getSharedPreferences("ui", MODE_PRIVATE);
    // Only a new install follows the phone. An existing book keeps the look it had.
    if (!getDatabasePath("meow.db").exists() && prefs.getAll().isEmpty())
      prefs.edit().putBoolean("auto", true).putString("currency", Wallets.localCurrency())
          .putBoolean("english", !Locale.getDefault().getLanguage().equals("zh")).apply();
    readLanguage();
    skin = prefs.getInt("skin", 0);
    face = prefs.getInt("face", 0);
    auto = prefs.getBoolean("auto", false);
    dark = prefs.getBoolean("dark", false);
    currency = prefs.getString("currency", "SGD");
    root = new FrameLayout(this);
    stage = new FrameLayout(this);
    root.addView(stage, -1, -1);
    foot = new View(this);
    root.addView(foot, new FrameLayout.LayoutParams(-1, 0, Gravity.BOTTOM));
    nav.attach(root);
    edgeToEdge(getWindow());
    root.setOnApplyWindowInsetsListener(
        (v, i) -> {
          insetLeft = side(i, true);
          insetTop = i.getSystemWindowInsetTop();
          insetRight = side(i, false);
          // A sheet may bring up the keyboard. The bar behind it stays where it is.
          // Before Android 11 the keyboard is part of the same number, and far taller than any bar.
          int below = i.getSystemWindowInsetBottom();
          if (Build.VERSION.SDK_INT >= 30) insetBottom = i.getInsets(WindowInsets.Type.systemBars()).bottom;
          else if (below < dp(120)) insetBottom = below;
          keyboard = Math.max(0, below - insetBottom);
          fit();
          return i;
        });
    setContentView(root);
    theme();
    async(
        () -> {
          store = new Store(getApplicationContext());
          ledger = new Ledger(store);
          device=new DeviceKey(getApplicationContext());
          Sync created=new Sync(ledger);
          created.auto.changed=status->{
            runOnUiThread(()->{
              if(isDestroyed() || isFinishing() || !visible) return;
              if(syncDialog!=null && syncDialog==dialog && dialog.isShowing()) syncPanel(status,false);
              if(!cursor.equals(s(status,"n"))) {
                cursor=s(status,"n");
                usual=null;
                refresh();
              }
              if(!status.optBoolean("running") && status.optBoolean("automatic"))
                show(statusText(s(status,"message")));
              if("denied".equals(s(status,"state"))) show(u("授权失败，请重新配对", "Access denied. Pair again."));
            });
          };
          created.revoked=()->{
            try { if(device.present()) device.forget(); }
            catch(Exception e) { runOnUiThread(()->show(u("无法清除本机密钥，请重试锁定", "Could not clear the key. Lock again."))); }
          };
          if(device.present()) {
            try { created.restore(device.read()); }
            catch(Exception e) { created.revoked.run(); }
          }
          sync=created;
          return json();
        },
        p -> {
          if(visible) sync.auto.foreground(Integer.MAX_VALUE);
          refresh();
        });
  }

  static void edgeToEdge(Window w) {
    w.setStatusBarColor(Color.TRANSPARENT);
    w.setNavigationBarColor(Color.TRANSPARENT);
    if (Build.VERSION.SDK_INT >= 28) {
      // Draw beside the camera too. Controls keep clear of it through side().
      WindowManager.LayoutParams lp = w.getAttributes();
      lp.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
          ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
          : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
      w.setAttributes(lp);
    }
    if (Build.VERSION.SDK_INT >= 29) w.setNavigationBarContrastEnforced(false);
    if (Build.VERSION.SDK_INT >= 30) w.setDecorFitsSystemWindows(false);
    else w.getDecorView().setSystemUiVisibility(w.getDecorView().getSystemUiVisibility()
        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
  }

  /** System bar or camera cutout, whichever reaches further in from that edge. */
  static int side(WindowInsets i, boolean left) {
    int bar = left ? i.getSystemWindowInsetLeft() : i.getSystemWindowInsetRight();
    if (Build.VERSION.SDK_INT < 28 || i.getDisplayCutout() == null) return bar;
    return Math.max(bar, left ? i.getDisplayCutout().getSafeInsetLeft() : i.getDisplayCutout().getSafeInsetRight());
  }

  /** Rotation, night mode and resizing redraw in place, so an open form keeps its draft. */
  @Override public void onConfigurationChanged(Configuration next) {
    super.onConfigurationChanged(next);
    if (data != null) draw();
    else theme();
    if (form == null || !dialog.isShowing()) return;
    if (picker != null) picker.dismiss();
    form.again();
  }

  /** A phone held sideways, or a short split window. */
  boolean shallow() {
    Configuration c = getResources().getConfiguration();
    return c.screenHeightDp < 480 && c.screenWidthDp >= 560;
  }

  @Override
  public void onBackPressed() {
    if (data == null) super.onBackPressed();
    else if (page == SETTINGS) go(pane.isEmpty() || pane.equals("bills") ? HOME : SETTINGS, "", -1);
    else if (starting()) {
      if (pane.isEmpty()) super.onBackPressed();
      else go(HOME, pane.equals("first") ? "guideDone" : pane.equals("guideDone") ? "guide3" : pane.equals("guide3") ? "guide2" : "", -1);
    } else if (page == HOME && calendarOpen) { calendarOpen = false; draw(); }
    else if (page == HOME && filtered()) clearFilters();
    else if (page != HOME) go(HOME, "", 2);
    else super.onBackPressed();
  }

  boolean filtered() {
    return !(query + filter + accountFilter + selectedDay).isEmpty();
  }

  void clearFilters() {
    query = filter = accountFilter = selectedDay = "";
    offset = 0;
    refresh();
  }

  @Override protected void onResume() {
    super.onResume();
    visible=true;
    if(sync!=null) sync.auto.foreground(Integer.MAX_VALUE);
  }

  @Override protected void onPause() {
    visible=false;
    if(sync!=null) sync.auto.foreground(0);
    super.onPause();
  }

  @Override
  protected void onDestroy() {
    if (picker != null) picker.dismiss();
    if (dialog != null) dialog.dismiss();
    if(sync!=null) sync.auto.close();
    syncWorker.shutdownNow();
    worker.execute(
        () -> {
          if (store != null) {
            synchronized (ledger == null ? store : ledger) { store.db.close(); }
          }
        });
    worker.shutdown();
    super.onDestroy();
  }

  int dp(int v) {
    return Math.round(getResources().getDisplayMetrics().density * v);
  }

  int color(String hex) {
    return Color.parseColor("#" + hex);
  }

  void theme() {
    Configuration now = getResources().getConfiguration();
    if (auto) dark = (now.uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    if (skin == 0) {
      bg = palette("f1f6f4", "0e1918");
      paper = palette("ffffff", "192b28");
      ink = palette("112e29", "eef9f5");
      muted = palette("50645e", "aec5bd");
      accent = palette("086756", "93e0c6");
      hero = palette("095546", "134e43");
      soft = palette("def1e9", "25443c");
      line = palette("dde8e3", "2b433d");
    } else if (skin == 1) {
      bg = palette("fff6e3", "16263b");
      paper = palette("fffdf5", "21354e");
      ink = palette("362a28", "fff1d8");
      muted = palette("70594f", "d8c9b1");
      accent = palette("994328", "ffd08b");
      hero = paper;
      soft = palette("f6e2be", "394966");
      line = palette("d9bb8c", "536783");
    } else {
      bg = palette("fafafa", "101010");
      paper = bg;
      ink = palette("161616", "f6f6f6");
      muted = palette("545454", "bdbdbd");
      accent = ink;
      hero = bg;
      soft = palette("eaeaea", "292929");
      line = palette("d0d0d0", "3c3c3c");
    }
    getWindow().setBackgroundDrawable(new ColorDrawable(bg));
    danger = palette("a83227", "ffb4a8");
    heroInk = skin == 0 ? Color.WHITE : ink;
    heroMuted = skin == 0 ? color("c9e6dd") : muted;
    root.setBackgroundColor(bg);
    foot.setBackgroundColor(bg & 0xffffff | 0xf0000000);
    bars(getWindow());
    // Layout and ledger refreshes do not change appearance.
    if (prefs.getBoolean("auto", false) == auto && prefs.getBoolean("dark", false) == dark
        && prefs.getInt("skin", 0) == skin && prefs.getInt("face", 0) == face
        && currency.equals(prefs.getString("currency", "SGD"))) return;
    prefs
        .edit()
        .putBoolean("auto", auto)
        .putBoolean("dark", dark)
        .putInt("skin", skin)
        .putInt("face", face)
        .putString("currency", currency)
        .apply();
  }

  /** Dark system icons on a light theme, light ones on a dark theme. */
  void bars(Window w) {
    View decor = w.getDecorView();
    int light = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
    int flags = decor.getSystemUiVisibility();
    decor.setSystemUiVisibility(dark ? flags & ~light : flags | light);
  }

  int gutter() {
    int wide = getResources().getConfiguration().screenWidthDp;
    return dp(Math.max(skin == 0 ? 16 : 20, (wide - 600) / 2));
  }

  /** Apply the measured insets to the page and the bar that are on screen now. */
  void fit() {
    if (head == null) return;
    int side = gutter();
    head.setPadding(side + insetLeft, insetTop + dp(4), side - dp(8) + insetRight, 0);
    boolean bar = nav.shown();
    main.setPadding(side + insetLeft, dp(4), side + insetRight,
        welcomeActions != null ? dp(12) : insetBottom + (bar ? dp(104) : keyboard + dp(28)));
    if (welcomeActions != null) welcomeActions.setPadding(side + insetLeft, dp(6),
        side + insetRight, insetBottom + keyboard + dp(12));
    nav.fit(insetLeft, insetRight, insetBottom);
    // Three system buttons are hard to read over moving text. A gesture line is not.
    foot.getLayoutParams().height = insetBottom < dp(32) ? 0 : insetBottom;
    foot.requestLayout();
  }

  LinearLayout box(LinearLayout parent, boolean horizontal) {
    LinearLayout v = new LinearLayout(this);
    v.setOrientation(horizontal ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
    if (horizontal) v.setGravity(Gravity.CENTER_VERTICAL);
    if (parent != null) parent.addView(v, new LinearLayout.LayoutParams(-1, -2));
    return v;
  }

  void gap(LinearLayout p, int height) {
    p.addView(new View(this), 1, dp(height));
  }

  /** Control and card corners. Minimal has none. */
  float corner(boolean control) {
    return skin == 2 ? 0 : dp(control ? skin == 1 ? 26 : 16 : skin == 1 ? 18 : 22);
  }

  Look.Surface surface(int c, boolean control, boolean edged) {
    int width = !edged || skin == 0 ? 0 : skin == 1 ? Math.max(2, dp(1) + dp(1) / 2) : Math.max(1, dp(1));
    return new Look.Surface(c, corner(control), edged ? line : Color.TRANSPARENT, width, skin == 1);
  }

  void touch(View v, int c, boolean control, boolean edged, boolean sink) {
    Look.touch(v, surface(c, control, edged), corner(control), ink, sink);
    v.setFocusable(true);
  }

  void pad(View v, int h, int y) {
    v.setPadding(dp(h), dp(y), dp(h), dp(y));
  }

  LinearLayout card(LinearLayout p, int c) {
    LinearLayout b = box(p, false);
    if (skin == 2) pad(b, 0, 2);
    else {
      b.setBackground(surface(c, false, true));
      pad(b, 16, 8);
    }
    ((LinearLayout.LayoutParams) b.getLayoutParams()).setMargins(0, dp(4), 0, dp(12));
    return b;
  }

  TextView text(LinearLayout p, String t, int size, int c, boolean bold) {
    TextView v = new TextView(this);
    v.setText(t);
    v.setTextSize(size);
    v.setTextColor(c);
    pad(v, 0, 3);
    v.setTypeface(type(bold));
    if (size <= 17) v.setLineSpacing(0, 1.12f);
    if (MONEY.matcher(t).matches()) moneyType(v, bold);
    p.addView(
        v,
        new LinearLayout.LayoutParams(p.getOrientation() == LinearLayout.HORIZONTAL ? -2 : -1, -2));
    return v;
  }

  void expand(View v) {
    LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
    lp.weight = 1;
    lp.width = 0;
  }

  TextView btn(LinearLayout p, String t, boolean primary, Runnable fn) {
    TextView v = text(p, t, 16, primary ? paper : skin == 2 ? ink : accent, true);
    v.setTypeface(type(true));
    v.setGravity(Gravity.CENTER);
    v.setMinHeight(dp(50));
    pad(v, 12, 9);
    touch(v, primary ? accent : skin == 2 ? bg : soft, true, !primary && skin == 2, true);
    v.setOnClickListener(x -> fn.run());
    v.setSelected(primary);
    ((LinearLayout.LayoutParams) v.getLayoutParams()).setMargins(dp(3), dp(5), dp(3), dp(5));
    if (p.getOrientation() == LinearLayout.HORIZONTAL) expand(v);
    if (large()) {
      v.setTextSize(14);
      pad(v, 4, 8);
    }
    return v;
  }

  /** Words alone, for the quiet choice beside a button. */
  TextView link(LinearLayout p, String t, Runnable fn) {
    TextView v = text(p, t, 15, skin == 2 ? ink : accent, true);
    v.setTypeface(type(true));
    v.setGravity(Gravity.CENTER);
    v.setMinHeight(dp(48));
    pad(v, 10, 8);
    touch(v, Color.TRANSPARENT, true, false, false);
    v.setOnClickListener(x -> fn.run());
    return v;
  }

  ImageView iconButton(LinearLayout p, int key, String name, Runnable fn) {
    ImageView v = new ImageView(this);
    v.setImageDrawable(icon(key, 24, ink));
    v.setScaleType(ImageView.ScaleType.FIT_CENTER);
    pad(v, 12, 12);
    v.setContentDescription(name);
    Look.touch(v, null, skin == 2 ? 0 : dp(24), ink, false);
    v.setFocusable(true);
    v.setOnClickListener(x -> fn.run());
    p.addView(v, new LinearLayout.LayoutParams(dp(48), dp(48)));
    return v;
  }

  ImageView badge(LinearLayout p, int key, int size, int fill, int tint) {
    ImageView v = new ImageView(this);
    v.setImageDrawable(icon(key, size, tint));
    int inner = dp(size) * (skin == 2 ? 2 : 24) / 100;
    v.setPadding(inner, inner, inner, inner);
    if (skin != 2) v.setBackground(new Look.Surface(fill, dp(skin == 1 ? size / 2 : size * 2 / 5), 0, 0, skin == 1));
    v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(size), dp(size));
    lp.rightMargin = dp(12);
    p.addView(v, lp);
    return v;
  }

  /** A row that opens something. Rows in one card share hairlines. */
  LinearLayout item(LinearLayout group, int key, String name, String value, Runnable fn) {
    return item(group, key, name, value, fn, false);
  }

  LinearLayout item(LinearLayout group, int key, String name, String value, Runnable fn, boolean fullCard) {
    if (group.getChildCount() > 0) {
      View track = rule(group, line, 0);
      if (skin != 2) ((LinearLayout.LayoutParams) track.getLayoutParams()).leftMargin = dp(key > 0 ? 50 : 0);
    }
    LinearLayout row = box(group, true);
    row.setMinimumHeight(dp(58));
    pad(row, fullCard && skin != 2 ? 14 : 0, fullCard ? 11 : 7);
    if (key > 0) badge(row, key, skin == 2 ? 24 : 38, soft, accent);
    // At large text sizes a long value goes under its name instead of squeezing it.
    boolean stacked = large() && name.length() + value.length() > 9;
    LinearLayout words = stacked ? box(row, false) : row;
    if (stacked) expand(words);
    TextView label = text(words, name, 16, ink, false);
    if (!stacked) expand(label);
    if (!value.isEmpty()) {
      TextView end = text(words, value, 15, muted, false);
      if (!stacked) end.setGravity(Gravity.END);
      end.setMaxLines(2);
    }
    ImageView arrow = new ImageView(this);
    arrow.setImageDrawable(icon(Look.RIGHT, 18, muted));
    arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    row.addView(arrow, dp(22), dp(18));
    if (fullCard && skin != 2) {
      // The painted surface and its pressed state belong to the same view.
      Look.touch(row, surface(paper, false, true), corner(false), ink, false);
    } else Look.touch(row, null, fullCard ? corner(false) : corner(false) / 2, ink, false);
    row.setFocusable(true);
    row.setOnClickListener(v -> fn.run());
    return row;
  }

  /** One choice out of two to four, on a shared track. */
  LinearLayout segment(LinearLayout p, String[] names, int selected, IntConsumer pick) {
    LinearLayout track = box(p, true);
    track.setBackground(surface(skin == 2 ? bg : soft, true, skin == 2));
    pad(track, skin == 2 ? 0 : 4, skin == 2 ? 0 : 4);
    for (int i = 0; i < names.length; i++) {
      int at = i;
      boolean on = i == selected;
      TextView v = text(track, names[i], large() ? 14 : 15, on ? skin == 2 ? paper : ink : muted, on);
      expand(v);
      v.setGravity(Gravity.CENTER);
      v.setMinHeight(dp(skin == 2 ? 46 : 40));
      pad(v, 4, 6);
      touch(v, on ? skin == 2 ? ink : paper : Color.TRANSPARENT, true, false, false);
      v.setSelected(on);
      v.setOnClickListener(x -> { if (at != selected) pick.accept(at); });
    }
    ((LinearLayout.LayoutParams) track.getLayoutParams()).setMargins(0, dp(4), 0, dp(10));
    return track;
  }

  /** Small choice in a wrapping row. */
  TextView chip(LinearLayout p, int key, String name, Runnable fn) {
    TextView v = text(p, name, 14, ink, false);
    v.setGravity(Gravity.CENTER);
    v.setMaxLines(1);
    v.setEllipsize(android.text.TextUtils.TruncateAt.END);
    v.setMinHeight(dp(40));
    pad(v, 13, 6);
    touch(v, skin == 2 ? bg : soft, true, skin == 2, true);
    if (key > 0) {
      v.setCompoundDrawables(icon(key, 18, ink), null, null, null);
      v.setCompoundDrawablePadding(dp(7));
    }
    ((LinearLayout.LayoutParams) v.getLayoutParams()).setMargins(0, dp(4), dp(8), dp(4));
    v.setOnClickListener(x -> fn.run());
    return v;
  }

  TextView title(LinearLayout p, String t) {
    TextView v = text(p, t, 18, ink, true);
    headline(v, 18);
    pad(v, 2, 10);
    return v;
  }

  void pair(LinearLayout p, String a, String b) {
    boolean stacked = large() || b.length() > 22;
    LinearLayout l = box(p, !stacked);
    pad(l, 0, 5);
    TextView name = text(l, a, 15, muted, false);
    TextView val = text(l, b, 16, ink, false);
    if (!stacked) expand(val);
    val.setGravity(Gravity.END);
  }

  LinearLayout footer;

  LinearLayout sheet(String t) {
    return sheet(t, false);
  }

  LinearLayout sheet(String t, boolean quick) {
    boolean swap = dialog != null && dialog.isShowing() || SystemClock.uptimeMillis() - closedAt < 150;
    if (dialog != null) {
      if (dialog.isShowing()) dialog.getWindow().setWindowAnimations(0);
      dialog.dismiss();
    }
    form = null;
    dialog = new Dialog(this, android.R.style.Theme_Material_Light_NoActionBar) {
      @Override public void dismiss() {
        if (isShowing()) closedAt = SystemClock.uptimeMillis();
        super.dismiss();
      }
    };
    LinearLayout body = raise(dialog, t, quick, swap);
    return body;
  }

  /** A second, smaller sheet above the current one: a list to choose from, or a question. */
  LinearLayout panel(String t) {
    if (picker != null) picker.dismiss();
    picker = new Dialog(this, android.R.style.Theme_Material_Light_NoActionBar);
    return raise(picker, t, false, false);
  }

  /** The row above a quick sheet's scrolling part: a title, or the entry type choice. */
  LinearLayout crown;
  private View closer, scrim;

  /** Keep the current sheet up until its work is done. Back, the cross and the shade all stop closing it. */
  void hold() {
    dialog.setCancelable(false);
    closer.setVisibility(View.GONE);
    scrim.setOnClickListener(null);
    scrim.setClickable(false);
  }

  /** Build a bottom sheet whose surface reaches under the system bar. */
  private LinearLayout raise(Dialog d, String t, boolean quick, boolean swap) {
    boolean split = quick && shallow();
    LinearLayout frame = box(null, false);
    LinearLayout top = box(frame, true);
    top.setPadding(dp(20), dp(10), dp(8), 0);
    LinearLayout name = box(top, true);
    expand(name);
    if (quick) crown = name;
    if (!t.isEmpty()) headline(text(name, t, 20, ink, true), 20);
    closer = iconButton(top, Look.CLOSE, u("关闭", "Close"), d::dismiss);
    ScrollView sc = new ScrollView(this);
    LinearLayout body = box(null, false);
    sc.addView(body);
    pad(body, 20, quick ? 0 : 6);
    sc.setClipToPadding(false);
    if (split) {
      // A phone on its side has no height to spare, so the keys go beside the form.
      LinearLayout pair = new LinearLayout(this);
      frame.addView(pair, new LinearLayout.LayoutParams(-1, 0, 1));
      pair.addView(sc, new LinearLayout.LayoutParams(0, -1, 1.15f));
      ScrollView keys = new ScrollView(this);
      footer = box(null, false);
      keys.addView(footer);
      pair.addView(keys, new LinearLayout.LayoutParams(0, -1, 1));
    } else {
      frame.addView(sc, new LinearLayout.LayoutParams(-1, quick ? 0 : -2, 1));
      if (quick) footer = box(frame, false);
    }
    GradientDrawable back = new GradientDrawable();
    back.setColor(bg);
    float rad = skin == 2 ? 0 : dp(skin == 1 ? 20 : 28);
    back.setCornerRadii(new float[] {rad, rad, rad, rad, 0, 0, 0, 0});
    if (skin == 2) back.setStroke(dp(1), ink);
    frame.setBackground(back);
    frame.setClickable(true);
    frame.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    // The window covers the screen, so system bars and the keyboard measure the same on every version.
    FrameLayout whole = new FrameLayout(this) {
      @Override protected void onMeasure(int w, int h) {
        ViewGroup.LayoutParams lp = frame.getLayoutParams();
        int wide = MeasureSpec.getSize(w) - getPaddingLeft() - getPaddingRight();
        int high = MeasureSpec.getSize(h) - getPaddingTop();
        lp.width = Math.min(wide, dp(split ? 840 : 640));
        lp.height = quick ? Math.min(high, dp(split || large() ? 2000 : 676) + frame.getPaddingBottom()) : -2;
        super.onMeasure(w, h);
      }
    };
    whole.addView(frame, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
    scrim = whole;
    whole.setOnClickListener(v -> d.cancel());
    whole.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    d.setContentView(whole);
    Window w = d.getWindow();
    w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
    w.setFormat(PixelFormat.TRANSLUCENT);
    w.setDimAmount(dark ? .62f : .42f);
    w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
    w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    w.setWindowAnimations(swap ? 0 : android.R.style.Animation_InputMethod);
    edgeToEdge(w);
    bars(w);
    whole.setOnApplyWindowInsetsListener((v, i) -> {
      whole.setPadding(side(i, true), i.getSystemWindowInsetTop() + dp(split ? 0 : 8), side(i, false), 0);
      frame.setPadding(0, 0, 0, Math.max(i.getSystemWindowInsetBottom(), dp(14)));
      return i;
    });
    d.show();
    return body;
  }

  void choose(String title, String[] options, int selected, IntConsumer pick) {
    LinearLayout b = panel(title);
    ListView list = new ListView(this);
    list.setDivider(null);
    list.setVerticalScrollBarEnabled(false);
    list.setAdapter(new ArrayAdapter<String>(this, 0, options) {
      @Override public View getView(int at, View old, ViewGroup parent) {
        TextView v = old instanceof TextView ? (TextView) old : new TextView(Main.this);
        boolean on = at == selected;
        v.setText(options[at]);
        v.setTextSize(17);
        v.setTextColor(on ? accent : ink);
        v.setTypeface(type(on));
        v.setMinHeight(dp(54));
        v.setGravity(Gravity.CENTER_VERTICAL);
        pad(v, 4, 6);
        v.setCompoundDrawables(null, null, on ? icon(Look.CHECK, 22, accent) : null, null);
        return v;
      }
    });
    Dialog shown = picker;
    list.setOnItemClickListener((l, v, at, id) -> {
      shown.dismiss();
      pick.accept(at);
    });
    int most = getResources().getConfiguration().screenHeightDp * 6 / 10;
    b.addView(list, -1, options.length * 54 > most ? dp(most) : -2);
    if (options.length * 54 <= most) {
      // A ListView inside a ScrollView measures one row, so give short lists their real height.
      list.getLayoutParams().height = dp(54 * options.length);
    }
    if (selected > 3) list.setSelection(selected - 2);
  }

  void confirm(String title, String msg, Runnable ok) {
    confirm(title, msg, u("确认", "Confirm"), false, ok);
  }

  void confirm(String title, String msg, String yes, boolean harm, Runnable ok) {
    LinearLayout b = panel(title);
    Dialog shown = picker;
    text(b, msg, 16, ink, false);
    gap(b, 10);
    LinearLayout row = box(b, true);
    btn(row, u("取消", "Cancel"), false, shown::dismiss);
    TextView go = btn(row, yes, true, () -> {
      shown.dismiss();
      ok.run();
    });
    if (harm) touch(go, danger, true, false, true);
  }

  void note(String title, String msg) {
    text(panel(title), msg, 15, ink, false);
  }

  /** The text cursor and selection take the theme color instead of the system blue. */
  void caret(EditText v) {
    v.setHighlightColor(accent & 0xffffff | 0x40000000);
    if (Build.VERSION.SDK_INT < 29) return;
    GradientDrawable bar = new GradientDrawable();
    bar.setColor(accent);
    bar.setSize(dp(2), 0);
    v.setTextCursorDrawable(bar);
  }

  EditText input(LinearLayout p, String hint, String value, boolean number) {
    EditText v = new EditText(this);
    v.setHint(hint);
    v.setText(value);
    v.setSingleLine(true);
    v.setTextColor(ink);
    v.setHintTextColor(muted);
    v.setBackground(skin == 1
        ? new Look.Surface(paper, dp(12), line, dp(1) + dp(1) / 2, true)
        : new Look.Surface(paper, skin == 2 ? 0 : dp(14), line, dp(1), false));
    v.setTextSize(number ? 20 : 16);
    pad(v, 14, 11);
    v.setMinHeight(dp(52));
    if (number)
      v.setInputType(
          InputType.TYPE_CLASS_NUMBER
              | InputType.TYPE_NUMBER_FLAG_DECIMAL
              | InputType.TYPE_NUMBER_FLAG_SIGNED);
    v.setTypeface(type(number));
    caret(v);
    if (number) {
      moneyType(v, true);
      v.setHorizontallyScrolling(true);
      v.setContentDescription(hint);
    }
    p.addView(v, new LinearLayout.LayoutParams(-1, -2));
    ((LinearLayout.LayoutParams) v.getLayoutParams()).setMargins(0, dp(4), 0, dp(6));
    return v;
  }

  String val(TextView v) {
    return v.getText().toString().trim();
  }

  TextView pick(LinearLayout p, String name, String[] options, String selected) {
    TextView v = text(p, selected, 16, ink, false);
    v.setMinHeight(dp(52));
    v.setGravity(Gravity.CENTER_VERTICAL);
    pad(v, 14, 8);
    Look.touch(v, skin == 1 ? new Look.Surface(paper, dp(12), line, dp(1) + dp(1) / 2, true)
        : new Look.Surface(paper, skin == 2 ? 0 : dp(14), line, dp(1), false),
        skin == 2 ? 0 : dp(14), ink, false);
    v.setFocusable(true);
    v.setCompoundDrawables(null, null, icon(Look.DOWN, 20, muted), null);
    ((LinearLayout.LayoutParams) v.getLayoutParams()).setMargins(0, dp(4), 0, dp(6));
    v.setOnClickListener(x ->
        choose(name, options, Arrays.asList(options).indexOf(val(v)), i -> v.setText(options[i])));
    return v;
  }

  List<JSONObject> rows(JSONArray a) {
    List<JSONObject> l = new ArrayList<>();
    for (int i = 0; i < a.length(); i++) l.add(a.optJSONObject(i));
    return l;
  }

  List<JSONObject> list(String k) {
    return rows(data.optJSONArray(k));
  }

  JSONObject acc(String id) {
    for (JSONObject a : list("accounts")) if (s(a, "id").equals(id)) return a;
    return json();
  }

  /** Currency codes appear only when the book really holds more than one. */
  boolean mixed() {
    return data.optJSONObject("totals").length() > 1;
  }

  String name(JSONObject a) {
    return s(a, "note") + (mixed() ? " · " + s(a, "category") : "");
  }

  String[] names() {
    ArrayList<String> a = new ArrayList<>();
    for (JSONObject r : list("accounts")) a.add(name(r));
    return a.toArray(new String[0]);
  }

  /** Nothing recorded and not skipped. An imported or upgraded book never sees the welcome. */
  boolean starting() {
    return list("accounts").isEmpty() && !prefs.getBoolean("skipped", false);
  }

  void go(int to, String inner, int way) {
    page = to;
    pane = inner;
    motion = way;
    offset = 0;
    if (to == SETTINGS || starting()) draw();
    else refresh();
  }

  void refresh() { refresh(false); }

  /** ended: the page after this one is already known to be empty. */
  private void refresh(boolean ended) {
    if (!accountFilter.isEmpty() && data != null) currency = s(acc(accountFilter), "category");
    if(!YearMonth.from(anchor).equals(month)) anchor=month.equals(YearMonth.now())?LocalDate.now():month.atDay(1);
    if(!selectedDay.startsWith(month.toString())) selectedDay="";
    int n = ++serial;
    JSONObject p = json(
        "month", month.toString(),
        "currency", currency,
        "period", page==CHARTS?range:"month",
        "anchor", anchor.toString(),
        "day", page==HOME?selectedDay:"",
        "offset", offset,
        "q", query,
        "kind", filter,
        "account", accountFilter);
    boolean count = usual == null;
    async(
        () -> {
          JSONObject out = ledger.call("view", p);
          if (count) usual = habits();
          return out;
        },
        out -> {
          if (n != serial) return;
          data = out;
          // A restored book may hold none of the chosen currency, and then no page could show it.
          JSONObject held = out.optJSONObject("totals");
          if (held.length() > 0 && !held.has(currency)) {
            currency = s(list("accounts").get(0), "category");
            refresh();
          } else if (offset > 0 && list("rows").isEmpty()) {
            // Nothing this far back, after Next on a full last page or a deletion. Show the page before.
            offset = Math.max(0, offset - 50);
            refresh(true);
          } else {
            more = !ended && list("rows").size() == 50;
            draw();
          }
        });
  }

  /** Categories in this book, most used first. Read only. */
  private Map<String, List<String>> habits() throws Exception {
    Map<String, List<String>> out = new HashMap<>();
    synchronized (ledger) {
      for (String[] r : store.query("SELECT kind,category FROM records WHERE kind IN ('expense','income')"
          + " AND category!='' GROUP BY kind,category ORDER BY count(*) DESC LIMIT 40"))
        out.computeIfAbsent(r[0], k -> new ArrayList<>()).add(r[1]);
      syncing = !store.query("SELECT 1 FROM sync_state WHERE enabled=1").isEmpty();
    }
    return out;
  }

  void draw() {
    theme();
    boolean first = starting();
    LinearLayout sheet = box(null, false);
    head = box(sheet, true);
    head.setMinimumHeight(dp(52));
    ScrollView old = scroll;
    scroll = new ScrollView(this);
    scroll.setVerticalScrollBarEnabled(false);
    scroll.setClipToPadding(false);
    main = box(null, false);
    scroll.addView(main);
    sheet.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    nav.show(!first && page != SETTINGS);
    welcomeActions = first ? box(sheet, false) : null;
    if (first) Welcome.draw(this);
    else if (page == SETTINGS) Settings.draw(this);
    else if (page == WALLETS) Wallets.draw(this);
    else if (page == CHARTS) Report.draw(this);
    else Home.draw(this);
    String key = first + "/" + page + "/" + pane + "/" + month + "/" + offset;
    int y = old != null && key.equals(drawn) ? old.getScrollY() : 0;
    drawn = key;
    if (y > 0) {
      ScrollView now = scroll;
      now.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
        @Override public boolean onPreDraw() {
          now.getViewTreeObserver().removeOnPreDrawListener(this);
          now.scrollTo(0, y);
          return true;
        }
      });
    }
    fit();
    stage.removeAllViews();
    stage.addView(sheet, -1, -1);
    if (motion != 0) Look.enter(first || motion == 2 ? scroll : sheet, motion == 2 ? 0 : dp(28) * motion, motion == 2 ? dp(10) : 0);
    motion = 0;
  }

  TextView pageTitle(String t) {
    TextView v = text(head, t, 26, ink, true);
    headline(v, 26);
    expand(v);
    return v;
  }

  boolean weekly() { return page == CHARTS && range.equals("week"); }
  boolean yearly() { return page == CHARTS && range.equals("year"); }

  void step(int n) {
    if (weekly()) {
      anchor = n == 0 ? LocalDate.now() : anchor.plusWeeks(n);
      month = YearMonth.from(anchor);
    } else {
      month = n == 0 ? YearMonth.now() : month.plusMonths(yearly() ? 12 * n : n);
      anchor = month.equals(YearMonth.now()) ? LocalDate.now() : month.atDay(1);
    }
    selectedDay = "";
    offset = 0;
    refresh();
  }

  long net(String date) {
    return minor(data.optJSONObject("earnings"),date)-minor(data.optJSONObject("days"),date);
  }

  static String signed(long value) {
    return (value>0?"+":"")+grouped(value);
  }

  String weekday(LocalDate day) {
    return u("周一 周二 周三 周四 周五 周六 周日","Mon Tue Wed Thu Fri Sat Sun")
        .split(" ")[day.getDayOfWeek().getValue()-1];
  }

  String shortDay(LocalDate day) {
    LocalDate now = LocalDate.now();
    if (day.equals(now)) return u("今天", "Today");
    if (day.equals(now.minusDays(1))) return u("昨天", "Yesterday");
    String date = english
        ? day.format(java.time.format.DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))
        : day.getMonthValue() + "月" + day.getDayOfMonth() + "日";
    return day.getYear() == now.getYear() ? date : english ? date + " " + day.getYear() : day.getYear() + "年" + date;
  }

  /** Day name inside a list whose month is already on screen. */
  String nearDay(LocalDate day) {
    LocalDate now = LocalDate.now();
    return day.equals(now) || day.equals(now.minusDays(1)) ? shortDay(day) : shortDate(day);
  }

  String shortDate(LocalDate day) {
    return english ? day.format(java.time.format.DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))
        : day.getMonthValue() + "月" + day.getDayOfMonth() + "日";
  }

  String monthName(YearMonth m) {
    boolean now = m.getYear() == LocalDate.now().getYear();
    if (english) return m.format(java.time.format.DateTimeFormatter.ofPattern(now ? "MMMM" : "MMM yyyy", Locale.ENGLISH));
    return (now ? "" : m.getYear() + "年") + m.getMonthValue() + "月";
  }

  String posted(JSONObject row) {
    if (row.optBoolean("dateOnly")) return "";
    try {
      return Instant.parse(s(row,"stamp")).atZone(ZoneId.systemDefault())
          .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm",Locale.ROOT));
    } catch (java.time.DateTimeException ignored) { return ""; }
  }

  void chooseCurrency() {
    String[] held = new String[data.optJSONObject("totals").length()];
    int n = 0;
    for (Iterator<String> it = data.optJSONObject("totals").keys(); it.hasNext(); ) held[n++] = it.next();
    Arrays.sort(held);
    choose(u("币种", "Currency"), held, Arrays.asList(held).indexOf(currency), i -> {
      currency = held[i];
      offset = 0;
      accountFilter = "";
      refresh();
    });
  }

  void entry(String k, JSONObject previous) {
    if (list("accounts").isEmpty()) Wallets.add(this);
    else {
      Entry next = new Entry(this, k, previous);
      next.open();
    }
  }

  void save(JSONObject p, Runnable done) {
    if (saving) return;
    saving = true;
    async(
        () -> {
          String replaced = (String) p.remove("replace");
          if (replaced == null) return ledger.call("add", p);
          // One outer transaction: the old entry leaves only if the new one is accepted.
          synchronized (ledger) {
            store.begin();
            boolean kept = false;
            try {
              ledger.call("add", json("kind", "void", "amount", "0", "link", replaced, "confirm", true));
              JSONObject out = ledger.call("add", p);
              kept = true;
              return out;
            } finally {
              store.end(kept);
            }
          }
        },
        r -> {
          saving = false;
          String k = s(p, "kind");
          fresh = s(p, "id");
          usual = null;
          if (k.equals("account")) currency = s(p, "category");
          if (!k.equals("rename") && !s(p, "account").isEmpty()) {
            currency = s(acc(s(p, "account")), "category");
            prefs.edit().putString("wallet", s(p, "account")).apply();
          }
          selectedDay="";
          if (p.has("day")) month = YearMonth.from(LocalDate.parse(s(p, "day")));
          offset = 0;
          refresh();
          done.run();
        });
  }

  /** Save, then close whatever asked. */
  void save(JSONObject p) {
    save(p, () -> { if (dialog != null) dialog.dismiss(); });
  }

  String sourceAmount(JSONObject r) {
    String code = s(r, "kind").equals("transfer") || mixed() ? s(acc(s(r, "account")), "category") + " " : "";
    return code + grouped(r, "amount");
  }

  void cancel(JSONObject r) {
    boolean bill = s(r, "kind").equals("rule");
    confirm(
        bill ? u("停用每月账单", "Stop this bill") : u("删除这笔", "Delete entry"),
        (s(r, "note").isEmpty() ? s(r, "category") : s(r, "note")) + "　" + sourceAmount(r),
        bill ? u("停用", "Stop") : u("删除", "Delete"),
        true,
        () -> save(json("kind", "void", "amount", "0", "link", s(r, "id"), "confirm", true)));
  }

  void detail(JSONObject r) { Entry.detail(this, r); }

  JSONObject deviceRequest(JSONObject args) throws Exception {
    synchronized(sync) {
      String op=args.optString("op","status");
      boolean save=op.equals("pair") && args.optBoolean("remember");
      JSONObject fields=args;
      if(args.optBoolean("confirm") && device.present() &&
          Arrays.asList("pair","off","lock","auto").contains(op)) {
        if(op.equals("auto")) {
          fields=device.read().put("auto",args.getBoolean("auto"));
          save=true;
        }
        device.forget();
      }
      JSONObject status=sync.call(args);
      if(save && status.optBoolean("ready") && !Sync.terminal(status.optString("state"))) {
        try { device.save(fields); }
        catch(Exception e) {
          device.forget();
          runOnUiThread(()->show(u("未能保存凭据，仅本次解锁", "Could not save credentials. Unlocked for this session.")));
        }
      }
      return status;
    }
  }

  void syncRequest(JSONObject args) {
    if(args.optBoolean("confirm") && !args.optString("op").equals("run")) sync.auto.pause();
    LinearLayout b=sheet(u("私人同步", "Private sync"));
    text(b,u("正在核对加密记录…", "Checking encrypted entries…"),16,ink,false);
    Dialog active=dialog;
    syncWorker.execute(()->{
      try {
        JSONObject status=deviceRequest(args);
        runOnUiThread(()->{
          if(isDestroyed() || isFinishing()) return;
          if(active==dialog && active.isShowing()) syncPanel(status,false);
          usual=null;
          refresh();
        });
      } catch(Exception e) {
        runOnUiThread(()->{
          if(!isDestroyed() && active.isShowing()) {
            active.dismiss();
            show(u("未完成，请重新检查本机账本", "Check your local ledger and retry."));
          }
        });
      }
    });
  }

  EditText privateField(LinearLayout b,String label) {
    EditText v=input(b,label,"",false);
    v.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
    v.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
    v.setSaveEnabled(false);
    return v;
  }

  CheckBox option(LinearLayout b,String label,boolean checked) {
    CheckBox v=new CheckBox(this);
    v.setText(label);
    v.setTextColor(ink);
    v.setChecked(checked);
    v.setMinHeight(dp(48));
    v.setButtonTintList(android.content.res.ColorStateList.valueOf(ink));
    b.addView(v);
    return v;
  }

  void syncHelp(LinearLayout b) {
    link(b,u("配对与恢复", "Pairing and recovery"),()->note(u("配对与恢复", "Pairing and recovery"),
        u("端到端加密。核实服务地址。设备码一机一码，两项均为 64 位小写十六进制。恢复密钥请单独离线保存。\n\n", "Verify the server. Use a unique code per device. Both credentials need 64 lowercase hex characters. Keep the recovery key offline.\n\n")
            +u("换机用空账本、新设备码和原密钥。密钥丢失后服务端无法恢复。旧设备需另行撤权。\n\n", "Start with an empty ledger, a new device code and your original key. Lost keys cannot be recovered. Revoke old devices separately.\n\n")
            +u("仅同步已入账记录和原图。核对时间只代表本机进度。冲突时分别导出备份，保留原库，人工核对后再迁入新库。", "Only posted entries and images sync. The timestamp reflects this device. For conflicts, back up both ledgers, keep the originals and reconcile before migrating.")));
  }

  void syncPanel(JSONObject state, boolean pair) {
    LinearLayout b=sheet(pair?(state.optBoolean("enabled")?u("解锁设备", "Unlock"):u("自建服务", "Self-hosted sync")):u("私人同步", "Private sync"));
    syncDialog=pair?null:dialog;
    // Device code and recovery key are the only things on screen that open someone else's copy.
    if(pair) dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    boolean enabled=state.optBoolean("enabled");
    if(pair) {
      EditText host=input(b,u("服务地址", "Server URL"),s(state,"endpoint"),false);
      host.setEnabled(!state.optBoolean("pinned"));
      EditText token=privateField(b,u("设备码", "Device code"));
      EditText key=privateField(b,u("恢复密钥", "Recovery key"));
      CheckBox auto=option(b,u("在前台自动同步", "Sync while open"),true);
      CheckBox remember=option(b,u("记住本机 · 下次自动解锁", "Remember and unlock automatically"),false);
      TextView warning=text(b,u("仅限私人设备。打开应用无需再次验证。", "Use only on a private device. Opening the app will unlock sync."),14,muted,false);
      warning.setVisibility(View.GONE);
      remember.setOnCheckedChangeListener((v,yes)->warning.setVisibility(yes?View.VISIBLE:View.GONE));
      boolean seed=state.optInt("records")>0 && !state.optBoolean("pinned");
      btn(b,u("确认配对并同步", "Pair and sync"),true,()->confirm(u("双向同步", "Two-way sync"),
          seed?u("已另存备份，确认加密发送账目和原图到空库？", "Have you saved a backup? Send encrypted entries and images to this empty vault?"):u("确认与此服务端到端加密同步账目和原图？", "Sync entries and images with this server using end-to-end encryption?"),
          ()->syncRequest(json("op","pair","endpoint",host.getText().toString(),
          "key",key.getText().toString(),"token",token.getText().toString(),
          "auto",auto.isChecked(),"remember",remember.isChecked(),"seed",seed,"confirm",true))));
      syncHelp(b);
      return;
    }
    if(!enabled){
      if("off".equals(s(state,"state"))) {
        pair(b,u("账本位置","Ledger"),u("仅本机","On device"));
      } else {
        text(b,statusText(s(state,"message")),17,ink,true);
        if(!s(state,"problem").isEmpty()) text(b,s(state,"problem"),15,ink,false);
      }
      rule(b,line,0);
      pair(b,u("妙记云", "MeowLedger Cloud"),u("暂未开放", "Unavailable"));
      btn(b,u("高级 · 自建服务", "Advanced · Self-hosted sync"),false,()->syncPanel(state,true));
      return;
    }
    boolean auto=state.optBoolean("automatic");
    LinearLayout summary=card(b,paper);
    text(summary,statusText(s(state,"message")),17,ink,true);
    if(!s(state,"problem").isEmpty()) text(summary,s(state,"problem"),15,ink,false);
    if(enabled || state.optInt("pending")>0)
      text(summary,u("已核对 ", "Checked ")+s(state,"n")+u(" 条  ·  待发送 ", " · Pending ")+state.optInt("pending")+u(" 条", ""),14,muted,false);
    if(enabled && state.optLong("checkedAt")>0)
      text(summary,java.text.DateFormat.getDateTimeInstance(3,2)
          .format(new Date(state.optLong("checkedAt"))),14,muted,false);
    if(state.optLong("retryMs")>0) text(summary,u("稍后自动重试", "Retrying shortly"),14,muted,false);
    if(state.optBoolean("ready")) {
      String mode=auto?(state.optBoolean("running")?u("前台自动同步", "Sync while open"):u("自动同步已暂停", "Auto sync paused")):u("手动同步", "Manual sync");
      text(b,mode+(device.present()?u(" · 已记住本机", " · Remembered"):""),15,ink,false);
      btn(b,u("立即同步", "Sync now"),true,()->syncRequest(json("op","run","confirm",true)));
      if(s(state,"problem").isEmpty()) btn(b,auto?u("改为手动", "Use manual sync"):u("开启自动同步", "Enable auto sync"),false,
          ()->syncRequest(json("op","auto","auto",!auto,"confirm",true)));
      btn(b,u("锁定设备", "Lock device"),false,()->confirm(u("清除本机凭据", "Clear credentials"),u("下次需重新输入设备码和恢复密钥。", "You will need your device code and recovery key next time."),
          ()->syncRequest(json("op","lock","confirm",true))));
    } else btn(b,u("解锁设备", "Unlock"),true,()->syncPanel(state,true));
    if(enabled) btn(b,u("关闭同步", "Turn off sync"),false,()->confirm(u("关闭同步", "Turn off sync"),
        u("清除本机凭据，保留两端账目。设备权限需另行撤销。", "Remove credentials and keep both ledgers. Revoke access separately."),
        ()->syncRequest(json("op","off","confirm",true))));
    syncHelp(b);
  }

  void open(int code, String type) {
    startActivityForResult(
        new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type),
        code);
  }

  byte[] read(Uri uri, int max) throws Exception {
    try (InputStream in = getContentResolver().openInputStream(uri);
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      byte[] buf = new byte[8192];
      int n;
      while ((n = in.read(buf)) != -1) {
        if (out.size() + n > max)
          throw new IOException(max == 512000 ? u("图片上限为 500 KiB", "Image limit is 500 KiB") : u("备份上限为 24 MiB", "Backup limit is 24 MiB"));
        out.write(buf, 0, n);
      }
      return out.toByteArray();
    }
  }

  @Override
  protected void onActivityResult(int code, int status, Intent intent) {
    super.onActivityResult(code, status, intent);
    if (status != RESULT_OK || intent == null || intent.getData() == null) return;
    Uri uri = intent.getData();
    if (code == 11 && photoBtn != null && form != null) {
      // The button is rebuilt whenever the form changes, so the draft itself owns the picture.
      Entry draft = form;
      loadingPhoto = true;
      photoBtn.setText(u("读取中…", "Loading…"));
      async(
          () -> {
            byte[] bytes = read(uri, 512000);
            String mime = getContentResolver().getType(uri);
            if (!"image/jpeg".equals(mime) && !"image/png".equals(mime))
              throw new IOException(u("请选择 JPG 或 PNG", "Choose JPG or PNG"));
            return json(
                "pic", "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(bytes));
          },
          r -> {
            if (form != draft) return;
            loadingPhoto = false;
            photo = s(r, "pic");
            photoBtn.setText(u("移除图片", "Remove image"));
          });
    } else if (code == 12 && exportFormat != null) {
      async(
          () -> {
            JSONObject out = ledger.call("export", json("format", exportFormat));
            try (OutputStream os = getContentResolver().openOutputStream(uri, "wt")) {
              os.write(s(out, "data").getBytes(StandardCharsets.UTF_8));
            }
            return out;
          },
          r -> show(u("已导出 · ","Exported · ") + s(r, "sha256").substring(0, 12)));
    } else if (code == 13 || code == 14) {
      new ImportSheet(this,uri,code==14).run(null,"",false);
    } else show(u("请重新选择文件", "Select the file again."));
  }
}

