package paw;

import static org.junit.Assert.*;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.*;
import android.widget.*;
import java.nio.file.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE, qualifiers = "w320dp-h640dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NarrowSmoke extends AndroidSmoke {
  void frame(String name) throws Exception {
    View v = app.root;
    int w = app.dp(320), h = app.dp(640);
    v.measure(
        View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
    v.layout(0, 0, w, h);
    Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
    v.draw(new Canvas(bitmap));
    Files.createDirectories(Path.of("build/narrow"));
    try (var image =
        Files.newOutputStream(Path.of("build/narrow/robolectric35-" + name + ".png"))) {
      bitmap.compress(Bitmap.CompressFormat.PNG, 100, image);
    }
    bitmap.recycle();
    for (int i = 0; i < app.bar.getChildCount(); i++) {
      View item = app.bar.getChildAt(i);
      assertTrue(item.getWidth() >= app.dp(48) && item.getHeight() >= app.dp(48));
      assertTrue(item.getRight() <= w);
      assertEquals(1, ((TextView) item).getLineCount());
    }
  }

  @Test
  public void themesAndNavigation() throws Exception {
    try (var controller = Robolectric.buildActivity(Main.class).setup()) {
      app = controller.get();
      idle();
      tap("新建账户");
      ((EditText) get("账户名称")).setText("日常钱包");
      tap("创建账户");
      String account = app.list("accounts").get(0).getString("id");
      String[][] fixture = {
        {"餐饮", "6.80", "燕麦拿铁"},
        {"交通", "2.30", "地铁"},
        {"购物", "36.90", "文具与手账"},
        {"工资", "2800", "项目收入"},
        {"餐饮", "12.50", "午间简餐"},
        {"居家", "49.00", "客厅台灯"},
        {"餐饮", "8.20", "面包房"}
      };
      for (String[] r : fixture)
        app.ledger.call(
            "add",
            Main.json(
                "kind",
                r[0].equals("工资") ? "income" : "expense",
                "account",
                account,
                "amount",
                r[1],
                "category",
                r[0],
                "note",
                r[2]));
      app.ledger.call(
          "add", Main.json("kind", "budget", "amount", "580", "category", "SGD", "confirm", true));
      app.refresh();
      idle();
      assertEquals("11570", app.data.getString("spent"));
      String[] labels = {"经典", "妙绘", "极简"}, names = {"classic", "miaohui", "minimal"};
      for (int i = 0; i < 3; i++) {
        tap("更多");
        tap(labels[i]);
        tap("明细");
        frame(names[i] + "-light");
        tap("深色");
        frame(names[i] + "-dark");
        tap("浅色");
        System.out.println(
            "PASS 320dp " + labels[i] + " light and dark, five nav controls at least 48dp");
      }
    }
  }
}
