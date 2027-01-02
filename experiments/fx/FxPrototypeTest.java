package paw;

import java.time.LocalDate;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.JSONObject;

public final class FxPrototypeTest {
  static int checks;
  static void check(boolean condition) {
    if (!condition) throw new AssertionError("check " + (checks + 1));
    checks++;
  }
  interface Trial { void run() throws Exception; }
  static void reject(Trial t) throws Exception {
    try { t.run(); } catch (IllegalArgumentException | ArithmeticException expected) { checks++; return; }
    throw new AssertionError("Accepted invalid input at " + (checks + 1));
  }
  static Map<String, String> values(String myr) {
    Map<String,String> v = new HashMap<>();
    for (String c : FxPrototype.CURRENCIES) v.put(c, "1");
    v.put("SGD", "1.50");
    v.put("MYR", myr);
    v.put("USD", "1.10");
    return v;
  }

  public static void main(String[] args) throws Exception {
    LocalDate fri = LocalDate.of(2026, 1, 2), sat = fri.plusDays(1);
    Map<String,String> rates = values("5");
    FxPrototype.Snapshot d = new FxPrototype.Snapshot(fri, rates);
    rates.put("MYR", "100");
    check(d.quote("MYR").equals("5"));
    check(d.convert(20_00, "MYR", "SGD") == 600);
    check(d.convert(1, "MYR", "SGD") == 0);
    check(d.convert(5, "MYR", "SGD") == 2); // exact half cent rounds away from zero
    check(d.convert(-5, "MYR", "SGD") == -2);
    check(d.convert(600, "SGD", "MYR") == 2000);
    check(d.convert(0, "SGD", "USD") == 0);
    check(d.convert(-17, "SGD", "SGD") == -17);
    reject(() -> d.convert(FxPrototype.LIMIT_MINOR, "SGD", "MYR"));
    reject(() -> d.convert(100, "XXX", "SGD"));
    reject(() -> FxPrototype.rate("0"));
    reject(() -> FxPrototype.rate("-1"));
    reject(() -> FxPrototype.rate("1e3"));
    reject(() -> FxPrototype.rate("0.0000000000001"));
    reject(() -> FxPrototype.rate("100000000"));
    Map<String,String> partial = values("5");
    partial.remove("HKD");
    reject(() -> new FxPrototype.Snapshot(fri, partial));
    Map<String,String> badEur = values("5");
    badEur.put("EUR", "1.01");
    reject(() -> new FxPrototype.Snapshot(fri, badEur));

    FxPrototype.RateBook book = new FxPrototype.RateBook();
    check(!book.at(sat).isPresent());
    book.pin(d);
    book.pin(new FxPrototype.Snapshot(fri, values("5.000")));
    reject(() -> book.pin(new FxPrototype.Snapshot(fri, values("6"))));
    check(book.at(sat).get().day.equals(fri));
    check(!book.at(fri.minusDays(1)).isPresent());
    check(!book.at(fri.plusDays(8)).isPresent());
    book.pin(new FxPrototype.Snapshot(fri.plusDays(3), values("6")));
    check(book.at(sat).get().convert(2000, "MYR", "SGD") == 600);
    check(book.at(fri.plusDays(3)).get().convert(2000, "MYR", "SGD") == 500);
    reject(() -> book.pinBatch(Arrays.asList(new FxPrototype.Snapshot(fri.plusDays(4), values("7")),
        new FxPrototype.Snapshot(fri, values("8")))));
    check(book.at(fri.plusDays(4)).get().day.equals(fri.plusDays(3)));
    check(book.forReport(sat).get().day.equals(fri));
    book.pin(new FxPrototype.Snapshot(sat, values("5.5")));
    check(book.at(sat).get().day.equals(sat));
    check(book.forReport(sat).get().day.equals(fri));
    check(!book.forReport(fri.minusDays(1)).isPresent());
    book.pin(new FxPrototype.Snapshot(fri.minusDays(1), values("5")));
    check(book.forReport(fri.minusDays(1)).get().day.equals(fri.minusDays(1)));
    String start = "<gesmes:Envelope xmlns:gesmes=\"http://www.gesmes.org/xml/2002-08-01\" xmlns=\"http://www.ecb.int/vocabulary/2002-08-01/eurofxref\"><Cube><Cube time=\"2026-01-02\">";
    StringBuilder fixture = new StringBuilder(start);
    for (Map.Entry<String,String> e : values("5").entrySet()) if (!e.getKey().equals("EUR"))
        fixture.append("<Cube currency=\"").append(e.getKey()).append("\" rate=\"").append(e.getValue()).append("\"/>");
    fixture.append("<Cube currency=\"JPY\" rate=\"190.00\"/></Cube></Cube></gesmes:Envelope>");
    String xml = fixture.toString();
    check(FxPrototype.parseArchive(xml.getBytes(StandardCharsets.UTF_8), sat).get(0).equals(d));
    reject(() -> FxPrototype.parseArchive(xml.getBytes(StandardCharsets.UTF_8), fri.minusDays(1)));
    reject(() -> FxPrototype.parseArchive(xml.replace("currency=\"MYR\"", "currency=\"SGD\"").getBytes(StandardCharsets.UTF_8), sat));
    reject(() -> FxPrototype.parseArchive(xml.replace("currency=\"MYR\"", "currency=\"BRL\"").getBytes(StandardCharsets.UTF_8), sat));
    try {
      FxPrototype.parseArchive(("<!DOCTYPE foo [<!ENTITY xxe SYSTEM 'file:///etc/passwd'>]>" + xml)
          .getBytes(StandardCharsets.UTF_8), sat);
      throw new AssertionError("Accepted DTD");
    } catch (org.xml.sax.SAXException blocked) { checks++; }
    if (args.length > 0) {
      List<FxPrototype.Snapshot> publicData = FxPrototype.parseArchive(Files.readAllBytes(Path.of(args[0])), LocalDate.now());
      check(publicData.size() > 0);
      System.out.println("ECB public archive complete dates: " + publicData.size()
          + ", latest " + publicData.stream().map(s -> s.day).max(LocalDate::compareTo).get());
    }

    FxPrototype.Settlement estimate = FxPrototype.Settlement.estimate("MYR", 2000, "SGD", sat, d);
    check(estimate.originalMinor == 2000 && estimate.walletMinor == 600 && estimate.source.equals("estimate"));
    FxPrototype.Settlement actual = FxPrototype.Settlement.actual("MYR", 2000, "SGD", 613, sat, d);
    check(actual.originalMinor == 2000 && actual.walletMinor == 613 && actual.appliedRatio().equals("613/2000"));
    check(actual.reference.day.equals(fri));
    check(FxPrototype.Settlement.actual("MYR", 2000, "SGD", 613, sat, null).reference == null);
    check(FxPrototype.Settlement.estimate("SGD", 613, "SGD", sat, null).walletMinor == 613);
    reject(() -> FxPrototype.Settlement.estimate("MYR", 2000, "SGD", sat, null));
    reject(() -> FxPrototype.Settlement.estimate("MYR", 1, "SGD", sat, d));
    reject(() -> FxPrototype.Settlement.actual("SGD", 300, "SGD", 301, sat, null));
    reject(() -> FxPrototype.Settlement.actual("MYR", -10, "SGD", 3, sat, d));
    reject(() -> FxPrototype.Settlement.estimate("MYR", 2000, "SGD", fri.minusDays(1), d));
    reject(() -> FxPrototype.Settlement.estimate("MYR", 2000, "SGD", fri.plusDays(8), d));

    FxPrototype.ReportTotal report = new FxPrototype.ReportTotal("SGD");
    report.include(613, "SGD", sat, null); // actual card settlement
    report.include(1000, "MYR", sat, d);
    report.include(-50, "SGD", sat, null); // signed refund
    check(report.completeTotal() == 863 && report.convertedCount() == 1);
    report.include(500, "USD", fri.minusDays(1), d); // no back-dating
    report.include(123, "HKD", sat, null);
    check(!report.complete() && report.missingCount() == 2 && report.knownSubtotal() == 863);
    check(report.missingByCurrency().get("USD") == 500L && report.missingByCurrency().get("HKD") == 123L);
    reject(report::completeTotal);

    // The deployed parser refuses paw/2 backup before import; ordinary row decoding
    // alone would drop an added field, so sync must not send a v2 row in a v1 envelope.
    try (Local db = new Local(":memory:")) {
      Ledger ledger = new Ledger(db);
      JSONObject old = ledger.call("add", Test.account("demo", "SGD"));
      check(old.getBoolean("added"));
      String before = ledger.call("export", Test.j("format", "json")).getString("data");
      JSONObject newFormat = new JSONObject(before).put("format", "paw/2");
      reject(() -> ledger.call("import", Test.j("data", newFormat.toString(), "confirm", true)));
      check(ledger.call("export", Test.j("format", "json")).getString("data").equals(before));
      JSONObject newRow = new JSONObject(before).getJSONArray("records").getJSONObject(0).put("originalCurrency", "MYR");
      check(Ledger.row(newRow).length == Ledger.fields.length); // v1 decoder demonstrably ignores extras
    }
    System.out.println("PASS " + checks + " exact multi-currency and compatibility checks");
  }
}
