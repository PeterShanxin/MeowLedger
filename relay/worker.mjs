// One private vault per binding. No signup, database discovery or plaintext endpoint.
import { DurableObject } from "cloudflare:workers";

async function hash(s) {
  const bytes = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(s));
  return Array.from(new Uint8Array(bytes), b => b.toString(16).padStart(2, "0")).join("");
}
const reject = status => new Response(null, {status});
const reply = data => Response.json(data, {headers: {"cache-control":"no-store"}});
export default {
  async fetch(req, env) {
    if (req.method !== "POST" || new URL(req.url).pathname !== "/v1" ||
        req.headers.has("origin") || req.headers.get("content-type") !== "application/json")
      return reject(403);
    const bearer = /^Bearer ([a-f0-9]{64})$/.exec(req.headers.get("authorization") || "");
    if (!bearer || !env.DEVICES || !env.VAULT ||
        !env.DEVICES.split(",").includes(await hash(bearer[1]))) return reject(403);
    const size = Number(req.headers.get("content-length"));
    if (!size || size > 1950000 || req.headers.has("content-encoding")) return reject(413);
    let p;
    try { p = await req.json(); } catch { return reject(400); }
    if (!p || p.v !== env.VAULT) return reject(403);
    if (!["next","append","block"].includes(p.op) || !Number.isSafeInteger(p.n) || p.n < 0 ||
        typeof p.prev !== "string" || !/^[a-f0-9]{64}$/.test(p.prev)) return reject(400);
    const body = p.body;
    if (p.op !== "append" && body != null) return reject(400);
    if (p.op === "append" && (typeof body !== "string" || body.length < 40 ||
        body.length > 1940000 || !/^[a-zA-Z0-9_-]+$/.test(body))) return reject(400);
    const tip = p.op === "append" ? await hash(body) : "";
    const id = env.JOURNAL.idFromName(env.VAULT);
    const result = await env.JOURNAL.get(id).step(p.op, p.n, p.prev, body, tip);
    return result.error ? reject(result.error) : reply(result);
  }
};

export class Journal extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.window = 0;
    this.count = 0;
    this.sql = ctx.storage.sql;
    this.sql.exec("CREATE TABLE IF NOT EXISTS events(n INTEGER PRIMARY KEY, tip TEXT UNIQUE, body TEXT)");
    this.sql.exec("CREATE TABLE IF NOT EXISTS meta(id INTEGER PRIMARY KEY, total INTEGER, blocked INTEGER)");
    this.sql.exec("INSERT OR IGNORE INTO meta VALUES(1,0,0)");
  }
  step(op, n, prev, body, tip) {
    // Best-effort per-object back pressure. Not a substitute for gateway cost limits.
    if (Date.now() >= this.window) {
      this.window = Date.now()+60000;
      this.count = 0;
    }
    if (++this.count > 600) return {error:429};
    return this.ctx.storage.transactionSync(() => {
      const sql = this.sql;
      const {total, blocked} = sql.exec("SELECT * FROM meta").one();
      const head = sql.exec("SELECT coalesce(max(n),0) AS h FROM events").one().h;
      const at = i => sql.exec("SELECT tip FROM events WHERE n=?",i).one().tip;
      if (n > head || prev !== (n ? at(n) : this.env.VAULT)) return {error:409};
      if (op === "block" && n < head) sql.exec("UPDATE meta SET blocked=1");
      if ((blocked && (op !== "next" || n === head)) || op === "block") return {state:"blocked"};
      if (n < head) return {state:"event",body:sql.exec("SELECT body FROM events WHERE n=?",n+1).one().body};
      if (op === "next") return {state:"end",head};
      if (head >= 100000 || total + body.length > 40*1024*1024) return {error:413};
      if (sql.exec("SELECT n FROM events WHERE tip=?",tip).toArray().length) return {error:409};
      sql.exec("INSERT INTO events VALUES(?,?,?)", n+1, tip, body);
      sql.exec("UPDATE meta SET total=total+?",body.length);
      return {state:"event",body};
    });
  }
}
