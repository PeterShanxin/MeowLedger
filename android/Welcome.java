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
    a.expand(a.text(a.head, "", 14, a.ink, false));
    TextView later = a.link(a.head, a.u("先看看", "Look around"), () -> {
      a.prefs.edit().putBoolean("skipped", true).apply();
      a.go(Main.HOME, "", 1);
    });
    later.setTextColor(a.muted);
    int high = a.getResources().getConfiguration().screenHeightDp;
    a.gap(a.main, Math.max(8, (high - 560) / 2));
    if (a.skin == 1) a.illustration(a.main, 0, 236);
    else {
      ImageView mark = new ImageView(a);
      mark.setImageDrawable(a.mark(a.skin == 0));
      mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(a.dp(132), a.dp(132));
      lp.gravity = Gravity.CENTER;
      a.main.addView(mark, lp);
    }
    a.gap(a.main, 24);
    TextView name = a.text(a.main, a.u("妙记", "MeowLedger"), 38, a.ink, true);
    a.headline(name, 38);
    name.setGravity(Gravity.CENTER);
    TextView line = a.text(a.main, a.u("账本只在这部手机里", "Your book stays on this phone"), 16, a.muted, false);
    line.setGravity(Gravity.CENTER);
    a.gap(a.main, 44);
    a.btn(a.main, a.u("开始记账", "Start a book"), true, () -> a.go(Main.HOME, "first", 1));
    a.btn(a.main, a.u("导入旧账本", "Import a book"), false, () -> a.open(13, "*/*"));
  }

  private Welcome() {}
}
