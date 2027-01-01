package paw;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.*;

final class Store implements Ledger.Store {
  final SQLiteDatabase db;

  Store(Context context) {
    db = context.openOrCreateDatabase("meow.db", Context.MODE_PRIVATE, null);
  }

  public void run(String sql, String... p) {
    if (p.length == 0) db.execSQL(sql);
    else db.execSQL(sql, p);
  }

  public List<String[]> query(String sql, String... p) {
    ArrayList<String[]> out = new ArrayList<>();
    try (Cursor cur = db.rawQuery(sql, p)) {
      while (cur.moveToNext()) {
        String[] row = new String[cur.getColumnCount()];
        for (int i = 0; i < row.length; i++) row[i] = cur.getString(i);
        out.add(row);
      }
    }
    return out;
  }

  public void begin() {
    db.beginTransaction();
  }

  public void end(boolean commit) {
    try {
      if (commit) db.setTransactionSuccessful();
    } finally {
      db.endTransaction();
    }
  }
}
