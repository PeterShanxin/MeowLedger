"""Foreground timers and user-visible mode switching against a disposable relay."""
from sync_local import Book, Server, host, root, sync_playwright
from recover_local import wait, provision
from contextlib import ExitStack
from pathlib import Path
import tempfile, time


def foreground(a,b,relay):
    provision(a,relay,relay.read("first"),True)
    provision(b,relay,relay.read("second"))
    b.post("sync",op="visible",visible=False)
    for i in range(6):
        a.add(amount="0.01")
    time.sleep(.3)
    assert a.sync("status","pending")["pending"]==6
    wait(a,"checked",7)
    assert len(b.records())==1
    b.post("sync",op="visible",visible=True)
    wait(b,"checked",7)
    assert a.records()==b.records()
    print("PASS burst coalesced, resume pull")
    a.add()
    a.post("sync",op="visible",visible=False)
    time.sleep(2)
    assert a.sync("status","pending")["pending"]==1
    a.post("sync",op="visible",visible=True)
    wait(a,"checked",8)
    relay.stop()
    a.add()
    state=wait(a,"offline",8)
    assert 6000<state["retryMs"]<=12000
    a.add()
    a.post("sync",op="visible",visible=False)
    a.post("sync",op="visible",visible=True)
    relay.start()
    time.sleep(1)
    assert a.sync("status","offline")["pending"]==2
    wait(a,"checked",10)
    print("PASS pause cancels queued wake, offline retry respects backoff after write + resume")
    a.sync("off","off")
    a.add()
    time.sleep(2)
    assert a.sync("status","off")["pending"]==1
    a.stop()
    a.start()
    assert not a.sync("status","off")["ready"]
    print("PASS disabled restart")


def limits(a,b,relay):
    provision(a,relay,relay.read("first"),True)
    b.pair()
    for i in range(11):
        a.add(amount="0.02")
        time.sleep(.55)
    assert int(a.post("sync")["n"])>1, "continuous writes postponed every wake"
    wait(a,"checked",12)
    print("PASS sustained input bounded, final partial batch drained")

    # Inject status responses into this temporary worker only. Restore a healthy
    # worker after 413 and verify even new writes cannot start another upload.
    worker=relay.path/"worker.mjs"
    original=worker.read_text()

    def change(status):
        relay.stop()
        source=original
        if status:
            hook="async fetch(req, env) {"
            source=original.replace(hook,hook+" return reject("+str(status)+");")
            assert source!=original
        worker.write_text(source)
        relay.start()

    change(503)
    a.add()
    assert wait(a,"offline",12)["retryMs"]>0
    change(413)
    assert a.sync(want="full")["pending"]==1
    change(None)
    a.add()
    a.post("sync",op="visible",visible=False)
    a.post("sync",op="visible",visible=True)
    time.sleep(2)
    assert a.sync("status","full")["pending"]==2
    assert b.sync()["n"]=="12"
    a.sync()
    change(401)
    a.add()
    assert not wait(a,"denied",14)["ready"]
    print("PASS 503 temporary, full suspended despite writes and resume, explicit fallback, 401 locked")


def ui(a,b,relay):
    shots=root/"build/auto"
    shots.mkdir(exist_ok=True)
    with sync_playwright() as pw:
        browser=pw.chromium.launch()
        page=browser.new_page(viewport={"width":360,"height":760},device_scale_factor=2,locale="zh-CN")
        page.set_default_timeout(20000)
        page.on("dialog",lambda d:d.accept())
        page.goto(a.url)

        def click(name):
            page.get_by_role("button",name=name,exact=True).click()

        def shot(label,wait_for):
            page.locator("#sheet").get_by_text(wait_for,exact=False).first.wait_for()
            page.evaluate("document.fonts.ready")
            assert page.evaluate("document.documentElement.scrollWidth<=innerWidth")
            assert page.locator("input[type=password]").evaluate_all('xs=>xs.every(x=>!x.value)')
            page.screenshot(path=shots/(label+".png"))

        def trio(label,wait_for):
            for i,skin in enumerate(["经典","妙绘","极简"]):
                click(skin)
                click("私人同步")
                if label=="pair":
                    click("高级 · 自建服务")
                shot(label+str(i),wait_for)
                click("×")

        click("设置")
        trio("pair","恢复密钥")
        click("私人同步")
        click("高级 · 自建服务")
        page.locator("#syncHelp summary").click()
        shot("help","旧设备")
        page.locator("#syncHelp summary").click()
        page.fill("#endpoint",host)
        page.fill("#token",relay.read("first"))
        page.fill("#key",relay.read("recovery"))
        click("确认配对并同步")
        page.get_by_text("前台自动同步",exact=False).first.wait_for()
        click("×")
        trio("checked","前台自动同步")
        click("私人同步")
        click("改为手动")
        page.get_by_text("开启自动同步",exact=True).wait_for()
        click("×")
        trio("manual","手动同步")
        a.add()
        time.sleep(2)
        assert not a.sync("status","pending")["automatic"]
        click("私人同步")
        click("开启自动同步")
        page.get_by_text("已核对 2 条",exact=False).first.wait_for()
        click("×")
        relay.stop()
        a.add()
        wait(a,"offline",2)
        trio("offline","连接中断")
        click("私人同步")
        click("锁定设备")
        page.get_by_text("解锁设备",exact=True).wait_for()
        click("×")
        trio("locked","已锁定")
        page.set_viewport_size({"width":320,"height":480})
        click("私人同步")
        click("解锁设备")
        shot("narrow","恢复密钥")
        browser.close()
        relay.start()
        a.add()
        time.sleep(2)
        assert a.sync("status","locked")["pending"]==2
        print("PASS real browser 3 themes, auto to manual, re-enable, offline, lock, 320px")


def exercise(test):
    with tempfile.TemporaryDirectory() as tmp, ExitStack() as stack:
        relay=Server(Path(tmp))
        stack.callback(relay.stop)
        a,b=Book(relay,"first"),Book(relay,"second")
        stack.callback(a.stop)
        stack.callback(b.stop)
        a.account()
        test(a,b,relay)


if __name__=="__main__":
    exercise(foreground)
    exercise(ui)
    exercise(limits)
