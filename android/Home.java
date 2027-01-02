package paw;

import android.graphics.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.util.*;
import java.util.function.*;
import org.json.JSONObject;
import static paw.Main.*;

/** The month: one figure, an optional calendar, then the entries. */
final class Home {
  static void draw(Main a) {
    header(a);
    summary(a);
    if (a.accountFilter.isEmpty()) {
      a.link(a.main, a.u("每月账单", "Monthly bills"), () -> a.go(SETTINGS, "bills", 1));
    } else if (a.list("accounts").size() > 1) {
      a.link(a.main, a.u("转账", "Transfer"), () -> a.entry("transfer", json("account", a.accountFilter)));
    }
    if (a.calendarOpen) calendar(a);
    entries(a);
  }

  private static void header(Main a) {
    LinearLayout left = a.box(a.head, true);
    a.expand(left);

    String name = a.accountFilter.isEmpty() ? a.monthName(a.month)
        : s(a.acc(a.accountFilter), "note");
    if (!a.accountFilter.isEmpty())
      a.iconButton(left, Look.LEFT, a.u("返回账户", "Back to wallets"), () -> {
        a.accountFilter = "";
        a.go(WALLETS, "", -1);
      });
    TextView month = a.text(left, name, 26, a.ink, true);
    a.headline(month, 26);
    month.setMaxLines(1);
    month.setEllipsize(TextUtils.TruncateAt.END);
    month.setMinHeight(a.dp(48));
    month.setGravity(Gravity.CENTER_VERTICAL);
    a.pad(month, 0, 4);
    month.setCompoundDrawables(null, null, a.icon(Look.DOWN, 20, a.ink), null);
    month.setCompoundDrawablePadding(a.dp(4));
    Look.touch(month, null, a.skin == 2 ? 0 : a.dp(14), a.ink, false);
    month.setFocusable(true);
    month.setContentDescription(name + a.u("，日历", ", calendar"));
    month.setOnClickListener(v -> {
      a.calendarOpen = !a.calendarOpen;
      unfolding = a.calendarOpen;
      a.draw();
    });
    if (a.mixed() && a.accountFilter.isEmpty()) {
      TextView code = a.chip(a.head, 0, a.currency, a::chooseCurrency);
      code.setContentDescription(a.u("币种 ", "Currency ") + a.currency);
      a.pad(code, 11, 4);
    }
    a.iconButton(a.head, Look.SEARCH, a.u("搜索", "Search"), () -> search(a));
    if (a.accountFilter.isEmpty())
      a.iconButton(a.head, Look.SLIDERS, a.u("设置", "Settings"), () -> a.go(SETTINGS, "", 1));
    else a.iconButton(a.head, Look.PENCIL, a.u("编辑账户", "Edit wallet"), () -> Wallets.edit(a, a.acc(a.accountFilter)));
  }

  private static boolean unfolding;

  private static void summary(Main a) {
    LinearLayout b = a.box(a.main, false);
    if (a.skin == 0) {
      b.setBackground(a.surface(a.hero, false, false));
      a.pad(b, 20, 18);
    } else a.pad(b, 0, 8);
    ((LinearLayout.LayoutParams) b.getLayoutParams()).setMargins(0, a.dp(4), 0, a.dp(12));
    LinearLayout top = a.box(b, true), words = a.box(top, false);
    a.expand(words);
    boolean wallet = !a.accountFilter.isEmpty();
    a.pad(a.text(words, wallet ? a.u("余额", "Balance") : a.u("支出", "Spent"), 14, a.heroMuted, false), 0, 0);
    TextView spent = a.text(words, wallet ? grouped(a.acc(a.accountFilter), "balance") : grouped(a.data, "spent"), a.skin == 2 ? 46 : 40, a.heroInk, true);
    a.pad(spent, 0, 2);
    a.moneyLine(spent);
    spent.setMinHeight(a.dp(52));
    spent.setGravity(Gravity.CENTER_VERTICAL);
    if (a.skin == 1 && !a.large()) a.illustration(top, 0, 92);
    if (wallet) return;
    LinearLayout facts = a.box(b, !a.large());
    fact(a, facts, a.u("收入", "Income"), grouped(a.data, "income"));
    fact(a, facts, a.u("结余", "Net"), signed(minor(a.data, "income") - minor(a.data, "spent")));
    long budget = minor(a.data, "budget"), used = minor(a.data, "spent");
    if (budget <= 0) return;
    a.gap(b, 12);
    budgetBar(a, b, used, budget, a.skin == 0 ? 0x33ffffff : a.line, a.skin == 0 ? Color.WHITE : a.accent);
    TextView left = a.text(b, (used <= budget ? a.u("预算还剩 ", "Budget left ") : a.u("超出预算 ", "Over budget "))
        + grouped(Math.abs(budget - used)), 14, a.heroMuted, false);
    a.pad(left, 0, 2);
  }

