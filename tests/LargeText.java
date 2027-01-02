package paw;

import static org.junit.Assert.*;

import android.view.*;
import android.widget.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

/** The same screens with text at twice the size, plus long notes and large amounts. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "zh-rCN-w320dp-h640dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LargeText extends NarrowSmoke {
  int checkDates(View v) {
    int count = 0;
    if (String.valueOf(v.getContentDescription()).startsWith(app.month.toString() + "-")) {
      assertTrue(v.isClickable() && v.isFocusable());
      assertTrue(v.getWidth() >= app.dp(48) && v.getHeight() >= app.dp(48));
      assertEquals(Button.class.getName(), v.createAccessibilityNodeInfo().getClassName());
      count++;
    }
    if (v instanceof ViewGroup)
      for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++)
        count += checkDates(((ViewGroup) v).getChildAt(i));
    return count;
  }

  @Test
  @Override
  public void everyScreen() throws Exception {
    RuntimeEnvironment.setFontScale(2f);
    folder = "build/large/";
    tall = 1400;
    try (var ctl = Robolectric.buildActivity(Main.class).setup()) {
      app = ctl.get();
      idle();
      assertEquals(2f, app.getResources().getConfiguration().fontScale, 0.001f);
      frame("welcome");
      tap("跳过");
      frame("welcome-done");
      tap("先看看");
      fixture();
      String note = "出差往返长途交通票据与临时改签差额核对，第二段旅程单独报销。";
      app.ledger.call("add", Main.json("kind", "expense", "amount", "1234567.89", "account", "a", "category", "交通",
          "note", note, "day", app.month + "-08"));
      app.refresh();
      idle();
      for (int skin = 0; skin < 3; skin++) {
        style(skin, false);
        screens("" + skin);
      }
      style(0, false);
      tap(app.monthName(app.month) + "，日历");
      frame("calendar");
      assertEquals(app.month.lengthOfMonth(), checkDates(app.root));
      back();
      // Save stays on screen when only half the phone is left.
      tap("记一笔");
      tall = 400;
      frame("entry-short");
      assertTrue(get("保存").getHeight() >= app.dp(48));
      tap("关闭");
      for (int face = 0; face < 4; face++) {
        app.face = face;
        app.draw();
        idle();
        tall = 1400;
        frame("face-" + face);
        TextView amount = (TextView) get("−1,234,567.89");
        assertEquals(amount.getPaint().measureText("1"), amount.getPaint().measureText("8"), 0.1f);
      }
      assertTrue(String.join("\n", faults), faults.isEmpty());
      System.out.println("PASS 320dp at twice the text size: every screen, calendar targets and tabular amounts");
    } finally {
      RuntimeEnvironment.setFontScale(1f);
    }
  }
}
