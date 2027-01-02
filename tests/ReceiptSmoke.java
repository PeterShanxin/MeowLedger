package paw;

import static org.junit.Assert.*;

import android.content.*;
import android.database.sqlite.*;
import android.graphics.*;
import android.graphics.drawable.BitmapDrawable;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, qualifiers = "zh-rCN-w320dp-h640dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ReceiptSmoke extends AndroidSmoke {
  static ImageView photo(View v) {
    if (v instanceof ImageView) return (ImageView) v;
    if (v instanceof ViewGroup) {
      ViewGroup g = (ViewGroup) v;
      for (int i = 0; i < g.getChildCount(); i++) {
        ImageView image = photo(g.getChildAt(i));
        if (image != null && image.getDrawable() instanceof BitmapDrawable) return image;
      }
    }
    return null;
  }

  void verifyPicture(String expected) throws Exception {
    JSONObject detail = app.ledger.call("detail", Main.json("id", "receipt"));
    assertEquals(expected, detail.getString("pic"));
    app.detail(detail);
    idle();
    ImageView v = photo(app.dialog.getWindow().getDecorView());
    assertNotNull(v);
    Bitmap b = ((BitmapDrawable) v.getDrawable()).getBitmap();
    assertEquals(360, b.getWidth());
    assertEquals(176, b.getHeight());
    assertEquals(Color.rgb(23, 94, 80), b.getPixel(25, 25));
    app.dialog.dismiss();
  }

  @Test
  public void receiptRestore() throws Exception {
    Context context = RuntimeEnvironment.getApplication();
    assertFalse(context.getDatabasePath("meow.db").exists());
    Bitmap bitmap = Bitmap.createBitmap(360, 176, Bitmap.Config.ARGB_8888);
    Canvas c = new Canvas(bitmap);
    c.drawColor(Color.WHITE);
    Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    paint.setColor(Color.rgb(23, 94, 80));
    c.drawRect(12, 12, 348, 57, paint);
    paint.setTextSize(23);
    paint.setColor(Color.WHITE);
    c.drawText("QA   /   SIMULATED RECEIPT", 35, 44, paint);
    paint.setColor(Color.BLACK);
    c.drawText("Example       SGD  0.01", 26, 107, paint);
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes);
    bitmap.recycle();
    String uri = "data:image/png;base64," + Base64.getEncoder().encodeToString(bytes.toByteArray());
    Store store = new Store(context);
    Ledger source = new Ledger(store);
    assertEquals(
        context.getDatabasePath("meow.db").getCanonicalPath(),
        new File(store.db.getPath()).getCanonicalPath());
    System.out.println("Android application database path matches getDatabasePath(meow.db)");
    source.call(
        "add",
        Main.json(
            "kind", "account", "id", "wallet", "note", "QA", "category", "SGD", "amount", "0"));
    source.call(
        "add",
        Main.json(
            "kind",
            "expense",
            "id",
            "receipt",
            "account",
            "wallet",
            "amount",
            "0.01",
            "category",
            "QA",
            "pic",
            uri));
    assertEquals(uri, store.query("SELECT pic FROM records WHERE id=?", "receipt").get(0)[0]);
    store.db.close();
    Map<String, String> backups = new LinkedHashMap<>();
    try (var ctl = Robolectric.buildActivity(Main.class).setup()) {
      app = ctl.get();
      idle();
      verifyPicture(uri);
      System.out.println("PASS reopen SQLite and render 360x176 receipt");
      for (String f : List.of("csv", "json"))
        backups.put(f, app.ledger.call("export", Main.json("format", f)).getString("data"));
    }
    assertTrue(app.worker.awaitTermination(20, TimeUnit.SECONDS));
    for (String f : backups.keySet()) {
      assertTrue(context.deleteDatabase("meow.db"));
      try (var ctl = Robolectric.buildActivity(Main.class).setup()) {
        app = ctl.get();
        idle();
        assertEquals(0, app.data.getJSONArray("accounts").length());
        JSONObject data = Main.json("data", backups.get(f), "confirm", true);
        assertEquals(2, app.ledger.call("import", data).getInt("added"));
        assertEquals(0, app.ledger.call("import", data).getInt("added"));
        app.refresh();
        idle();
        verifyPicture(uri);
        assertEquals("1", app.data.getString("spent"));
        System.out.println(
            "PASS " + f + " clean restore and image display with no original photo file");
      }
      assertTrue(app.worker.awaitTermination(20, TimeUnit.SECONDS));
    }
  }
}
