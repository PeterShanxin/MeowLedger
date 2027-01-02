package paw;

import android.view.*;
import android.widget.*;

/** Shown only while the book is empty. Both paths work offline, and neither needs the other. */
final class Welcome {
  static void draw(Main a) {
    if (a.pane.equals("first")) {
      a.iconButton(a.head, Look.LEFT, a.u("返回", "Back"), () -> a.go(Main.HOME, "", -1));
      a.head.setMinimumHeight(a.dp(52));
      TextView t = a.text(a.main, a.u("先建一个账户", "Your first wallet"), 28, a.ink, true);
      a.headline(t, 28);
      a.pad(t, 0, 14);
      Wallets.form(a, a.main, a.u("开始记账", "Start"));
      return;
    }
    int page = a.pane.equals("guide2") ? 1 : a.pane.equals("guide3") ? 2 : 0;
    if (page > 0) a.iconButton(a.head, Look.LEFT, a.u("上一步", "Previous"), () ->
        a.go(Main.HOME, page == 2 ? "guide2" : "", -1));
    a.expand(a.text(a.head, "", 14, a.ink, false));
    TextView later = a.link(a.head, a.u("先看看", "Look around"), () -> {
      a.prefs.edit().putBoolean("skipped", true).apply();
      a.go(Main.HOME, "", 1);
    });
    later.setTextColor(a.muted);
    int high = a.getResources().getConfiguration().screenHeightDp;
    a.gap(a.main, Math.min(34, Math.max(6, (high - 590) / 2)));
    if (page == 0) {
      if (a.skin == 1) a.illustration(a.main, 0, 212);
      else {
        ImageView mark = new ImageView(a);
        mark.setImageDrawable(a.mark(a.skin == 0));
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(a.dp(124), a.dp(124));
        lp.gravity = Gravity.CENTER;
        a.main.addView(mark, lp);
      }
    } else if (page == 1) entryExample(a);
    else statsExample(a);
    a.gap(a.main, 18);
    String[] titles = {a.u("妙记", "MeowLedger"), a.u("记一笔", "A quick entry"),
        a.u("收支统计", "Spending at a glance")};
    String[] details = {a.u("日常收支，一本账就够了。", "Everyday spending, all in one book."),
        a.u("点＋记账，长按＋打开快捷操作。", "Tap + to record. Hold + for shortcuts."),
        a.u("按分类看支出，按账户看余额。", "See spending by category, and balances by wallet.")};
    TextView name = a.text(a.main, titles[page], page == 0 ? 38 : 28, a.ink, true);
    a.headline(name, page == 0 ? 38 : 28);
    name.setGravity(Gravity.CENTER);
    TextView line = a.text(a.main, details[page], 16, a.muted, false);
    line.setGravity(Gravity.CENTER);
    LinearLayout dots = a.box(a.main, true);
    dots.setGravity(Gravity.CENTER);
    dots.setContentDescription(a.u("第 " + (page + 1) + " 页，共 3 页", "Page " + (page + 1) + " of 3"));
    a.pad(dots, 0, 10);
    for (int i = 0; i < 3; i++) {
      View dot = new View(a);
      dot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
      dot.setBackground(new Look.Surface(i == page ? a.accent : a.line, a.dp(3), 0, 0, false));
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(a.dp(i == page ? 18 : 6), a.dp(6));
      lp.setMargins(a.dp(3), 0, a.dp(3), 0);
      dots.addView(dot, lp);
    }
    a.btn(a.main, page == 2 ? a.u("开始记账", "Start a book") : a.u("下一步", "Next"), true,
        () -> a.go(Main.HOME, page == 0 ? "guide2" : page == 1 ? "guide3" : "first", 1));
    if (page != 2)
      a.link(a.main, a.u("跳过引导", "Skip guide"), () -> a.go(Main.HOME, "first", 1)).setGravity(Gravity.CENTER);
    if (page != 1)
      a.btn(a.main, a.u("导入旧账本", "Import a book"), false, () -> a.open(13, "*/*"));
  }

  // Small, non-interactive examples built from the actual theme roles and icons.
  private static void entryExample(Main a) {
    LinearLayout card = a.card(a.main, a.paper);
    a.pad(card, 16, 12);
    TextView sample = a.text(card, a.u("支出", "Expense"), 15, a.muted, true);
    sample.setGravity(Gravity.CENTER);
    TextView amount = a.text(card, "12.80", 38, a.ink, true);
    a.moneyLine(amount);
    amount.setGravity(Gravity.CENTER);
    LinearLayout row = a.box(card, true);
    row.setGravity(Gravity.CENTER);
    int[] icons = {9, 10, 11};
    String[] names = {a.u("餐饮", "Food"), a.u("交通", "Travel"), a.u("购物", "Shop")};
    for (int i = 0; i < icons.length; i++) {
      LinearLayout cell = a.box(row, false);
      a.expand(cell);
      cell.setGravity(Gravity.CENTER_HORIZONTAL);
      ImageView pic = a.badge(cell, icons[i], 44, i == 0 ? a.accent : a.soft, i == 0 ? a.paper : a.accent);
      if (a.skin == 2) {
        a.pad(pic, 9, 9);
        pic.setBackground(new Look.Surface(i == 0 ? a.accent : a.bg, 0, a.line, a.dp(1), false));
      }
      ((LinearLayout.LayoutParams) pic.getLayoutParams()).rightMargin = 0;
      a.text(cell, names[i], 13, a.ink, i == 0).setGravity(Gravity.CENTER);
    }
    a.gap(card, 8);
    LinearLayout action = a.box(card, true);
    action.setGravity(Gravity.CENTER);
    ImageView plus = a.badge(action, Look.PLUS, 48, a.accent, a.paper);
    plus.setBackground(new Look.Surface(a.accent, a.corner(true), 0, 0, false));
    ((LinearLayout.LayoutParams) plus.getLayoutParams()).rightMargin = 0;
  }

  private static void statsExample(Main a) {
    LinearLayout card = a.card(a.main, a.paper);
    a.pad(card, 16, 12);
    a.text(card, a.u("本月支出", "This month"), 14, a.muted, false);
    TextView amount = a.text(card, "328.50", 34, a.ink, true);
    a.moneyLine(amount);
    a.gap(card, 8);
    String[] names = {a.u("餐饮", "Food"), a.u("交通", "Travel"), a.u("购物", "Shop")};
    int[] values = {64, 36, 18}, icons = {9, 10, 11};
    for (int i = 0; i < 3; i++) {
      LinearLayout row = a.box(card, true);
      a.badge(row, icons[i], 28, a.soft, a.accent);
      TextView label = a.text(row, names[i], 14, a.ink, false);
      a.expand(label);
      View bar = new View(a);
      bar.setBackground(new Look.Surface(a.accent, a.dp(4), 0, 0, false));
      row.addView(bar, a.dp(values[i]), a.dp(9));
      a.gap(card, 6);
    }
  }

  private Welcome() {}
}
