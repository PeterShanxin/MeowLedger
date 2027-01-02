package paw;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import org.json.*;

public class Main extends Activity {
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
  LinearLayout root, main, bar;
  ScrollView scroll;
  Dialog dialog;
  int bg, ink, paper, muted, accent, hero, page, offset, skin, serial;
  boolean dark, saving, loadingPhoto;
  int face, line, soft;
  boolean english;
  String u(String zh, String en) { return english ? en : zh; }

  String statusText(String message) {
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
      case "请填写分类": return "Enter a category.";
      case "请先撤销关联退款": return "Reverse linked refunds first.";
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
    faces = new String[] {u("跟随主题", "Use theme"), u("无衬线", "Sans"), u("衬线", "Serif"), u("等宽", "Mono")};
    styles = new String[] {u("经典", "Classic"), u("妙绘", "Sketch"), u("极简", "Minimal")};
    tabs = new String[] {u("明细", "Ledger"), u("统计", "Stats"), u("记一笔", "Add"), u("账户", "Wallets"), u("更多", "More")};
    labels = new String[] {u("全部", "All"), u("支出", "Expense"), u("收入", "Income"), u("转账", "Transfer"), u("退款", "Refund"), u("账户", "Wallets"), u("预算", "Budget"), u("周期账单", "Recurring bill"), u("撤销", "Reverse")};
  }

  int family() {
    return face != 0 ? face : (skin == 2 ? 3 : 1);
  }

  private Typeface journal;
  // Only fixed headings use the OFL subset. User content always uses full system faces.
  private Typeface journalFace() {
    if (journal == null) {
      try { journal = Typeface.createFromAsset(getAssets(), "journal.ttf"); }
      catch (RuntimeException missing) { journal = Typeface.SANS_SERIF; }
    }
    return journal;
  }

  private static final String[] FAMILIES = {"", "sans-serif", "serif", "monospace"};

  private void headline(TextView v, boolean brand) {
    if (MONEY.matcher(v.getText()).find()) return;
    if(english) {v.setTextSize(brand?21:18);return;}
    if (skin == 1) {
      // A period/currency heading must keep the system face for the entire string.
      if (face == 0 && v.length() > 0 && !Character.isDigit(v.getText().charAt(0))) v.setTypeface(journalFace());
      v.setTextSize(brand ? 32 : 24);
      v.setLetterSpacing(brand ? .085f : .045f);
    } else if (skin == 2) {
      v.setTextSize(brand ? 20 : 17);
      v.setLetterSpacing(brand ? .24f : .12f);
    } else {
      v.setTextSize(brand ? 24 : 19);
      v.setLetterSpacing(brand ? .025f : .01f);
    }
    v.setLineSpacing(0, 1.12f);
  }

  private void control(TextView v, boolean selected) {
    if (face == 0 && skin == 0 && !selected)
      v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    else v.setTypeface(type(selected));
    v.setLetterSpacing(skin == 2 ? .05f : skin == 1 ? .022f : .005f);
  }

  Typeface type(boolean bold) {
    return Typeface.create(
        FAMILIES[family()],
        bold ? Typeface.BOLD : Typeface.NORMAL);
  }

  int palette(String light, String night) {
    return color(dark ? night : light);
  }

  void rule(LinearLayout parent, int c, int thickness) {
    View track = new View(this);
    track.setBackgroundColor(c);
    parent.addView(track, -1, Math.max(1, dp(thickness)));
  }

  PocketArt icon(int k, int size, int color) {
    PocketArt a = new PocketArt(k, dark, color);
    a.setBounds(0, 0, dp(size), dp(size));
    return a;
  }

