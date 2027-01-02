package paw;

import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;

/** Three places and one action. It floats over the page, clear of the system gesture area. */
final class NavBar {
  private static final int[] PAGES = {Main.HOME, Main.CHARTS, Main.WALLETS};
  private static final int[] ICONS = {Look.LEDGER, Look.STATS, Look.WALLET};
  private final Main a;
  private FrameLayout wrap;
  private View shade, mark;
  private LinearLayout bar;
  private FrameLayout pill;
  final TextView[] tabs = new TextView[3];
  ImageView add;
  private String look = "";
  private int at = -1;

  NavBar(Main host) { a = host; }

  void attach(FrameLayout root) {
    wrap = new FrameLayout(a);
    wrap.setClipChildren(false);
    wrap.setVisibility(View.GONE);
    root.addView(wrap, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
  }

  boolean shown() { return wrap.getVisibility() == View.VISIBLE; }

  void show(boolean yes) {
    boolean was = shown();
    wrap.setVisibility(yes ? View.VISIBLE : View.GONE);
    if (!yes) return;
    android.content.res.Configuration c = a.getResources().getConfiguration();
    String now = a.skin + "/" + a.dark + "/" + a.face + "/" + a.english + "/" + c.fontScale + "/" + c.screenWidthDp;
    // Keep the same views between pages, so a touch ripple is never cut off.
    if (!now.equals(look)) build();
    look = now;
    select(was);
  }

  private void build() {
    wrap.removeAllViews();
    at = -1;
    shade = new View(a);
    GradientDrawable fade = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
        new int[] {a.bg & 0xffffff, a.bg & 0xffffff | 0xf0000000, a.bg, a.bg});
    shade.setBackground(fade);
    wrap.addView(shade, new FrameLayout.LayoutParams(-1, a.dp(96), Gravity.BOTTOM));
    bar = a.box(null, true);
    bar.setClipChildren(false);
    bar.setClipToPadding(false);
    wrap.addView(bar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));

    pill = new FrameLayout(a);
    pill.setBackground(a.skin == 0
        ? new Look.Surface(a.paper, a.dp(31), a.line, a.dark ? a.dp(1) : 0, false)
        : a.skin == 1 ? new Look.Surface(a.paper, a.dp(29), a.line, a.dp(2), true)
        : new Look.Surface(a.bg, 0, a.ink, a.dp(1), false));
    if (a.skin == 0 && !a.dark) pill.setElevation(a.dp(3));
    pill.addOnLayoutChangeListener((v, l, t, r, b, wasL, wasT, wasR, wasB) -> {
      if (at >= 0 && r - l != wasR - wasL) pill.post(() -> place(false));
    });
    LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(0, a.dp(62), 1);
    bar.addView(pill, wide);
    mark = new View(a);
    mark.setBackground(a.skin == 2
        ? new Look.Surface(a.ink, 0, 0, 0, false)
        : new Look.Surface(a.soft, a.dp(25), 0, 0, a.skin == 1));
    pill.addView(mark);
    LinearLayout row = a.box(null, true);
    pill.addView(row, -1, -1);
    String[] names = {a.u("明细", "Ledger"), a.u("统计", "Stats"), a.u("账户", "Wallets")};
    for (int i = 0; i < 3; i++) {
      int to = i;
      TextView v = a.text(row, names[i], 12, a.muted, true);
      a.expand(v);
      v.getLayoutParams().height = -1;
      v.setGravity(Gravity.CENTER);
      v.setMaxLines(1);
      v.setPadding(a.dp(2), a.dp(a.large() ? 2 : 10), a.dp(2), a.dp(a.large() ? 2 : 6));
      if (!a.large()) v.setCompoundDrawablePadding(a.dp(1));
      else {
        v.setTextSize(15);
        v.setAutoSizeTextTypeUniformWithConfiguration(12, 22, 1, android.util.TypedValue.COMPLEX_UNIT_DIP);
      }
      Look.touch(v, null, a.skin == 2 ? 0 : a.dp(26), a.ink, false);
      v.setFocusable(true);
      v.setOnClickListener(x -> {
        if (a.page == PAGES[to] && a.accountFilter.isEmpty()) {
          a.scroll.smoothScrollTo(0, 0);
          return;
        }
        if (PAGES[to] == Main.CHARTS && !a.selectedDay.isEmpty())
          a.anchor = java.time.LocalDate.parse(a.selectedDay);
        a.accountFilter = "";
        a.go(PAGES[to], "", 2);
      });
      tabs[i] = v;
    }

