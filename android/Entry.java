package paw;

import android.content.Context;
import android.graphics.*;
import android.text.*;
import android.text.InputFilter;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.time.*;
import java.util.*;
import org.json.JSONObject;
import static paw.Main.*;

/** One form for every money entry. Changing the type keeps what was typed. */
final class Entry {
  private static final int SLOTS = 9;
  final Main a;
  String kind;
  private final JSONObject from;
  private final String replace;
  private String uid = UUID.randomUUID().toString();
  private String category = "", other = "", account, dest = "", day, draft = "", draftReceived = "", draftNote = "";
  private LinearLayout body, pad;
  private EditText amount, received, note, target;

  Entry(Main host, String k, JSONObject previous) {
    a = host;
    kind = k;
    from = previous;
    replace = previous.optString("replace");
    boolean refund = k.equals("refund"), edit = !replace.isEmpty();
    account = s(previous, "account");
    if (account.isEmpty()) account = usualAccount();
    day = refund || s(previous, "day").isEmpty() ? LocalDate.now().toString() : s(previous, "day");
    if (refund) category = s(previous, "category");
    if (edit) {
      draft = cash(previous, "amount");
      draftNote = s(previous, "note");
      dest = s(previous, "dest");
      category = s(previous, "category");
      if (k.equals("transfer")) draftReceived = cash(previous, "received");
    }
    a.photo = edit ? s(previous, "pic") : "";
    a.loadingPhoto = false;
  }

  /** The last wallet used, unless the page shows another currency. */
  private String usualAccount() {
    String last = a.accountFilter.isEmpty() ? a.prefs.getString("wallet", "") : a.accountFilter;
    JSONObject match = a.acc(last);
    if (s(match, "category").equals(a.currency)) return last;
    for (JSONObject r : a.list("accounts")) if (s(r, "category").equals(a.currency)) return s(r, "id");
    return s(a.list("accounts").get(0), "id");
  }

  void open() {
    boolean plain = !kind.equals("rule") && !kind.equals("refund");
    body = a.sheet(plain ? "" : kind.equals("rule") ? a.u("每月账单", "Monthly bill") : a.u("退款", "Refund"), true);
    a.form = this;
    a.dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    keypad();
    render();
  }

  /** Lay the same draft out again, for another screen shape or theme. */
  void again() {
    keep();
    amount = null;
    open();
  }

  private boolean transfer() { return kind.equals("transfer"); }

  private void keep() {
    if (amount == null) return;
    draft = a.val(amount);
    draftNote = a.val(note);
    if (received != null) draftReceived = a.val(received);
  }

  private void render() {
    body.removeAllViews();
    boolean refund = kind.equals("refund"), rule = kind.equals("rule");
    if (!refund && !rule) {
      String[] types = {"expense", "income", "transfer"};
      a.crown.removeAllViews();
      LinearLayout track = a.segment(a.crown, new String[] {a.u("支出", "Expense"), a.u("收入", "Income"), a.u("转账", "Transfer")},
          Arrays.asList(types).indexOf(kind), i -> {
            if (a.loadingPhoto) { a.show(a.u("请等图片读取完成", "Wait for the image to load.")); return; }
            keep();
            if (!types[i].equals(kind)) category = "";
            kind = types[i];
            render();
          });
      a.expand(track);
      ((LinearLayout.LayoutParams) track.getLayoutParams()).setMargins(0, 0, a.dp(8), 0);
    }
    LinearLayout line = a.box(body, true);
    String code = s(a.acc(account), "category");
    TextView unit = a.text(line, code, 16, a.muted, true);
    a.pad(unit, 2, 0);
    amount = money(line, "0.00", draft, 42);
    a.expand(amount);
    amount.setContentDescription(a.u("金额", "Amount"));
    a.rule(body, a.skin == 0 ? a.line : a.ink, a.skin == 2 ? 2 : 1);
    received = null;
    if (transfer()) {
      accounts(true);
      String to = s(a.acc(dest), "category");
      if (!to.isEmpty() && !to.equals(code)) {
        LinearLayout second = a.box(body, true);
        a.pad(a.text(second, a.u("到账 ", "Received ") + to, 15, a.muted, false), 2, 0);
        received = money(second, "0.00", draftReceived, 26);
        received.setContentDescription(a.u("到账金额", "Amount received"));
        a.expand(received);
        a.rule(body, a.line, 1);
      }
    } else if (!refund) categories();
    note = a.input(body, a.u("备注", "Note"), draftNote, false);
    note.setImeOptions(EditorInfo.IME_ACTION_DONE);
    note.setOnEditorActionListener((v, action, event) -> {
      aim(amount);
      return true;
    });
    note.setOnFocusChangeListener((v, on) -> pad.setVisibility(on && !a.large() ? View.GONE : View.VISIBLE));
    HorizontalScrollView strip = new HorizontalScrollView(a);
    strip.setHorizontalScrollBarEnabled(false);
    LinearLayout options = a.box(null, true);
    strip.addView(options);
    body.addView(strip, -1, -2);
    if (!transfer()) {
      TextView where = a.chip(options, Look.WALLET, a.name(a.acc(account)), () -> { if (!refund) chooseAccount(false); });
      where.setContentDescription(a.u("账户 ", "Wallet ") + where.getText());
    }
    TextView date = a.chip(options, Look.CALENDAR, rule
        ? a.u("每月 " + LocalDate.parse(day).getDayOfMonth() + " 日", "Day " + LocalDate.parse(day).getDayOfMonth())
        : Math.abs(java.time.temporal.ChronoUnit.DAYS.between(LocalDate.parse(day), LocalDate.now())) < 300
            ? a.nearDay(LocalDate.parse(day)) : a.shortDay(LocalDate.parse(day)), this::chooseDay);
    date.setContentDescription(a.u("日期 ", "Date ") + day);
    if (!rule) {
      a.photoBtn = a.chip(options, Look.PICTURE, a.loadingPhoto ? a.u("读取中…", "Loading…")
          : a.photo.isEmpty() ? a.u("图片", "Image") : a.u("移除图片", "Remove image"), () -> {
        if (a.loadingPhoto) return;
        if (a.photo.isEmpty()) a.open(11, "image/*");
        else {
          a.photo = "";
          a.photoBtn.setText(a.u("图片", "Image"));
        }
      });
    }
    aim(amount);
  }

