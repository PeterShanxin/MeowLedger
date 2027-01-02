package paw;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.io.ByteArrayInputStream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import java.util.*;

/** Tested design prototype, not a live ledger format or a network client. */
final class FxPrototype {
  static final long LIMIT_MINOR = 9_999_999_999_999L;
  static final int MAX_LOOKBACK_DAYS = 7;
  static final Set<String> CURRENCIES = Collections.unmodifiableSet(
      new TreeSet<>(Arrays.asList("SGD", "MYR", "CNY", "USD", "EUR", "GBP", "HKD", "AUD", "CAD", "NZD", "THB")));
  private static final java.util.regex.Pattern RATE =
      java.util.regex.Pattern.compile("(0|[1-9][0-9]{0,7})([.][0-9]{1,12})?");

  static void require(boolean good, String reason) {
    if (!good) throw new IllegalArgumentException(reason);
  }

  static String currency(String code) {
    require(CURRENCIES.contains(code), "Unsupported currency");
    return code;
  }

  static long amount(long value) {
    require(value >= -LIMIT_MINOR && value <= LIMIT_MINOR, "Amount out of range");
    return value;
  }

  static BigDecimal rate(String text) {
    require(text != null && RATE.matcher(text).matches(), "Invalid reference rate");
    BigDecimal value = new BigDecimal(text);
    require(value.signum() > 0, "Reference rate must be positive");
    return value.stripTrailingZeros();
  }

  /** All rates quote units of currency per EUR on one publication date. */
  static final class Snapshot {
    final LocalDate day;
    final String source;
    private final Map<String, BigDecimal> rates;

    Snapshot(LocalDate day, Map<String, String> observations) {
      this.day = Objects.requireNonNull(day);
      source = "ECB";
      TreeMap<String, BigDecimal> copy = new TreeMap<>();
      for (Map.Entry<String, String> e : observations.entrySet())
        copy.put(currency(e.getKey()), rate(e.getValue()));
      require(!copy.containsKey("EUR") || copy.get("EUR").compareTo(BigDecimal.ONE) == 0, "EUR must be one");
      copy.put("EUR", BigDecimal.ONE);
      require(copy.keySet().equals(CURRENCIES), "Incomplete reference date");
      rates = Collections.unmodifiableMap(copy);
    }

    String quote(String code) { return rates.get(currency(code)).toPlainString(); }

    long convert(long minor, String from, String to) {
      currency(from);
      currency(to);
      amount(minor);
      if (from.equals(to)) return minor;
      // Calculate from the two original observations, never an already rounded cross-rate.
      BigDecimal result = BigDecimal.valueOf(minor).multiply(rates.get(to))
          .divide(rates.get(from), 0, RoundingMode.HALF_UP);
      return amount(result.longValueExact());
    }

    @Override public boolean equals(Object other) {
      if (!(other instanceof Snapshot)) return false;
      Snapshot s = (Snapshot) other;
      return day.equals(s.day) && source.equals(s.source) && rates.equals(s.rates);
    }

    @Override public int hashCode() { return Objects.hash(day, source, rates); }
  }

  /** Local cache contract: complete dates only, reject silent revisions, no forward-dating. */
  static final class RateBook {
    private final NavigableMap<LocalDate, Snapshot> dates = new TreeMap<>();
    private final Map<LocalDate, Snapshot> reporting = new HashMap<>();

    void pin(Snapshot snapshot) { pinBatch(Collections.singletonList(snapshot)); }

    void pinBatch(Collection<Snapshot> snapshots) {
      Map<LocalDate, Snapshot> pending = new TreeMap<>();
      for (Snapshot snapshot : snapshots) {
        Snapshot existing = dates.get(snapshot.day);
        require(existing == null || existing.equals(snapshot), "Rate revision conflicts with pinned history");
        Snapshot previous = pending.putIfAbsent(snapshot.day, snapshot);
        require(previous == null || previous.equals(snapshot), "Conflicting date in rate batch");
      }
      dates.putAll(pending);
    }

    Optional<Snapshot> at(LocalDate day) {
      Map.Entry<LocalDate, Snapshot> row = dates.floorEntry(day);
      return row == null || ChronoUnit.DAYS.between(row.getKey(), day) > MAX_LOOKBACK_DAYS
          ? Optional.empty() : Optional.of(row.getValue());
    }

    // A historical report uses its first accepted date mapping, even if a
    // newer archive later fills in a formerly absent publication date.
    Optional<Snapshot> forReport(LocalDate day) {
      Snapshot existing = reporting.get(day);
      if (existing != null) return Optional.of(existing);
      Optional<Snapshot> candidate = at(day);
      candidate.ifPresent(snapshot -> reporting.put(day, snapshot));
      return candidate;
    }
  }

