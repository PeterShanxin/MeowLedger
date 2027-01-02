from playwright.sync_api import sync_playwright,expect
import subprocess, pathlib, tempfile, os, datetime, json
from urllib.request import Request,urlopen
from urllib.error import HTTPError
root=pathlib.Path(__file__).resolve().parent.parent
os.chdir(root)
(root/"build/ui").mkdir(parents=True,exist_ok=True)
tmp=tempfile.TemporaryDirectory()
server=subprocess.Popen(['bash','run.sh'],stdout=subprocess.PIPE,env=dict(os.environ,PAW_DB=tmp.name+'/ui.db'))
try:
 url=server.stdout.readline().decode().strip()
 base,token=url.split('#')
 def rpc(op,**p):
  return json.load(urlopen(Request(base+'api/'+op,json.dumps(p).encode(),{'Authorization':'Bearer '+token})))
 with sync_playwright() as pw:
  b=pw.chromium.launch(executable_path=os.getenv("CHROME"))
  page=b.new_page(viewport={'width':402,'height':874},device_scale_factor=2,locale='zh-CN')
  errors=[]
  page.on('pageerror',lambda e: errors.append(str(e)))
  page.on('dialog',lambda d:d.accept())
  page.set_default_timeout(4000)
  page.goto(url)
  def click(s):page.get_by_role('button',name=s,exact=True).click()
  def fill(k,s):page.fill('#'+k,s)
  def snap(name):
   page.wait_for_timeout(200)
   assert page.evaluate('document.body.scrollWidth<=innerWidth')
   page.screenshot(path='build/ui/'+name+'.png')
  click('新建账户');fill('note','日常钱包');fill('amount','1000');click('保存')
  page.get_by_text('本月明细').wait_for()
  click('记一笔');fill('amount','6.80');fill('note','燕麦拿铁');click('保存并再记')
  expect(page.locator('#amount')).to_have_value('')
  fill('amount','2.30');click('交通');fill('note','地铁');click('保存')
  page.get_by_text('地铁',exact=True).wait_for()
  account=rpc('view',month=str(datetime.date.today())[:7],currency='SGD')['accounts'][0]['id']
  for kind,cat,value,note in [('expense','购物','36.90','文具与手账'),('income','工资','2800','项目收入'),('expense','餐饮','12.50','午间简餐'),('expense','居家','49.00','客厅台灯'),('expense','餐饮','8.20','面包房')]:
   rpc('add',kind=kind,category=cat,account=account,amount=value,note=note)
  click('统计');click('设置预算');fill('amount','580');click('确认设置预算')
  page.get_by_text('预算剩余',exact=False).wait_for()
  click('明细');page.wait_for_timeout(2000);snap('meow-home')
  click('记一笔');fill('amount','14.80');fill('note','晚餐');snap('meow-entry');click('×')
  for day in [2,3,4,6,9,10,11,13,15,16,18,20,24,26,27,28]:
   rpc('add',kind='expense',category=['居家','交通','餐饮','购物'][day%4],account=account,amount=str((day*13)%37+2),day=str(datetime.date.today().replace(day=day)))
  click('更多');click('妙绘');click('深浅切换');click('统计');snap('meow-stats')
  click('明细');click('搜索与筛选');fill('q','地铁');click('查看结果')
  page.get_by_text('已筛选 · 修改').wait_for();assert page.locator('.row').count()==1
  page.locator('.row').first.click();click('退款');fill('amount','1.20');click('保存')
  page.get_by_text('已筛选 · 修改').wait_for();page.wait_for_timeout(300)
  click('已筛选 · 修改');click('清除筛选');page.get_by_text('退款 ·',exact=False).wait_for()
  click('更多')
  for ext in ['JSON','CSV']:
   with page.expect_download() as dl:click('导出 '+ext)
   dest=tmp.name+'/backup.'+ext.lower();dl.value.save_as(dest)
   click('导入备份');page.locator('input[type=file]').set_input_files(dest);click('检查文件')
   page.wait_for_selector('dialog',state='hidden')
  click('极简');click('深浅切换');click('账户');click('＋ 新建账户');fill('note','出行卡');page.select_option('#category','MYR');click('保存')
  page.get_by_text('出行卡',exact=True).wait_for();click('记一笔');click('转账');fill('amount','31');click('保存');expect(page.locator('#error')).to_contain_text('实际到账金额');fill('received','10');click('保存')
  page.get_by_text('MYR −31.00',exact=True).wait_for()
  click('更多');click('＋ 新建');fill('amount','43.20');fill('note','固定支出');click('保存')
  click('入账');page.get_by_text('已记',exact=False).wait_for();snap('meow-min')
  click('明细');click('记一笔');fill('amount','8.25');fill('note','模拟凭证')
  page.locator('#photo').set_input_files('build/ui/meow-home.png')
  click('保存');page.get_by_text('模拟凭证',exact=True).click();expect(page.locator('dialog img')).to_be_visible()
  click('撤销此笔');expect(page.get_by_text('模拟凭证',exact=True)).to_have_count(0)
  page.set_viewport_size({'width':1280,'height':900});snap('meow-desktop')
  print('PASS multi currency accounts, transfer, monthly rule, image, reversal and desktop viewport')
  # Use a leap day in an otherwise empty month for exact day filtering.
  rpc('add',kind='expense',account=account,amount='13.25',category='Food',day='2024-02-29',note='收入')
  rpc('add',kind='income',account=account,amount='110.00',category='Pay',day='2024-02-28')
  before=rpc('export',format='json')['data']
  click('更多');click('English');click('Wallets')
  page.locator('.wallet').filter(has_text='日常钱包').click()
  click('Edit filter');click('Clear filters')
  page.fill('#month','2024-02')
  page.locator('[data-a="day:2024-02-29"]').click()
  expect(page.locator('button.row')).to_have_count(1)
  expect(page.locator('button.row strong')).to_have_text('收入')
  expect(page.locator('.totals')).to_contain_text('110.00')
  click('Add');expect(page.locator('#day')).to_have_value('2024-02-29')
  fill('amount','11.99');fill('note','draft');click('Income')
  expect(page.locator('#note')).to_have_value('draft')
  expect(page.locator('#amount')).to_have_value('11.99')
  click('×');click('Stats');click('Week')
  expect(page.locator('#point')).to_have_attribute('max','6')
  click('Year');expect(page.locator('#point')).to_have_attribute('max','11')
  click('Income');expect(page.locator('.breakdown')).to_contain_text('Pay')
  page.locator('#point').press('Home')
  expect(page.locator('#reading')).to_contain_text('2024-01')
  click('More');click('Private sync')
  expect(page.locator('dialog')).to_contain_text('Unavailable')
  expect(page.locator('dialog input')).to_have_count(0)
  click('Advanced · Self-hosted sync')
  expect(page.locator('input[type=password]')).to_have_count(2)
  click('×');page.reload();click('More');click('简体中文')
  expect(page.locator('#view')).to_contain_text('本机数据')
  assert rpc('export',format='json')['data']==before
  print('PASS leap day, English, wallet, drafts, ranges, keyboard trend and private pilot, unchanged ledger')
  assert not errors,errors
  print('PASS browser account, repeated entry, budget, filter, refund, themes, JSON/CSV download + import')
  b.close()
finally:
 server.terminate();server.wait();tmp.cleanup()