  private EditText money(LinearLayout p, String hint, String value, int size) {
    EditText v = new EditText(a);
    v.setHint(hint);
    v.setText(value);
    v.setSingleLine(true);
    v.setTextColor(a.ink);
    v.setHintTextColor(a.palette("9aa8a3", "6d827b"));
    v.setBackground(null);
    v.setTextSize(a.large() ? size * 7 / 10 : size);
    a.pad(v, 4, 4);
    v.setMinHeight(a.dp(size > 30 ? 64 : 48));
    v.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
    a.moneyType(v, true);
    a.caret(v);
    v.setHorizontallyScrolling(true);
    v.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
    // The sheet has its own keys, so the amount never waits for a system keyboard.
    v.setShowSoftInputOnFocus(false);
    v.setOnFocusChangeListener((x, on) -> { if (on) target = v; });
    v.setSelection(v.length());
    p.addView(v, new LinearLayout.LayoutParams(-1, -2));
    return v;
  }

  private void aim(EditText v) {
    target = v;
    v.requestFocus();
    InputMethodManager keys = (InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE);
    keys.hideSoftInputFromWindow(v.getWindowToken(), 0);
    pad.setVisibility(View.VISIBLE);
  }

  /** From and to, with one tap to swap them. */
  private void accounts(boolean both) {
    if (dest.isEmpty() || dest.equals(account)) {
      dest = "";
      for (JSONObject r : a.list("accounts")) if (!s(r, "id").equals(account)) { dest = s(r, "id"); break; }
    }
    LinearLayout row = a.box(body, true);
    LinearLayout names = a.box(row, false);
    a.expand(names);
    for (int i = 0; i < 2; i++) {
      boolean out = i == 0;
      LinearLayout l = a.box(names, true);
      l.setMinimumHeight(a.dp(50));
      a.pad(a.text(l, out ? a.u("转出  ", "From  ") : a.u("转入  ", "To  "), 15, a.muted, false), 2, 0);
      String who = a.name(a.acc(out ? account : dest));
      TextView v = a.text(l, who.isEmpty() ? a.u("选择账户", "Choose") : who, 17, a.ink, true);
      a.expand(v);
      v.setCompoundDrawables(null, null, a.icon(Look.DOWN, 18, a.muted), null);
      Look.touch(l, null, a.corner(true), a.ink, false);
      l.setFocusable(true);
      l.setOnClickListener(x -> chooseAccount(!out));
    }
    a.iconButton(row, Look.SWAP, a.u("对调", "Swap"), () -> {
      if (dest.isEmpty()) return;
      keep();
      String was = account;
      account = dest;
      dest = was;
      render();
    });
    a.rule(body, a.line, 1);
  }