  /** Strict, offline parsing of the ECB reference archive; no resolver or external entity. */
  static List<Snapshot> parseArchive(byte[] xml, LocalDate today) throws Exception {
    require(xml.length > 0 && xml.length <= 2_000_000, "Reference archive size");
    String ns = "http://www.ecb.int/vocabulary/2002-08-01/eurofxref";
    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
    factory.setNamespaceAware(true);
    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
    factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
    factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
    factory.setExpandEntityReferences(false);
    factory.setXIncludeAware(false);
    Element envelope = factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml)).getDocumentElement();
    require("Envelope".equals(envelope.getLocalName())
        && "http://www.gesmes.org/xml/2002-08-01".equals(envelope.getNamespaceURI()), "Unexpected reference envelope");
    List<Snapshot> snapshots = new ArrayList<>();
    Set<LocalDate> seen = new HashSet<>();
    for (Node parent = envelope.getFirstChild(); parent != null; parent = parent.getNextSibling()) {
      if (!(parent instanceof Element) || !ns.equals(parent.getNamespaceURI()) || !"Cube".equals(parent.getLocalName())) continue;
      for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
        if (!(n instanceof Element)) continue;
        Element date = (Element)n;
        require(ns.equals(date.getNamespaceURI()) && "Cube".equals(date.getLocalName()), "Unexpected date element");
        LocalDate day = LocalDate.parse(date.getAttribute("time"));
        require(!day.isAfter(today) && seen.add(day), "Future or duplicate reference date");
        Map<String, String> observations = new TreeMap<>();
        for (Node child = date.getFirstChild(); child != null; child = child.getNextSibling()) {
          if (!(child instanceof Element)) continue;
          Element c = (Element)child;
          require(ns.equals(c.getNamespaceURI()) && "Cube".equals(c.getLocalName()), "Unexpected rate element");
          String code = c.getAttribute("currency");
          if (!CURRENCIES.contains(code)) continue; // the ECB also publishes other currencies
          require(observations.putIfAbsent(code, c.getAttribute("rate")) == null, "Duplicate currency");
        }
        snapshots.add(new Snapshot(day, observations));
      }
    }
    require(!snapshots.isEmpty(), "No supported reference dates");
    return Collections.unmodifiableList(snapshots);
  }

  /** Preserve exact original and actual settlement; reference quote is provenance, not a bank rate. */
  static final class Settlement {
    final String originalCurrency, walletCurrency, source;
    final long originalMinor, walletMinor;
    final LocalDate day;
    final Snapshot reference;

    private Settlement(String originalCurrency, long originalMinor, String walletCurrency, long walletMinor,
        LocalDate day, String source, Snapshot reference) {
      this.originalCurrency = currency(originalCurrency);
      this.walletCurrency = currency(walletCurrency);
      this.originalMinor = amount(originalMinor);
      this.walletMinor = amount(walletMinor);
      this.day = Objects.requireNonNull(day);
      this.source = source;
      this.reference = reference;
      require(originalMinor > 0 && walletMinor > 0, "Both amounts must be positive");
      require(!originalCurrency.equals(walletCurrency) || originalMinor == walletMinor, "Same-currency amounts differ");
      if (reference != null)
        require(!reference.day.isAfter(day) && ChronoUnit.DAYS.between(reference.day, day) <= MAX_LOOKBACK_DAYS,
            "Reference date is missing or stale");
    }

    static Settlement actual(String from, long original, String to, long wallet, LocalDate day,
        Snapshot reference) {
      return new Settlement(from, original, to, wallet, day, "actual", reference);
    }

    static Settlement estimate(String from, long original, String to, LocalDate day, Snapshot reference) {
      if (currency(from).equals(currency(to))) return actual(from, original, to, original, day, null);
      require(reference != null, "No reference rate for this date");
      return new Settlement(from, original, to, reference.convert(original, from, to), day, "estimate", reference);
    }

    // A precise ratio, not rounded into a persisted approximation.
    String appliedRatio() { return walletMinor + "/" + originalMinor; }
  }

  /** One report-currency aggregate. Missing quotes are explicit, not silently valued at zero. */
  static final class ReportTotal {
    final String currency;
    private long knownMinor;
    private int converted, missing;
    private final Map<String, Long> missingAmounts = new TreeMap<>();

    ReportTotal(String currency) { this.currency = currency(currency); }

    void include(long walletMinor, String walletCurrency, LocalDate day, Snapshot quote) {
      walletCurrency = currency(walletCurrency);
      if (walletCurrency.equals(currency)) {
        knownMinor = Math.addExact(knownMinor, amount(walletMinor));
        return;
      }
      if (quote == null || quote.day.isAfter(day) || ChronoUnit.DAYS.between(quote.day, day) > MAX_LOOKBACK_DAYS) {
        missing = Math.addExact(missing, 1);
        missingAmounts.put(walletCurrency, Math.addExact(missingAmounts.getOrDefault(walletCurrency, 0L), amount(walletMinor)));
        return;
      }
      long value = quote.convert(walletMinor, walletCurrency, currency);
      knownMinor = Math.addExact(knownMinor, value);
      converted = Math.addExact(converted, 1);
    }

    boolean complete() { return missing == 0; }
    long knownSubtotal() { return knownMinor; }
    int convertedCount() { return converted; }
    int missingCount() { return missing; }
    Map<String, Long> missingByCurrency() { return Collections.unmodifiableMap(new TreeMap<>(missingAmounts)); }
    long completeTotal() {
      require(complete(), "Incomplete converted total");
      return knownMinor;
    }
  }

  private FxPrototype() {}
}
