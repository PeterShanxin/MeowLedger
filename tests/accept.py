"""Second pass: disk restart, exact high aggregates, UI approval and local process RSS."""
from urllib.request import Request, urlopen
from playwright.sync_api import sync_playwright, expect
from tempfile import TemporaryDirectory
from pathlib import Path
import datetime, json, os, subprocess, time, statistics

root = Path(__file__).resolve().parent.parent
os.chdir(root)
month = datetime.date.today().isoformat()[:7]

def start():
    global base,token,proc
    proc=subprocess.Popen(['bash','run.sh'],stdout=subprocess.PIPE,text=True,env=dict(os.environ, PAW_DB=str(database)))
    base,token=proc.stdout.readline().strip().split('#')

def stop():
    proc.terminate()
    proc.wait()

def call(op,**args):
    return json.load(urlopen(Request(base+'api/'+op,json.dumps(args).encode(),{'Authorization':'Bearer '+token})))

def rss(text):
    f=Path('/proc')/str(proc.pid)/'status'
    if f.exists():
        print(text,*(line for line in f.read_text().splitlines() if line.startswith(('VmRSS','VmHWM','Threads:'))))

with TemporaryDirectory() as tmp:
    database=Path(tmp)/'only-fake.db'
    start()
    try:
        assert call('view',month=month,currency='SGD')['accounts']==[]
        assert database.stat().st_mode&0o077==0
        rss('after first empty view')
        acct=call('add',kind='account',note='QA-A',amount='0',category='SGD')['id']
        other=call('add',kind='account',note='QA-A',amount='0',category='MYR')['id']
        p=dict(kind='expense',category='Demo',account=acct,amount='0.10',day=month+'-01')
        call('add',**p)
        p['amount']='0.20'
        pending=call('propose',**p)['pending']
        assert call('view',month=month,currency='SGD')['spent']=='10'
        with sync_playwright() as pw:
            browser=pw.chromium.launch(executable_path=os.getenv('CHROME'))
            page=browser.new_page(viewport={'width':320,'height':640})
            page.goto(base+'#'+token)
            def click(name):
                page.get_by_role('button',name=name,exact=True).click(timeout=12000)
            click('设置')
            click('待审批建议')
            expect(page.locator('dialog')).to_contain_text('SGD 0.20')
            click('确认入账')
            expect(page.locator('dialog')).not_to_be_visible()
            assert call('view',month=month,currency='SGD')['spent']=='30'
            assert call('view',month=month,currency='MYR')['spent']=='0'
            assert call('history')['items'][0]['origin']=='agent'
            call('propose',**p)
            click('待审批建议')
            click('拒绝')
            expect(page.locator('dialog')).not_to_be_visible()
            assert len(call('pending')['items'])==0
            assert call('view',month=month,currency='SGD')['spent']=='30'
            for style in ('经典','妙绘','极简'):
                click(style)
                for i in range(2):
                    click('深浅切换')
                    assert page.evaluate('document.body.scrollWidth <= 320')
            browser.close()
        rss('after UI, approval and rejection')
        print('PASS 320px 6 theme states, currency-aware approval, rejection and log')
    finally:
        stop()
    start()
    try:
        assert call('view',month=month,currency='SGD')['spent']=='30'
        print('PASS disk restart, private mode',oct(database.stat().st_mode&0o777))
        template='id,kind,day,account,dest,category,amount,received,note,link\n'
        template+=''.join(f'big{i},income,{month}-01,{acct},,bench,99999999999.99,,,\n' for i in range(901))
        summary=call('import',data=template,template=True,confirm=True)
        assert summary['added']==901
        total=901*9999999999999
        output=call('view',month=month,currency='SGD')
        assert output['income']==str(total)
        assert output['totals']['SGD']==str(total-30)
        print('PASS high total exact in minor units',total,output['totals']['SGD'])
        before=call('export',format='json')['data']
        csv=call('export',format='csv')['data']
        for fmt,data in [('json',before),('csv',csv)]:
            assert call('preview',data=data)['added']==0
            assert call('import',data=data,confirm=True)['added']==0
        assert call('export',format='json')['data']==before
        rss('after repeated 905-record imports, previews and exports')
        print('PASS repeated multi-format roundtrip',database.stat().st_size,'bytes on disk')
    finally:
        stop()