  private void chooseAccount(boolean incoming) {
    List<JSONObject> all = a.list("accounts");
    String now = incoming ? dest : account;
    int at = -1;
    for (int i = 0; i < all.size(); i++) if (s(all.get(i), "id").equals(now)) at = i;
    a.choose(incoming ? a.u("转入账户", "To wallet") : a.u("选择账户", "Choose a wallet"), a.names(), at, i -> {
      keep();
      String picked = s(all.get(i), "id");
      if (incoming) {
        if (picked.equals(account)) account = dest;
        dest = picked;
      } else {
        if (picked.equals(dest)) dest = account;
        account = picked;
      }
      render();
    });
  }

  private void chooseDay() {
    LinearLayout b = a.panel(a.u("选择日期", "Choose a date"));
    dates(b, YearMonth.parse(day.substring(0, 7)), a.picker);
  }

  private void dates(LinearLayout b, YearMonth m, android.app.Dialog shown) {
    b.removeAllViews();
    LinearLayout bar = a.box(b, true);
    a.iconButton(bar, Look.LEFT, a.u("上个月", "Previous month"), () -> dates(b, m.minusMonths(1), shown));
    TextView name = a.text(bar, a.monthName(m), 17, a.ink, true);
    a.expand(name);
    name.setGravity(Gravity.CENTER);
    a.iconButton(bar, Look.RIGHT, a.u("下个月", "Next month"), () -> dates(b, m.plusMonths(1), shown));
    Home.days(a, b, m, day, false, picked -> {
      keep();
      day = picked;
      shown.dismiss();
      render();
    });
  }

  // ---- Categories

  private List<String> options() {
    boolean income = kind.equals("income");
    List<String> first = Arrays.asList((income ? a.u("工资 奖金 兼职 理财 红包", "Salary Bonus Freelance Yield Gift")
        : a.u("餐饮 交通 购物 居家 娱乐", "Food Transport Shopping Home Fun")).split(" "));
    List<String> rest = Arrays.asList((income ? a.u("退税 报销 其他", "Refund Claims Other")
        : a.u("医疗 学习 通讯 旅行", "Health Study Phone Travel")).split(" "));
    // The first five never move. The rest fill up with what this book uses most.
    LinkedHashSet<String> out = new LinkedHashSet<>(first);
    List<String> used = a.usual == null ? null : a.usual.get(kind.equals("rule") ? "expense" : kind);
    if (used != null) for (String c : used) if (out.size() < SLOTS) out.add(c);
    for (String c : rest) if (out.size() < SLOTS) out.add(c);
    return new ArrayList<>(out);
  }

  private void categories() {
    List<String> names = options();
    if (category.isEmpty()) category = names.get(0);
    if (!names.contains(category)) other = category;
    LinearLayout grid = a.box(body, false);
    a.pad(grid, 0, 6);
    int columns = a.large() ? 3 : 5;
    LinearLayout row = null;
    for (int i = 0; i <= names.size(); i++) {
      if (i % columns == 0) row = a.box(grid, true);
      boolean custom = i == names.size();
      String name = custom ? other.isEmpty() ? a.u("自定义", "Custom") : other : names.get(i);
      boolean on = !custom ? name.equals(category) : !other.isEmpty() && other.equals(category);
      LinearLayout cell = a.box(row, false);
      a.expand(cell);
      cell.setGravity(Gravity.CENTER_HORIZONTAL);
      a.pad(cell, 0, 3);
      int symbol = custom && other.isEmpty() ? Look.PENCIL : kind.equals("income") && Look.category(name) == Look.TAG ? Look.INCOME : Look.category(name);
      int fill = on ? a.accent : a.skin == 2 ? a.bg : a.soft, tint = on ? a.paper : a.skin == 2 ? a.ink : a.accent;
      ImageView v = a.badge(cell, symbol, 44, fill, tint);
      if (a.skin == 2) {
        a.pad(v, 10, 10);
        v.setBackground(new Look.Surface(fill, 0, on ? a.ink : a.line, a.dp(1), false));
      }
      ((LinearLayout.LayoutParams) v.getLayoutParams()).rightMargin = 0;
      TextView t = a.text(cell, name, 13, on ? a.ink : a.muted, on);
      t.setGravity(Gravity.CENTER);
      t.setMaxLines(1);
      t.setEllipsize(TextUtils.TruncateAt.END);
      a.pad(t, 1, 3);
      Look.touch(cell, null, a.skin == 2 ? 0 : a.dp(14), a.ink, false);
      cell.setFocusable(true);
      cell.setSelected(on);
      cell.setContentDescription(name);
      cell.setMinimumHeight(a.dp(48));
      cell.setOnClickListener(x -> {
        if (custom) { rename(); return; }
        keep();
        category = name;
        render();
      });
    }
    // Keep the last row's cells the same width as the others.
    while (row.getChildCount() < columns) a.expand(a.box(row, false));
  }