    add = new ImageView(a);
    add.setImageDrawable(a.icon(Look.PLUS, 28, a.paper));
    add.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
    a.pad(add, 17, 17);
    add.setContentDescription(a.u("记一笔", "Add"));
    float round = a.skin == 2 ? 0 : a.dp(a.skin == 1 ? 30 : 22);
    Look.touch(add, new Look.Surface(a.accent, round, 0, 0, a.skin == 1), round, a.paper, true);
    add.setFocusable(true);
    add.setOnClickListener(x -> {
      x.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
      a.entry("expense", a.page == Main.HOME && !a.selectedDay.isEmpty()
          ? Main.json("day", a.selectedDay) : Main.json());
    });
    add.setOnLongClickListener(v -> {
      shortcuts();
      return true;
    });
    if (a.skin == 0 && !a.dark) add.setElevation(a.dp(3));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(a.dp(62), a.dp(62));
    lp.leftMargin = a.dp(10);
    bar.addView(add, lp);
  }

  private void shortcuts() {
    LinearLayout b = a.panel(a.u("快捷操作", "Shortcuts"));
    android.app.Dialog shown = a.picker;
    if (a.list("accounts").size() > 1) a.item(b, Look.SWAP, a.u("转账", "Transfer"), "", () -> {
      shown.dismiss();
      if (!a.accountFilter.isEmpty()) a.entry("transfer", Main.json("account", a.accountFilter));
      else {
        java.util.List<org.json.JSONObject> wallets = a.list("accounts");
        a.choose(a.u("转出账户", "From wallet"), a.names(), -1,
            i -> a.entry("transfer", Main.json("account", Main.s(wallets.get(i), "id"))));
      }
    });
    a.item(b, Look.REPEAT, a.u("每月账单", "Monthly bills"), "", () -> {
      shown.dismiss();
      a.accountFilter = "";
      a.go(Main.SETTINGS, "bills", 1);
    });
  }

  private void select(boolean animate) {
    int now = a.page == Main.CHARTS ? 1 : a.page == Main.WALLETS || !a.accountFilter.isEmpty() ? 2 : 0;
    for (int i = 0; i < 3; i++) {
      boolean on = i == now;
      int tint = on ? a.skin == 2 ? a.paper : a.accent : a.muted;
      tabs[i].setTextColor(tint);
      tabs[i].setSelected(on);
      if (!a.large()) tabs[i].setCompoundDrawables(null, a.icon(ICONS[i], 23, tint), null, null);
    }
    int from = at;
    at = now;
    if (from != now) pill.post(() -> place(animate && from >= 0));
  }

  private void place(boolean slide) {
    int third = pill.getWidth() / 3, inset = a.skin == 2 ? 0 : a.dp(5);
    FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(third - 2 * inset, pill.getHeight() - 2 * inset);
    lp.leftMargin = inset;
    lp.topMargin = inset;
    mark.setLayoutParams(lp);
    mark.animate().cancel();
    if (slide) mark.animate().translationX(third * at).setDuration(260).setInterpolator(Look.EASE).start();
    else mark.setTranslationX(third * at);
  }

  void fit(int left, int right, int bottom) {
    if (bar == null) return;
    int side = a.gutter();
    // A gesture line needs little room. Three system buttons need their full height.
    bar.setPadding(side + left, a.dp(10), side + right, bottom + a.dp(bottom == 0 ? 12 : bottom < a.dp(32) ? 2 : 8));
    shade.getLayoutParams().height = bottom + a.dp(98);
  }
}
