// Offline provisioning only. Protect the output directory like a plaintext backup.
import {randomBytes, createHash} from "node:crypto";
import {mkdirSync,writeFileSync} from "node:fs";
const secret = () => randomBytes(32).toString("hex");
const digest = value => createHash("sha256").update(value).digest("hex");
const file = (name, data) => writeFileSync("private/"+name,data,{flag:"wx",mode:0o600});
mkdirSync("private",{recursive:true,mode:0o700});
if (process.argv[2] === "device") {
  const t=secret();
  file("new-"+digest(t),t);
} else {
  const key=secret(), a=secret(), b=secret();
  file("recovery",key);
  file("first",a);
  file("second",b);
  file("bindings",JSON.stringify({VAULT:digest(key),DEVICES:[digest(a),digest(b)].join(",")}));
}
