"""Optional reproducible heading subset. Needs fontTools 4.61.1 only to remake the supplied TTF."""
from fontTools import subset
from fontTools.ttLib import TTFont
from pathlib import Path
import sys,hashlib,string,re
source=Path(sys.argv[1])
assert hashlib.sha256(source.read_bytes()).hexdigest()=='812a6fc1fe54b6d73a419245c32dfeba8aa33104d5be90d1cf6af082007cb71d'
text=re.search(r'TITLES = "([^"]*)"',Path("android/Main.java").read_text())[1]+string.ascii_letters
font=TTFont(source,recalcTimestamp=False)
assert font['name'].getDebugName(6)=='ZCOOLKuaiLe-Regular'
assert 'SIL Open Font License, Version 1.1' in font['name'].getDebugName(13)
assert hashlib.sha256(Path('android/assets/OFL.txt').read_bytes()).hexdigest()=='538078469839b4a2e7ad22bef4ebe41681a4e53749bb2a072144024f1d6d703d'
assert set(map(ord,text))<=set(font.getBestCmap())
o=subset.Options()
o.hinting=False
o.layout_features=[]
o.name_IDs=[0,13,14]
o.name_languages=["*"]
o.drop_tables+=['GPOS','GSUB','GDEF','BASE','DSIG']
s=subset.Subsetter(options=o)
s.populate(text=text)
s.subset(font)
assert set(font.getBestCmap())==set(map(ord,text))
for i,n in {1:'Pocket Journal Titles',2:'Regular',3:'Pocket Journal Titles 1.0',4:'Pocket Journal Titles Regular',5:'Version 1.0',6:'PocketJournalTitles-Regular'}.items():
 font['name'].setName(n,i,3,1,0x409)
font['OS/2'].usWeightClass=400
font['OS/2'].fsSelection=64
font['head'].macStyle=0
p=Path('android/assets/journal.ttf')
font.save(p)
print('Heading subset',len(set(text)),'characters',p.stat().st_size,'bytes',hashlib.sha256(p.read_bytes()).hexdigest())
