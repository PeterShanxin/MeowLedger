"""Exercise only the local UI in a temporary synthetic ledger."""
from playwright.sync_api import sync_playwright, expect
from pathlib import Path
import subprocess,tempfile,os,sys
root=Path(__file__).resolve().parents[1]
os.chdir(root)
out=Path('build/import/ui');out.mkdir(parents=True,exist_ok=True)
tmp=tempfile.TemporaryDirectory()
server=subprocess.Popen(['bash','run.sh'],stdout=subprocess.PIPE,env=dict(os.environ,PAW_DB=tmp.name+'/new.db'))
try:
 url=server.stdout.readline().decode().strip()
 with sync_playwright() as pw:
  browser=pw.chromium.launch(executable_path=os.getenv('CHROME'))
  p=browser.new_page(locale='zh-CN',viewport={'width':1280,'height':850})
  external=[];errors=[]
  p.on('request',lambda r:external.append(True) if not r.url.startswith(url.split('#')[0]) and r.url.startswith(('http:','https:')) else None)
  p.on('pageerror',lambda e:errors.append(str(e)))
  p.set_default_timeout(20000)
  p.goto(url)
  def click(t):p.get_by_role('button',name=t,exact=True).click()
  def shot(k):
   p.evaluate('document.fonts.ready');p.wait_for_timeout(120)
   assert p.evaluate('document.body.scrollWidth<=innerWidth && (!document.querySelector("dialog").open || document.querySelector("dialog").scrollWidth<=document.querySelector("dialog").clientWidth+1)'),k
   p.screenshot(path=out/(k+'.png'),animations='disabled')
  def choose(f):
   p.locator('dialog input[type=file]').set_input_files('build/import/'+f)
   click('检查文件')
  def more():
   click('设置');click('导入账本')
  def visible(t):p.get_by_text(t,exact=True).first.wait_for()
  click('导入旧账本');shot('choose');choose('full.zip')
  visible('导入预览')
  expect(p.locator('.importPreview')).to_contain_text('4041')
  expect(p.locator('.importPreview')).to_contain_text('原图缺失')
  shot('preview')
  click('×');expect(p.get_by_text('从一个账户开始')).to_be_visible()
  click('导入旧账本');choose('full.zip');click('确认导入')
  p.locator('.ledger').wait_for()
  expect(p.locator('#month')).to_have_value('2025-06')
  shot('ledger')
  more();choose('full-mislabelled.csv' if '--xls' in sys.argv else 'full.csv')
  visible('可能重叠');shot('overlap')
  p.select_option('select[name=choice]','match')
  click('确认导入');p.locator('.ledger').wait_for()
  more();choose('full.zip');visible('完成');shot('repeat');click('完成')
  click('导入账本');choose('bad-categoryunknown.zip')
  expect(p.locator('#error')).to_contain_text('引用');shot('invalid');click('×')
  (out/'fields.csv').write_text('Posted,Group,Net,Memo\n2024-02-29,Food,-1.01,"<img src=x onerror=alert(1)>"\n')
  click('导入账本');choose('ui/fields.csv');visible('匹配表格列')
  for key,i in [('day',0),('category',1),('amount',2),('note',3)]:p.locator('dialog #'+key).select_option(str(i))
  shot('map');click('预览');click('确认导入')
  expect(p.locator('button.row strong')).to_have_text('<img src=x onerror=alert(1)>')
  for i in range(6):
   p.set_viewport_size({'width':320 if i%2 else 360,'height':740})
   p.evaluate('i=>{skin=families[Math.floor(i/2)];dark=!!(i%2);theme()}',i)
   more();choose('later.zip');visible('完成');shot('compact'+str(i));click('完成');click('明细')
  click('设置');click('English');click('Import')
  p.locator('dialog input[type=file]').set_input_files('build/import/full.zip')
  click('Check file');visible('Done');shot('English')
  assert not external and not errors,(len(external),len(errors))
  print('PASS import entry, cancel, 4041 ZIP, overlap, re-import, bad reference, mapped CSV, escaped note, 6 skins, English and no external request')
  browser.close()
finally:server.terminate();server.wait();tmp.cleanup()
