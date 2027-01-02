"""Verify the local heading subset and original font license."""
from fontTools.ttLib import TTFont
from pathlib import Path
import string,hashlib,re
base=Path("android/assets")
src=base/'journal.ttf'
f=TTFont(src)
full=set(re.search(r'TITLES = "([^"]*)"',Path("android/Main.java").read_text())[1]+string.ascii_letters)
assert len(full)==198 and set(f.getBestCmap())==set(map(ord,full))
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
assert sha(src)=='2a65c8b61f32632bc07bb197aaebf8c5aad2436b7ecd3e4dbd36c8039cf0181e'
assert sha(base/'OFL.txt')=='538078469839b4a2e7ad22bef4ebe41681a4e53749bb2a072144024f1d6d703d'
assert 'ZCOOL KuaiLe' in f['name'].getDebugName(0)
assert 'SIL Open Font License, Version 1.1' in f['name'].getDebugName(13)
assert 'Pocket Journal Titles' == f['name'].getDebugName(1)
print('PASS local OFL and attribution, exact 198-codepoint title subset, SHA-256',sha(src))
