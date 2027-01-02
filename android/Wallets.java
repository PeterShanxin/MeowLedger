package paw;

import android.view.*;
import android.widget.*;
import java.time.ZoneId;
import java.util.*;
import org.json.JSONObject;
import static paw.Main.*;

/** What you own, per currency, and where it sits. */
final class Wallets {
  static void draw(Main a) {
    a.pageTitle(a.u("账户", "Wallets"));
    List<JSONObject> accounts = a.list("accounts");
    if (accounts.isEmpty()) {
      a.gap(a.main, 56);
      a.illustration(a.main, 0, 176);
      a.gap(a.main, 10);
      TextView v = a.text(a.main, a.u("还没有账户", "No wallets yet"), 18, a.ink, true);
      a.headline(v, 18);
      v.setGravity(Gravity.CENTER);
      a.gap(a.main, 12);
      LinearLayout col = a.box(a.main, false);
      a.btn(col, a.u("添加账户", "Add wallet"), true, () -> add(a));
      a.btn(col, a.u("导入旧账本", "Import a book"), false, () -> a.open(13, "*/*"));
      return;
    }
    a.iconButton(a.head, Look.PLUS, a.u("添加账户", "Add wallet"), () -> add(a));
    JSONObject totals = a.data.optJSONObject("totals");
    LinearLayout sum = a.box(a.main, false);
    if (a.skin == 0) {
      sum.setBackground(a.surface(a.hero, false, false));
      a.pad(sum, 20, 16);
    } else a.pad(sum, 0, 6);
    ((LinearLayout.LayoutParams) sum.getLayoutParams()).setMargins(0, a.dp(4), 0, a.dp(14));
    a.pad(a.text(sum, a.u("总资产", "Total"), 14, a.heroMuted, false), 0, 0);
    for (Iterator<String> it = totals.keys(); it.hasNext(); ) {
      String k = it.next();
      LinearLayout l = a.box(sum, true);
      if (a.mixed()) a.text(l, k + "  ", 15, a.heroMuted, true);
      TextView v = a.text(l, grouped(totals, k), a.mixed() ? 26 : 36, a.heroInk, true);
      a.expand(v);
      a.pad(v, 0, 3);
      v.setMinHeight(a.dp(a.mixed() ? 40 : 52));
      v.setGravity(Gravity.CENTER_VERTICAL);
      a.moneyLine(v);
    }
    for (JSONObject r : accounts) {
      LinearLayout group = a.box(a.main, false);
      ((LinearLayout.LayoutParams) group.getLayoutParams()).bottomMargin = a.dp(6);
      a.item(group, Look.WALLET, a.name(r), grouped(r, "balance"), () -> {
        a.accountFilter = s(r, "id");
        a.currency = s(r, "category");
        a.query = a.filter = a.selectedDay = "";
        a.go(HOME, "", 1);
      }, true);
    }
  }

  /** Time zone first. Many phones in Singapore or Malaysia use a mainland Chinese locale. */
  static String localCurrency() {
    String zone = ZoneId.systemDefault().getId();
    String[][] known = {
      {"Asia/Singapore", "SGD"}, {"Asia/Kuala_Lumpur", "MYR"}, {"Asia/Kuching", "MYR"}, {"Asia/Shanghai", "CNY"},
      {"Asia/Urumqi", "CNY"}, {"Asia/Hong_Kong", "HKD"}, {"Asia/Bangkok", "THB"}, {"Europe/London", "GBP"},
      {"Pacific/Auckland", "NZD"}, {"America/Toronto", "CAD"}, {"America/Vancouver", "CAD"}};
    for (String[] k : known) if (k[0].equals(zone)) return k[1];
    return zone.startsWith("Australia/") ? "AUD" : zone.startsWith("Europe/") ? "EUR"
        : zone.startsWith("America/") || zone.startsWith("US/") ? "USD" : "SGD";
  }

  static void add(Main a) {
    form(a, a.sheet(a.u("添加账户", "Add wallet")), a.u("添加", "Add"));
  }

  static void edit(Main a, JSONObject wallet) {
    LinearLayout b = a.sheet(a.u("编辑账户", "Edit wallet"));
    EditText name = a.input(b, a.u("账户名称", "Wallet name"), s(wallet, "note"), false);
    a.btn(b, a.u("保存", "Save"), true, () -> {
      String next = a.val(name).trim();
      if (next.equals(s(wallet, "note"))) { a.dialog.dismiss(); return; }
      a.save(json("kind", "rename", "account", s(wallet, "id"), "note", next, "amount", "0"));
    });
  }

  static void form(Main a, LinearLayout b, String done) {
    form(a, b, b, done);
  }

  static void form(Main a, LinearLayout b, LinearLayout actions, String done) {
    EditText name = a.input(b, a.u("账户名称", "Wallet name"), "", false);
    LinearLayout ideas = a.box(b, true);
    for (String word : a.u("现金 银行卡 电子钱包", "Cash Bank E-wallet").split(" "))
      a.chip(ideas, 0, word, () -> { name.setText(word); name.setSelection(word.length()); });
    label(a, b, a.u("币种", "Currency"));
    TextView code = a.pick(b, a.u("币种", "Currency"), a.currencies, a.currency);
    label(a, b, a.u("现在有多少", "Balance now"));
    EditText open = a.input(b, "0", "", true);
    open.setContentDescription(a.u("现在有多少", "Balance now"));
    a.gap(b, 6);
    a.btn(actions, done, true, () -> a.save(json("kind", "account", "note", a.val(name), "category", a.val(code),
        "amount", a.val(open).isEmpty() ? "0" : a.val(open))));
  }

  static void label(Main a, LinearLayout b, String t) {
    a.pad(a.text(b, t, 14, a.muted, false), 2, 4);
  }

  private Wallets() {}
}
