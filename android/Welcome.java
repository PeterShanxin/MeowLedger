package paw;

import android.animation.ValueAnimator;
import android.view.*;
import android.widget.*;

/** Shown only while the book is empty. Both paths work offline, and neither needs the other. */
final class Welcome {
  static void draw(Main a) {
    if (a.pane.equals("first")) {
      a.iconButton(a.head, Look.LEFT, a.u("返回", "Back"), () -> a.go(Main.HOME, "guideDone", -1));
      TextView t = a.text(a.main, a.u("先建一个账户", "Your first wallet"), 28, a.ink, true);
      a.headline(t, 28);
      a.pad(t, 0, 14);
      Wallets.form(a, a.main, a.welcomeActions, a.u("开始记账", "Start"));
      return;
    }
    if (a.pane.equals("guideDone")) {
      a.iconButton(a.head, Look.LEFT, a.u("上一步", "Previous"), () -> a.go(Main.HOME, "guide3", -1));
      a.gap(a.main, 38);
      mark(a);
      a.gap(a.main, 24);
      TextView title = a.text(a.main, a.u("准备好了吗？", "Ready to begin?"), 30, a.ink, true);
      a.headline(title, 30);
      title.setGravity(Gravity.CENTER);
      a.link(a.welcomeActions, a.u("先看看", "Look around"), () -> {
        a.prefs.edit().putBoolean("skipped", true).apply();
        a.go(Main.HOME, "", 1);
      });
      a.btn(a.welcomeActions, a.u("导入旧账本", "Import a book"), false, () -> a.open(13, "*/*"));
      a.btn(a.welcomeActions, a.u("新建账本", "Create a book"), true, () -> a.go(Main.HOME, "first", 1));
      return;
    }
    int page = a.pane.equals("guide2") ? 1 : a.pane.equals("guide3") ? 2 : 0;
    TextView skip = a.link(a.head, a.u("跳过", "Skip"), () -> a.go(Main.HOME, "guideDone", 1));
    skip.setTextColor(a.muted);
    int high = a.getResources().getConfiguration().screenHeightDp;
    a.gap(a.main, Math.min(34, Math.max(6, (high - 590) / 2)));
    if (page == 0) {
      mark(a);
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
    LinearLayout dots = a.box(a.welcomeActions, true);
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
    a.btn(a.welcomeActions, a.u("下一步", "Next"), true,
        () -> a.go(Main.HOME, page == 0 ? "guide2" : page == 1 ? "guide3" : "guideDone", 1));
  }

  private static void mark(Main a) {
    if (a.skin == 1) a.illustration(a.main, 0, 212);
    else {
      ImageView mark = new ImageView(a);
      mark.setImageDrawable(a.mark(a.skin == 0));
      mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(a.dp(124), a.dp(124));
      lp.gravity = Gravity.CENTER;
      a.main.addView(mark, lp);
    }
    View artwork = a.main.getChildAt(a.main.getChildCount() - 1);
    if (ValueAnimator.areAnimatorsEnabled()) {
      artwork.setScaleX(.94f);
      artwork.setScaleY(.94f);
      later(artwork, 100, () -> artwork.animate().scaleX(1f).scaleY(1f)
          .setInterpolator(Look.EASE).setDuration(430).start());
    }
  }

  // Finite native demonstrations. No timers or animation continue after the page is left.
  private static void later(View view, int delay, Runnable action) {
    if (!ValueAnimator.areAnimatorsEnabled()) return;
    view.postDelayed(() -> {
      if (view.isAttachedToWindow() && ValueAnimator.areAnimatorsEnabled()) action.run();
    }, delay);
  }

  private static void entryExample(Main a) {
    LinearLayout card = a.card(a.main, a.paper);
    a.pad(card, 16, 12);
    FrameLayout preview = new FrameLayout(a);
    card.addView(preview, new LinearLayout.LayoutParams(-1, -2));
    LinearLayout content = a.box(null, false);
    preview.addView(content, new FrameLayout.LayoutParams(-1, -2));
    TextView sample = a.text(content, a.u("支出", "Expense"), 15, a.muted, true);
    sample.setGravity(Gravity.CENTER);
    TextView amount = a.text(content, "12.80", 38, a.ink, true);
    a.moneyLine(amount);
    amount.setGravity(Gravity.CENTER);
    LinearLayout row = a.box(content, true);
    row.setGravity(Gravity.CENTER);
    int[] icons = {9, 10, 11};
    String[] names = {a.u("餐饮", "Food"), a.u("交通", "Travel"), a.u("购物", "Shop")};
    ImageView selected = null;
    for (int i = 0; i < icons.length; i++) {
      LinearLayout cell = a.box(row, false);
      a.expand(cell);
      cell.setGravity(Gravity.CENTER_HORIZONTAL);
      ImageView pic = a.badge(cell, icons[i], 44, i == 0 ? a.accent : a.soft, i == 0 ? a.paper : a.accent);
      if (i == 0) selected = pic;
      if (a.skin == 2) {
        a.pad(pic, 9, 9);
        pic.setBackground(new Look.Surface(i == 0 ? a.accent : a.bg, 0, a.line, a.dp(1), false));
      }
      ((LinearLayout.LayoutParams) pic.getLayoutParams()).rightMargin = 0;
      a.text(cell, names[i], 13, a.ink, i == 0).setGravity(Gravity.CENTER);
    }
    a.gap(content, 12);
    LinearLayout action = a.box(content, true);
    action.setGravity(Gravity.CENTER);
    ImageView plus = a.badge(action, Look.PLUS, 48, a.accent, a.paper);
    plus.setBackground(new Look.Surface(a.accent, a.corner(true), 0, 0, false));
    ((LinearLayout.LayoutParams) plus.getLayoutParams()).rightMargin = 0;
    LinearLayout shortcut = a.box(null, false);
    shortcut.setBackground(a.surface(a.bg, false, true));
    if (a.skin != 2) shortcut.setElevation(a.dp(6));
    a.pad(shortcut, 12, 8);
    TextView menuTitle = a.text(shortcut, a.u("快捷操作", "Shortcuts"), 12, a.muted, true);
    LinearLayout menuRow = a.box(shortcut, true);
    a.badge(menuRow, Look.REPEAT, 32, a.soft, a.accent);
    a.text(menuRow, a.u("每月账单", "Monthly bills"), 15, a.ink, true);
    FrameLayout.LayoutParams menu = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
    menu.setMargins(a.dp(12), 0, a.dp(12), a.dp(62));
    preview.addView(shortcut, menu);
    shortcut.setVisibility(ValueAnimator.areAnimatorsEnabled() ? View.INVISIBLE : View.VISIBLE);
    shortcut.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    ImageView choice = selected;
    if (ValueAnimator.areAnimatorsEnabled()) {
      amount.setText("0.00");
      later(plus, 250, () -> plus.animate().scaleX(.86f).scaleY(.86f).setDuration(170)
          .withEndAction(() -> plus.animate().scaleX(1f).scaleY(1f).setDuration(170).start()).start());
      later(amount, 580, () -> amount.setText("12.00"));
      later(amount, 810, () -> amount.setText("12.80"));
      later(choice, 1050, () -> choice.animate().scaleX(1.12f).scaleY(1.12f).setDuration(180)
          .withEndAction(() -> choice.animate().scaleX(1f).scaleY(1f).setDuration(180).start()).start());
      // A small, sustained press demonstrates the long-press shortcut.
      later(plus, 1440, () -> plus.animate().scaleX(.90f).scaleY(.90f).setDuration(420)
          .withEndAction(() -> {
            if (!plus.isAttachedToWindow()) return;
            shortcut.setVisibility(View.VISIBLE);
            shortcut.setAlpha(0);
            shortcut.setTranslationY(a.dp(8));
            shortcut.animate().alpha(1).translationY(0).setDuration(220).start();
            plus.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
            later(shortcut, 1500, () -> shortcut.animate().alpha(0).translationY(a.dp(4))
                .setDuration(180).withEndAction(() -> shortcut.setVisibility(View.INVISIBLE)).start());
          }).start());
    }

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
      if (ValueAnimator.areAnimatorsEnabled()) {
        bar.setScaleX(.1f);
        later(bar, 200 + i * 130, () -> {
          bar.setPivotX(0);
          bar.animate().scaleX(1f).setInterpolator(Look.EASE).setDuration(520).start();
        });
      }
      a.gap(card, 6);
    }
  }

  private Welcome() {}
}
