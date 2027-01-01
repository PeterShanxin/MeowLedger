package paw;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import java.io.*;

public class Photo extends ContentProvider {
  public boolean onCreate() {
    return true;
  }

  public String getType(Uri u) {
    return "image/png";
  }

  public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
    return null;
  }

  public Uri insert(Uri u, ContentValues v) {
    return null;
  }

  public int delete(Uri u, String s, String[] a) {
    return 0;
  }

  public int update(Uri u, ContentValues v, String s, String[] a) {
    return 0;
  }

  public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
    if (!"r".equals(mode)) throw new FileNotFoundException();
    File f = new File(getContext().getCacheDir(), "synthetic.png");
    try (FileOutputStream stream = new FileOutputStream(f)) {
      android.graphics.Bitmap b =
          android.graphics.Bitmap.createBitmap(360, 176, android.graphics.Bitmap.Config.ARGB_8888);
      android.graphics.Canvas c = new android.graphics.Canvas(b);
      c.drawColor(-1);
      android.graphics.Paint p = new android.graphics.Paint(1);
      p.setColor(0xff175e50);
      c.drawRect(12, 12, 348, 57, p);
      p.setColor(-1);
      p.setTextSize(23);
      c.drawText("QA / SIMULATED RECEIPT", 35, 44, p);
      p.setColor(0xff000000);
      c.drawText("MRT     SGD 15.35", 26, 107, p);
      b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream);
      b.recycle();
    } catch (IOException e) {
      throw new FileNotFoundException();
    }
    return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
  }
}