  static void budgetBar(Main a, LinearLayout p, long used, long budget, int track, int fill) {
    LinearLayout bar = a.box(p, true);
    bar.setBackground(new Look.Surface(track, a.dp(3), 0, 0, false));
    View part = new View(a);
    part.setBackground(new Look.Surface(used > budget ? a.skin == 0 ? 0xffffb4a8 : a.danger : fill, a.skin == 2 ? 0 : a.dp(3), 0, 0, false));
    float share = used <= 0 ? 0 : Math.min(1f, used / (float) budget);
    bar.setWeightSum(1);
    bar.addView(part, new LinearLayout.LayoutParams(0, a.dp(6), share));
    bar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    ((LinearLayout.LayoutParams) bar.getLayoutParams()).bottomMargin = a.dp(6);
  }

  private static void fact(Main a, LinearLayout p, String name, String value) {
    LinearLayout pair = a.box(p, true);
    if (!a.large()) a.expand(pair);
    TextView label = a.text(pair, name + "  ", 14, a.heroMuted, false);
    a.pad(label, 0, 2);
    TextView v = a.text(pair, value, 15, a.heroInk, false);
    a.pad(v, 0, 2);
    a.expand(v);
    a.moneyLine(v);
  }

  /** Month and year choice live with the days, so looking back never leaves the page. */
  private static void calendar(Main a) {
    LinearLayout box = a.card(a.main, a.paper);
    // Seven columns of money need the width more than the card needs its margin.
    if (a.skin != 2) a.pad(box, 4, 8);
    LinearLayout bar = a.box(box, true);
    boolean year = yearView;
    a.iconButton(bar, Look.LEFT, year ? a.u("上一年", "Previous year") : a.u("上个月", "Previous month"),
        () -> a.step(year ? -12 : -1));
    TextView name = a.text(bar, year ? "" + a.month.getYear()
        : a.english ? a.monthName(a.month) : a.month.getYear() + "年" + a.month.getMonthValue() + "月", 16, a.ink, true);
    a.expand(name);
    name.setGravity(Gravity.CENTER);
    name.setMinHeight(a.dp(48));
    Look.touch(name, null, a.corner(true), a.ink, false);
    name.setFocusable(true);
    name.setContentDescription(name.getText() + a.u("，选择月份", ", choose a month"));
    name.setOnClickListener(v -> { yearView = !yearView; a.draw(); });
    a.iconButton(bar, Look.RIGHT, year ? a.u("下一年", "Next year") : a.u("下个月", "Next month"),
        () -> a.step(year ? 12 : 1));
    if (year) months(a, box);
    else days(a, box, a.month, a.selectedDay, true, day -> {
      a.selectedDay = day.equals(a.selectedDay) ? "" : day;
      a.offset = 0;
      a.refresh();
    });
    if (!unfolding) return;
    unfolding = false;
    box.measure(View.MeasureSpec.makeMeasureSpec(
        a.getResources().getDisplayMetrics().widthPixels - 2 * a.gutter(), View.MeasureSpec.EXACTLY), 0);
    Look.unfold(box, box.getMeasuredHeight());
  }

  static boolean yearView;

  private static void months(Main a, LinearLayout box) {
    LinearLayout row = null;
    int columns = a.large() ? 3 : 4;
    for (int i = 1; i <= 12; i++) {
      if ((i - 1) % columns == 0) row = a.box(box, true);
      YearMonth m = YearMonth.of(a.month.getYear(), i);
      boolean on = m.equals(a.month);
      TextView v = a.text(row, a.english ? m.getMonth().getDisplayName(java.time.format.TextStyle.SHORT, Locale.ENGLISH) : i + "月",
          16, on ? a.paper : a.ink, on);
      a.expand(v);
      v.setGravity(Gravity.CENTER);
      v.setMinHeight(a.dp(54));
      a.touch(v, on ? a.accent : Color.TRANSPARENT, true, false, false);
      v.setSelected(on);
      v.setOnClickListener(x -> {
        yearView = false;
        int ahead = m.getMonthValue() - a.month.getMonthValue();
        if (ahead == 0) a.draw();
        else a.step(ahead);
      });
    }
  }

