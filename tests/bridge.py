from urllib.request import Request,urlopen
from urllib.error import HTTPError
import json, pathlib, os, subprocess, tempfile, time, statistics
os.chdir(pathlib.Path(__file__).resolve().parent.parent)
def start(*args):
 return subprocess.Popen(['bash','run.sh',*args],stdin=subprocess.PIPE,stdout=subprocess.PIPE,text=True,env=env)
def mcp(p,method,**params):
 p.stdin.write(json.dumps(dict(id=1,jsonrpc='2.0',method=method,params=params))+'\n');p.stdin.flush()
 return json.loads(p.stdout.readline())
with tempfile.TemporaryDirectory() as tmp:
 env=dict(os.environ,PAW_DB=tmp+'/demo.db')
 times=[]
 for i in range(5):
  t=time.perf_counter()
  server=start()
  url,token=server.stdout.readline().strip().split('#')
  def request(op,headers=None,**args):
   h={'Authorization':'Bearer '+token,'Content-Type':'application/json'}
   if headers:h.update(headers)
   return json.load(urlopen(Request(url+'api/'+op,json.dumps(args).encode(),h)))
  month=dict(month='2026-01',currency='SGD')
  request('view',**month)
  times.append(round((time.perf_counter()-t)*1000,1))
  if i!=4:server.terminate();server.wait()
 print('process launch to first local monthly API response ms',times,'median',statistics.median(times))
 read=start('read');propose=start('propose')
 try:
  for h in [{'Authorization':''},{'Origin':'https://example.invalid'}]:
   try:request('view',h,**month);raise AssertionError()
   except HTTPError as err:assert err.code==403
  account=request('add',kind='account',amount='0',note='Demo',category='SGD')['id']
  for p,tool in [(read,'ledger_view'),(propose,'ledger_propose')]:
   assert 'result' in mcp(p,'initialize',protocolVersion='2025-06-18',capabilities={},clientInfo={'name':'test','version':'1'})
   assert [x['name'] for x in mcp(p,'tools/list')['result']['tools']]==[tool]
  assert 'error' in mcp(read,'tools/call',name='ledger_propose',arguments={})
  assert 'error' in mcp(propose,'tools/call',name='ledger_view',arguments=month)
  def call(p,name,arguments):
   return json.loads(mcp(p,'tools/call',name=name,arguments=arguments)['result']['content'][0]['text'])
  assert not call(read,'ledger_view',month)['rows']
  pid=call(propose,'ledger_propose',dict(kind='expense',account=account,category='Food',amount='2.15',day='2026-01-03'))['pending']
  assert not request('view',**month)['rows']
  assert request('pending')['items'][0]['id']==pid
  request('decide',id=pid,confirm=True,approve=True)
  v=call(read,'ledger_view',month)
  assert v['spent']=='215' and v['rows'][0]['origin']=='agent'
  print('PASS local API access controls, MCP stdio discovery, role isolation, proposal, UI API approval and audited write')
 finally:
  for p in [server,read,propose]:p.terminate();p.wait()
