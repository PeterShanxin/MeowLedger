"""Hold a real loopback preview response while dismissing and reopening the modal."""
import asyncio, os, sqlite3, subprocess, tempfile
from pathlib import Path
from playwright.async_api import async_playwright, expect

async def exercise(url,db):
    async with async_playwright() as pw:
        browser=await pw.chromium.launch(executable_path=os.getenv("CHROME"))
        page=await browser.new_page(locale="zh-CN")
        page.set_default_timeout(6000)
        def button(label):
            return page.get_by_role("button",name=label,exact=True)
        await page.goto(url)
        async def choose(file):
            await page.locator("dialog input[type=file]").set_input_files("build/import/"+file)
            await button("检查文件").click()
        for file in ["small.zip","bad-categoryunknown.zip","later.zip"]:
            held,released=asyncio.Event(),asyncio.Event()
            async def delay(route):
                response=await route.fetch()
                held.set()
                await released.wait()
                await route.fulfill(response=response)
            await page.route("**/api/preview",delay,times=1)
            await button("导入旧账本").click()
            await choose(file)
            await asyncio.wait_for(held.wait(),8)
            await button("×").click()
            again=file=="later.zip"
            if again:
                await button("导入旧账本").click()
                await choose("small.zip")
                await expect(page.locator(".importPreview")).to_contain_text("12 笔")
            else:
                await button("新建账户").click()
                await expect(page.locator("dialog")).to_have_attribute("aria-label","新建账户")
            async with page.expect_event("requestfinished",predicate=lambda r:r.url.endswith("/api/preview")):
                released.set()
            await page.evaluate("new Promise(ok => requestAnimationFrame(()=>requestAnimationFrame(ok)))")
            label=await page.locator("dialog").get_attribute("aria-label")
            if again:
                await expect(page.locator(".importPreview")).to_contain_text("12 笔")
                held_commit,released_commit=asyncio.Event(),asyncio.Event()
                async def delay_commit(route):
                    response=await route.fetch()
                    held_commit.set()
                    await released_commit.wait()
                    await route.fulfill(response=response)
                await page.route("**/api/import",delay_commit,times=1)
                await button("确认导入").click()
                await asyncio.wait_for(held_commit.wait(),8)
                await button("×").click()
                await button("新建账户").click()
                await expect(page.locator("dialog")).to_have_attribute("aria-label","新建账户")
                async with page.expect_event("requestfinished",predicate=lambda r:r.url.endswith("/api/import")):
                    released_commit.set()
                await page.evaluate("new Promise(ok => requestAnimationFrame(()=>requestAnimationFrame(ok)))")
                await expect(page.locator("dialog")).to_be_visible()
                await expect(page.locator("dialog")).to_have_attribute("aria-label","新建账户")
                assert not (await page.locator("dialog #error").inner_text()).strip()
                await button("×").click()
                await page.locator(".ledger").wait_for()
                break
            assert label=="新建账户", "stale import replaced wallet modal with "+str(label)
            assert not (await page.locator("dialog #error").inner_text()).strip()
            await button("×").click()
        with sqlite3.connect(db) as conn:
            assert conn.execute("SELECT count(*) FROM migration_links").fetchone()[0]==12
            conn.execute("UPDATE capacity SET used=?",(24*1024*1024-512*1024,))
        await button("设置").click()
        await button("导入账本").click()
        await choose("small.csv")
        await expect(page.locator("option[value=keep]")).to_have_js_property("disabled",True)
        await expect(page.locator("option[value=match]")).to_have_js_property("disabled",False)
        await page.select_option("select[name=choice]","match")
        await button("确认导入").click()
        await page.locator(".ledger").wait_for()
        with sqlite3.connect(db) as conn:
            assert conn.execute("SELECT count(*) FROM migration_links").fetchone()[0]==24
            assert conn.execute("SELECT count(*) FROM records").fetchone()[0]==13
        print("PASS independent second import and capacity-aware overlap choice")
        await browser.close()
        print("PASS delayed preview, delayed error, and committed import response preserve the replacement modal")

os.chdir(Path(__file__).resolve().parents[1])
with tempfile.TemporaryDirectory() as work:
    server=subprocess.Popen(["bash","run.sh"],stdout=subprocess.PIPE,text=True,
                            env=dict(os.environ,PAW_DB=work+"/empty.db"))
    try:
        asyncio.run(exercise(server.stdout.readline().strip(),work+"/empty.db"))
    finally:
        server.terminate()
        server.wait()
