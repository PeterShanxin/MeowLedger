"""Only generated examples. Pass --xls to generate BIFF8 via optional xlwt."""
import datetime as dt, io, csv, json, pathlib, sys, zipfile
out=pathlib.Path('build/import')
out.mkdir(parents=True,exist_ok=True)
epoch=dt.datetime(2025,1,1,16,0,tzinfo=dt.timezone.utc)
t=int(epoch.timestamp()*1000)
def dump(name,parts):
 with zipfile.ZipFile(out/name,'w',compression=zipfile.ZIP_DEFLATED) as z:
  for k,v in parts.items(): z.writestr(k+'.json',json.dumps(v,ensure_ascii=False,separators=(',',':')))
books=[dict(u='book'+str(i),n='日用' if i==0 else '旅行',ct=t,ut=t,o=i,bg='opaque',c='opaque') for i in range(2)]
cats=[dict(uuid='cat'+str(i),name='分类'+str(i),order=i,createTime=t,**({'type':1} if i%5==0 else {}),**({'hideTime':t} if i==1 else {})) for i in range(89)]
def make(n,name,multi=False):
 src=[]; rows=[['类别','分类','金额','时间','账户','备注']]
 for i in range(n):
  j=i-1 if i%100==99 and i<4000 else i
  cat=cats[j%38]; ms=t+j*3600000+i
  if i%100==99: ms=t+j*3600000+i
  note='=SUM(3,4)' if j==2 else '  咖啡, "茶"\n午餐  ' if j==1 else None if j==3 else '模拟 '+str(j)
  x=dict(uuid='record-'+str(i),amount=(j%9987+101)/100,b='book'+str(i%2 if multi else 0),category=cat['uuid'],recordTime=ms,createTime=ms,updateTime=ms,remark=note)
  if (j%38)%5==0:x['type']=1
  if i<6:x['images']='https://invalid.example/synthetic/'+str(i)
  src.append(x)
  day=dt.datetime.fromtimestamp(ms/1000,dt.timezone(dt.timedelta(hours=8))).date().isoformat()
  rows.append(['收入' if 'type' in x else '支出',cat['name'],x['amount'],day,'',note or ''])
 parts=dict(source=list(reversed(src)),b=books,category=cats,fund=[],budget=[],l=[])
 dump(name+'.zip',parts)
 with open(out/(name+'.csv'),'w',encoding='utf-8-sig',newline='') as f:csv.writer(f).writerows(rows)
 if '--xls' in sys.argv:
  import xlwt,xlrd
  book=xlwt.Workbook(); sheet=book.add_sheet('明细')
  for r,row in enumerate(rows):
   for c,value in enumerate(row):sheet.write(r,c,value)
  path=str(out/(name+'-mislabelled.csv'));book.save(path)
  check=xlrd.open_workbook(path).sheet_by_index(0)
  assert all(check.row_values(i)==r for i,r in enumerate(rows))
 if name=='small':
  for k,v in [('category','unknown'),('b','bad'),('recordTime',-5),('amount',0.001),('amount',0)]:
   dump('bad-'+k+str(v)+'.zip',{**parts,'source':src[:-1]+[{**src[-1],k:v}]})
  dump('edited.zip',{**parts,'source':src[:-1]+[{**src[-1],'remark':'revised'}]})
  dump('other.zip',{**parts,'budget':[{}]})
  dump('path.zip',{**parts,'../source':[]})
make(12,'small');make(18,'later');make(4041,'full');make(16,'books',True)
for name,value in [('oversize',b' '*10000001),('badjson',b'[{"uuid":"a","uuid":"b"}]')]:
 with zipfile.ZipFile(out/(name+'.zip'),'w',compression=zipfile.ZIP_DEFLATED) as z:
  for file in ('b','category','source','fund','budget','l'):
   z.writestr(file+'.json',value if file=='source' else b'[]')
raw=bytearray((out/'small.zip').read_bytes())
raw[raw.index(b'PK\x01\x02')+16]^=1
(out/'badcrc.zip').write_bytes(raw)
with zipfile.ZipFile(out/'sample.xlsx','w') as z:z.writestr('xl/workbook.xml',b'<workbook/>')
if '--xls' in sys.argv:
 import xlwt
 (out/'short.xls').write_bytes((out/'small-mislabelled.csv').read_bytes()[:-512])
 book=xlwt.Workbook();sheet=book.add_sheet('Sheet')
 for n,h in enumerate('类别,分类,金额,时间,账户,备注'.split(',')):
  sheet.write(0,n,h)
  sheet.write(1,n,['收入','其他',xlwt.Formula('1+1'),'2024-02-29','',''][n])
 book.save(str(out/'formula.xls'))
