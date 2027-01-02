"""Read Android's actual light/dark palette assignments, checking the text/surface pairs used."""
from pathlib import Path
import re
def lum(rgb):
    x=[i/255 for i in bytes.fromhex(rgb)]
    return sum(y*(z/12.92 if z<=0.04045 else ((z+0.055)/1.055)**2.4) for y,z in zip((.2126,.7152,.0722),x))
def contrast(a,b):
    lo,hi=sorted([lum(a),lum(b)])
    return (hi+.05)/(lo+.05)
theme=Path('android/Main.java').read_text().split('void theme() {',1)[1]
source,shared=theme.split('getWindow()',1)
blocks=source.split('if (skin == 0)',1)[1].split('} else')
assert len(blocks)==3
danger=re.findall('[0-9a-f]{6}',re.search(r'danger = palette\(([^)]*)\)',shared)[1])
quiet=re.search(r'heroMuted = skin == 0 \? color\("([0-9a-f]{6})"\)',shared)[1]
for index,block in enumerate(blocks):
    for mode in [0,1]:
        colors=dict(white='ffffff',danger=danger[mode],quiet=quiet)
        for name,value in re.findall(r'^ +([a-z]+) = ([^;]+);',block,re.M):
            colors[name]=re.findall('[0-9a-f]{6}',value)[mode] if value.startswith("palette(") else colors[value]
        # Body text, then text on a filled button, a selected tab and the month card.
        pairs=[(a,b) for a in ['ink','muted','accent','danger'] for b in ['paper','bg']]
        pairs+=[('accent','soft'),('ink','soft'),('muted','soft'),('danger','soft'),('paper','accent'),('paper','danger')]
        if index==0:pairs+=[('white','hero'),('quiet','hero')]
        ratios=[contrast(colors[a],colors[b]) for a,b in pairs]
        print(['classic','miaohui','minimal'][index],['light','dark'][mode],round(min(ratios),2),pairs[ratios.index(min(ratios))])
        assert min(ratios)>=4.5