  void illustration(LinearLayout p, int index, int width) {
    ImageView img = new ImageView(this);
    img.setImageDrawable(new PocketArt(index, dark, ink));
    img.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(width), dp(width * 5 / 6));
    lp.gravity = Gravity.CENTER;
    p.addView(img, lp);
  }

  static final java.util.regex.Pattern MONEY =
      java.util.regex.Pattern.compile(".*[0-9]\\.[0-9][0-9].*");

  void moneyType(TextView v, boolean bold) {
    v.setTypeface(Typeface.create("monospace", bold ? Typeface.BOLD : Typeface.NORMAL));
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

  void themeHeader(LinearLayout p, String t, int art) {
    LinearLayout h = box(p, true);
    TextView v = text(h, t, skin == 1 ? 24 : 20, ink, true);
    headline(v, false);
    expand(v);
    if (skin == 1 && !large()) illustration(h, art, 79);
    if (skin == 2) rule(p, ink, 2);
  }

  String currency, query = "", filter = "", accountFilter = "";
  LocalDate anchor = LocalDate.now();
  String range = "month", selectedDay = "";
  boolean byIncome;
  YearMonth month = YearMonth.now();
  JSONObject data;
  final String[] currencies = "SGD MYR CNY USD EUR GBP HKD AUD CAD NZD THB".split(" ");
  String[] tabs;
  final String[] kinds = {
    "", "expense", "income", "transfer", "refund", "account", "budget", "rule", "void"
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

  static String cash(JSONObject r, String k) {
    return Ledger.money(minor(r,k));
  }

  void show(String t) {
    Toast.makeText(this, t, Toast.LENGTH_LONG).show();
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
                    if (photoBtn != null) photoBtn.setText(u("＋ 图片", "＋ Image"));
                  }
                  if (!isDestroyed()) show(u("未完成 · ", "Error · ") + statusText(e.getMessage()));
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
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    prefs = getSharedPreferences("ui", MODE_PRIVATE);
    readLanguage();
    skin = prefs.getInt("skin", 0);
    face = prefs.getInt("face", 0);
    dark = prefs.getBoolean("dark", false);
    currency = prefs.getString("currency", "SGD");
    root = box(null, false);
    root.setOnApplyWindowInsetsListener(
        (v, i) -> {
          v.setPadding(
              i.getSystemWindowInsetLeft(),
              i.getSystemWindowInsetTop(),
              i.getSystemWindowInsetRight(),
              i.getSystemWindowInsetBottom());
          return i;
        });
    setContentView(root);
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
    if (skin == 0) {
      bg = palette("f1f6f4", "0e1918");
      paper = palette("ffffff", "192b28");
      ink = palette("112e29", "eef9f5");
      muted = palette("50645e", "aec5bd");
      accent = palette("086756", "93e0c6");
      hero = palette("095546", "134e43");
      soft = palette("def1e9", "25443c");
      line = palette("c6dbd2", "395850");
    } else if (skin == 1) {
      bg = palette("fff6e3", "16263b");
      paper = palette("fffdf5", "21354e");
      ink = palette("362a28", "fff1d8");
      muted = palette("70594f", "d8c9b1");
      accent = palette("994328", "ffd08b");
      hero = bg;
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
      line = palette("c5c5c5", "4a4a4a");
    }
    getWindow().setStatusBarColor(bg);
    getWindow().setNavigationBarColor(paper);
    root.setBackgroundColor(bg);
    getWindow()
        .getDecorView()
        .setSystemUiVisibility(
            dark
                ? 0
                : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    // Layout and ledger refreshes do not change appearance.
    if (prefs.getBoolean("dark", false) == dark && prefs.getInt("skin", 0) == skin
        && prefs.getInt("face", 0) == face && currency.equals(prefs.getString("currency", "SGD"))) return;
    prefs
        .edit()
        .putBoolean("dark", dark)
        .putInt("skin", skin)
        .putInt("face", face)
        .putString("currency", currency)
        .apply();
  }

  LinearLayout box(LinearLayout parent, boolean horizontal) {
    LinearLayout v = new LinearLayout(this);
    v.setOrientation(horizontal ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
    if (horizontal) v.setGravity(Gravity.CENTER_VERTICAL);
    if (parent != null) parent.addView(v, new LinearLayout.LayoutParams(-1, -2));
    return v;
  }

  void round(View v, int c, int radius) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(c);
    g.setCornerRadius(dp(skin == 2 ? 0 : skin == 1 ? radius == 14 ? 28 : 11 : radius));
    if (skin == 2 && c != ink && radius == 14) g.setStroke(Math.max(1, dp(1)), muted);
    v.setBackground(g);
  }

  void pad(View v, int h, int y) {
    v.setPadding(dp(h), dp(y), dp(h), dp(y));
  }

  LinearLayout card(LinearLayout p, int c) {
    LinearLayout b = box(p, false);
    round(b, c, 21);

    pad(b, skin == 2 ? 0 : 14, skin == 2 ? 5 : 12);
    ((LinearLayout.LayoutParams) b.getLayoutParams()).setMargins(0, dp(5), 0, dp(7));
    return b;
  }

  TextView text(LinearLayout p, String t, int size, int c, boolean bold) {
    TextView v = new TextView(this);
    v.setText(t);
    v.setTextSize(size);
    v.setTextColor(c);
    pad(v, 2, 5);
    v.setTypeface(type(bold));
    v.setIncludeFontPadding(false);
    if (size <= 17) {
      v.setLineSpacing(0, skin == 1 ? 1.18f : 1.10f);
      v.setLetterSpacing(skin == 1 ? .018f : skin == 2 ? .012f : 0);
    }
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
    TextView v = text(p, t, 15, primary ? paper : accent, true);
    control(v, primary);
    v.setGravity(Gravity.CENTER);
    v.setMinHeight(dp(48));
    pad(v, 5, 9);
    v.setOnClickListener(x -> fn.run());
    v.setFocusable(true);
    if(page==4 && p==main && !primary && !t.equals(faces[0])){
      v.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
      v.setBackgroundColor(bg);
      rule(p,line,0);
    } else round(v, primary ? accent : skin == 1 ? soft : paper, 14);
    v.setSelected(primary);
    v.setBackground(
        new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x337e9689), v.getBackground(), null));
    ((LinearLayout.LayoutParams) v.getLayoutParams()).setMargins(dp(2), dp(3), dp(2), dp(3));
    if (p.getOrientation() == LinearLayout.HORIZONTAL) expand(v);
    if (large()) {
      v.setTextSize(14);
      v.setMinWidth(dp(48));
      pad(v, 2, 8);
    }
    return v;
  }

  void title(LinearLayout p, String t) {
    TextView v = text(p, t, 19, ink, true);
    headline(v, false);
    pad(v, 3, 12);
  }

  void pair(LinearLayout p, String a, String b) {
    boolean stacked = large() || b.length() > 12;
    LinearLayout l = box(p, !stacked);
    TextView name = text(l, a, 15, ink, false);
    if (!stacked) expand(name);
    TextView val = text(l, b, 16, ink, true);
    val.setGravity(Gravity.END);
  }

  void styleAlert(View node) {
    if (node instanceof TextView) {
      TextView v = (TextView) node;
      v.setTextColor(ink);
      v.setTypeface(type(node instanceof Button));
      if (node instanceof Button) v.setTextColor(accent);
    }
    if (node instanceof ViewGroup) {
      ViewGroup g = (ViewGroup) node;
      for (int i = 0; i < g.getChildCount(); i++) styleAlert(g.getChildAt(i));
    }
  }

  AlertDialog.Builder secureDialog() {
    return new AlertDialog.Builder(
        this,
        dark
            ? android.R.style.Theme_Material_Dialog_Alert
            : android.R.style.Theme_Material_Light_Dialog_Alert) {
      @Override
      public AlertDialog show() {
        AlertDialog d = create();
        d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        d.show();
        GradientDrawable surface = new GradientDrawable();
        surface.setColor(paper);
        surface.setCornerRadius(dp(skin == 2 ? 0 : skin == 1 ? 13 : 24));
        d.getWindow().setBackgroundDrawable(surface);
        styleAlert(d.getWindow().getDecorView());
        if (d.getListView() != null)
          d.getListView()
              .setOnHierarchyChangeListener(
                  new ViewGroup.OnHierarchyChangeListener() {
                    public void onChildViewAdded(View p, View child) {
                      styleAlert(child);
                    }

                    public void onChildViewRemoved(View p, View child) {}
                  });
        return d;
      }
    };
  }

  void confirm(String title, String msg, Runnable ok) {
    secureDialog()
        .setTitle(title)
        .setMessage(msg)
        .setNegativeButton(u("取消", "Cancel"), null)
        .setPositiveButton(u("确认", "Confirm"), (d, i) -> ok.run())
        .show();
  }

  LinearLayout footer;

  LinearLayout sheet(String t) {
    return sheet(t, false);
  }

  LinearLayout sheet(String t, boolean quick) {
    if (dialog != null) dialog.dismiss();
    dialog =
        new Dialog(
            this,
            dark
                ? android.R.style.Theme_Material_Dialog_NoActionBar
                : android.R.style.Theme_Material_Light_Dialog_NoActionBar);
    ScrollView sc = new ScrollView(this);
    LinearLayout body = box(null, false);
    sc.addView(body);
    pad(body, 14, quick ? 5 : 9);
    sc.setFillViewport(true);
    if (skin == 2) rule(body, ink, 3);
    if (skin == 0) {
      View handle = new View(this);
      round(handle, line, 4);
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(34), dp(4));
      lp.gravity = Gravity.CENTER;
      body.addView(handle, lp);
    }
    LinearLayout h = box(body, true);
    TextView heading = text(h, t, skin == 1 ? 23 : 20, ink, true);
    if (skin == 0 && quick) {
      heading.setCompoundDrawables(icon(16, 22, accent), null, null, null);
      heading.setCompoundDrawablePadding(dp(8));
    }
    headline(heading, false);
    expand(heading);
    if (skin == 1 && !large() && !english) illustration(h, 1, 76);
    TextView close = btn(h, u("关闭", "Close"), false, () -> dialog.dismiss());
    close.setLayoutParams(new LinearLayout.LayoutParams(dp(64), -2));
    if (quick) {
      LinearLayout frame = box(null, false);
      frame.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1));
      footer = box(frame, true);
      pad(footer, 12, 5);
      dialog.setContentView(frame);
    } else dialog.setContentView(sc);
    Window w = dialog.getWindow();
    w.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    w.setGravity(Gravity.BOTTOM);
    w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    GradientDrawable panel = new GradientDrawable();
    panel.setColor(bg);
    float rad = dp(skin == 0 ? 24 : skin == 1 ? 14 : 0);
    panel.setCornerRadii(new float[] {rad, rad, rad, rad, 0, 0, 0, 0});
    w.setBackgroundDrawable(panel);
    dialog.show();
    w.setLayout(-1, quick ? WindowManager.LayoutParams.MATCH_PARENT : -2);
    return body;
  }

  EditText input(LinearLayout p, String hint, String value, boolean number) {
    EditText v = new EditText(this);
    v.setHint(hint);
    v.setText(value);
    v.setSingleLine(true);
    v.setTextColor(ink);
    v.setHintTextColor(muted);
    round(v, paper, 14);
    if (skin == 1 || skin == 2) {
      GradientDrawable field = new GradientDrawable();
      field.setColor(skin == 2 ? bg : paper);
      field.setCornerRadius(dp(skin == 2 ? 0 : 8));
      field.setStroke(Math.max(1, dp(1)), muted);
      v.setBackground(field);
    }
    v.setTextSize(number ? (hint.equals("0.00") ? (large() ? 26 : skin == 2 ? 32 : 30) : 20) : 16);
    pad(v, 12, 11);
    v.setMinHeight(dp(48));
    if (number)
      v.setInputType(
          InputType.TYPE_CLASS_NUMBER
              | InputType.TYPE_NUMBER_FLAG_DECIMAL
              | InputType.TYPE_NUMBER_FLAG_SIGNED);
    v.setTypeface(type(number));
    if (!number) v.setLetterSpacing(skin == 1 ? .02f : 0);
    if (number) {
      moneyType(v, true);
      v.setHorizontallyScrolling(true);
      v.setContentDescription(hint.equals("0.00") ? u("金额", "Amount") : hint);
    }
    if (number && (hint.equals("0.00") || skin == 2)) v.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
    p.addView(v, new LinearLayout.LayoutParams(-1, -2));
    ((LinearLayout.LayoutParams) v.getLayoutParams()).setMargins(0, dp(3), 0, dp(4));
    return v;
  }

  String val(TextView v) {
    return v.getText().toString().trim();
  }

  TextView pick(LinearLayout p, String name, String[] options, String selected) {
    TextView v = btn(p, selected, false, () -> {});
    v.setOnClickListener(
        x ->
            secureDialog()
                .setTitle(name)
                .setItems(options, (d, i) -> v.setText(options[i]))
                .show());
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

  String name(JSONObject a) {
    return s(a, "note") + " · " + s(a, "category");
  }

  String[] names(boolean all) {
    ArrayList<String> a = new ArrayList<>();
    if (all) a.add(u("全部账户", "All wallets"));
    for (JSONObject r : list("accounts")) a.add(name(r));
    return a.toArray(new String[0]);
  }

  String aid(TextView v) {
    for (JSONObject r : list("accounts")) if (val(v).equals(name(r))) return s(r, "id");
    return "";
  }

  void refresh() {
    if (!accountFilter.isEmpty()) currency = s(acc(accountFilter), "category");
    if(!YearMonth.from(anchor).equals(month)) anchor=month.equals(YearMonth.now())?LocalDate.now():month.atDay(1);
    if(!selectedDay.startsWith(month.toString())) selectedDay="";
    int n = ++serial;
    api(
        "view",
        json(
            "month",
            month.toString(),
            "currency",
            currency,
            "period", page==1?range:"month",
            "anchor", anchor.toString(),
            "day", page==0?selectedDay:"",
            "offset",
            offset,
            "q",
            query,
            "kind",
            filter,
            "account",
            accountFilter),
        p -> {
          if (n == serial) {
            data = p;
            draw();
          }
        });
  }

  void draw() {
    theme();
    root.removeAllViews();
    scroll = new ScrollView(this);
    root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    main = box(null, false);
    pad(main, 14, 4);
    scroll.addView(main);
    toolbar();
    if (page == 3) assets();
    else if (page == 4) more();
    else if (list("accounts").isEmpty()) {
      if (skin == 1) illustration(main, 3, 166);
      else if (skin == 0) illustration(main, 7, 68);
      title(main, u("从一个账户开始", "Start with a wallet"));

      btn(main, u("新建账户", "New wallet"), true, this::newAccount);
    } else {
      if(page==1) reportTabs();
      summary();
      if (page == 0) entries();
      else stats();
    }
    rule(root, skin == 2 ? ink : line, 0);
    bar = box(root, true);
    bar.setBackgroundColor(paper);
    pad(bar, 4, 4);
    for (int i = 0; i < 5; i++) {
      int j = i;
      TextView v =
          btn(
              bar,
              tabs[i],
              i == 2,
              () -> {
                if (j == 2) entry("expense",page==0 && !selectedDay.isEmpty()?json("day",selectedDay):json());
                else {
                  if(j==1 && !selectedDay.isEmpty()) anchor=LocalDate.parse(selectedDay);
                  page = j;
                  offset = 0;
                  refresh();
                }
              });
      int tint = i == 2 ? paper : i == page ? accent : muted;
      v.setTextColor(tint);
      control(v, i == 2 || i == page);
      v.setTextSize(english ? 12 : skin == 2 ? 14 : 13);
      if(english) moneyLine(v);
      pad(v, 0, 4);
      if (i != 2) {
        v.setSelected(i == page);
        if (i == page && skin != 2) round(v, soft, 14);
        else v.setBackgroundColor(paper);
        if (i == page && skin == 2) v.setPaintFlags(v.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
      }
      if (skin != 2) {
        v.setCompoundDrawables(null, icon(4 + i, 21, tint), null, null);
        v.setCompoundDrawablePadding(dp(2));
      }
      if (skin == 1 && i == 2) round(v, accent, 26);
      if (large()) {
        v.setTextSize(14);
        v.setMaxLines(1);
        v.setAutoSizeTextTypeUniformWithConfiguration(
            13, 19, 1, android.util.TypedValue.COMPLEX_UNIT_DIP);
      }
    }
  }

  boolean weekly() { return page == 1 && range.equals("week"); }
  boolean yearly() { return page == 1 && range.equals("year"); }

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

  void toolbar() {
    LinearLayout h = box(main, true);
    if (page >= 3) {
      TextView brand = text(h, u("妙记", "MeowLedger"), 21, ink, true);
      headline(brand, true);
      expand(brand);
    }
    if (page != 3) {
      LinearLayout nav = page == 4 ? box(main, true) : h;
      TextView prev = btn(nav, "‹", false, () -> step(-1));
      String period = weekly() ? s(data,"start").substring(5) + " – " + s(data,"end").substring(5)
          : yearly() ? "" + month.getYear() : month.toString();
      TextView date = btn(nav, period, false, () -> step(0));
      TextView next = btn(nav, "›", false, () -> step(1));
      TextView cur = btn(nav, currency, false, () -> secureDialog().setItems(currencies,(d,i)->{
        currency = currencies[i];
        offset = 0;
        accountFilter = "";
        refresh();
      }).show());
      prev.setContentDescription(u("上一期", "Previous period"));
      next.setContentDescription(u("下一期", "Next period"));
      date.setContentDescription((weekly() ? s(data, "start") + " – " + s(data,"end") : period) + u("，返回今天", ", return to today"));
      for (TextView item : new TextView[]{prev,date,next,cur}) {
        item.setBackgroundColor(bg);
        item.setTextColor(ink);
        pad(item,0,2);
        if (item != date) item.setLayoutParams(new LinearLayout.LayoutParams(dp(item == cur ? 55 : 48),-2));
        item.setTextSize(item == cur ? 15 : item == date ? 19 : 25);
        if (item == date || item == cur) moneyLine(item);
      }
      date.setTypeface(type(true));
    }
    TextView toggle = btn(h,dark ? u("浅色", "Light") : u("深色", "Dark"),false,()->{dark=!dark;draw();});
    toggle.setLayoutParams(new LinearLayout.LayoutParams(dp(48),-2));
    pad(toggle,0,0);
    toggle.setBackgroundColor(bg);
    toggle.setTextSize(13);
    moneyLine(toggle);
    rule(main,skin==2 ? ink : line,skin==2 ? 2 : 0);
  }

  void summary() {
    LinearLayout b = box(main,false);
    pad(b,0,7);
    LinearLayout split = box(b,!large());
    for (String key : new String[]{"spent","income"}) {
      boolean spent = key.equals("spent");
      LinearLayout column = box(split,false);
      if (!large()) expand(column);
      pad(text(column,spent?u("净支出", "Net spend"):u("收入", "Income"),14,muted,false),1,1);
      TextView amount = text(column,cash(data,key),skin==2?27:24,spent?ink:accent,true);
      pad(amount,1,2);
      amount.setMinHeight(dp(34));
      if (amount.length() > 6 || large() || skin == 1) moneyLine(amount);
    }
    if (skin==1 && !large()) illustration(split,page==1?2:0,65);
    long budget = minor(data,"budget"), spent = minor(data,"spent");
    if (budget > 0 && !weekly() && !yearly()) {
      text(b,(spent<=budget?u("预算剩余　", "Remaining "):u("超出预算　", "Over budget "))+Ledger.money(Math.abs(budget-spent))
          +" / "+Ledger.money(budget),14,ink,false);
      ProgressBar progress = new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
      progress.setProgressTintList(android.content.res.ColorStateList.valueOf(accent));
      progress.setProgress(spent<=0?0:spent>=budget?100:(int)(spent*100.0/budget));
      b.addView(progress);
    }
  }

  long net(String date) {
    return minor(data.optJSONObject("earnings"),date)-minor(data.optJSONObject("days"),date);
  }

  String signed(long value) {
    return (value>0?"+":"")+Ledger.money(value);
  }

  void selectDay(String date) {
    if (dialog != null) dialog.dismiss();
    selectedDay = date;
    offset = 0;
    refresh();
  }

  void calendar() {
    LinearLayout b = sheet(month + " · " + currency);
    pad(b,2,8);
    LinearLayout h = box(b,true);
    expand(text(h,u("每日结余", "Daily net"),16,ink,true));
    btn(h,u("全部日期", "All dates"),false,()->selectDay(""));
    // Keep a 48dp target even when seven columns cannot fit. Compact dates carry
    // their own weekday, so wrapping a week does not imply a different day.
    android.content.res.Configuration config = getResources().getConfiguration();
    boolean compact = config.fontScale > 1.15f || config.screenWidthDp < 340;
    int columns = large() ? 2 : config.fontScale > 1.15f ? 3 : compact ? 4 : 7;
    String[] names = u("一 二 三 四 五 六 日", "Mon Tue Wed Thu Fri Sat Sun").split(" ");
    if (!compact) {
      LinearLayout header = box(b, true);
      for (String day : names) {
        TextView v = text(header, day.substring(0, 1), 13, muted, false);
        expand(v);
        v.setGravity(Gravity.CENTER);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
      }
    }
    int lead = compact ? 0 : month.atDay(1).getDayOfWeek().getValue() - 1;
    LinearLayout week = null;
    int slots = (lead + month.lengthOfMonth() + columns - 1) / columns * columns;
    for (int i = 0; i < slots; i++) {
      if (i % columns == 0) week = box(b, true);
      int n = i - lead + 1;
      LinearLayout cell = box(week, false);
      expand(cell);
      if (n < 1 || n > month.lengthOfMonth()) continue;
      LocalDate day = month.atDay(n);
      String date = day.toString();
      String weekday = names[day.getDayOfWeek().getValue() - 1];
      long value = net(date);
      boolean selected = date.equals(selectedDay);
      boolean filled = data.optJSONObject("earnings").has(date) || data.optJSONObject("days").has(date);
      String amount = filled ? signed(value) : "";
      TextView number = text(cell,n + (compact ? u(" 周", " ") + weekday : ""),15,selected?paper:ink,selected || date.equals(LocalDate.now().toString()));
      String display=amount.endsWith(".00")?amount.substring(0,amount.length()-3):amount;
      if (display.length() > (compact ? 9 : 7)) display = value < 0 ? "−…" : "+…";
      TextView money = text(cell,display,12,selected?paper:value>0?accent:muted,false);
      number.setGravity(Gravity.CENTER);
      money.setGravity(Gravity.CENTER);
      pad(number,0,2);
      pad(money,0,1);
      money.setMinHeight(dp(20));
      moneyLine(money);
      cell.setMinimumHeight(dp(52));
      cell.setGravity(Gravity.CENTER);
      round(cell, selected ? accent : Color.TRANSPARENT, 10);
      cell.setOnFocusChangeListener((v, focused) ->
          ((GradientDrawable) v.getBackground()).setStroke(focused ? dp(2) : 0, selected ? paper : accent));
      number.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
      money.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
      cell.setAccessibilityDelegate(new View.AccessibilityDelegate() {
        @Override public void onInitializeAccessibilityNodeInfo(
            View host, android.view.accessibility.AccessibilityNodeInfo info) {
          super.onInitializeAccessibilityNodeInfo(host, info);
          info.setClassName(Button.class.getName());
        }
      });
      cell.setSelected(selected);
      cell.setFocusable(true);
      cell.setContentDescription(date + u(" 周", " ") + weekday
          + (filled ? u(" 结余 ", " Net ") + currency + " " + amount : ""));
      cell.setOnClickListener(v->selectDay(selected?"":date));
    }
  }

  String posted(JSONObject row) {
    try {
      return Instant.parse(s(row,"stamp")).atZone(ZoneId.systemDefault())
          .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm",Locale.ROOT));
    } catch (java.time.DateTimeException ignored) { return ""; }
  }

  int categorySymbol(String key) {
    switch (key) {
      case "Food":
      case "餐饮":
        return 9;
      case "Travel":
      case "交通":
        return 10;
      case "Shop":
      case "购物":
        return 11;
      case "Home":
      case "居家":
        return 13;
      case "Fun":
      case "娱乐":
        return 15;
      default:
        return 4;
    }
  }

  void bringAboveDivider(LinearLayout row, TextView price) {
    if (skin == 2) {
      row.removeView(price);
      row.addView(price, row.getChildCount() - 1);
    }
  }

  void entries() {
    LinearLayout h = box(main, true);
    TextView section = text(h,selectedDay.isEmpty()?u("本月明细", "Entries"):selectedDay.substring(5)+" ×",18,ink,true);
    if(!selectedDay.isEmpty()){
      section.setFocusable(true);
      section.setOnClickListener(v->selectDay(""));
      section.setContentDescription(u("全部日期", "All dates"));
      section.setMinHeight(dp(48));
      section.setGravity(Gravity.CENTER_VERTICAL);
    }
    headline(section, false);
    expand(section);
    TextView calendar=btn(h,u("日历", "Dates"),false,this::calendar);
    calendar.setLayoutParams(new LinearLayout.LayoutParams(dp(52),-2));
    calendar.setBackgroundColor(bg);
    TextView search=btn(
        h,
        query.isEmpty() && filter.isEmpty() && accountFilter.isEmpty() ? u("搜索与筛选", "Filter") : u("已筛选 · 修改", "Edit filter"),
        false,
        this::search);
    search.setLayoutParams(new LinearLayout.LayoutParams(dp(96),-2));
    pad(search,0,0);
    search.setBackgroundColor(bg);
    search.setTextSize(14);
    String day = "";
    for (JSONObject r : list("rows")) {
      if (!day.equals(s(r, "day"))) {
        day = s(r, "day");
        rule(main,line,0);
        LinearLayout group=box(main,!large());
        TextView dateLabel=text(group,day.substring(5).replace("-"," / ")+"  "+
            u("周一 周二 周三 周四 周五 周六 周日","Mon Tue Wed Thu Fri Sat Sun").split(" ")[LocalDate.parse(day).getDayOfWeek().getValue()-1],13,ink,true);
        if(!large()) expand(dateLabel);
        if(query.isEmpty() && filter.isEmpty() && accountFilter.isEmpty())
          text(group,u("结余　", "Net ")+signed(net(day)),13,muted,false).setGravity(Gravity.END);
        rule(main,line,0);
      }
      String k = s(r, "kind");
      boolean walletTransfer = k.equals("transfer") && !accountFilter.isEmpty();
      boolean incoming = walletTransfer && accountFilter.equals(s(r, "dest"));
      boolean plus = k.equals("income") || k.equals("refund");
      String sign = plus || incoming ? "+" : k.equals("transfer") && !walletTransfer ? "↔ " : "−";
      LinearLayout b = box(main, false), l = box(b, true), left = box(l, false);
      expand(left);
      pad(b,0,6);
      if (skin != 2) {
        int ix =
            k.equals("transfer") ? 14 : k.equals("income") ? 12 : categorySymbol(s(r, "category"));
        ImageView badge = new ImageView(this);
        badge.setImageDrawable(new PocketArt(ix, dark, accent));
        pad(badge, 8, 8);
        round(badge, soft, skin == 1 ? 22 : 12);
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(dp(37), dp(37));
        badgeLp.rightMargin = dp(9);
        l.addView(badge, 0, badgeLp);
      }
      if (skin == 2) {
        rule(b, line, 0);
        ((LinearLayout.LayoutParams) b.getLayoutParams()).setMargins(0, 0, 0, 0);
      }
      TextView brief =
          text(left, s(r, "note").isEmpty() ? s(r, "category") : s(r, "note"), skin == 1 ? 17 : 16, ink, skin == 0);
      pad(brief,0,1);
      brief.setMaxLines(large() ? 2 : 1);
      brief.setEllipsize(android.text.TextUtils.TruncateAt.END);
      TextView caption =
          text(
              left,
              k.equals("transfer")
                  ? s(acc(s(r, "account")), "category") + " → " + s(acc(s(r, "dest")), "category")
                  : (k.equals("refund") ? u("退款 · ", "Refund · ") : "")
                      + (s(r,"note").isEmpty() ? "" : s(r,"category")+"  ")
                      + posted(r)
                      + (r.optInt("pic") > 0 ? u(" · 图", " · Image") : ""),
              13,
              muted,
              false);
      pad(caption,0,1);
      caption.setMaxLines(2);
      caption.setEllipsize(android.text.TextUtils.TruncateAt.END);
      TextView price =
          text(
              large() ? b : l,
              sign + cash(r, incoming ? "received" : "amount"),
              17,
              plus ? accent : ink,
              skin != 1);
      if (large()) {
        price.setGravity(Gravity.END);
        bringAboveDivider(b, price);
      } else price.setMaxWidth(dp(getResources().getConfiguration().screenWidthDp * 46 / 100));
      if (price.length() > 9 && !large() || price.length() > 13) {
        price.setMinHeight(dp(35));
        moneyLine(price);
      }
      b.setFocusable(true);
      b.setMinimumHeight(dp(58));
      b.setOnClickListener(v -> api("detail", json("id", s(r, "id")), this::detail));
    }
    if (list("rows").isEmpty()) {
      if (skin == 1) illustration(main, 3, 106);
      text(main, u("暂无匹配的明细", "No matching entries"), 15, muted, false);
    }
    LinearLayout more = box(main, true);
    if (offset > 0)
      btn(
          more,
          u("上一页", "Previous"),
          false,
          () -> {
            offset -= 50;
            refresh();
          });
    if (list("rows").size() == 50)
      btn(
          more,
          u("下一页", "Next"),
          false,
          () -> {
            offset += 50;
            refresh();
          });
  }

  void search() {
    LinearLayout b = sheet(u("本月搜索", "Filter entries"));
    EditText q = input(b, u("分类或备注", "Category or note"), query, false);
    TextView k = pick(b, u("类型", "Type"), Arrays.copyOf(labels, 5), label(filter));
    TextView a =
        pick(b, u("账户", "Wallets"), names(true), accountFilter.isEmpty() ? u("全部账户", "All wallets") : name(acc(accountFilter)));
    btn(
        b,
        u("查看结果", "Show results"),
        true,
        () -> {
          filter = kinds[Arrays.asList(labels).indexOf(val(k))];
          accountFilter = aid(a);
          query = val(q);
          offset = 0;
          dialog.dismiss();
          refresh();
        });
    btn(
        b,
        u("清除筛选", "Clear filters"),
        false,
        () -> {
          query = filter = accountFilter = selectedDay = "";
          offset = 0;
          dialog.dismiss();
          refresh();
        });
  }

  void reportTabs() {
    LinearLayout tabs=box(main,true);
    String[] ranges={"week","month","year"};
    for(int i=0;i<3;i++){
      String value=ranges[i];
      btn(tabs,u("周 月 年","Week Month Year").split(" ")[i],range.equals(value),()->{range=value;refresh();});
    }
  }

  void stats() {
    Report.trend(this,byIncome);
    if(!yearly() && !weekly())
    btn(
        main,
        u("设置本月预算", "Set monthly budget"),
        false,
        () -> {
          LinearLayout b = sheet(month + " · " + currency);
    pad(b,2,8);
          EditText v = input(b, u("预算", "Budget"), cash(data, "budget"), true);
          btn(
              b,
              u("确认设置预算", "Set budget"),
              true,
              () ->
                  save(
                      json(
                          "kind",
                          "budget",
                          "category",
                          currency,
                          "amount",
                          val(v),
                          "day",
                          month.atDay(1).toString(),
                          "confirm",
                          true),
                      false));
        });
    Report.categories(this, data.optJSONObject(byIncome?"sources":"categories"),byIncome);
  }

  void assets() {
    themeHeader(main, u("资产总览", "Balances"), 0);
    JSONObject totals = data.optJSONObject("totals");
    LinearLayout card = card(main, hero);
    for (Iterator<String> it = totals.keys(); it.hasNext(); ) {
      String k = it.next();
      text(card, k + "　" + cash(totals, k), 22, skin == 0 ? Color.WHITE : ink, true);
    }
    title(main, u("我的账户", "Wallets"));
    for (JSONObject a : list("accounts")) {
      rule(main,line,0);
      LinearLayout item=box(main,false);
      pad(item,0,8);
      pair(item,name(a)+"  ›",cash(a,"balance"));
      item.setMinimumHeight(dp(52));
      item.setFocusable(true);
      item.setOnClickListener(v->{
        accountFilter=s(a,"id");
        currency=s(a,"category");
        query=filter=selectedDay="";
        offset=page=0;
        refresh();
      });
    }
    btn(main, u("＋ 新建账户", "＋ New wallet"), true, this::newAccount);
  }

  void newAccount() {
    LinearLayout b = sheet(u("新建账户", "New wallet"));
    EditText n = input(b, u("账户名称", "Wallet name"), "", false);
    TextView c = pick(b, u("币种", "Currency"), currencies, currency);
    text(b, u("期初余额", "Opening balance"), 14, muted, false);
    EditText v = input(b, u("期初余额", "Opening balance"), "0", true);
    btn(
        b,
        u("创建账户", "Create wallet"),
        true,
        () ->
            save(
                json("kind", "account", "note", val(n), "category", val(c), "amount", val(v)),
                false));
  }

  void entry(String k, JSONObject previous) {
    if (list("accounts").isEmpty()) {
      newAccount();
      return;
    }
    boolean transfer = k.equals("transfer"),
        refund = k.equals("refund"),
        rule = k.equals("rule"),
        normal = !refund && !rule;
    LinearLayout b = sheet(rule ? u("每月支出", "Monthly bill") : refund ? u("原单退款", "Refund") : u("记一笔", "Add"), true);
    LinearLayout group = box(b, true);
    String uid = UUID.randomUUID().toString();
    EditText amount = input(b, "0.00", previous.optString("draftAmount"), true);
    amount.setBackgroundColor(bg);
    rule(b,accent,2);
    JSONObject initial = list("accounts").get(0);
    for (JSONObject a : list("accounts"))
      if (s(a, "category").equals(currency)) {
        initial = a;
        break;
      }
    if (previous.has("account")) initial = acc(s(previous, "account"));
    TextView source =
        refund
            ? text(b, name(initial), 16, ink, true)
            : pick(b, u("选择账户", "From wallet"), names(false), name(initial));
    String[] names = names(false);
    TextView dest =
        transfer
            ? pick(
                b,
                u("转入账户", "To wallet"),
                names,
                names.length > 1 && names[0].equals(val(source)) ? names[1] : names[0])
            : null;
    EditText received = transfer ? input(b, u("到账金额 · 同币种可留空", "Received if currencies differ"), "", true) : null;
    String category = previous.optString("category", k.equals("income") ? u("工资", "Salary") : u("餐饮", "Food"));
    LinearLayout chips = box(b, true);
    EditText cat = transfer || refund ? null : input(b, u("自定义分类", "Category"), category, false);
    if (cat != null) {
      for (String option : (k.equals("income") ? u("工资 奖金 理财 其他", "Salary Bonus Yield Other") : u("餐饮 交通 购物 居家 娱乐", "Food Travel Shop Home Fun")).split(" "))
        {
          TextView chip=btn(chips, option, false, () -> cat.setText(option));
          if(!large() && skin!=2)
            chip.setCompoundDrawables(null,icon(k.equals("income")?12:categorySymbol(option),19,ink),null,null);
        }
      Runnable mark =
          () -> {
            for (int i = 0; i < chips.getChildCount(); i++) {
              TextView v = (TextView) chips.getChildAt(i);
              boolean active = v.getText().toString().equals(val(cat));
              v.setSelected(active);
              control(v, active);
              v.setTextSize(english?12:14);
              pad(v, 1, 6);
              v.setTextColor(active ? paper : accent);
              if(!large() && skin!=2) v.setCompoundDrawables(null,icon(k.equals("income")?12:categorySymbol(val(v)),19,active?paper:accent),null,null);
              round(v, active ? accent : skin == 1 ? soft : paper, 14);
            }
          };
      cat.addTextChangedListener(
          new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

            public void onTextChanged(CharSequence s, int a, int b, int c) {}

            public void afterTextChanged(android.text.Editable value) {
              mark.run();
            }
          });
      mark.run();
    }
    EditText note = input(b, u("备注 · 可选", "Note"), previous.optString("draftNote"), false);
    LinearLayout options = box(b, !large());
    TextView date =
        btn(
            options,
            refund
                ? LocalDate.now().toString()
                : previous.optString("day", LocalDate.now().toString()),
            false,
            () -> {});
    date.setOnClickListener(
        x -> {
          LocalDate d = LocalDate.parse(val(date));
          new DatePickerDialog(
                  this,
                  (picker, y, m, day) -> date.setText(LocalDate.of(y, m + 1, day).toString()),
                  d.getYear(),
                  d.getMonthValue() - 1,
                  d.getDayOfMonth())
              .show();
        });
    photo = previous.optString("draftPhoto");
    loadingPhoto = false;
    if (!rule)
      photoBtn =
          btn(
              options,
              u("＋ 图片", "＋ Image"),
              false,
              () -> {
                if (photo.isEmpty()) open(11, "image/*");
                else {
                  photo = "";
                  photoBtn.setText(u("＋ 图片", "＋ Image"));
                }
              });
    else text(b, u("所选日期为首次账单日。小月自动取月末。", "First due date. Shorter months use the last day."), 13, muted, false);
    if(!rule && !photo.isEmpty()) photoBtn.setText(u("移除图片","Remove image"));
    if(normal) for(String type:new String[]{"expense","income","transfer"})
      btn(group,label(type),type.equals(k),()->{
        if(type.equals(k)) return;
        if(loadingPhoto){ show(u("请等图片读取完成","Wait for the image to load."));return; }
        entry(type,json("draftAmount",val(amount),"draftNote",val(note),"account",aid(source),
            "day",val(date),"draftPhoto",photo));
      });
    Consumer<Boolean> submit =
        again -> {
          if (loadingPhoto) {
            show(u("请等图片读取完成", "Wait for the image to load."));
            return;
          }
          JSONObject p =
              json(
                  "kind",
                  k,
                  "id",
                  uid,
                  "account",
                  aid(source),
                  "amount",
                  val(amount),
                  "category",
                  transfer ? u("转账", "Transfer") : refund ? category : val(cat),
                  "note",
                  val(note),
                  "day",
                  val(date),
                  "pic",
                  photo,
                  "dest",
                  transfer ? aid(dest) : "",
                  "received",
                  transfer ? val(received) : "0",
                  "link",
                  refund ? s(previous, "id") : "");
          save(p, again);
        };
    LinearLayout actions = footer;
    if (normal && !transfer) btn(actions, u("保存并再记", "Save + next"), false, () -> submit.accept(true));
    btn(actions, u("保存", "Save"), true, () -> submit.accept(false));
    amount.requestFocus();
    dialog
        .getWindow()
        .setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
  }

  void save(JSONObject p, boolean again) {
    if (saving) return;
    saving = true;
    api(
        "add",
        p,
        r -> {
          saving = false;
          if (dialog != null) dialog.dismiss();
          String k = s(p, "kind");
          if (k.equals("account")) currency = s(p, "category");
          if (!s(p, "account").isEmpty()) currency = s(acc(s(p, "account")), "category");
          selectedDay="";
          if (p.has("day")) month = YearMonth.from(LocalDate.parse(s(p, "day")));
          offset = 0;
          refresh();
          if (again) entry(k, p);
          else show(u("已保存", "Saved"));
        });
  }

  String sourceAmount(JSONObject r) {
    String code = s(r, "kind").equals("transfer") ? s(acc(s(r, "account")), "category") + " " : "";
    return code + cash(r, "amount");
  }

  void cancel(JSONObject r) {
    confirm(
        s(r, "kind").equals("rule") ? u("停止周期账单", "Stop bill") : u("撤销此笔", "Reverse entry"),
        s(r, "day") + " · " + s(r, "category") + " · " + sourceAmount(r) + "\n" + s(r, "note"),
        () ->
            save(json("kind", "void", "amount", "0", "link", s(r, "id"), "confirm", true), false));
  }

  void detail(JSONObject r) {
    LinearLayout b = sheet(label(s(r, "kind")) + "　" + sourceAmount(r));
    text(
        b,
        s(r, "day") + " · " + name(acc(s(r, "account"))) + " · " + s(r, "category"),
        15,
        ink,
        false);
    if (!s(r, "dest").isEmpty())
      text(b, u("到账 ", "Received ") + name(acc(s(r, "dest"))) + " " + cash(r, "received"), 16, ink, true);
    if(!s(r,"note").isEmpty()) text(b, s(r,"note"),16,ink,false);
    if(!posted(r).isEmpty()) text(b,u("入账时间　", "Posted ")+posted(r),13,muted,false);
    String pic = s(r, "pic");
    if (!pic.isEmpty()) {
      byte[] bytes = Base64.getDecoder().decode(pic.substring(pic.indexOf(',') + 1));
      BitmapFactory.Options o = new BitmapFactory.Options();
      o.inJustDecodeBounds = true;
      BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
      o.inJustDecodeBounds = false;
      o.inSampleSize = Math.max(1, Math.max(o.outWidth, o.outHeight) / 720);
      ImageView image = new ImageView(this);
      image.setContentDescription(u("附件", "Attachment"));
      image.setImageBitmap(BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o));
      b.addView(image, -1, dp(180));
    }
    if (s(r, "kind").equals("expense")) btn(b, u("原单退款", "Refund"), true, () -> entry("refund", r));
    btn(b, u("撤销此笔", "Reverse entry"), false, () -> cancel(r));
  }

  void appearance() {
    themeHeader(main, u("外观", "Appearance"), 3);
    LinearLayout t = box(main, true);
    for (int i = 0; i < 3; i++) {
      int n = i;
      btn(
          t,
          styles[i],
          i == skin,
          () -> {
            if (skin == n) return;
            skin = n;
            draw();
          });
    }
    LinearLayout sample = box(main, false);
    pad(sample,0,6);
    text(sample, u("字体 · ","Font · ") + (skin == 1 && face == 0 ? u("站酷快乐体标题", "ZCOOL KuaiLe titles") : faces[family()]) + (face == 0 ? u("  /  跟随主题", "  / Theme") : ""), 14, muted, false);
    text(sample, u("日常钱包  Wallet", "Daily wallet"), 17, ink, skin == 0);
    text(sample, "SGD −1,280.50   ¥ 36.00", 16, ink, false);
    LinearLayout all = box(main, true);
    for (int n = 1; n < faces.length; n++) {
      int choice = n;
      btn(
          all,
          faces[n],
          face == n,
          () -> {
            if (face == choice) return;
            face = choice;
            draw();
          });
    }
    btn(
        main,
        faces[0],
        face == 0,
        () -> {
          if (face == 0) return;
          face = 0;
          draw();
        });
  }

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
    btn(b,u("配对与恢复", "Pairing and recovery"),false,()->secureDialog().setTitle(u("配对与恢复", "Pairing and recovery"))
        .setMessage(u("端到端加密。核实服务地址。设备码一机一码，两项均为 64 位小写十六进制。恢复密钥请单独离线保存。\n\n", "Verify the server. Use a unique code per device. Both credentials need 64 lowercase hex characters. Keep the recovery key offline.\n\n")
            +u("换机用空账本、新设备码和原密钥。密钥丢失后服务端无法恢复。旧设备需另行撤权。\n\n", "Start with an empty ledger, a new device code and your original key. Lost keys cannot be recovered. Revoke old devices separately.\n\n")
            +u("仅同步已入账记录和原图。核对时间只代表本机进度。冲突时分别导出备份，保留原库，人工核对后再迁入新库。", "Only posted entries and images sync. The timestamp reflects this device. For conflicts, back up both ledgers, keep the originals and reconcile before migrating."))
        .setPositiveButton(u("关闭", "Close"),null).show());
  }

  void syncPanel(JSONObject state, boolean pair) {
    LinearLayout b=sheet(pair?(state.optBoolean("enabled")?u("解锁设备", "Unlock"):u("自建服务", "Self-hosted sync")):u("私人同步", "Private sync"));
    syncDialog=pair?null:dialog;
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

  void more() {
    appearance();
    btn(main,english?"简体中文":"English",false,()->{
      prefs.edit().putBoolean("english",!english).apply();
      readLanguage();
      draw();
    });
    title(main, u("每月账单", "Monthly bills"));
    for (JSONObject r : list("rules")) {
      LinearLayout c = box(main, false);
      text(c, s(r, "due") + " · " + s(r, "note") + "　" + cash(r, "amount"), 16, ink, true);
      text(c, name(acc(s(r, "account"))) + " · " + s(r, "category"), 14, muted, false);
      LinearLayout actions = box(c, true);
      if (!r.optBoolean("paid"))
        btn(
            actions,
            u("确认入账", "Approve"),
            true,
            () ->
                save(
                    json(
                        "kind",
                        "expense",
                        "amount",
                        cash(r, "amount"),
                        "day",
                        s(r, "due"),
                        "category",
                        s(r, "category"),
                        "account",
                        s(r, "account"),
                        "link",
                        s(r, "id"),
                        "note",
                        s(r, "note")),
                    false));
      else expand(text(actions, u("本月已记", "Already posted"), 14, muted, false));
      btn(actions, u("停用", "Stop"), false, () -> cancel(r));
    }
    btn(main, u("＋ 每月固定支出", "＋ Monthly bill"), false, () -> entry("rule", json()));
    title(main, u("本机数据", "Local data"));
    btn(main, u("私人同步", "Private sync"), false, () -> syncRequest(json()));
    btn(
        main,
        u("最近 100 项变更", "Last 100 changes"),
        false,
        () ->
            api(
                "history",
                json(),
                out -> {
                  LinearLayout b = sheet(u("变更记录", "Activity"));
                  for (JSONObject r : rows(out.optJSONArray("items"))) {
                    LinearLayout c = card(b, paper);
                    text(
                        c,
                        s(r, "day")
                            + " · "
                            + label(s(r, "kind"))
                            + " · "
                            + s(r, "category")
                            + " · "
                            + cash(r, "amount"),
                        15,
                        ink,
                        true);
                    text(
                        c,
                        s(r, "note")
                            + "\n"
                            + s(r, "origin")
                            + " · "
                            + s(r, "stamp")
                            + "\n"
                            + s(r, "id")
                            + " "
                            + s(r, "link"),
                        12,
                        muted,
                        false);
                  }
                }));
    for (String format : new String[] {"json", "csv"})
      btn(
          main,
          u("导出 ", "Export ") + format.toUpperCase(Locale.ROOT),
          false,
          () ->
              confirm(
                  u("导出明文备份", "Export unencrypted backup"),
                  u("包含所有账户、流水和原始附件，请保存到安全位置。", "Includes all wallets, entries and attachments. Save privately."),
                  () -> {
                    exportFormat = format;
                    Intent i =
                        new Intent(Intent.ACTION_CREATE_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE)
                            .setType(format.equals("json") ? "application/json" : "text/csv")
                            .putExtra(Intent.EXTRA_TITLE, "meow-" + LocalDate.now() + "." + format);
                    startActivityForResult(i, 12);
                  }));
    btn(main, u("导入备份", "Import backup"), false, () -> open(13, "*/*"));
    btn(main, u("通用模板导入", "Import template"), false, () -> open(14, "*/*"));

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
    if (code == 11 && photoBtn != null) {
      TextView target = photoBtn;
      loadingPhoto = true;
      target.setText(u("读取中…", "Loading…"));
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
            if (photoBtn == target) {
              loadingPhoto = false;
              photo = s(r, "pic");
              target.setText(u("移除图片", "Remove image"));
            }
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
      async(
          () -> {
            JSONObject args =
                json(
                    "data",
                    new String(read(uri, Ledger.LIMIT), StandardCharsets.UTF_8),
                    "template",
                    code == 14,
                    "confirm",
                    true);
            return ledger.call("preview", args).put("args", args);
          },
          r ->
              confirm(
                  code == 14 ? u("模板无校验码", "Unverified template") : u("备份校验通过", "Backup verified"),
                  u("新增 ", "New ") + r.optInt("added") + u(" 条，跳过 ", " , skip ") + r.optInt("skipped") + u(" 条。确认合并？", " . Merge?"),
                  () ->
                      api(
                          "import",
                          r.optJSONObject("args"),
                          done -> {
                            refresh();
                            show(u("已导入", "Imported"));
                          })));
    } else show(u("请重新选择文件", "Select the file again."));
  }
}
