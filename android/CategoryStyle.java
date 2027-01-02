package paw;

import android.graphics.Color;
import android.text.InputFilter;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import java.util.function.Consumer;

/** Presentation only: category identity and financial records remain unchanged. */
final class CategoryStyle {
  private static final int[] ICONS = {0, 9, 10, 11, 13, 15, Look.CALENDAR, Look.HEALTH, Look.STUDY,
      Look.PHONE, Look.GIFT, Look.TRAVEL, Look.PET, Look.TAG, Look.INCOME, Look.WALLET, Look.PICTURE, Look.PAGE};
  private static final String[] ZH = {"自动", "餐饮", "交通", "购物", "居家", "娱乐", "日历", "健康", "学习",
      "通讯", "礼物", "旅行", "宠物", "标签", "收入", "钱包", "图片", "文档"};
  private static final String[] EN = {"Automatic", "Food", "Transport", "Shopping", "Home", "Fun", "Calendar",
      "Health", "Study", "Phone", "Gift", "Travel", "Pet", "Tag", "Income", "Wallet", "Image", "Document"};
  // Distinct hues with dark/light contrast; the selected state also has a check mark.
  private static final int[] LIGHT = {0, 0xff1463a5, 0xff825a02, 0xff654da4, 0xff126d67, 0xffa64157, 0xff58616c};
  private static final int[] DARK = {0, 0xff8dc8ff, 0xfff0cb77, 0xffcbb8ff, 0xff8cddd3, 0xfff9a7b5, 0xffc0c9d0};
  private static final String[] COLOR_ZH = {"主题", "蓝色", "琥珀色", "紫色", "青色", "珊瑚色", "灰色"};
  private static final String[] COLOR_EN = {"Theme", "Blue", "Amber", "Lavender", "Teal", "Coral", "Gray"};

  final int icon, hue;
  CategoryStyle(int icon, int hue) {
    this.icon = icon >= 0 && icon < ICONS.length ? icon : 0;
    this.hue = hue >= 0 && hue < LIGHT.length ? hue : 0;
  }

  static CategoryStyle get(Main a, String name) {
    String[] saved = a.prefs.getString("categoryStyle:" + name, "0:0").split(":");
    try { return new CategoryStyle(Integer.parseInt(saved[0]), Integer.parseInt(saved[1])); }
    catch (RuntimeException invalid) { return new CategoryStyle(0, 0); }
  }

  static void put(Main a, String name, CategoryStyle style) {
    if (style.icon == 0 && style.hue == 0) a.prefs.edit().remove("categoryStyle:" + name).apply();
    else a.prefs.edit().putString("categoryStyle:" + name, style.icon + ":" + style.hue).apply();
  }

  int symbol(String name, boolean income) {
    if (icon != 0) return ICONS[icon];
    int k = Look.category(name);
    return income && k == Look.TAG ? Look.INCOME : k;
  }

  int color(Main a) { return hue == 0 ? a.accent : (a.dark ? DARK : LIGHT)[hue]; }
  int fill(Main a) { return hue == 0 ? a.soft : blend(color(a), a.paper); }
  private static int blend(int c, int base) {
    return Color.rgb((Color.red(c) + 3 * Color.red(base)) / 4,
        (Color.green(c) + 3 * Color.green(base)) / 4, (Color.blue(c) + 3 * Color.blue(base)) / 4);
  }

  static ImageView badge(Main a, LinearLayout row, String name, boolean income, int size) {
    CategoryStyle look = get(a, name);
    return a.badge(row, look.symbol(name, income), size, look.fill(a), look.color(a));
  }

  static void edit(Main a, String name, boolean custom, Consumer<String> done) {
    LinearLayout b = a.panel(custom ? a.u("自定义分类", "Custom category") : a.u("编辑分类", "Edit category"));
    android.app.Dialog shown = a.picker;
    EditText field = a.input(b, a.u("分类名称", "Category name"), name, false);
    field.setFilters(new InputFilter[] {new InputFilter.LengthFilter(24)});
    if (!custom) field.setEnabled(false);
    CategoryStyle initial = get(a, name);
    int[] selected = {initial.icon, initial.hue};
    boolean[] changed = {false};
    a.title(b, a.u("图标", "Icon"));
    LinearLayout grid = a.box(b, false);
    a.title(b, a.u("颜色", "Color"));
    LinearLayout colors = a.box(b, false);
    Runnable choices = new Runnable() {
      @Override public void run() {
        grid.removeAllViews();
        colors.removeAllViews();
        int columns = a.large() ? 3 : 5;
        LinearLayout row = null;
        for (int i = 0; i < ICONS.length; i++) {
          if (i % columns == 0) row = a.box(grid, true);
          final int at = i;
          LinearLayout cell = a.box(row, false);
          a.expand(cell);
          cell.setGravity(Gravity.CENTER_HORIZONTAL);
          cell.setMinimumHeight(a.dp(52));
          boolean on = selected[0] == i;
          ImageView pict = a.badge(cell, i == 0 ? Look.TAG : ICONS[i], 34,
              on ? a.accent : a.soft, on ? a.paper : a.ink);
          pict.setPadding(a.dp(7), a.dp(7), a.dp(7), a.dp(7));
          ((LinearLayout.LayoutParams) pict.getLayoutParams()).rightMargin = 0;
          a.text(cell, (on ? "✓ " : "") + (a.english ? EN[i] : ZH[i]), 11, a.ink, on).setGravity(Gravity.CENTER);
          cell.setContentDescription(a.u("图标 ", "Icon ") + (a.english ? EN[i] : ZH[i]));
          cell.setSelected(on);
          Look.touch(cell, null, a.corner(true), a.ink, false);
          cell.setFocusable(true);
          cell.setOnClickListener(v -> { selected[0] = at; changed[0] = true; run(); });
        }
        while (row.getChildCount() < columns) a.expand(a.box(row, false));
        int n = a.large() ? 2 : 3;
        for (int i = 0; i < LIGHT.length; i++) {
          if (i % n == 0) row = a.box(colors, true);
          final int at = i;
          boolean on = selected[1] == i;
          String label = a.english ? COLOR_EN[i] : COLOR_ZH[i];
          TextView swatch = a.chip(row, 0, (on ? "✓ " : "") + label, () -> { selected[1] = at; changed[0] = true; run(); });
          a.expand(swatch);
          swatch.setMinHeight(a.dp(48));
          swatch.setTextColor(i == 0 ? a.ink : (a.dark ? DARK : LIGHT)[i]);
          swatch.setContentDescription(a.u("颜色 ", "Color ") + label);
          swatch.setSelected(on);
        }
      }
    };
    choices.run();
    if (custom) field.addTextChangedListener(new android.text.TextWatcher() {
      public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
      public void onTextChanged(CharSequence s, int start, int before, int count) {}
      public void afterTextChanged(android.text.Editable s) {
        if (changed[0]) return;
        CategoryStyle saved = get(a, s.toString().trim());
        if (selected[0] != saved.icon || selected[1] != saved.hue) {
          selected[0] = saved.icon;
          selected[1] = saved.hue;
          choices.run();
        }
      }
    });
    shown.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    a.btn(b, a.u("使用", "Use"), true, () -> {
      String next = a.val(field).trim();
      if (next.isEmpty() || next.indexOf(0) >= 0) {
        a.show(a.u("请填写有效分类名称", "Enter a category name."));
        return;
      }
      put(a, next, new CategoryStyle(selected[0], selected[1]));
      shown.dismiss();
      done.accept(next);
    });
  }

}
