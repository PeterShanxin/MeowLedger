package paw;

import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.json.JSONObject;
import static paw.Main.*;

/** Render the shared view directly. Only chart geometry uses floating point. */
final class Report {
  static void draw(Main a) {
    a.pageTitle(a.u("统计", "Stats"));
    if (a.mixed()) {
      TextView code = a.chip(a.head, 0, a.currency, a::chooseCurrency);
      code.setContentDescription(a.u("币种 ", "Currency ") + a.currency);
      a.pad(code, 11, 4);
    }
    String[] ranges = {"week", "month", "year"};
    a.segment(a.main, a.u("周 月 年", "Week Month Year").split(" "), Arrays.asList(ranges).indexOf(a.range), i -> {
      a.range = ranges[i];
      a.refresh();
    });
    LinearLayout bar = a.box(a.main, true);
    a.iconButton(bar, Look.LEFT, a.u("上一期", "Previous period"), () -> a.step(-1));
    LocalDate start = LocalDate.parse(s(a.data, "start")), end = LocalDate.parse(s(a.data, "end"));
    String period = a.weekly() ? a.shortDate(start) + " – " + a.shortDate(end)
        : a.yearly() ? a.month.getYear() + a.u("年", "") : a.monthName(a.month);
    TextView name = a.text(bar, period, 17, a.ink, true);
    a.expand(name);
    name.setGravity(Gravity.CENTER);
    name.setMinHeight(a.dp(48));
    Look.touch(name, null, a.corner(true), a.ink, false);
    name.setContentDescription(period + a.u("，回到现在", ", return to now"));
    name.setOnClickListener(v -> a.step(0));
    a.iconButton(bar, Look.RIGHT, a.u("下一期", "Next period"), () -> a.step(1));

    LinearLayout two = a.box(a.main, !a.large());
    figure(a, two, false);
    figure(a, two, true);
    trend(a, a.byIncome, start, end);
    if (!a.yearly() && !a.weekly()) budget(a);
    categories(a, a.data.optJSONObject(a.byIncome ? "sources" : "categories"), a.byIncome);
  }

  /** The two figures choose what the chart and the list below show. */
  private static void figure(Main a, LinearLayout p, boolean income) {
    boolean on = a.byIncome == income;
    LinearLayout t = a.box(p, false);
    if (!a.large()) a.expand(t);
    ((LinearLayout.LayoutParams) t.getLayoutParams()).setMargins(income && !a.large() ? a.dp(5) : 0, a.dp(4), income || a.large() ? 0 : a.dp(5), a.dp(10));
    float r = a.corner(false);
    Look.touch(t, on ? new Look.Surface(a.skin == 2 ? a.ink : a.hero, r, a.skin == 1 ? a.accent : 0, a.skin == 1 ? a.dp(2) : 0, a.skin == 1)
        : new Look.Surface(a.paper, r, a.line, a.skin == 0 ? 0 : a.dp(1), a.skin == 1), r, a.ink, true);
    a.pad(t, 16, 12);
    int tint = !on ? a.ink : a.skin == 2 ? a.bg : a.heroInk, quiet = !on ? a.muted : a.skin == 2 ? a.bg : a.heroMuted;
    String label = income ? a.u("收入", "Income") : a.u("支出", "Spent");
    a.pad(a.text(t, label, 14, quiet, false), 0, 0);
    TextView v = a.text(t, grouped(a.data, income ? "income" : "spent"), 23, tint, true);
    a.pad(v, 0, 2);
    v.setMinHeight(a.dp(36));
    v.setGravity(Gravity.CENTER_VERTICAL);
    a.moneyLine(v);
    t.setSelected(on);
    t.setFocusable(true);
    t.setContentDescription(label + " " + v.getText());
    t.setOnClickListener(x -> { a.byIncome = income; a.draw(); });
  }

