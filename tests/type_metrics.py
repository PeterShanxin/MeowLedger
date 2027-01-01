"""Measure actual glyph advances in the currency preview, journal and entry on Chromium."""
from pathlib import Path
from tempfile import TemporaryDirectory
from playwright.sync_api import sync_playwright,expect
import os,subprocess,json
from urllib.request import Request,urlopen
def metrics(el):
 return el.evaluate("""x=>{
   const s=getComputedStyle(x),ctx=document.createElement('canvas').getContext('2d');
   ctx.font=s.fontWeight+' '+s.fontSize+' '+s.fontFamily;
   const w=str=>ctx.measureText(str).width;
   return {px:s.fontSize,step:w('0'),family:s.fontFamily,
    equal:[...'0123456789.,−+SGDMYRCNY'].every(c=>Math.abs(w(c)-w('0'))<.01),
    same:Math.abs(w('SGD −1,111.11')-w('MYR +8,888.88'))<.01,track:s.letterSpacing};
 }""")
with TemporaryDirectory() as d,sync_playwright() as p:
 s=subprocess.Popen(['bash','run.sh'],stdout=subprocess.PIPE,text=True,env=dict(os.environ,PAW_DB=d+'/qa.db'))
 try:
  url=s.stdout.readline().strip()
  base,key=url.split('#')
  def add(**args):
   return json.load(urlopen(Request(base+'api/add',json.dumps(args).encode(),{'Authorization':'Bearer '+key})))
  account=add(kind='account',note='模拟钱包',category='SGD',amount='100')['id']
  add(kind='expense',note='早餐 Café',amount='12345.67',category='餐饮',account=account)
  b=p.chromium.launch(executable_path=os.environ.get('CHROME'))
  t=b.new_page(viewport={'width':320,'height':640},locale='zh-CN')
  req=[];t.on('request',lambda r:req.append(r.url.split('#')[0]))
  t.goto(url)
  def tap(text):t.get_by_role('button',name=text,exact=True).click()
  for name in ['经典','妙绘','极简']:
   tap('更多');tap(name)
   for face in ['跟随主题','无衬线','衬线','等宽']:
    tap(face);expect(t.locator('.faces .selected')).to_have_text(face)
    t.evaluate('document.fonts.ready')
    used=t.locator('header b').evaluate("e=>getComputedStyle(e).fontFamily")
    assert ('Pocket Journal' in used)==(name=='妙绘' and face=='跟随主题')
    values=[metrics(t.locator('.sample span'))]
    tap('明细');expect(t.locator('.row>b')).to_contain_text('−12,345.67')
    values.append(metrics(t.locator('.row>b')))
    tap('记一笔');t.fill('#amount','12345.67')
    values.append(metrics(t.locator('#amount')))
    for record in values:
     assert record['same'] and record['equal'] and 'monospace' in record['family'] and record['track'] in ['normal','0px'],record
    print('PASS',name,face,'preview/list/input advance px',[round(v['step'],3) for v in values])
    tap('×');tap('更多')
   tap('跟随主题');tap('明细')
  assert all(u.startswith(base) for u in req), 'expected loopback resources only'
  print('PASS 36 samples for digits, U+2212 minus, plus, decimal, comma, SGD MYR CNY. All observed requests local.')
  b.close()
 finally:s.terminate();s.wait()
