"""Proof that receipt bytes survive real server restart and two independent clean restores."""
import os, subprocess, tempfile, pathlib, hashlib, base64
from playwright.sync_api import sync_playwright,expect

root=pathlib.Path(__file__).resolve().parent.parent
os.chdir(root)
(root/'build/qa').mkdir(exist_ok=True,parents=True)
with tempfile.TemporaryDirectory() as tmp, sync_playwright() as pw:
    b=pw.chromium.launch(executable_path=os.getenv('CHROME'))
    fixture=b.new_page(viewport={'width':360,'height':176})
    fixture.set_content('<meta charset="utf-8"><body style="font:20px system-ui;margin:20px;color:#175e50"><b>QA · 模拟收据</b><hr>示例餐饮　　　SGD 0.01<br><small>仅供离线恢复验收</small>')
    png=fixture.screenshot()
    checksum=hashlib.sha256(png).digest()
    fixture.close()
    def start(name):
        global srv,page
        srv=subprocess.Popen(['bash','run.sh'],stdout=subprocess.PIPE,text=True,env=dict(os.environ,PAW_DB=tmp+'/'+name+'.db'))
        page=b.new_page(viewport={'width':402,'height':874},locale='zh-CN')
        page.on('dialog',lambda d:d.accept())
        page.set_default_timeout(12000)
        page.goto(srv.stdout.readline().strip())
    def stop():
        page.close()
        srv.terminate()
        srv.wait()
    def click(t):page.get_by_role('button',name=t,exact=True).click()
    def picture():
        page.get_by_text('模拟凭证',exact=True).click()
        pic=page.locator('dialog img')
        expect(pic).to_be_visible()
        assert pic.evaluate('(im)=>[im.naturalWidth,im.naturalHeight]')==[360,176]
        assert hashlib.sha256(base64.b64decode(pic.get_attribute('src').split(',')[1])).digest()==checksum
    start('source')
    try:
        click('新建账户');page.fill('#note','QA');click('保存')
        page.get_by_text('本月明细').wait_for()
        click('记一笔');page.fill('#amount','0.01');page.fill('#note','模拟凭证')
        page.locator('#photo').set_input_files({'name':'mock.png','mimeType':'image/png','buffer':png})
        click('保存');picture()
    finally:stop()
    del png
    start('source')
    try:
        picture();print('PASS actual JVM process restart, 360x176 receipt SHA-256',checksum.hex())
        click('×');click('更多')
        for f in ('CSV','JSON'):
            with page.expect_download() as saved:click('导出 '+f)
            saved.value.save_as(tmp+'/copy.'+f.lower())
    finally:stop()
    for f in ('csv','json'):
        start('empty-'+f)
        try:
            expect(page.get_by_role('button',name='新建账户')).to_be_visible()
            click('更多');click('导入备份')
            page.locator('input[type=file]').set_input_files(tmp+'/copy.'+f)
            click('检查文件');page.wait_for_selector('dialog',state='hidden')
            click('明细');picture()
            page.screenshot(path='build/qa/restored-'+f+'.png')
            print('PASS fresh DB and browser UI import',f,'same SHA-256 and rendered receipt')
        finally:stop()
    b.close()
