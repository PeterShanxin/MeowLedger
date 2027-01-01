"""Verify the local heading subset and original font license."""
from fontTools.ttLib import TTFont
from pathlib import Path
import string,hashlib
base=Path("android/assets")
src=base/'journal.ttf'
f=TTFont(src)
full=set("妙记本月明细记一笔外观每日净支出分类资产总览我的账户每月账单本机数据新建账户从一个账户开始本月搜索原单退款每月支出变更记录设置预算"+string.ascii_letters+" ")
assert len(full)==100 and set(f.getBestCmap())==set(map(ord,full))
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
assert sha(src)=='ac233cb81abe35cda8298feff79b6b6baeb389e094ec1ceb132914ff56900d66'
assert sha(base/'OFL.txt')=='538078469839b4a2e7ad22bef4ebe41681a4e53749bb2a072144024f1d6d703d'
assert 'ZCOOL KuaiLe' in f['name'].getDebugName(0)
assert 'SIL Open Font License, Version 1.1' in f['name'].getDebugName(13)
assert 'Pocket Journal Titles' == f['name'].getDebugName(1)
print('PASS local OFL and attribution, exact 100-codepoint title subset, SHA-256',sha(src))
