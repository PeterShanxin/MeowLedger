"""Read Android's actual light/dark palette assignments, checking the text/surface pairs used."""
from pathlib import Path
import re
def lum(rgb):
    x=[i/255 for i in bytes.fromhex(rgb)]
    return sum(y*(z/12.92 if z<=0.04045 else ((z+0.055)/1.055)**2.4) for y,z in zip((.2126,.7152,.0722),x))
def contrast(a,b):
    lo,hi=sorted([lum(a),lum(b)])
    return (hi+.05)/(lo+.05)
source=Path('android/Main.java').read_text().split('void theme() {',1)[1].split('getWindow()',1)[0]
blocks=source.split('} else')
assert len(blocks)==3
for index,block in enumerate(blocks):
    for mode in [0,1]:
        colors=dict(white='ffffff')
        for name,value in re.findall(r'^ +([a-z]+) = ([^;]+);',block,re.M):
            colors[name]=re.findall('[0-9a-f]{6}',value)[mode] if value.startswith("palette(") else colors[value]
        pairs=[(a,b) for a in ['ink','muted','accent'] for b in ['paper','bg']]+[('accent','soft')]
        if index==0:pairs.append(('white','hero'))
        ratios=[contrast(colors[a],colors[b]) for a,b in pairs]
        print(['classic','miaohui','minimal'][index],['light','dark'][mode],round(min(ratios),2),pairs[ratios.index(min(ratios))])
        assert min(ratios)>=4.5
