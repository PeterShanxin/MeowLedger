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
  final String[] faces = {"跟随主题", "无衬线", "衬线", "等宽"};
  final String[] styles = {"经典", "妙绘", "极简"};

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
  YearMonth month = YearMonth.now();
  JSONObject data;
  final String[] currencies = "SGD MYR CNY USD EUR GBP HKD AUD CAD NZD THB".split(" ");
  final String[] tabs = {"明细", "统计", "记一笔", "账户", "更多"};
  final String[] kinds = {
    "", "expense", "income", "transfer", "refund", "account", "budget", "rule", "void"
  };
  final String[] labels = {"全部", "支出", "收入", "转账", "退款", "账户", "预算", "周期账单", "撤销"};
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

  static String cash(JSONObject r, String k) {
    return Ledger.money(Long.parseLong(r.optString(k, "0")));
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
                    if (photoBtn != null) photoBtn.setText("＋ 图片");
                  }
                  if (!isDestroyed()) show("未完成 · " + e.getMessage());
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
                show(s(status,"message"));
              if("denied".equals(s(status,"state"))) show("授权失败，请重新配对");
            });
          };
          created.revoked=()->{
            try { if(device.present()) device.forget(); }
            catch(Exception e) { runOnUiThread(()->show("无法清除本机密钥，请重试锁定")); }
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
    round(v, primary ? accent : skin == 1 ? soft : paper, 14);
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
        .setNegativeButton("取消", null)
        .setPositiveButton("确认", (d, i) -> ok.run())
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
    if (skin == 0) {
      heading.setCompoundDrawables(icon(16, 22, accent), null, null, null);
      heading.setCompoundDrawablePadding(dp(8));
    }
    headline(heading, false);
    expand(heading);
    if (skin == 1 && !large()) illustration(h, 1, 76);
    TextView close = btn(h, "关闭", false, () -> dialog.dismiss());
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
      v.setContentDescription(hint.equals("0.00") ? "金额" : hint);
    }
    if (number && skin == 2) v.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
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
    if (all) a.add("全部账户");
    for (JSONObject r : list("accounts")) a.add(name(r));
    return a.toArray(new String[0]);
  }

  String aid(TextView v) {
    for (JSONObject r : list("accounts")) if (val(v).equals(name(r))) return s(r, "id");
    return "";
  }

  void refresh() {
    int n = ++serial;
    api(
        "view",
        json(
            "month",
            month.toString(),
            "currency",
            currency,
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
    pad(main, 16, 12);
    scroll.addView(main);
    LinearLayout header = box(main, true);
    TextView word = text(header, "妙记", skin == 1 ? 26 : 21, ink, true);
    expand(word);
    if (skin == 0) {
      word.setCompoundDrawables(icon(4, 24, accent), null, null, null);
      word.setCompoundDrawablePadding(dp(7));
    }
    headline(word, true);
    TextView toggle =
        btn(
            header,
            dark ? "浅色" : "深色",
            false,
            () -> {
              dark = !dark;
              draw();
            });
    toggle.setLayoutParams(new LinearLayout.LayoutParams(dp(64), -2));
    if (skin == 2) rule(main, ink, 2);
    if (page != 3) {
      LinearLayout nav = box(main, true);
      btn(
          nav,
          "‹",
          false,
          () -> {
            month = month.minusMonths(1);
            offset = 0;
            refresh();
          });
      TextView m =
          btn(
              nav,
              month.toString(),
              false,
              () -> {
                month = YearMonth.now();
                offset = 0;
                refresh();
              });
      ((LinearLayout.LayoutParams) m.getLayoutParams()).weight = 2;
      btn(
          nav,
          "›",
          false,
          () -> {
            month = month.plusMonths(1);
            offset = 0;
            refresh();
          });
      TextView cur =
          btn(
              nav,
              currency,
              false,
              () ->
                  secureDialog()
                      .setItems(
                          currencies,
                          (d, i) -> {
                            currency = currencies[i];
                            offset = 0;
                            accountFilter = "";
                            refresh();
                          })
                      .show());
      ((LinearLayout.LayoutParams) cur.getLayoutParams()).weight = 1.5f;
      if (skin != 0)
        for (int i = 0; i < 4; i++) {
          TextView item = (TextView) nav.getChildAt(i);
          item.setBackgroundColor(bg);
          item.setTextColor(ink);
          pad(item, 0, 6);
        }
      m.setTypeface(type(true));
      m.setTextSize(15);
      m.setMaxLines(1);
      m.setMinHeight(dp(48));
      moneyLine(m);
      if (skin == 2) rule(main, ink, 1);
      nav.getChildAt(0).setContentDescription("上个月");
      nav.getChildAt(2).setContentDescription("下个月");
    }
    if (page == 3) assets();
    else if (page == 4) more();
    else if (list("accounts").isEmpty()) {
      if (skin == 1) illustration(main, 3, 166);
      else if (skin == 0) illustration(main, 7, 68);
      title(main, "从一个账户开始");
      text(main, "先给钱包取个名字，选择记账币种。", 14, muted, false);
      btn(main, "新建账户", true, this::newAccount);
    } else {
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
                if (j == 2) entry("expense", json());
                else {
                  page = j;
                  offset = 0;
                  refresh();
                }
              });
      int tint = i == 2 ? paper : i == page ? accent : muted;
      v.setTextColor(tint);
      control(v, i == 2 || i == page);
      v.setTextSize(skin == 2 ? 14 : 13);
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

  void summary() {
    int fg = skin == 0 ? Color.WHITE : ink;
    LinearLayout b = card(main, hero);
    pad(b, skin == 0 ? 17 : 2, skin == 0 ? 15 : 5);
    if (skin == 0) {
      b.setBackground(
          new android.graphics.drawable.GradientDrawable() {
            {
              setColor(hero);
              setCornerRadius(dp(23));
            }

            final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);

            public void draw(Canvas canvas) {
              super.draw(canvas);
              canvas.save();
              Path clip = new Path();
              clip.addRoundRect(new RectF(getBounds()), dp(23), dp(23), Path.Direction.CW);
              canvas.clipPath(clip);
              stroke.setStyle(Paint.Style.STROKE);
              stroke.setStrokeWidth(dp(1));
              stroke.setColor(0x23d2ffde);
              for (int i = 0; i < 12; i++)
                canvas.drawCircle(getBounds().right + dp(9), -dp(9), dp(42 + i * 6), stroke);
              canvas.restore();
            }
          });
    }
    LinearLayout split = box(b, true), amounts = box(split, false);
    expand(amounts);
    TextView unit = text(amounts, "本月净支出　·　" + currency, 13, fg, false);
    unit.setLetterSpacing(skin == 2 ? .045f : .018f);
    TextView amount = text(amounts, cash(data, "spent"), skin == 1 ? 36 : skin == 2 ? 40 : 38, fg, skin != 1);
    if (skin == 2) amount.setGravity(Gravity.END);
    if (cash(data, "spent").length() > 6 || large() || skin == 1) moneyLine(amount);
    amount.setMinHeight(dp(45));
    TextView earned = text(amounts, "收入　+" + cash(data, "income"), 14, fg, false);
    if (!large() && cash(data, "income").length() > 7) {
      earned.setMinHeight(dp(25));
      moneyLine(earned);
    }
    if (skin == 2) earned.setGravity(Gravity.END);
    if (skin == 1 && !large() && cash(data, "spent").length() < 8)
      illustration(
          split,
          page == 1 ? 2 : 0,
          Math.min(155, getResources().getConfiguration().screenWidthDp * 39 / 100));
    if (skin == 2) rule(b, ink, 1);
    long budget = Long.parseLong(s(data, "budget")), spent = Long.parseLong(s(data, "spent"));
    if (budget > 0) {
      text(
          b,
          (spent <= budget ? "预算剩余　" : "超出预算　")
              + Ledger.money(Math.abs(budget - spent))
              + "  /  "
              + Ledger.money(budget),
          14,
          fg,
          false);
      ProgressBar progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
      progress.setProgressTintList(
          android.content.res.ColorStateList.valueOf(skin == 0 ? color("d2f18d") : accent));
      progress.setProgress(spent <= 0 ? 0 : spent >= budget ? 100 : (int) (spent * 100 / budget));
      b.addView(progress);
    }
  }

  int categorySymbol(String key) {
    switch (key) {
      case "餐饮":
        return 9;
      case "交通":
        return 10;
      case "购物":
        return 11;
      case "居家":
        return 13;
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
    TextView section = text(h, "本月明细", 19, ink, true);
    headline(section, false);
    expand(section);
    btn(
        h,
        query.isEmpty() && filter.isEmpty() && accountFilter.isEmpty() ? "搜索与筛选" : "已筛选 · 修改",
        false,
        this::search);
    String day = "";
    for (JSONObject r : list("rows")) {
      if (!day.equals(s(r, "day"))) {
        day = s(r, "day");
        TextView dateLabel = text(main, day, 13, muted, skin == 2);
        if (skin == 1) {
          dateLabel.setTextColor(accent);
          dateLabel.setLetterSpacing(.03f);
        }
      }
      String k = s(r, "kind");
      boolean plus = k.equals("income") || k.equals("refund");
      LinearLayout b = card(main, paper), l = box(b, true), left = box(l, false);
      expand(left);
      pad(b, skin == 0 ? 13 : skin == 1 ? 9 : 0, skin == 0 ? 7 : 4);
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
      brief.setMaxLines(large() ? 2 : 1);
      brief.setEllipsize(android.text.TextUtils.TruncateAt.END);
      TextView caption =
          text(
              left,
              k.equals("transfer")
                  ? s(acc(s(r, "account")), "category") + " → " + s(acc(s(r, "dest")), "category")
                  : (k.equals("refund") ? "退款 · " : "")
                      + s(r, "category")
                      + " · "
                      + s(acc(s(r, "account")), "note")
                      + (r.optInt("pic") > 0 ? " · 图" : ""),
              13,
              muted,
              false);
      caption.setMaxLines(2);
      caption.setEllipsize(android.text.TextUtils.TruncateAt.END);
      TextView price =
          text(
              large() ? b : l,
              (plus ? "+" : k.equals("transfer") ? "↔ " : "−") + cash(r, "amount"),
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
      b.setMinimumHeight(dp(52));
      b.setOnClickListener(v -> api("detail", json("id", s(r, "id")), this::detail));
    }
    if (list("rows").isEmpty()) {
      if (skin == 1) illustration(main, 3, 106);
      text(main, "暂无匹配的明细", 15, muted, false);
    }
    LinearLayout more = box(main, true);
    if (offset > 0)
      btn(
          more,
          "上一页",
          false,
          () -> {
            offset -= 50;
            refresh();
          });
    if (list("rows").size() == 50)
      btn(
          more,
          "下一页",
          false,
          () -> {
            offset += 50;
            refresh();
          });
  }

  void search() {
    LinearLayout b = sheet("本月搜索");
    EditText q = input(b, "分类或备注", query, false);
    TextView k = pick(b, "类型", Arrays.copyOf(labels, 5), label(filter));
    TextView a =
        pick(b, "账户", names(true), accountFilter.isEmpty() ? "全部账户" : name(acc(accountFilter)));
    btn(
        b,
        "查看结果",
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
        "清除筛选",
        false,
        () -> {
          query = filter = accountFilter = "";
          offset = 0;
          dialog.dismiss();
          refresh();
        });
  }

  void stats() {
    title(main, "每日净支出");
    LinearLayout chart = card(main, paper);
    JSONObject days = data.optJSONObject("days");
    long[] values = new long[month.lengthOfMonth()];
    for (int i = 0; i < values.length; i++)
      values[i] = Long.parseLong(days.optString(month.atDay(i + 1).toString(), "0"));
    chart.addView(
        new View(this) {
          protected void onDraw(Canvas c) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(accent);
            long max = 1;
            for (long v : values) max = Math.max(max, Math.abs(v));
            float dx = (float) getWidth() / values.length;
            for (int i = 0; i < values.length; i++) {
              p.setColor(values[i] < 0 ? muted : accent);
              float h = Math.max(dp(1), getHeight() * ((float) Math.abs(values[i]) / max));
              p.setStyle(values[i] < 0 ? Paint.Style.STROKE : Paint.Style.FILL);
              p.setStrokeWidth(dp(1));
              float r = skin == 2 ? 0 : dp(2);
              if (values[i] < 0) h = Math.max(h, dp(5));
              c.drawRoundRect(
                  i * dx + dp(1), getHeight() - h, (i + 1) * dx - dp(1), getHeight(), r, r, p);
            }
          }
        },
        -1,
        dp(112));
    pair(chart, "1 日", month.lengthOfMonth() + " 日");
    text(chart, "空心柱为净退款", 12, muted, false);
    btn(
        main,
        "设置本月预算",
        false,
        () -> {
          LinearLayout b = sheet(month + " · " + currency);
          EditText v = input(b, "预算", cash(data, "budget"), true);
          btn(
              b,
              "确认设置预算",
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
    title(main, "分类净支出");
    LinearLayout b = card(main, paper);
    JSONObject cats = data.optJSONObject("categories");
    for (Iterator<String> it = cats.keys(); it.hasNext(); ) {
      String k = it.next();
      pair(b, k, cash(cats, k));
    }
  }

  void assets() {
    themeHeader(main, "资产总览", 0);
    JSONObject totals = data.optJSONObject("totals");
    LinearLayout card = card(main, hero);
    for (Iterator<String> it = totals.keys(); it.hasNext(); ) {
      String k = it.next();
      text(card, k + "　" + cash(totals, k), 22, skin == 0 ? Color.WHITE : ink, true);
    }
    title(main, "我的账户");
    for (JSONObject a : list("accounts")) pair(card(main, paper), name(a), cash(a, "balance"));
    btn(main, "＋ 新建账户", true, this::newAccount);
  }

  void newAccount() {
    LinearLayout b = sheet("新建账户");
    EditText n = input(b, "账户名称", "", false);
    TextView c = pick(b, "币种", currencies, currency);
    text(b, "期初余额", 14, muted, false);
    EditText v = input(b, "期初余额", "0", true);
    btn(
        b,
        "创建账户",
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
    LinearLayout b = sheet(rule ? "每月支出" : refund ? "原单退款" : "记一笔", true);
    if (normal) {
      LinearLayout group = box(b, true);
      for (String type : new String[] {"expense", "income", "transfer"})
        btn(
            group,
            label(type),
            type.equals(k),
            () -> {
              if (!type.equals(k)) entry(type, previous);
            });
    }
    String uid = UUID.randomUUID().toString();
    EditText amount = input(b, "0.00", "", true);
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
            : pick(b, "选择账户", names(false), name(initial));
    String[] names = names(false);
    TextView dest =
        transfer
            ? pick(
                b,
                "转入账户",
                names,
                names.length > 1 && names[0].equals(val(source)) ? names[1] : names[0])
            : null;
    EditText received = transfer ? input(b, "到账金额 · 同币种可留空", "", true) : null;
    String category = previous.optString("category", k.equals("income") ? "工资" : "餐饮");
    LinearLayout chips = box(b, true);
    EditText cat = transfer || refund ? null : input(b, "自定义分类", category, false);
    if (cat != null) {
      for (String option : (k.equals("income") ? "工资 奖金 理财 其他" : "餐饮 交通 购物 居家 娱乐").split(" "))
        btn(chips, option, false, () -> cat.setText(option));
      Runnable mark =
          () -> {
            for (int i = 0; i < chips.getChildCount(); i++) {
              TextView v = (TextView) chips.getChildAt(i);
              boolean active = v.getText().toString().equals(val(cat));
              v.setSelected(active);
              control(v, active);
              v.setTextSize(14);
              pad(v, 1, 6);
              v.setTextColor(active ? paper : accent);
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
    EditText note = input(b, "备注 · 可选", "", false);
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
    photo = "";
    loadingPhoto = false;
    if (!rule)
      photoBtn =
          btn(
              options,
              "＋ 图片",
              false,
              () -> {
                if (photo.isEmpty()) open(11, "image/*");
                else {
                  photo = "";
                  photoBtn.setText("＋ 图片");
                }
              });
    else text(b, "所选日期为首次账单日。小月自动取月末。", 13, muted, false);
    Consumer<Boolean> submit =
        again -> {
          if (loadingPhoto) {
            show("请等图片读取完成");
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
                  transfer ? "转账" : refund ? category : val(cat),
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
    if (normal && !transfer) btn(actions, "保存并再记", false, () -> submit.accept(true));
    btn(actions, "保存", true, () -> submit.accept(false));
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
          if (p.has("day")) month = YearMonth.from(LocalDate.parse(s(p, "day")));
          offset = 0;
          refresh();
          if (again) entry(k, p);
          else show("已保存");
        });
  }

  void cancel(JSONObject r) {
    confirm(
        s(r, "kind").equals("rule") ? "停止周期账单" : "撤销此笔",
        s(r, "day") + " · " + s(r, "category") + " · " + cash(r, "amount") + "\n" + s(r, "note"),
        () ->
            save(json("kind", "void", "amount", "0", "link", s(r, "id"), "confirm", true), false));
  }

  void detail(JSONObject r) {
    LinearLayout b = sheet(label(s(r, "kind")) + "　" + cash(r, "amount"));
    text(
        b,
        s(r, "day") + " · " + name(acc(s(r, "account"))) + " · " + s(r, "category"),
        15,
        ink,
        false);
    if (!s(r, "dest").isEmpty())
      text(b, "到账 " + name(acc(s(r, "dest"))) + " " + cash(r, "received"), 16, ink, true);
    text(b, s(r, "note"), 16, ink, false);
    String pic = s(r, "pic");
    if (!pic.isEmpty()) {
      byte[] bytes = Base64.getDecoder().decode(pic.substring(pic.indexOf(',') + 1));
      BitmapFactory.Options o = new BitmapFactory.Options();
      o.inJustDecodeBounds = true;
      BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
      o.inJustDecodeBounds = false;
      o.inSampleSize = Math.max(1, Math.max(o.outWidth, o.outHeight) / 720);
      ImageView image = new ImageView(this);
      image.setImageBitmap(BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o));
      b.addView(image, -1, dp(180));
    }
    if (s(r, "kind").equals("expense")) btn(b, "原单退款", true, () -> entry("refund", r));
    btn(b, "撤销此笔", false, () -> cancel(r));
  }

  void appearance() {
    themeHeader(main, "外观", 3);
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
    LinearLayout sample = card(main, paper);
    text(sample, "字体 · " + (skin == 1 && face == 0 ? "站酷快乐体标题" : faces[family()]) + (face == 0 ? "  /  跟随主题" : ""), 14, muted, false);
    text(sample, "日常钱包  Wallet", 17, ink, skin == 0);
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
          runOnUiThread(()->show("未能保存凭据，仅本次解锁"));
        }
      }
      return status;
    }
  }

  void syncRequest(JSONObject args) {
    if(args.optBoolean("confirm") && !args.optString("op").equals("run")) sync.auto.pause();
    LinearLayout b=sheet("私人同步");
    text(b,"正在核对加密记录…",16,ink,false);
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
            show("未完成，请重新检查本机账本");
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
    btn(b,"配对与恢复",false,()->secureDialog().setTitle("配对与恢复")
        .setMessage("端到端加密。核实服务地址。设备码一机一码，两项均为 64 位小写十六进制。恢复密钥请单独离线保存。\n\n"
            +"换机用空账本、新设备码和原密钥。密钥丢失后服务端无法恢复。旧设备需另行撤权。\n\n"
            +"仅同步已入账记录和原图。核对时间只代表本机进度。冲突时分别导出备份，保留原库，人工核对后再迁入新库。")
        .setPositiveButton("关闭",null).show());
  }

  void syncPanel(JSONObject state, boolean pair) {
    LinearLayout b=sheet(pair?"配对设备":"私人同步");
    syncDialog=pair?null:dialog;
    boolean enabled=state.optBoolean("enabled");
    if(pair) {
      EditText host=input(b,"服务地址",s(state,"endpoint"),false);
      host.setEnabled(!state.optBoolean("pinned"));
      EditText token=privateField(b,"设备码");
      EditText key=privateField(b,"恢复密钥");
      CheckBox auto=option(b,"在前台自动同步",true);
      CheckBox remember=option(b,"记住本机 · 下次自动解锁",false);
      TextView warning=text(b,"仅限私人设备。打开应用无需再次验证。",14,muted,false);
      warning.setVisibility(View.GONE);
      remember.setOnCheckedChangeListener((v,yes)->warning.setVisibility(yes?View.VISIBLE:View.GONE));
      boolean seed=state.optInt("records")>0 && !state.optBoolean("pinned");
      btn(b,"确认配对并同步",true,()->confirm("双向同步",
          seed?"已另存备份，确认加密发送账目和原图到空库？":"确认与此服务端到端加密同步账目和原图？",
          ()->syncRequest(json("op","pair","endpoint",host.getText().toString(),
          "key",key.getText().toString(),"token",token.getText().toString(),
          "auto",auto.isChecked(),"remember",remember.isChecked(),"seed",seed,"confirm",true))));
      syncHelp(b);
      return;
    }
    boolean auto=state.optBoolean("automatic");
    LinearLayout summary=card(b,paper);
    text(summary,s(state,"message"),17,ink,true);
    if(!s(state,"problem").isEmpty()) text(summary,s(state,"problem"),15,ink,false);
    if(enabled || state.optInt("pending")>0)
      text(summary,"已核对 "+s(state,"n")+" 条  ·  待发送 "+state.optInt("pending")+" 条",14,muted,false);
    if(enabled && state.optLong("checkedAt")>0)
      text(summary,java.text.DateFormat.getDateTimeInstance(3,2)
          .format(new Date(state.optLong("checkedAt"))),14,muted,false);
    if(state.optLong("retryMs")>0) text(summary,"稍后自动重试",14,muted,false);
    if(state.optBoolean("ready")) {
      String mode=auto?(state.optBoolean("running")?"前台自动同步":"自动同步已暂停"):"手动同步";
      text(b,mode+(device.present()?" · 已记住本机":""),15,ink,false);
      btn(b,"立即同步",true,()->syncRequest(json("op","run","confirm",true)));
      if(s(state,"problem").isEmpty()) btn(b,auto?"改为手动":"开启自动同步",false,
          ()->syncRequest(json("op","auto","auto",!auto,"confirm",true)));
      btn(b,"锁定设备",false,()->confirm("清除本机凭据","下次需重新输入设备码和恢复密钥。",
          ()->syncRequest(json("op","lock","confirm",true))));
    } else btn(b,enabled?"解锁设备":"启用同步",true,()->syncPanel(state,true));
    if(enabled) btn(b,"关闭同步",false,()->confirm("关闭同步",
        "清除本机凭据，保留两端账目。设备权限需另行撤销。",
        ()->syncRequest(json("op","off","confirm",true))));
    syncHelp(b);
  }

  void more() {
    appearance();
    title(main, "每月账单");
    for (JSONObject r : list("rules")) {
      LinearLayout c = card(main, paper);
      text(c, s(r, "due") + " · " + s(r, "note") + "　" + cash(r, "amount"), 16, ink, true);
      text(c, name(acc(s(r, "account"))) + " · " + s(r, "category"), 14, muted, false);
      LinearLayout actions = box(c, true);
      if (!r.optBoolean("paid"))
        btn(
            actions,
            "确认入账",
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
      else expand(text(actions, "本月已记", 14, muted, false));
      btn(actions, "停用", false, () -> cancel(r));
    }
    btn(main, "＋ 每月固定支出", false, () -> entry("rule", json()));
    title(main, "本机数据");
    btn(main, "私人同步", false, () -> syncRequest(json()));
    btn(
        main,
        "最近 100 项变更",
        false,
        () ->
            api(
                "history",
                json(),
                out -> {
                  LinearLayout b = sheet("变更记录");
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
          "导出 " + format.toUpperCase(Locale.ROOT),
          false,
          () ->
              confirm(
                  "导出明文备份",
                  "包含所有账户、流水和原始附件，请保存到安全位置。",
                  () -> {
                    exportFormat = format;
                    Intent i =
                        new Intent(Intent.ACTION_CREATE_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE)
                            .setType(format.equals("json") ? "application/json" : "text/csv")
                            .putExtra(Intent.EXTRA_TITLE, "meow-" + LocalDate.now() + "." + format);
                    startActivityForResult(i, 12);
                  }));
    btn(main, "导入备份", false, () -> open(13, "*/*"));
    btn(main, "通用模板导入", false, () -> open(14, "*/*"));
    text(main, "本机账本 · 预览 0.2", 13, muted, false);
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
          throw new IOException(max == 512000 ? "图片上限为 500 KiB" : "备份上限为 24 MiB");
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
      target.setText("读取中…");
      async(
          () -> {
            byte[] bytes = read(uri, 512000);
            String mime = getContentResolver().getType(uri);
            if (!"image/jpeg".equals(mime) && !"image/png".equals(mime))
              throw new IOException("请选择 JPG 或 PNG");
            return json(
                "pic", "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(bytes));
          },
          r -> {
            if (photoBtn == target) {
              loadingPhoto = false;
              photo = s(r, "pic");
              target.setText("移除图片");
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
          r -> show("已导出 · " + s(r, "sha256").substring(0, 12)));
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
                  code == 14 ? "模板无校验码" : "备份校验通过",
                  "新增 " + r.optInt("added") + " 条，跳过 " + r.optInt("skipped") + " 条。确认合并？",
                  () ->
                      api(
                          "import",
                          r.optJSONObject("args"),
                          done -> {
                            refresh();
                            show("已导入");
                          })));
    } else show("请重新选择文件");
  }
}
