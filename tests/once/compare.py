import hashlib, re, sqlite3, sys
import xml.etree.ElementTree as ET
from pathlib import Path


def words(path):
    out = []
    for n in ET.parse(path).iter("node"):
        for k in ("text", "content-desc"):
            if n.get(k): out.append((n.get(k), n.get("bounds")))
    return out


if sys.argv[1] == "tap":
    for t, b in reversed(words(sys.argv[2])):
        if t in sys.argv[3:]:
            x1, y1, x2, y2 = map(int, re.findall(r"\d+", b))
            print((x1 + x2) // 2, (y1 + y2) // 2)
            sys.exit()
    sys.exit("no such tab: " + str(words(sys.argv[2])))

out = Path(sys.argv[2])
bad = []
def check(ok, what):
    print("PASS" if ok else "FAIL", what)
    if not ok: bad.append(what)


def book(side):
    db = sqlite3.connect(out / side / "databases/meow.db")
    tables = [r[0] for r in db.execute("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name!='android_metadata' ORDER BY name")]
    return db, {t: db.execute(f'SELECT * FROM "{t}"').fetchall() for t in tables}


a, old = book("old"); b, new = book("new")
check(len(old["records"]) >= 17, f"{len(old['records'])} invented records before the update")
for t in old:
    check(old[t] == new.get(t), f"table {t}: {len(old[t])} rows identical")
pic = [db.execute("SELECT pic FROM records WHERE id='qa-pic'").fetchone()[0] for db in (a, b)]
check(len(pic[0]) > 5000 and pic[0] == pic[1], f"receipt identical, {len(pic[0])} characters, sha256 {hashlib.sha256(pic[1].encode()).hexdigest()[:16]}")
prefs = [(out / s / "shared_prefs/ui.xml").read_text() for s in ("old", "new")]
for key in ('name="skin" value="1"', 'name="dark" value="true"'):
    check(all(key in p for p in prefs), "theme choice kept: " + key)
code = [int(re.search(r"versionCode=(\d+)", (out / s / "package").read_text()).group(1)) for s in ("old", "new")]
check(code == [3, 12], f"versionCode {code}")
first = [re.search(r"firstInstallTime=(.*)", (out / s / "package").read_text()).group(1) for s in ("old", "new")]
check(first[0] == first[1], "updated in place, first install time unchanged")
ui = {n: [t for t, _ in words(out / f"{n}.xml")] for n in ("empty", "old", "new", "wallets")}
for n, t in ui.items(): print(n, t)
has = lambda n, x: any(x in t for t in ui[n])
check(has("old", "406.20") and has("new", "406.20"), "spending 406.20 on both home pages")
check(has("old", "493.80") and has("new", "493.80"), "budget left 493.80 on both home pages")
check(not any(t in ("开始记账", "Start", "导入旧账本") for t in ui["new"]), "no welcome page after the update")
check(has("wallets", "日常钱包") and has("wallets", "马币现金") and has("wallets", "628.00"), "both wallets and the MYR balance")
sys.exit(1 if bad else 0)
