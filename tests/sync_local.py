"""Synthetic local integration only. Run after npm ci in relay and bash run.sh build."""
import base64, concurrent.futures, hashlib, json, os, secrets, shutil, sqlite3
import subprocess, tempfile, time, urllib.request
from pathlib import Path
from contextlib import ExitStack
from playwright.sync_api import sync_playwright

root = Path(__file__).resolve().parent.parent
os.chdir(root)
shots = root / 'build/sync'
shots.mkdir(exist_ok=True, parents=True)
host = 'http://127.0.0.1:8787'

def stop(p):
    if p and p.poll() is None:
        p.terminate()
        p.wait(12)

class Server:
    def __init__(self, path):
        self.path = path
        self.proc = None
        for f in ['local.mjs','worker.mjs','private-kit.mjs']:
            shutil.copy(root/'relay'/f,path)
        (path/'node_modules').symlink_to(root/'relay/node_modules')
        subprocess.run(['node','private-kit.mjs'],cwd=path,check=True)
        self.start()
    def read(self, name):
        return (self.path/'private'/name).read_text()
    def start(self):
        self.proc = subprocess.Popen(['node','local.mjs'],cwd=self.path,stdout=subprocess.PIPE,text=True)
        assert 'ready' in self.proc.stdout.readline()
    def stop(self):
        stop(self.proc)

class Book:
    def __init__(self, server, name):
        self.server=server
        self.name=name
        self.db=server.path/(name+'.db')
        self.start()
    def start(self):
        self.proc=subprocess.Popen(['bash','run.sh'], stdout=subprocess.PIPE,text=True,
            env=dict(os.environ,PAW_DB=str(self.db)))
        self.url=self.proc.stdout.readline().strip()
        self.base,self.auth=self.url.split('#')
    def post(self,method,**args):
        request=urllib.request.Request(self.base+'api/'+method,json.dumps(args).encode(),
            {'Authorization':'Bearer '+self.auth,'Content-Type':'application/json'})
        with urllib.request.urlopen(request,timeout=45) as r:
            return json.load(r)
    def sync(self,op='run',want='checked',**extra):
        st=self.post('sync',op=op,confirm=True,**extra)
        assert st['state']==want,(st['state'],want,st['problem'])
        return st
    def pair(self,want='checked',seed=False,token=None):
        return self.sync('pair',want,endpoint=host,seed=seed,key=self.server.read('recovery'),
                         token=token or self.server.read(self.name))
    def add(self,kind='expense',**fields):
        args=dict(kind=kind,amount='10.00',account='wallet',category='测试',confirm=True,day='2026-01-01')
        args.update(fields)
        return self.post('add',**args)
    def account(self):
        self.add('account',id='wallet',category='SGD',note='模拟钱包',account='')
    def records(self):
        return json.loads(self.post('export',format='json')['data'])['records']
    def stop(self):
        stop(self.proc)

def ui(a,b,server):
    with sync_playwright() as pw:
        browser=pw.chromium.launch()
        page=browser.new_page(viewport={'width':360,'height':740},device_scale_factor=2,locale='zh-CN')
        page.set_default_timeout(18000)
        page.on('dialog',lambda d:d.accept())
        page.goto(a.url)
        def click(name): page.get_by_role('button',name=name,exact=True).click()
        def capture(stage,wait):
            page.locator('#sheet').get_by_text(wait,exact=False).first.wait_for()
            page.evaluate('document.fonts.ready')
            assert page.evaluate('document.documentElement.scrollWidth<=innerWidth')
            assert page.locator('input[type=password]').evaluate_all('xs=>xs.every(x=>x.value==="")')
            page.screenshot(path=shots/(stage+str(i)+'.png'))
        def all_themes(stage,wait):
            nonlocal i
            for i,skin in enumerate(['经典','妙绘','极简']):
                click(skin)
                click('私人同步')
                capture(stage,wait)
                click('×')
        click('设置')
        for i,skin in enumerate(['经典','妙绘','极简']):
            click(skin)
            click('私人同步')
            capture('off','未启用')
            assert page.locator('#endpoint,input[type=password]').count()==0
            page.get_by_text('暂未开放').wait_for()
            click('高级 · 自建服务')
            capture('pair','恢复密钥')
            if i!=2: click('×')
        def fill(token):
            page.fill('#endpoint',host)
            page.fill('#token',token)
            page.fill('#key',server.read('recovery'))
            click('确认配对并同步')
        fill(secrets.token_hex(32))
        capture('denied','授权失败')
        click('×')
        all_themes('denied','授权失败')
        click('私人同步')
        click('高级 · 自建服务')
        fill(server.read('first'))
        capture('checked','上次核对完成')
        click('×')
        all_themes('checked','上次核对完成')
        b.pair()
        assert a.records()==b.records()
        server.stop()
        a.add('refund',amount='7',link='meal')
        click('私人同步')
        click('立即同步')
        capture('offline','连接中断')
        click('×')
        all_themes('offline','连接中断')
        server.start()
        b.add('refund',amount='6',link='meal')
        b.sync()
        click('私人同步')
        click('立即同步')
        capture('conflict','冲突暂停')
        click('×')
        all_themes('conflict','冲突暂停')
        b.sync(want='conflict')
        assert len(a.records())==len(b.records())==3 and a.records()[-1]!=b.records()[-1]
        click('私人同步')
        click('关闭同步')
        capture('disabled','未启用')
        click('×')
        all_themes('disabled','未启用')
        page.set_viewport_size({'width':320,'height':480})
        click('私人同步')
        click('高级 · 自建服务')
        capture('narrow','恢复密钥')
        browser.close()
        print('PASS real Web pair, denied, offline, retry, conflict on both, disable, 3 themes',flush=True)