  /** One month of days. Totals are optional, so the date chooser uses the same grid. */
  static void days(Main a, LinearLayout box, YearMonth month, String chosen, boolean totals, Consumer<String> pick) {
    // Keep a 48dp target even when seven columns cannot fit. Compact dates carry
    // their own weekday, so wrapping a week does not imply a different day.
    android.content.res.Configuration config = a.getResources().getConfiguration();
    boolean compact = config.fontScale > 1.15f || config.screenWidthDp < 340;
    int columns = a.large() ? 2 : config.fontScale > 1.15f ? 3 : compact ? 4 : 7;
    String[] names = a.u("一 二 三 四 五 六 日", "Mon Tue Wed Thu Fri Sat Sun").split(" ");
    if (!compact) {
      LinearLayout header = a.box(box, true);
      for (String day : names) {
        TextView v = a.text(header, day.substring(0, 1), 12, a.muted, false);
        a.expand(v);
        v.setGravity(Gravity.CENTER);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
      }
    }
    int lead = compact ? 0 : month.atDay(1).getDayOfWeek().getValue() - 1;
    LinearLayout week = null;
    int slots = (lead + month.lengthOfMonth() + columns - 1) / columns * columns;
    JSONObject earned = a.data.optJSONObject("earnings"), spent = a.data.optJSONObject("days");
    int across = a.dp(config.screenWidthDp) - a.insetLeft - a.insetRight - 2 * a.gutter()
        - box.getPaddingLeft() - box.getPaddingRight();
    // A cut figure would be a wrong figure, so leave a little air.
    float room = across / columns - a.dp(1);
    for (int i = 0; i < slots; i++) {
      if (i % columns == 0) week = a.box(box, true);
      int n = i - lead + 1;
      LinearLayout cell = a.box(week, false);
      a.expand(cell);
      if (n < 1 || n > month.lengthOfMonth()) continue;
      LocalDate day = month.atDay(n);
      String date = day.toString(), weekday = names[day.getDayOfWeek().getValue() - 1];
      boolean selected = date.equals(chosen), today = day.equals(LocalDate.now());
      boolean filled = totals && (earned.has(date) || spent.has(date));
      long value = filled ? a.net(date) : 0;
      int ink = selected ? a.paper : today ? a.accent : day.isAfter(LocalDate.now()) ? a.muted : a.ink;
      TextView number = a.text(cell, n + (compact ? a.u(" 周", " ") + weekday : ""), 15, ink, selected || today);
      number.setGravity(Gravity.CENTER);
      a.pad(number, 0, 0);
      if (totals) {
        TextView money = a.text(cell, "", 11, selected ? a.paper : value > 0 ? a.accent : a.muted, false);
        money.setGravity(Gravity.CENTER);
        a.pad(money, 0, 0);
        money.setMinHeight(a.dp(16));
        a.moneyLine(money);
        if (filled) {
          // Measure at the smallest size that moneyLine may choose. It works in whole pixels.
          android.text.TextPaint least = new android.text.TextPaint(money.getPaint());
          least.setTextSize((float) Math.ceil(android.util.TypedValue.applyDimension(
              android.util.TypedValue.COMPLEX_UNIT_SP, 10, a.getResources().getDisplayMetrics())));
          money.setText(brief(value, a.english, t -> least.measureText(t) <= room));
        }
        money.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
      }
      cell.setMinimumHeight(a.dp(50));
      cell.setGravity(Gravity.CENTER);
      float round = a.skin == 2 ? 0 : a.dp(14);
      Look.touch(cell, new Look.Surface(selected ? a.accent : Color.TRANSPARENT, round, 0, 0, a.skin == 1), round, a.ink, false);
      number.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
      cell.setAccessibilityDelegate(new View.AccessibilityDelegate() {
        @Override public void onInitializeAccessibilityNodeInfo(
            View host, android.view.accessibility.AccessibilityNodeInfo info) {
          super.onInitializeAccessibilityNodeInfo(host, info);
          info.setClassName(Button.class.getName());
        }
      });
      cell.setSelected(selected);
      cell.setFocusable(true);
      cell.setContentDescription(date + a.u(" 周", " ") + weekday
          + (filled ? a.u(" 结余 ", " Net ") + a.currency + " " + signed(value) : ""));
      cell.setOnClickListener(v -> pick.accept(date));
    }
  }

