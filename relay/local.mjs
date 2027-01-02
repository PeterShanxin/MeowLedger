import {Miniflare} from "miniflare";
import {readFileSync} from "node:fs";
const mf = new Miniflare({
  modules:true, scriptPath:"worker.mjs", compatibilityDate:"2025-06-01",
  host:"127.0.0.1",port:8787,
  bindings: JSON.parse(readFileSync("private/bindings","utf8")),
  durableObjects:{JOURNAL:{className:"Journal",useSQLite:true}},
  durableObjectsPersist:"private/state"
});
await mf.ready;
console.log("Local encrypted relay ready");
process.on("SIGTERM",async()=>{await mf.dispose();process.exit(0)});