def scenario(test):
    with tempfile.TemporaryDirectory() as tmp, ExitStack() as stack:
        relay=Server(Path(tmp))
        stack.callback(relay.stop)
        if test=='protocol':
            cp=str(root/'build/classes')+os.pathsep+str(root/'.tools/*')
            subprocess.run(['java','-cp',cp,'paw.SyncTest'],cwd=tmp,check=True)
            return
        a,b=[Book(relay,k) for k in ['first','second']]
        stack.callback(a.stop)
        stack.callback(b.stop)
        a.account()
        a.add(id='meal',note='SyntheticNote42')
        if test=='UI':
            ui(a,b,relay)
            return
        if test=='rule':
            a.add('rule',id='rule')
        a.pair(seed=True)
        if test=='recovery':
            b.account()
            b.pair(want='existing',seed=True)
            assert len(b.records())==1
            assert b.sync('pair','denied',endpoint=host,key=secrets.token_hex(32),
                          token=relay.read('second'))['enabled']==False
            print('PASS refuses occupied local/remote join, missing recovery key')
            return
        b.pair()
        if test=='quota':
            relay.stop()
            # Reduce the fixture quota only. Real accounting and error handling are unchanged.
            script=relay.path/'worker.mjs'
            script.write_text(script.read_text().replace("40*1024*1024","100"))
            relay.start()
            a.add()
            assert a.sync(want='full')['pending']==1
            assert len(b.records())==2
            print('PASS reduced storage limit, local queue retained')
            return
        if test=='same':
            a.add(id="same")
            backup=a.post("export",format="json")["data"]
            assert b.post("import",data=backup,confirm=True)["added"]==1
            a.sync()
            assert b.sync()["pending"]==0
            assert a.records()==b.records()
            b.sync("off","off")
            b.add("income")
            assert b.sync("status","off")["pending"]==1
            b.pair()
            a.sync()
            assert a.records()==b.records()
            print('PASS same backup on two devices, disable, offline write, re-enable')
            return
        if test=='race':
            a.add('account',account='',category='MYR',id='my',note='马币')
            a.add('transfer',dest='my',received='31.08')
            a.add(note='image',pic='data:image/png;base64,'+base64.b64encode(
                b'\x89PNG'+b'X'*511996).decode())
            b.add('income',amount='0.01',note='B')
            with concurrent.futures.ThreadPoolExecutor(2) as pool:
                list(pool.map(lambda book:book.sync(),[a,b]))
            a.sync()
            b.sync()
            assert sorted(a.records(),key=lambda r:r['id'])==sorted(b.records(),key=lambda r:r['id'])
            assert len(a.records())==6
            a.stop()
            a.start()
            a.sync('status','locked')
            a.pair()
            relay.stop()
            bindings=json.loads(relay.read('bindings'))
            bindings['DEVICES']=bindings['DEVICES'].split(',')[0]
            (relay.path/'private/bindings').write_text(json.dumps(bindings))
            for file in (relay.path/'private/state').rglob('*'):
                if file.is_file():
                    raw=file.read_bytes()
                    for value in ['SyntheticNote42',relay.read('recovery'),relay.read('first')]:
                        assert value.encode() not in raw
            relay.start()
            b.sync(want='denied')
            a.sync()
            print('PASS simultaneous writes, 500 KiB payload, FX, restart, revocation and private storage')
            return
        if test=='duplicate':
            for x in [a,b]: x.add('account',account='',category='CNY',note='同名')
        elif test=='void':
            a.add('void',amount='0',link='meal',account='',category='')
            b.add('refund',amount='3',link='meal')
        elif test=='rule':
            for x in [a,b]: x.add(link='rule')
        elif test=='rename':
            a.add('rename',amount='0',category='',note='Everyday')
            a.sync(); b.sync()
            for book in [a,b]:
                view=book.post('view',month='2026-01',currency='SGD')
                assert view['accounts'][0]['id']=='wallet' and view['accounts'][0]['note']=='Everyday'
                assert view['spent']=='1000' and len(view['rows'])==1
            for book,name in [(a,'Cash'),(b,'Daily')]: book.add('rename',amount='0',category='',note=name)
        elif test=='budget':
            for x,n in [(a,'80'),(b,'90')]: x.add('budget',amount=n,account='',category='SGD')
        a.sync()
        st=b.sync(want='conflict')
        assert st['pending']==1 and st['problem']
        assert a.sync(want='conflict')['problem']
        # A replacement device may still retrieve the canonical prefix after a stop.
        recovery=Book(relay,'rescue')
        stack.callback(recovery.stop)
        recovery.pair(want='conflict',token=relay.read('first'))
        assert recovery.records()==a.records()
        print('PASS conflict',test,st['problem'],flush=True)

if __name__=='__main__':
    for name in ['protocol','UI','race','quota','same','recovery','void','rule','budget','duplicate','rename']:
        scenario(name)