  /**
   * The exact amount whenever the cell has room for it. A longer one is shortened step by step,
   * and any rounding says so with ≈. The list and the spoken label always keep the cents.
   */
  static String brief(long cents, boolean english, Predicate<String> fits) {
    long n = Math.abs(cents);
    String sign = cents < 0 ? "−" : cents > 0 ? "+" : "", exact = Ledger.money(n);
    if (n % 100 == 0) exact = exact.substring(0, exact.length() - 3);
    String shown = sign + exact;
    if (fits.test(shown)) return shown;
    long[] units = english ? new long[] {100, 100000, 100000000, 100000000000L} : new long[] {100, 1000000, 10000000000L};
    String[] names = english ? new String[] {"", "k", "M", "B"} : new String[] {"", "万", "亿"};
    for (int i = 0; i < units.length && n >= units[i] - units[i] / 20; i++)
      for (int part = i == 0 ? 1 : 10; part > 0; part /= 10) {
        long step = units[i] / part, count = n / step + (n % step * 2 >= step ? 1 : 0);
        String number = count / part + (count % part == 0 ? "" : "." + count % part);
        shown = (count * step == n ? "" : "≈") + sign + number + names[i];
        if (fits.test(shown)) return shown;
      }
    return shown;
  }

  private static void entries(Main a) {
    boolean searching = !(a.query + a.filter).isEmpty();
    if (searching || !a.selectedDay.isEmpty()) {
      LinearLayout chips = a.box(a.main, true);
      List<String> words = new ArrayList<>();
      if (!a.selectedDay.isEmpty()) words.add(a.shortDay(LocalDate.parse(a.selectedDay)));
      if (!a.filter.isEmpty()) words.add(a.label(a.filter));
      if (!a.query.isEmpty()) words.add("“" + a.query + "”");
      TextView v = a.chip(chips, Look.CLOSE, String.join(" · ", words), () -> {
        a.query = a.filter = a.selectedDay = "";
        a.offset = 0;
        a.refresh();
      });
      v.setContentDescription(a.u("清除筛选", "Clear filter"));
    }
    List<JSONObject> rows = a.list("rows");
    if (rows.isEmpty()) {
      empty(a, searching || !a.selectedDay.isEmpty());
      return;
    }
    LinearLayout card = null;
    String day = "";
    for (JSONObject r : rows) {
      if (!day.equals(s(r, "day"))) {
        day = s(r, "day");
        LocalDate date = LocalDate.parse(day);
        LinearLayout group = a.box(a.main, !a.large());
        a.pad(group, a.skin == 2 ? 0 : 4, 2);
        TextView when = a.text(group, a.nearDay(date) + "  " + a.weekday(date), 14, a.ink, true);
        if (!a.large()) a.expand(when);
        // A day with transfers only has nothing to add up.
        if (a.net(day) != 0 && a.query.isEmpty() && a.filter.isEmpty() && a.accountFilter.isEmpty()) {
          TextView net = a.text(group, signed(a.net(day)), 14, a.muted, false);
          a.moneyType(net, false);
        }
        card = a.card(a.main, a.paper);
        a.pad(card, a.skin == 2 ? 0 : 14, a.skin == 2 ? 0 : 4);
      }
      row(a, card, r);
    }
    LinearLayout more = a.box(a.main, true);
    if (a.offset > 0) a.btn(more, a.u("上一页", "Previous"), false, () -> turn(a, -50));
    if (a.more) a.btn(more, a.u("下一页", "Next"), false, () -> turn(a, 50));
  }

  private static void turn(Main a, int by) {
    a.offset += by;
    a.refresh();
  }

  private static void empty(Main a, boolean narrowed) {
    a.gap(a.main, narrowed ? 20 : 34);
    a.illustration(a.main, 3, 150);
    TextView v = a.text(a.main, narrowed ? a.u("没有符合的记录", "Nothing matches") : a.u("这个月还没有记录", "Nothing this month yet"),
        16, a.muted, false);
    v.setGravity(Gravity.CENTER);
    a.gap(a.main, 10);
    if (narrowed) return;
    LinearLayout row = a.box(a.main, false);
    row.setGravity(Gravity.CENTER_HORIZONTAL);
    TextView go = a.btn(row, a.u("记一笔", "Add an entry"), true, () -> a.entry("expense", json()));
    go.getLayoutParams().width = a.dp(200);
  }

