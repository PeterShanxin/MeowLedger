package paw;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public class Probe extends Instrumentation {
  Main app;
  String stage;

  public void onCreate(Bundle p) {
    super.onCreate(p);
    stage = p.getString("stage", "test");
    start();
  }

  void log(String txt) {
    Bundle b = new Bundle();
    b.putString("line", txt);
    sendStatus(1, b);
  }

  void idle() throws Exception {
    for (int i = 0; i < 3; i++) {
      app.worker.submit(() -> {}).get(60, TimeUnit.SECONDS);
      runOnMainSync(() -> {});
    }
    waitForIdleSync();
  }

  View find(View parent, String key) {
    if (parent instanceof TextView) {
      TextView tv = (TextView) parent;
      if (key.contentEquals(tv.getText()) || key.equals(String.valueOf(tv.getHint()))) return tv;
    }
    if (parent instanceof ViewGroup) {
      ViewGroup g = (ViewGroup) parent;
      for (int i = 0; i < g.getChildCount(); i++) {
        View v = find(g.getChildAt(i), key);
        if (v != null) return v;
      }
    }
    return null;
  }

  View top() {
    return app.dialog != null && app.dialog.isShowing()
        ? app.dialog.getWindow().getDecorView()
        : app.root;
  }

  View get(String key) {
    View v = find(top(), key);
    if (v == null) throw new AssertionError("missing " + key);
    return v;
  }

  Throwable error;

  void ui(Runnable action) throws Exception {
    error = null;
    runOnMainSync(
        () -> {
          try {
            action.run();
          } catch (Throwable t) {
            error = t;
          }
        });
    if (error != null) throw new Exception(error);
    idle();
  }

  void tap(String key) throws Exception {
    ui(
        () -> {
          if (!get(key).performClick()) throw new AssertionError(key);
        });
  }

  void fill(String k, String val) throws Exception {
    ui(() -> ((EditText) get(k)).setText(val));
  }

  void check(boolean ok, String s) {
    if (!ok) throw new AssertionError(s);
    log("PASS " + s);
  }

  boolean containsReceipt(View view) {
    if (view instanceof ImageView) {
      return ((ImageView) view).getDrawable() instanceof android.graphics.drawable.BitmapDrawable;
    }
    if (view instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) view;
      for (int i=0; i<group.getChildCount(); i++)
        if (containsReceipt(group.getChildAt(i))) return true;
    }
    return false;
  }

  void addAccount(String name, String coin) throws Exception {
    tap("新建账户");
    fill("账户名称", name);
    if (!coin.equals("SGD")) ui(() -> ((TextView) get("SGD")).setText(coin));
    tap("创建账户");
  }

  public void onStart() {
    try {
      if (!Build.HARDWARE.contains("ranchu") && !Build.HARDWARE.contains("goldfish"))
        throw new AssertionError("Disposable Android emulator required");
      Intent intent =
          new Intent(getTargetContext(), Main.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      app = (Main) startActivitySync(intent);
      idle();
      if (stage.equals("restart")) {
        String[] orig = app.store.query("SELECT id,pic FROM records WHERE note=?", "MRT").get(0);
        check(orig[1].startsWith("data:image"), "receipt survives");
        JSONObject item = app.ledger.call("detail", Main.json("id", orig[0]));
        ui(() -> app.detail(item));
        check(containsReceipt(top()), "receipt view after restart");
        ui(() -> app.dialog.dismiss());
        check(
            app.data.getString("spent").equals("1655"), "persisted entries after process restart");
        check(app.data.getString("income").equals("23000"), "income after restart");
        check(app.data.getJSONObject("totals").getString("SGD").equals("20345"), "SGD balance");
        check(app.data.getJSONObject("totals").getString("MYR").equals("3200"), "MYR balance");
        for (String fmt : new String[] {"csv", "json"}) {
          File out = new File(app.getCacheDir(), "qa." + fmt);
          ui(
              () -> {
                app.exportFormat = fmt;
                app.onActivityResult(
                    12, Activity.RESULT_OK, new Intent().setData(Uri.fromFile(out)));
              });
          String data = new String(java.nio.file.Files.readAllBytes(out.toPath()), "UTF-8");
          check(
              data.contains("data:image") && data.contains("QA-"), fmt + " export including photo");
          Store fresh =
              new Store(
                  new ContextWrapper(app) {
                    public android.database.sqlite.SQLiteDatabase openOrCreateDatabase(
                        String n, int m, android.database.sqlite.SQLiteDatabase.CursorFactory f) {
                      return android.database.sqlite.SQLiteDatabase.create(null);
                    }
                  });
          Ledger restored = new Ledger(fresh);
          restored.call("import", Main.json("data", data, "confirm", true));
          JSONObject copy = restored.call("detail", Main.json("id", orig[0]));
          check(
              orig[1].equals(copy.getString("pic")), fmt + " fresh database restored exact bytes");
          ui(() -> app.detail(copy));
          check(containsReceipt(top()), fmt + " restored image view");
          ui(() -> app.dialog.dismiss());
          fresh.db.close();
          check(
              app.ledger.call("import", Main.json("data", data, "confirm", true)).getInt("added")
                  == 0,
              fmt + " idempotent import");
        }
      } else {
        check(app.list("accounts").isEmpty(), "isolated empty book");
        addAccount("QA-Wallet", "SGD");
        tap("记一笔");
        fill("0.00", "15.35");
        tap("交通");
        fill("备注 · 可选", "MRT");
        ui(
            () ->
                app.onActivityResult(
                    11,
                    Activity.RESULT_OK,
                    new Intent().setData(Uri.parse("content://org.meow.fixture.photo/tiny"))));
        check(app.photo.length() > 30, "image URI read");
        tap("保存并再记");
        fill("0.00", "2.30");
        tap("餐饮");
        fill("备注 · 可选", "Coffee");
        tap("保存");
        check(app.data.getString("spent").equals("1765"), "two consecutive expenses");
        tap("记一笔");
        tap("收入");
        fill("0.00", "230.00");
        tap("保存");
        ui(() -> ((View) get("Coffee").getParent().getParent().getParent()).performClick());
        tap("原单退款");
        fill("0.00", "1.10");
        tap("保存");
        check(app.data.getString("spent").equals("1655"), "linked refund");
        tap("账户");
        tap("＋ 新建账户");
        fill("账户名称", "QA-Travel");
        ui(() -> ((TextView) get("SGD")).setText("MYR"));
        tap("创建账户");
        tap("记一笔");
        tap("转账");
        fill("0.00", "10");
        ui(
            () -> {
              TextView source = (TextView) get("QA-Travel · MYR"),
                  dest = (TextView) get("QA-Wallet · SGD");
              source.setText("QA-Wallet · SGD");
              dest.setText("QA-Travel · MYR");
            });
        fill("到账金额 · 同币种可留空", "32");
        tap("保存");
        check(app.data.getJSONObject("totals").getString("MYR").equals("3200"), "transfer");
        tap("明细");
        check(app.data.getString("income").equals("23000"), "income");
      }
      log("DONE " + stage);
      finish(Activity.RESULT_OK, new Bundle());
    } catch (Throwable e) {
      log("FAIL " + android.util.Log.getStackTraceString(e));
      finish(Activity.RESULT_CANCELED, new Bundle());
    }
  }
}
