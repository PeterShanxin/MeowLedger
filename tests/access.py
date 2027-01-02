"""Verify real narrow-screen UI, local preferences across origins, long values and text contrast."""
from pathlib import Path
from tempfile import TemporaryDirectory
from urllib.request import Request,urlopen
from playwright.sync_api import sync_playwright,expect
import os,subprocess,json,datetime
os.chdir(Path(__file__).resolve().parents[1])
out=Path('build/accessible');out.mkdir(exist_ok=True,parents=True)
def rgb(hexcode):
 if len(hexcode)==4:hexcode='#'+''.join(c*2 for c in hexcode[1:])
 return [int(hexcode[i:i+2],16)/255 for i in (1,3,5)]
def lum(c):
 vals=[k/12.92 if k<=0.04045 else ((k+0.055)/1.055)**2.4 for k in rgb(c.strip())]
 return sum(a*b for a,b in zip(vals,[.2126,.7152,.0722]))
def contrast(a,b):
 x,y=sorted((lum(a),lum(b)));return (y+.05)/(x+.05)
with TemporaryDirectory() as tmp,sync_playwright() as pw:
 b=pw.chromium.launch(executable_path=os.getenv('CHROME'))
 def launch():
  global proc,url,page
  proc=subprocess.Popen(['bash','run.sh'],stdout=subprocess.PIPE,text=True,env=dict(os.environ,PAW_DB=tmp+'/data.db'))
  url=proc.stdout.readline().strip()
  page=b.new_page(viewport={'width':320,'height':640},locale='zh-CN')
  page.set_default_timeout(12000)
  page.goto(url)
  page.locator("nav button").first.wait_for()
 def stop():
  page.close();proc.terminate();proc.wait()
 def click(t):page.get_by_role('button',name=t,exact=True).click()
 def call(op,**payload):
  base,token=url.split('#')
  return json.load(urlopen(Request(base+'api/'+op,json.dumps(payload).encode(),{'Authorization':'Bearer '+token})))
 def check(name):
  assert page.evaluate('document.body.scrollWidth<=320'),name
  assert page.evaluate('!document.querySelector("dialog").open||document.querySelector("dialog").scrollWidth<=document.querySelector("dialog").clientWidth'),name
  small=page.evaluate("""Array.from(document.querySelectorAll('button,select,input')).filter(x=>x.offsetHeight && (x.offsetHeight<48 || x.offsetWidth<48)).map(x=>[x.innerText,x.id,x.offsetWidth,x.offsetHeight])""")
  assert not small,(name,small)
  page.screenshot(path=out/(name+'.png'),animations='disabled')
 def ratios(key):
  p=page.evaluate("""Object.fromEntries(['--ink','--bg','--paper','--sub','--a','--soft','--hero','--warn'].map(k=>[k,getComputedStyle(document.body).getPropertyValue(k).trim()]))""")
  pairs=[('ink','bg'),('ink','paper'),('sub','bg'),('sub','paper'),('a','paper'),('a','bg'),('a','soft'),('warn','paper')]
  rs=[contrast(p['--'+a],p['--'+b]) for a,b in pairs]
  if key.startswith('classic'):rs.append(contrast('#ffffff',p['--hero']))
  print('token contrast',key,round(min(rs),2),'to 1')
  assert min(rs)>=4.5,(key,rs)
 def selected(t):
  expect(page.locator('.themes .selected')).to_have_text(t)
 def waitface(t):
  expect(page.locator('.faces .selected')).to_have_text(t)
 def ledger():
  return call("export",format="json")["data"]
 launch()
 try:
  click("设置");click("妙绘");selected("妙绘");click("等宽");waitface("等宽")
  click('深浅切换'); page.evaluate('writing')
  assert call("appearance")["value"]=="113"
  check("override")
  old=url.split('#')[0]
 finally:stop()
 launch()
 try:
  assert old!=url.split('#')[0]
  click('设置');selected('妙绘');waitface('等宽')
  assert page.locator('body').get_attribute('class')=='paint dark'
  click('经典');selected('经典');waitface('等宽')
  click("跟随主题");waitface("跟随主题");click('深浅切换')
  print("PASS font override persisted across process and new port, style independent, reset")
  for n,k in enumerate(['经典','妙绘','极简']):
   click(k);selected(k);click("明细");page.get_by_text("从一个账户开始").wait_for();check("empty"+str(n));click("设置")
  a=call('add',kind='account',note='日常钱包',category='SGD',amount='1000')['id']
  d=call('add',kind='account',note='QA-MYR',category='MYR',amount='0')['id']
  note='出差往返长途交通票据与临时改签差额核对，第二段旅程单独报销。'
  call('add',kind='expense',account=a,category='交通',amount='12345.67',note=note)
  call('add',kind='transfer',account=a,dest=d,category='转账',amount='168.25',received='530.10',note=note)
  before=ledger()
  for k,key in [('经典','classic'),('妙绘','miaohui'),('极简','minimal')]:
   click(k);selected(k)
   for mode in ['light','dark']:
    ratios(key+mode)
    for f in ['跟随主题','等宽']:
     click(f);waitface(f)
     name=key+'-'+mode+('-override' if f=='等宽' else '')
     check(name+'-settings')
     click('明细');page.locator('.hero').wait_for()
     expect(page.locator('.row').nth(1)).to_contain_text('−12,345.67')
     expect(page.locator('.row').first).to_contain_text('168.25')
     assert page.locator('.row>b').evaluate_all('(els)=>els.every(e=>e.scrollWidth<=e.clientWidth+1 && getComputedStyle(e).fontFamily.includes("monospace"))')
     check(name+'-history')
     page.locator('.row').first.click();expect(page.locator('dialog')).to_contain_text("530.10");check(name+"-detail")
     assert 'Pocket Journal' not in page.locator('dialog h2').evaluate('e=>getComputedStyle(e).fontFamily')
     if k=='妙绘' and f=='跟随主题':
      click("×");click("搜索与筛选")
      assert 'Pocket Journal' not in page.locator('dialog h2').evaluate('e=>getComputedStyle(e).fontFamily')
      print("PASS whole search title and transaction detail in system face",mode)
     click("×")
     click('记一笔');page.fill("#note",note);page.fill("#amount","12345.67")
     check(name+'-entry')
     assert 'monospace' in page.locator('#amount').evaluate('(el)=>getComputedStyle(el).fontFamily')
     page.set_viewport_size({"width":320,"height":355});page.locator("#amount").focus()
     page.locator("#amount").scroll_into_view_if_needed()
     check(name+'-reduced')
     assert page.locator(".actions .primary").evaluate("el=>el.getBoundingClientRect().bottom<=innerHeight+1")
     page.set_viewport_size({"width":320,"height":640});click("×");click('账户')
     expect(page.locator("#view")).to_contain_text('−11,513.92')
     expect(page.locator("#view")).to_contain_text('530.10')
     check(name+'-assets');click('统计');page.locator('.chart').wait_for();check(name+'-stats')
     click('设置');selected(k)
    click('深浅切换')
  assert ledger()==before
  print("PASS all 12 combinations at 320x640 and 320x355 reduced viewport, visible controls 48px, ledger unchanged")
 finally:stop();b.close()