  private static void row(Main a, LinearLayout card, JSONObject r) {
    String k = s(r, "kind");
    boolean walletTransfer = k.equals("transfer") && !a.accountFilter.isEmpty();
    boolean incoming = walletTransfer && a.accountFilter.equals(s(r, "dest"));
    boolean plus = k.equals("income") || k.equals("refund") || incoming;
    String sign = plus ? "+" : k.equals("transfer") && !walletTransfer ? "" : "−";
    if (card.getChildCount() > 0) {
      View track = a.rule(card, a.line, 0);
      if (a.skin != 2) ((LinearLayout.LayoutParams) track.getLayoutParams()).leftMargin = a.dp(52);
    }
    LinearLayout outer = a.box(card, false), l = a.box(outer, true);
    a.pad(outer, 0, 7);
    int symbol = k.equals("transfer") ? Look.SWAP : k.equals("refund") ? Look.REFUND
        : k.equals("income") ? Look.INCOME : Look.category(s(r, "category"));
    if (a.skin != 2) {
      if (k.equals("transfer") || k.equals("refund")) a.badge(l, symbol, 40, a.soft, a.accent);
      else CategoryStyle.badge(a, l, s(r, "category"), k.equals("income"), 40);
    }
    LinearLayout left = a.box(l, false);
    a.expand(left);
    boolean noted = !s(r, "note").isEmpty();
    TextView brief = a.text(left, noted ? s(r, "note") : s(r, "category"), 16, a.ink, a.skin == 0);
    a.pad(brief, 0, 0);
    brief.setMaxLines(a.large() ? 2 : 1);
    brief.setEllipsize(TextUtils.TruncateAt.END);
    List<String> under = new ArrayList<>();
    if (k.equals("transfer")) under.add(s(a.acc(s(r, "account")), "note") + " → " + s(a.acc(s(r, "dest")), "note"));
    else {
      if (k.equals("refund")) under.add(a.u("退款", "Refund"));
      if (noted) under.add(s(r, "category"));
    }
    if (!a.posted(r).isEmpty() && !k.equals("transfer")) under.add(a.posted(r));
    if (r.optInt("pic") > 0) under.add(a.u("有图", "Image"));
    if (!under.isEmpty()) {
      TextView caption = a.text(left, String.join(" · ", under), 13, a.muted, false);
      a.pad(caption, 0, 1);
      caption.setMaxLines(2);
      caption.setEllipsize(TextUtils.TruncateAt.END);
    }
    TextView price = a.text(a.large() ? outer : l, sign + grouped(r, incoming ? "received" : "amount"), 17,
        plus ? a.accent : a.ink, true);
    price.setGravity(Gravity.END);
    a.pad(price, 0, 2);
    if (!a.large()) price.setMaxWidth(a.dp(a.getResources().getConfiguration().screenWidthDp * 46 / 100));
    if (price.length() > 10) {
      price.setMinHeight(a.dp(35));
      a.moneyLine(price);
    }
    outer.setMinimumHeight(a.dp(58));
    outer.setGravity(Gravity.CENTER_VERTICAL);
    boolean just = s(r, "id").equals(a.fresh);
    float round = a.skin == 2 ? 0 : a.dp(14);
    Look.Surface glow = new Look.Surface(just ? a.soft : Color.TRANSPARENT, round, 0, 0, false);
    Look.touch(outer, glow, round, a.ink, false);
    if (just) settle(a, outer, glow);
    outer.setFocusable(true);
    outer.setOnClickListener(v -> a.api("detail", json("id", s(r, "id")), a::detail));
  }

  /** The entry just saved stays lit for a moment. */
  private static void settle(Main a, View v, Look.Surface glow) {
    a.fresh = "";
    android.animation.ValueAnimator fade = android.animation.ValueAnimator.ofInt(255, 0);
    fade.setStartDelay(500);
    fade.setDuration(900);
    fade.addUpdateListener(t -> {
      glow.setAlpha((int) t.getAnimatedValue());
      glow.invalidateSelf();
    });
    fade.start();
  }

  static void search(Main a) {
    LinearLayout b = a.sheet(a.monthName(a.month) + " " + a.u("筛选", "filter"));
    EditText q = a.input(b, a.u("分类或备注", "Category or note"), a.query, false);
    int[] kind = {Arrays.asList(a.kinds).indexOf(a.filter)};
    LinearLayout types = a.box(b, false);
    Runnable[] paint = new Runnable[1];
    paint[0] = () -> {
      types.removeAllViews();
      if (a.large()) {
        TextView v = a.pick(types, a.u("类型", "Type"), Arrays.copyOf(a.labels, 5), a.labels[kind[0]]);
        v.addTextChangedListener(new Entry.Watch(() -> kind[0] = Arrays.asList(a.labels).indexOf(a.val(v))));
      } else a.segment(types, Arrays.copyOf(a.labels, 5), kind[0], i -> { kind[0] = i; paint[0].run(); });
    };
    paint[0].run();
    a.btn(b, a.u("查看结果", "Show results"), true, () -> {
      a.filter = a.kinds[kind[0]];
      a.query = a.val(q);
      a.offset = 0;
      a.dialog.dismiss();
      a.refresh();
    });
  }

  private Home() {}
}