  private static void trend(Main a, boolean income, LocalDate start, LocalDate end) {
    JSONObject map = a.data.optJSONObject(income ? "earnings" : "days");
    LocalDate now = LocalDate.now();
    long days = ChronoUnit.DAYS.between(start, end) + 1;
    // An average over days that have not happened yet would always look low.
    long past = now.isBefore(start) || now.isAfter(end) ? days : ChronoUnit.DAYS.between(start, now) + 1;
    long sum = minor(a.data, income ? "income" : "spent");
    String[] keys = new String[a.yearly() ? 12 : (int) days];
    long[] values = new long[keys.length];
    int peak = 0;
    for (int i = 0; i < keys.length; i++) {
      keys[i] = a.yearly() ? YearMonth.from(start).plusMonths(i).toString() : start.plusDays(i).toString();
      values[i] = minor(map, keys[i]);
      if (Math.abs(values[i]) > Math.abs(values[peak])) peak = i;
    }
    LinearLayout card = a.card(a.main, a.paper);
    a.pad(card, a.skin == 2 ? 0 : 16, 12);
    LinearLayout line = a.box(card, true);
    TextView when = a.text(line, "", 14, a.muted, false);
    a.expand(when);
    TextView value = a.text(line, "", 17, a.ink, true);
    SeekBar plot = new SeekBar(a) {
      final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
      final Path path = new Path();
      @Override protected synchronized void onDraw(Canvas c) {
        long lo = 0, hi = 0;
        for (long v : values) { lo = Math.min(lo, v); hi = Math.max(hi, v); }
        float slot = getWidth() / (float) values.length, wide = Math.max(a.dp(2), Math.min(a.dp(22), slot - a.dp(3)));
        float scale = (getHeight() - a.dp(6)) / (float) Math.max(1, hi - lo), base = a.dp(4) + hi * scale;
        float round = a.skin == 2 ? 0 : Math.min(a.dp(4), wide / 2);
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < values.length; i++) {
          float x = slot * (i + .5f) - wide / 2, top = base - values[i] * scale;
          if (values[i] == 0) {
            p.setColor(a.line);
            c.drawRect(x, base - a.dp(2), x + wide, base, p);
            continue;
          }
          p.setColor(i == getProgress() ? a.accent : a.accent & 0xffffff | 0x80000000);
          path.rewind();
          float up = Math.min(round, Math.abs(top - base));
          float[] r = values[i] > 0 ? new float[] {up, up, up, up, 0, 0, 0, 0} : new float[] {0, 0, 0, 0, up, up, up, up};
          path.addRoundRect(x, Math.min(top, base), x + wide, Math.max(top, base), r, Path.Direction.CW);
          c.drawPath(path, p);
        }
      }
    };
    plot.setPadding((int) (a.dp(4)), 0, a.dp(4), 0);
    plot.setMax(keys.length - 1);
    plot.setBackground(null);
    plot.setThumb(null);
    plot.setProgress(peak);
    Runnable update = () -> {
      int i = plot.getProgress();
      when.setText(a.yearly() ? a.monthName(YearMonth.parse(keys[i])) : a.shortDay(LocalDate.parse(keys[i])));
      value.setText(grouped(values[i]));
      a.moneyType(value, true);
      plot.setContentDescription(when.getText() + " " + value.getText());
      plot.invalidate();
    };
    plot.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
      public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) { update.run(); }
      public void onStartTrackingTouch(SeekBar bar) {}
      public void onStopTrackingTouch(SeekBar bar) {}
    });
    card.addView(plot, -1, a.dp(124));
    update.run();
    LinearLayout axis = a.box(card, true);
    int every = a.yearly() && a.large() ? 3 : a.yearly() || keys.length <= 7 ? 1 : a.large() ? 14 : 7;
    for (int i = 0; i < keys.length; i += every) {
      // No room for a label above a short last step.
      if (a.large() && keys.length - i < every / 2) break;
      String t = a.yearly() ? "" + (i + 1) : keys.length <= 7 ? a.weekday(start.plusDays(i)).replace("周", "") : "" + (i + 1);
      TextView v = a.text(axis, t, 12, a.muted, false);
      a.expand(v);
      ((LinearLayout.LayoutParams) v.getLayoutParams()).weight = Math.min(every, keys.length - i);
      v.setMaxLines(1);
      if (every == 1) v.setGravity(Gravity.CENTER);
    }
    axis.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    a.gap(card, 4);
    a.rule(card, a.line, 0);
    LinearLayout facts = a.box(card, !a.large());
    a.pad(facts, 0, 6);
    fact(a, facts, a.u("日均", "Daily"), grouped((sum + Long.signum(sum) * (past / 2)) / past));
    fact(a, facts, a.u("结余", "Net"), signed(minor(a.data, "income") - minor(a.data, "spent")));
  }

  private static void fact(Main a, LinearLayout p, String label, String value) {
    LinearLayout row = a.box(p, true);
    if (!a.large()) a.expand(row);
    a.text(row, label + "  ", 14, a.muted, false);
    TextView v = a.text(row, value, 15, a.ink, true);
    a.expand(v);
    a.moneyLine(v);
  }

  private static void budget(Main a) {
    long budget = minor(a.data, "budget"), used = minor(a.data, "spent");
    LinearLayout card = a.card(a.main, a.paper);
    a.pad(card, a.skin == 2 ? 0 : 16, 4);
    a.item(card, 0, a.u("本月预算", "Monthly budget"), budget > 0 ? grouped(budget) : a.u("未设置", "Not set"), () -> setBudget(a));
    if (budget <= 0) return;
    Home.budgetBar(a, card, used, budget, a.line, a.accent);
    a.text(card, (used <= budget ? a.u("还剩 ", "Left ") : a.u("超出 ", "Over ")) + grouped(Math.abs(budget - used)), 14, a.muted, false);
    a.gap(card, 6);
  }

  static void setBudget(Main a) {
    LinearLayout b = a.sheet(a.u("本月预算", "Monthly budget"));
    EditText v = a.input(b, a.u("金额", "Amount"), minor(a.data, "budget") > 0 ? cash(a.data, "budget") : "", true);
    a.btn(b, a.u("保存", "Save"), true, () -> a.save(json("kind", "budget", "category", a.currency,
        "amount", a.val(v), "day", a.month.atDay(1).toString(), "confirm", true)));
    v.requestFocus();
    a.dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
  }

  /** One hue for size. The icon and the name carry identity. */
  private static void categories(Main a, JSONObject map, boolean income) {
    List<String> names = new ArrayList<>();
    for (Iterator<String> it = map.keys(); it.hasNext(); ) names.add(it.next());
    names.sort((x, y) -> Long.compare(minor(map, y), minor(map, x)));
    if (names.isEmpty()) {
      TextView none = a.text(a.main, a.u("这段时间还没有记录", "Nothing in this period"), 15, a.muted, false);
      none.setGravity(Gravity.CENTER);
      a.pad(none, 0, 20);
      return;
    }
    a.title(a.main, a.u("分类", "Categories"));
    long total = 0, most = 1;
    for (String n : names) {
      total += Math.max(0, minor(map, n));
      most = Math.max(most, minor(map, n));
    }
    LinearLayout card = a.card(a.main, a.paper);
    a.pad(card, a.skin == 2 ? 0 : 16, 8);
    for (String n : names) {
      long cents = minor(map, n);
      LinearLayout row = a.box(card, true);
      a.pad(row, 0, 8);
      int symbol = Look.category(n);
      if (a.skin != 2 && !a.large()) a.badge(row, income && symbol == Look.TAG ? Look.INCOME : symbol, 38, a.soft, a.accent);
      LinearLayout info = a.box(row, false);
      a.expand(info);
      LinearLayout line = a.box(info, !a.large());
      TextView label = a.text(line, n, 15, a.ink, false);
      if (!a.large()) a.expand(label);
      a.pad(label, 0, 0);
      if (cents > 0 && total > 0 && !a.large()) {
        TextView share = a.text(line, Math.round(100.0 * cents / total) + "%  ", 13, a.muted, false);
        a.pad(share, 0, 0);
      }
      TextView amount = a.text(line, grouped(cents), 15, a.ink, true);
      a.pad(amount, 0, 0);
      a.gap(info, 5);
      LinearLayout track = a.box(info, true);
      track.setWeightSum(1);
      View fill = new View(a);
      fill.setBackground(new Look.Surface(a.accent, a.skin == 2 ? 0 : a.dp(3), 0, 0, false));
      track.addView(fill, new LinearLayout.LayoutParams(0, a.dp(a.skin == 2 ? 3 : 6), Math.max(0, cents) / (float) most));
    }
  }

  private Report() {}
}
