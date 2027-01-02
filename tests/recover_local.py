"""Three separate synthetic processes, no external route or backup."""
from sync_local import Book, Server, host, sync_playwright
from contextlib import ExitStack
from pathlib import Path
import base64, hashlib, json, secrets, subprocess, tempfile, time


def wait(book, state, count, timeout=22):
    end = time.monotonic()+timeout
    while time.monotonic()<end:
        s = book.post("sync")
        if s["state"]==state and int(s["n"])==count:
            return s
        time.sleep(.15)
    raise AssertionError((s["state"], s["n"], s["pending"], state, count))


def provision(book, relay, token, seed=False):
    book.post("sync", op="visible", visible=True)
    return book.sync("pair", auto=True, seed=seed, endpoint=host, token=token,
                     key=relay.read("recovery"))


def exercise():
    with tempfile.TemporaryDirectory() as tmp, ExitStack() as stack:
        relay=Server(Path(tmp))
        stack.callback(relay.stop)

        def client(name):
            c=Book(relay,name)
            stack.callback(c.stop)
            return c

        first=client("first")
        second=client("second")
        first.add("account", id="wallet", account="", note="模拟", category="SGD", amount="100.23")
        first.add("account", id="my", account="", note="旅行", category="MYR", amount="0")
        with sync_playwright() as pw:
            browser=pw.chromium.launch()
            fixture=browser.new_page(viewport={"width":360,"height":176})
            fixture.set_content("<h2>QA · 模拟收据</h2><hr>测试餐饮 SGD 10.03")
            image=base64.b64encode(fixture.screenshot()).decode()
            browser.close()
        first.add(id="meal", amount="10.03", pic="data:image/png;base64,"+image)
        first.add("refund", id="returned", amount="4.02", link="meal")
        first.add("transfer", dest="my", amount="20.00", received="61.20")
        provision(first,relay,relay.read("first"),True)
        second.pair()
        expected=first.records()
        assert len(expected)==5 and expected==second.records()
        relay.stop()
        subprocess.run(["node","private-kit.mjs","device"],cwd=tmp,check=True)
        new_file,=(relay.path/"private").glob("new-*")
        token=new_file.read_text()
        binding=relay.path/"private"/"bindings"
        config=json.loads(binding.read_text())
        config["DEVICES"]=config["DEVICES"].split(",")[1]+","+new_file.name[4:]
        binding.write_text(json.dumps(config))
        relay.start()
        replacement=client("empty")
        assert replacement.records()==[]
        replacement.sync("pair","invalid",endpoint=host,token=token)
        replacement.sync("pair","denied",endpoint=host,token=token,key=secrets.token_hex(32))
        assert not replacement.records()
        provision(replacement,relay,token)
        restored=replacement.records()
        assert restored==expected and restored[3]["link"]=="meal"
        assert replacement.post("view",month="2026-01",currency="SGD")["totals"]=={"SGD":"7422","MYR":"6120"}
        receipt=base64.b64decode(restored[2]["pic"].split(",")[1],validate=True)
        assert receipt==base64.b64decode(image)
        print("PASS third clean JVM new device + original key, credential alone refused, all five records identical, linked refund, SGD 74.22 MYR 61.20, receipt SHA256",hashlib.sha256(receipt).hexdigest())

        first.add(amount="1.01")
        assert wait(first,"denied",5)["pending"]==1
        first.add(amount="1.02")
        time.sleep(2)
        denied=first.sync("status","denied")
        assert not denied["ready"] and not denied["running"] and denied["pending"]==2
        first.pair(want="denied")
        replacement.add(amount="1.03")
        wait(replacement,"checked",6)
        second.sync()
        assert replacement.records()==second.records() and len(second.records())==6
        print("PASS revoked old client auto request and fresh pairing denied, 2 unsent preserved, remaining clients agree")


if __name__=="__main__":
    exercise()