  private void rename() {
    LinearLayout b = a.panel(a.u("自定义分类", "Custom category"));
    android.app.Dialog shown = a.picker;
    EditText v = a.input(b, a.u("分类名称", "Category name"), other, false);
    v.setFilters(new InputFilter[] {new InputFilter.LengthFilter(24)});
    shown.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
    v.requestFocus();
    a.btn(b, a.u("使用", "Use"), true, () -> {
      if (a.val(v).isEmpty()) return;
      keep();
      category = a.val(v);
      other = options().contains(category) ? "" : category;
      shown.dismiss();
      render();
    });
  }

  // ---- Keys

  private void keypad() {
    a.footer.removeAllViews();
    pad = a.box(a.footer, true);
    a.pad(pad, 12, 4);
    LinearLayout digits = a.box(pad, false);
    a.expand(digits);
    ((LinearLayout.LayoutParams) digits.getLayoutParams()).weight = 3;
    for (String keys : new String[] {"1 2 3", "4 5 6", "7 8 9", ". 0 00"}) {
      LinearLayout row = a.box(digits, true);
      for (String k : keys.split(" ")) key(row, k, a.paper, a.ink, 1, () -> press(k));
    }
    LinearLayout side = a.box(pad, false);
    a.expand(side);
    FrameLayout erase = new FrameLayout(a);
    ImageView back = new ImageView(a);
    back.setImageDrawable(a.icon(Look.ERASE, 24, a.ink));
    erase.addView(back, new FrameLayout.LayoutParams(a.dp(26), a.dp(26), Gravity.CENTER));
    erase.setContentDescription(a.u("退格", "Delete digit"));
    a.touch(erase, a.skin == 2 ? a.bg : a.soft, true, a.skin == 2, true);
    erase.setOnClickListener(x -> press("<"));
    erase.setOnLongClickListener(x -> { target.setText(""); return true; });
    side.addView(erase, cell(1));
    boolean again = replace.isEmpty() && (kind.equals("expense") || kind.equals("income") || transfer());
    if (again) key(side, a.u("再记", "Next"), a.skin == 2 ? a.bg : a.soft, a.skin == 2 ? a.ink : a.accent, 1, () -> submit(true))
        .setContentDescription(a.u("保存并再记一笔", "Save and add another"));
    key(side, a.u("保存", "Save"), a.accent, a.paper, again ? 2 : 3, () -> submit(false));
  }

