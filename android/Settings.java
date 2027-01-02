package paw;

import android.content.Intent;
import android.graphics.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import java.time.LocalDate;
import java.util.*;
import org.json.JSONObject;
import static paw.Main.*;

/** A short index. Each entry opens one page or one sheet with a single job. */
final class Settings {
  static void draw(Main a) {
    a.iconButton(a.head, Look.LEFT, a.u("返回", "Back"), a::onBackPressed);
    LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) a.head.getChildAt(0).getLayoutParams();
    lp.leftMargin = -a.dp(12);
    switch (a.pane) {
      case "look": a.pageTitle(a.u("外观", "Appearance")); look(a); return;
      case "bills": a.pageTitle(a.u("每月账单", "Monthly bills")); bills(a); return;
      case "about": a.pageTitle(a.u("关于", "About")); about(a); return;
      default: a.pageTitle(a.u("设置", "Settings")); index(a);
    }
  }

  private static LinearLayout group(Main a) {
    LinearLayout g = a.card(a.main, a.paper);
    a.pad(g, a.skin == 2 ? 0 : 14, 4);
    return g;
  }

  private static void index(Main a) {
    LinearLayout g = group(a);
    a.item(g, Look.REPEAT, a.u("每月账单", "Monthly bills"), a.list("rules").isEmpty() ? "" : "" + a.list("rules").size(),
        () -> a.go(SETTINGS, "bills", 1));
    g = group(a);
    a.item(g, Look.THEME, a.u("外观", "Appearance"), a.styles[a.skin], () -> a.go(SETTINGS, "look", 1));
    a.item(g, Look.GLOBE, a.u("语言", "Language"), a.english ? "English" : "简体中文", () ->
        a.choose(a.u("语言", "Language"), new String[] {"简体中文", "English"}, a.english ? 1 : 0, i -> {
          a.prefs.edit().putBoolean("english", i == 1).apply();
          a.readLanguage();
          a.draw();
        }));
    g = group(a);
    a.item(g, Look.IMPORT, a.u("导入账本", "Import"), "", () -> importing(a));
    a.item(g, Look.EXPORT, a.u("导出备份", "Back up"), "", () -> exporting(a));
    a.item(g, Look.CLOUD, a.u("同步", "Sync"), a.syncing ? a.u("已开启", "On") : a.u("仅本机", "This phone"),
        () -> a.syncRequest(json()));
    a.item(g, Look.HISTORY, a.u("变更记录", "History"), "", () -> history(a));
    g = group(a);
    a.item(g, Look.INFO, a.u("关于妙记", "About"), version(a), () -> a.go(SETTINGS, "about", 1));
  }

  static String version(Main a) {
    try { return "" + a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName; }
    catch (android.content.pm.PackageManager.NameNotFoundException never) { return ""; }
  }

  private static void look(Main a) {
    // Real controls in the chosen theme, not a stand-in wallet.
    LinearLayout sample = a.card(a.main, a.paper);
    a.pad(sample, a.skin == 2 ? 0 : 16, 12);
    LinearLayout line = a.box(sample, true);
    if (a.skin != 2) a.badge(line, 9, 40, a.soft, a.accent);
    a.expand(a.text(line, a.u("咖啡", "Coffee"), 17, a.ink, a.skin == 0));
    a.text(line, "−6.80", 18, a.ink, true);

    a.title(a.main, a.u("主题", "Theme"));
    LinearLayout t = a.box(a.main, !a.large());
    for (int i = 0; i < 3; i++) {
      int n = i;
      tile(a, t, a.styles[i], i == a.skin, themeArt(a, i), () -> { a.skin = n; a.draw(); });
    }
    a.gap(a.main, 8);
    int mode = a.auto ? 0 : a.dark ? 2 : 1;
    a.segment(a.main, new String[] {a.u("跟随系统", "System"), a.u("浅色", "Light"), a.u("深色", "Dark")}, mode, i -> {
      a.auto = i == 0;
      if (i > 0) a.dark = i == 2;
      a.draw();
    });
    a.title(a.main, a.u("字体", "Font"));
    LinearLayout row = null;
    for (int i = 0; i < a.faces.length; i++) {
      if (i % 2 == 0) row = a.box(a.main, !a.large());
      int n = i, family = i == 0 ? a.skin == 2 ? 3 : 1 : i;
      TextView v = new TextView(a);
      v.setText(a.u("账 Aa 128", "Aa 128"));
      v.setTextSize(22);
      v.setMaxLines(1);
      v.setAutoSizeTextTypeUniformWithConfiguration(12, 22, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
      v.setTextColor(a.ink);
      v.setTypeface(Main.typeface(family, false));
      v.setGravity(Gravity.CENTER);
      v.setMinHeight(a.dp(58));
      tile(a, row, a.faces[i], i == a.face, v, () -> { a.face = n; a.draw(); });
    }
  }

  private static void tile(Main a, LinearLayout row, String name, boolean on, View art, Runnable fn) {
    LinearLayout t = a.box(row, false);
    if (row.getOrientation() == LinearLayout.HORIZONTAL) a.expand(t);
    ((LinearLayout.LayoutParams) t.getLayoutParams()).setMargins(a.dp(4), a.dp(4), a.dp(4), a.dp(6));
    float r = a.skin == 2 ? 0 : a.dp(18);
    Look.touch(t, new Look.Surface(a.paper, r, on ? a.accent : a.line, a.dp(on ? 2 : 1), a.skin == 1), r, a.ink, true);
    a.pad(t, 10, 10);
    t.addView(art, new LinearLayout.LayoutParams(-1, -2));
    TextView v = a.text(t, name, 14, on ? a.accent : a.ink, on);
    v.setGravity(Gravity.CENTER);
    a.pad(v, 0, 2);
    art.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    t.setSelected(on);
    t.setFocusable(true);
    t.setContentDescription(name);
    t.setOnClickListener(x -> { if (!on) fn.run(); });
  }

  /** A miniature of each theme in its own colors. */
  private static View themeArt(Main a, int kind) {
    int[][] day = {{0xfff1f6f4, 0xff095546, 0xffffffff, 0xff086756}, {0xfffff6e3, 0xff994328, 0xfffffdf5, 0xffd9bb8c},
        {0xfffafafa, 0xff161616, 0xfffafafa, 0xff161616}};
    int[][] night = {{0xff0e1918, 0xff134e43, 0xff192b28, 0xff93e0c6}, {0xff16263b, 0xffffd08b, 0xff21354e, 0xff536783},
        {0xff101010, 0xfff6f6f6, 0xff101010, 0xfff6f6f6}};
    int[] c = (a.dark ? night : day)[kind];
    View v = new View(a) {
      final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
      final PocketArt bird = new PocketArt(0, a.dark, 0);
      @Override protected void onDraw(Canvas g) {
        float w = getWidth(), h = getHeight(), u = a.dp(1), r = kind == 2 ? 0 : 8 * u;
        p.setStyle(Paint.Style.FILL);
        p.setColor(c[0]);
        g.drawRoundRect(0, 0, w, h, r, r, p);
        p.setColor(c[1]);
        if (kind == 0) g.drawRoundRect(7 * u, 7 * u, w - 7 * u, 27 * u, 6 * u, 6 * u, p);
        else if (kind == 1) {
          bird.setBounds((int) (w / 2 - 22 * u), (int) (1 * u), (int) (w / 2 + 22 * u), (int) (38 * u));
          bird.draw(g);
        } else g.drawRect(7 * u, 12 * u, w * .62f, 24 * u, p);
        for (int i = 0; i < 2; i++) {
          float y = (kind == 1 ? 41 : 34) * u + i * 12 * u;
          p.setColor(c[2]);
          if (kind != 2) g.drawRoundRect(7 * u, y, w - 7 * u, y + 9 * u, 3 * u, 3 * u, p);
          p.setColor(c[3]);
          if (kind == 2) g.drawRect(7 * u, y + 4 * u, w - 7 * u, y + 5 * u, p);
          else g.drawRoundRect(11 * u, y + 3 * u, w * (i == 0 ? .62f : .46f), y + 6 * u, 2 * u, 2 * u, p);
        }
      }
    };
    v.setMinimumHeight(a.dp(66));
    return v;
  }

  private static void bills(Main a) {
    List<JSONObject> rules = a.list("rules");
    if (rules.isEmpty()) {
      a.gap(a.main, 44);
      a.illustration(a.main, 2, 156);
      TextView v = a.text(a.main, a.u("房租、话费、会员，每月点一下就入账", "Rent, phone, subscriptions: one tap a month"), 16, a.muted, false);
      v.setGravity(Gravity.CENTER);
      a.gap(a.main, 14);
    }
    for (JSONObject r : rules) {
      LinearLayout c = a.card(a.main, a.paper), top = a.box(c, true);
      if (a.skin != 2) a.badge(top, Look.category(s(r, "category")), 40, a.soft, a.accent);
      LinearLayout words = a.box(top, false);
      a.expand(words);
      a.pad(a.text(words, s(r, "note").isEmpty() ? s(r, "category") : s(r, "note"), 16, a.ink, true), 0, 0);
      int day = LocalDate.parse(s(r, "day")).getDayOfMonth();
      a.pad(a.text(words, a.u("每月 " + day + " 日 · ", "Day " + day + " · ") + a.name(a.acc(s(r, "account"))), 13, a.muted, false), 0, 1);
      a.text(top, grouped(r, "amount"), 17, a.ink, true);
      LinearLayout actions = a.box(c, true);
      a.btn(actions, a.u("停用", "Stop"), false, () -> a.cancel(r));
      if (r.optBoolean("paid")) {
        TextView done = a.text(actions, a.u("本月已入账", "Posted this month"), 15, a.muted, false);
        a.expand(done);
        done.setGravity(Gravity.CENTER);
      } else a.btn(actions, a.u("本月入账", "Post this month"), true, () -> a.save(json(
          "kind", "expense", "amount", cash(r, "amount"), "day", s(r, "due"), "category", s(r, "category"),
          "account", s(r, "account"), "link", s(r, "id"), "note", s(r, "note"))));
    }
    a.btn(a.main, a.u("添加账单", "Add a bill"), rules.isEmpty(), () -> a.entry("rule", json()));
  }

  private static void importing(Main a) {
    LinearLayout b = a.panel(a.u("导入账本", "Import"));
    LinearLayout g = a.card(b, a.paper);
    a.pad(g, a.skin == 2 ? 0 : 14, 4);
    a.item(g, 0, a.u("旧账本或备份", "Old book or backup"), "ZIP · XLS · CSV · JSON", () -> { a.picker.dismiss(); a.open(13, "*/*"); });
    a.item(g, 0, a.u("通用模板", "Template"), "CSV", () -> { a.picker.dismiss(); a.open(14, "*/*"); });
  }

  private static void exporting(Main a) {
    LinearLayout b = a.panel(a.u("导出备份", "Back up"));
    LinearLayout g = a.card(b, a.paper);
    a.pad(g, a.skin == 2 ? 0 : 14, 4);
    for (String format : new String[] {"json", "csv"})
      a.item(g, 0, format.equals("json") ? a.u("完整备份", "Full backup") : a.u("表格", "Spreadsheet"), format.toUpperCase(Locale.ROOT), () -> {
        a.picker.dismiss();
        a.exportFormat = format;
        a.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(format.equals("json") ? "application/json" : "text/csv")
            .putExtra(Intent.EXTRA_TITLE, "meow-" + LocalDate.now() + "." + format), 12);
      });
    a.text(b, a.u("文件不加密，含全部账目和图片，请放在私人位置。", "The file is not encrypted. It holds every entry and image, so keep it private."), 14, a.muted, false);
  }

  private static void history(Main a) {
    a.api("history", json(), out -> {
      LinearLayout b = a.sheet(a.u("变更记录", "History"));
      LinearLayout g = a.card(b, a.paper);
      for (JSONObject r : a.rows(out.optJSONArray("items"))) {
        if (g.getChildCount() > 0) a.rule(g, a.line, 0);
        LinearLayout c = a.box(g, true), words = a.box(c, false);
        a.pad(c, 0, 8);
        a.expand(words);
        String what = s(r, "note").isEmpty() ? s(r, "category") : s(r, "note");
        a.pad(a.text(words, a.label(s(r, "kind")) + (what.isEmpty() ? "" : " · " + what), 15, a.ink, false), 0, 0);
        a.pad(a.text(words, a.shortDay(LocalDate.parse(s(r, "day"))) + (a.posted(r).isEmpty() ? "" : " " + a.posted(r)), 13, a.muted, false), 0, 1);
        if (!s(r, "kind").equals("void")) a.text(c, grouped(r, "amount"), 15, a.ink, false);
      }
      if (g.getChildCount() == 0) a.text(g, a.u("还没有记录", "Nothing yet"), 15, a.muted, false);
    });
  }

  private static void about(Main a) {
    a.gap(a.main, 30);
    ImageView mark = new ImageView(a);
    mark.setImageDrawable(a.mark(true));
    mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(a.dp(96), a.dp(96));
    lp.gravity = Gravity.CENTER;
    a.main.addView(mark, lp);
    a.gap(a.main, 12);
    TextView name = a.text(a.main, a.u("妙记", "MeowLedger"), 26, a.ink, true);
    a.headline(name, 26);
    name.setGravity(Gravity.CENTER);
    a.text(a.main, version(a), 15, a.muted, false).setGravity(Gravity.CENTER);
    a.gap(a.main, 20);
    LinearLayout g = group(a);
    web(a, g, a.u("源代码", "Source code"), "GitHub", "");
    web(a, g, a.u("许可", "License"), "AGPL-3.0", "/blob/main/LICENSE");
    web(a, g, a.u("反馈问题", "Report a problem"), "", "/issues");
  }

  private static void web(Main a, LinearLayout g, String name, String value, String path) {
    a.item(g, 0, name, value, () -> {
      try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/PeterShanxin/MeowLedger" + path))); }
      catch (android.content.ActivityNotFoundException none) { a.show(a.u("没有可用的浏览器", "No browser found")); }
    });
  }

  private Settings() {}
}
