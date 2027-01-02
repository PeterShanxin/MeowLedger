package paw;

import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import org.json.*;

public final class Local implements Ledger.Store, AutoCloseable {
  final Connection c;

  public Local(String file) throws Exception {
    this(file, false);
  }

  Local(String file, boolean readOnly) throws Exception {
    c =
        DriverManager.getConnection(
            "jdbc:sqlite:"
                + (readOnly
                    ? Path.of(file).toAbsolutePath().toUri().toASCIIString() + "?mode=ro"
                    : file));
    if (readOnly) run("PRAGMA query_only=ON");
    run("PRAGMA busy_timeout=3000");
  }

  PreparedStatement prep(String sql, String... args) throws Exception {
    PreparedStatement s = c.prepareStatement(sql);
    int i = 0;
    for (String v : args) s.setString(++i, v);
    return s;
  }

  public void run(String sql, String... args) throws Exception {
    try (PreparedStatement s = prep(sql, args)) {
      s.execute();
    }
  }

  public List<String[]> query(String sql, String... args) throws Exception {
    List<String[]> out = new ArrayList<>();
    try (PreparedStatement s = prep(sql, args);
        ResultSet rows = s.executeQuery()) {
      int n = rows.getMetaData().getColumnCount();
      while (rows.next()) {
        String[] r = new String[n];
        for (int i = 0; i < n; i++) r[i] = rows.getString(i + 1);
        out.add(r);
      }
    }
    return out;
  }

  public void begin() throws Exception {
    c.setAutoCommit(false);
  }

  public void end(boolean ok) throws Exception {
    if (ok) c.commit();
    else c.rollback();
    c.setAutoCommit(true);
  }

  public void close() throws Exception {
    c.close();
  }

  static void reply(HttpExchange x, int status, String type, String data) throws IOException {
    Headers h = x.getResponseHeaders();
    h.set("Content-Type", type + "; charset=utf-8");
    h.set("Cache-Control", "no-store");
    h.set("Referrer-Policy", "no-referrer");
    h.set("X-Content-Type-Options", "nosniff");
    h.set(
        "Content-Security-Policy",
        "default-src 'self'; img-src data:; style-src 'self' 'unsafe-inline'; frame-ancestors"
            + " 'none'; object-src 'none'; base-uri 'none'; form-action 'none'");
    byte[] b = data.getBytes(StandardCharsets.UTF_8);
    x.sendResponseHeaders(status, b.length);
    try (OutputStream os = x.getResponseBody()) {
      os.write(b);
    }
  }

  // Theme, tone, face and optional English flag in a private sidecar; never part of a ledger, export or MCP.
  static synchronized JSONObject appearance(Path file, JSONObject args) throws IOException {
    if (args.has("value")) {
      String v = args.optString("value");
      if (!v.matches("[012][01][0123]e?")) throw new IOException("外观选项无效");
      Path pending = Files.createTempFile(file.toAbsolutePath().getParent(), "appearance-", ".tmp");
      try {
        Files.writeString(pending, v);
        Files.move(
            pending, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
      } finally {
        Files.deleteIfExists(pending);
      }
      return new JSONObject().put("value", v);
    }
    String v =
        Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) && Files.size(file) <= 4
            ? Files.readString(file)
            : "";
    return new JSONObject().put("value", v.matches("[012][01][0123]e?") ? v : "");
  }

  static void serve(Ledger ledger, Path preferences) throws Exception {
    Sync sync = new Sync(ledger);
    HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 8);
    String host = "127.0.0.1:" + s.getAddress().getPort(),
        token = UUID.randomUUID().toString() + UUID.randomUUID();
    s.createContext(
        "/",
        x -> {
          try {
            String path = x.getRequestURI().getPath();
            Headers h = x.getRequestHeaders();
            if (!host.equals(h.getFirst("Host"))
                || h.containsKey("Origin") && !("http://" + host).equals(h.getFirst("Origin"))) {
              reply(x, 403, "text/plain", "Forbidden");
              return;
            }
            if (path.startsWith("/api/")
                && x.getRequestMethod().equals("POST")
                && ("Bearer " + token).equals(h.getFirst("Authorization"))) {
              int limit = path.equals("/api/sync") ? 4096 : Ledger.LIMIT * 3;
              byte[] b = x.getRequestBody().readNBytes(limit + 1);
              Ledger.check(b.length <= limit, "请求过大");
              JSONObject p = new JSONObject(new String(b, StandardCharsets.UTF_8));
              if (path.equals("/api/sync") && Boolean.TRUE.equals(p.opt("confirm"))
                  && List.of("off","lock","pair","auto").contains(p.optString("op"))) sync.auto.pause();
              if (path.equals("/api/sync") && "visible".equals(p.optString("op"))) {
                sync.auto.foreground(Boolean.TRUE.equals(p.opt("visible"))?50000:0);
                p = new JSONObject();
              }
              reply(
                  x,
                  200,
                  "application/json",
                  (path.equals("/api/appearance")
                          ? appearance(preferences, p)
                          : path.equals("/api/sync") ? sync.call(p)
                          : ledger.call(path.substring(5), p))
                      .toString());
            } else if (path.equals("/journal.ttf") && x.getRequestMethod().equals("GET")) {
              // Fixed, bundled title glyphs only. No directory or filename from the request.
              byte[] font = Files.readAllBytes(Path.of("android/assets/journal.ttf"));
              x.getResponseHeaders().set("Content-Type", "font/ttf");
              x.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
              x.getResponseHeaders().set("Cache-Control", "private, max-age=86400");
              x.sendResponseHeaders(200, font.length);
              try (OutputStream os = x.getResponseBody()) { os.write(font); }
            } else if (List.of("/", "/style.css", "/app.js").contains(path)
                && x.getRequestMethod().equals("GET")) {
              reply(
                  x,
                  200,
                  path.equals("/")
                      ? "text/html"
                      : path.endsWith("js") ? "text/javascript" : "text/css",
                  Files.readString(Path.of("web" + (path.equals("/") ? "/index.html" : path))));
            } else reply(x, 403, "application/json", "{\"error\":\"请从本机启动链接重新打开\"}");
          } catch (Exception e) {
            reply(
                x,
                400,
                "application/json",
                new JSONObject().put("error", Objects.toString(e.getMessage(), "请求错误")).toString());
          }
        });
    s.setExecutor(java.util.concurrent.Executors.newFixedThreadPool(4));
    s.start();
    System.out.println("http://" + host + "/#" + token);
  }

  public static void main(String[] args) throws Exception {
    Files.createDirectories(Path.of("private"));
    boolean mcp = args.length != 0;
    String db = System.getenv().getOrDefault("PAW_DB", "private/ledger.db");
    if (mcp && !Files.isRegularFile(Path.of(db))) throw new IOException("请先在本机界面初始化账本");
    Ledger l = new Ledger(new Local(db, mcp && args[0].equals("read")), !mcp);
    if (args.length == 0) serve(l, Path.of(db + ".appearance"));
    else Mcp.start(l, args[0]);
  }
}