  private LinearLayout.LayoutParams cell(int rows) {
    int high = a.large() ? 56 : a.getResources().getConfiguration().screenHeightDp < 700 ? 46 : 52;
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, a.dp(high * rows + 6 * (rows - 1)));
    lp.setMargins(a.dp(3), a.dp(3), a.dp(3), a.dp(3));
    return lp;
  }

  private TextView key(LinearLayout p, String t, int fill, int tint, int rows, Runnable fn) {
    boolean digit = t.length() < 3 && !Character.isLetter(t.charAt(0));
    TextView v = new TextView(a);
    v.setText(t);
    v.setTextSize(digit ? 23 : 16);
    v.setTextColor(tint);
    v.setTypeface(a.type(!digit));
    v.setGravity(Gravity.CENTER);
    v.setMaxLines(1);
    if (a.large()) v.setAutoSizeTextTypeUniformWithConfiguration(12, digit ? 30 : 20, 1, android.util.TypedValue.COMPLEX_UNIT_DIP);
    a.touch(v, fill, true, a.skin == 2, true);
    v.setOnClickListener(x -> {
      x.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
      fn.run();
    });
    LinearLayout.LayoutParams lp = cell(rows);
    if (p.getOrientation() == LinearLayout.HORIZONTAL) { lp.width = 0; lp.weight = 1; }
    p.addView(v, lp);
    return v;
  }

  private void press(String k) {
    Editable e = target.getText();
    int from = Math.max(0, target.getSelectionStart()), to = Math.max(from, target.getSelectionEnd());
    if (k.equals("<")) {
      if (to > from) e.delete(from, to);
      else if (from > 0) e.delete(from - 1, from);
      return;
    }
    if (k.equals(".") && (e.length() == 0 || from == 0 && to == e.length())) k = "0.";
    String next = e.subSequence(0, from) + k + e.subSequence(to, e.length());
    if (k.equals("00") && !next.matches("(0|[1-9][0-9]{0,10})([.][0-9]{0,2})?")) {
      k = "0";
      next = e.subSequence(0, from) + k + e.subSequence(to, e.length());
    }
    if (next.matches("0[0-9]")) { e.replace(0, e.length(), next.substring(1)); return; }
    if (next.matches("(0|[1-9][0-9]{0,10})([.][0-9]{0,2})?")) e.replace(from, to, k);
  }

  private void submit(boolean again) {
    if (a.loadingPhoto) { a.show(a.u("请等图片读取完成", "Wait for the image to load.")); return; }
    keep();
    boolean refund = kind.equals("refund");
    if (draft.endsWith(".")) draft = draft.substring(0, draft.length() - 1);
    JSONObject p = json("kind", kind, "id", uid, "account", account, "amount", draft,
        "category", transfer() ? a.u("转账", "Transfer") : category, "note", draftNote, "day", day, "pic", a.photo,
        "dest", transfer() ? dest : "", "received", transfer() && received != null ? draftReceived : transfer() ? "" : "0",
        "link", refund ? s(from, "id") : "");
    if (!replace.isEmpty()) try { p.put("replace", replace); } catch (org.json.JSONException never) { return; }
    a.save(p, () -> {
      if (!again) {
        a.dialog.dismiss();
        return;
      }
      a.show(a.u("已记 ", "Added ") + grouped(Ledger.cents(draft)));
      uid = UUID.randomUUID().toString();
      draft = draftReceived = draftNote = a.photo = "";
      amount = null;
      render();
    });
  }

  // ---- One entry

  static void detail(Main a, JSONObject r) {
    String k = s(r, "kind");
    LinearLayout b = a.sheet(a.label(k));
    TextView big = a.text(b, a.sourceAmount(r), 38, a.ink, true);
    a.pad(big, 0, 2);
    a.moneyLine(big);
    a.gap(b, 6);
    LinearLayout facts = a.card(b, a.paper);
    if (!s(r, "note").isEmpty()) a.pair(facts, a.u("备注", "Note"), s(r, "note"));
    if (k.equals("transfer")) {
      a.pair(facts, a.u("转出", "From"), a.name(a.acc(s(r, "account"))));
      a.pair(facts, a.u("转入", "To"), a.name(a.acc(s(r, "dest"))));
      if (!s(r, "amount").equals(s(r, "received"))) a.pair(facts, a.u("到账", "Received"), grouped(r, "received"));
    } else {
      a.pair(facts, a.u("分类", "Category"), s(r, "category"));
      a.pair(facts, a.u("账户", "Wallet"), a.name(a.acc(s(r, "account"))));
    }
    LocalDate day = LocalDate.parse(s(r, "day"));
    a.pair(facts, a.u("日期", "Date"), a.shortDay(day) + " " + a.weekday(day) + (a.posted(r).isEmpty() ? "" : " " + a.posted(r)));
    String pic = s(r, "pic");
    if (!pic.isEmpty()) {
      byte[] bytes = Base64.getDecoder().decode(pic.substring(pic.indexOf(',') + 1));
      BitmapFactory.Options o = new BitmapFactory.Options();
      o.inJustDecodeBounds = true;
      BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
      o.inJustDecodeBounds = false;
      o.inSampleSize = Math.max(1, Math.max(o.outWidth, o.outHeight) / 720);
      ImageView image = new ImageView(a);
      image.setContentDescription(a.u("附件", "Attachment"));
      image.setImageBitmap(BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o));
      b.addView(image, -1, a.dp(200));
    }
    a.gap(b, 6);
    LinearLayout actions = a.box(b, true);
    // A bill payment and a refund stay tied to their source, so they are deleted rather than edited.
    boolean free = s(r, "link").isEmpty() && !k.equals("refund");
    if (free) a.btn(actions, a.u("编辑", "Edit"), false, () -> {
      try { r.put("replace", s(r, "id")); } catch (org.json.JSONException never) { return; }
      new Entry(a, k, r).open();
    });
    if (k.equals("expense")) a.btn(actions, a.u("退款", "Refund"), false, () -> a.entry("refund", json(
        "id", s(r, "id"), "account", s(r, "account"), "category", s(r, "category"), "day", s(r, "day"))));
    TextView gone = a.btn(actions, a.u("删除", "Delete"), false, () -> a.cancel(r));
    gone.setTextColor(a.danger);
  }

  static final class Watch implements TextWatcher {
    private final Runnable then;
    Watch(Runnable fn) { then = fn; }
    public void beforeTextChanged(CharSequence s, int i, int n, int after) {}
    public void onTextChanged(CharSequence s, int i, int n, int count) {}
    public void afterTextChanged(Editable e) { then.run(); }
  }
}
