package paw;

import static org.junit.Assert.*;

import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w320dp-h640dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LargeText extends AndroidSmoke {
  void frame(String key, View v, int h) throws Exception {
    int w = app.dp(320);
    h = app.dp(h);
    v.measure(
        View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, w, h);
    Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
    v.draw(new Canvas(b));
    Files.createDirectories(Path.of("build/large"));
    try (var file = Files.newOutputStream(Path.of("build/large/" + key + ".png"))) {
      b.compress(Bitmap.CompressFormat.PNG, 100, file);
    }
    b.recycle();
  }

  int checkDates(View v) {
    int count = 0;
    if (String.valueOf(v.getContentDescription()).startsWith(app.month.toString() + "-")) {
      assertTrue(v.isClickable() && v.isFocusable());
      assertTrue(v.getWidth() >= app.dp(48) && v.getHeight() >= app.dp(48));
      assertEquals(Button.class.getName(), v.createAccessibilityNodeInfo().getClassName());
      count++;
    }
    if (v instanceof ViewGroup)
      for (int i = 0; i < ((ViewGroup)v).getChildCount(); i++)
        count += checkDates(((ViewGroup)v).getChildAt(i));
    return count;
  }

  @Test
  public void largeText() throws Exception {
    RuntimeEnvironment.setFontScale(2f);
    try (var ctl = Robolectric.buildActivity(Main.class).setup()) {
      app = ctl.get();
      idle();
      assertEquals(2f, app.getResources().getConfiguration().fontScale, 0.001f);
      String note = "出差往返长途交通票据与临时改签差额核对，第二段旅程单独报销。";
      app.ledger.call(
          "add",
          Main.json(
              "kind", "account", "id", "qa0", "note", "日常钱包", "amount", "1000", "category", "SGD"));
      app.ledger.call(
          "add",
          Main.json(
              "kind", "account", "id", "qa1", "note", "QA-MYR", "amount", "0", "category", "MYR"));
      app.ledger.call(
          "add",
          Main.json(
              "kind",
              "expense",
              "amount",
              "12345.67",
              "account",
              "qa0",
              "category",
              "交通",
              "note",
              note));
      app.ledger.call(
          "add",
          Main.json(
              "kind",
              "transfer",
              "amount",
              "168.25",
              "account",
              "qa0",
              "dest",
              "qa1",
              "received",
              "530.10",
              "category",
              "转账",
              "note",
              note));
      app.refresh();
      idle();
      assertEquals("-1151392", app.data.getJSONObject("totals").getString("SGD"));
      assertEquals("53010", app.data.getJSONObject("totals").getString("MYR"));
      tap("日历");
      View calendar = app.dialog.getWindow().getDecorView();
      frame("calendar-2x", calendar, 640);
      assertEquals(app.month.lengthOfMonth(), checkDates(calendar));
      tap("全部日期");
      System.out.println("PASS native calendar 320dp scale=2 button roles and 48dp targets");
      for (String style : app.styles)
        for (String font : new String[] {"跟随主题", "等宽"}) {
          String id = style + font;
          tap("更多");
          tap(style);
          tap(font);
          tap("明细");
          frame(id + "-top", app.root, 640);
          app.scroll.fullScroll(View.FOCUS_DOWN);
          idle();
          frame(id + "-history", app.root, 640);
          for (String money : new String[] {"−12345.67", "↔ 168.25"}) {
            TextView v = (TextView) get(money);
            assertTrue(v.getLineCount() == 1);
            assertEquals(0, v.getLayout().getEllipsisCount(0));
            assertTrue(
                v.getPaint().measureText(money)
                    <= v.getWidth() - v.getPaddingLeft() - v.getPaddingRight() + 1.1f);
            assertEquals(v.getPaint().measureText("1"), v.getPaint().measureText("8"), 0.1f);
          }
          tap("记一笔");
          EditText amount = (EditText) get("0.00");
          amount.setText("12345.67");
          ((EditText) get("备注 · 可选")).setText(note);
          idle();
          frame(id + "-reduced", app.dialog.getWindow().getDecorView(), 355);
          TextView save = (TextView) get("保存");
          assertTrue(save.getHeight() >= app.dp(48));
          assertEquals(
              amount.getPaint().measureText("1"), amount.getPaint().measureText("8"), 0.1f);
          assertEquals("12345.67", amount.getText().toString());
          tap("关闭");
          System.out.println(
              "PASS API35 Robolectric scale=2 320dp "
                  + id
                  + " amount text size px="
                  + amount.getTextSize());
        }
    } finally {
      RuntimeEnvironment.setFontScale(1f);
    }
  }
}
