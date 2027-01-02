"""Print small contact sheets of the synthetic screens, so a run can be reviewed from its log."""
from pathlib import Path
from PIL import Image,ImageOps
import base64,io,sys
for folder in sorted(p for p in Path(sys.argv[1]).iterdir() if p.is_dir()):
    shots=sorted(folder.glob('*.png'))
    if not shots:continue
    tiles=[ImageOps.contain(Image.open(s).convert('RGB'),(432,960)) for s in shots]
    columns=min(7,len(tiles));rows=-(-len(tiles)//columns)
    w=max(t.width for t in tiles)+12;h=max(t.height for t in tiles)+12
    sheet=Image.new('RGB',(w*columns,h*rows),'#777')
    for i,t in enumerate(tiles):sheet.paste(t,(i%columns*w+6,i//columns*h+6))
    out=io.BytesIO();sheet.save(out,'WEBP',quality=62)
    data=base64.b64encode(out.getvalue()).decode()
    print('SHEET',folder.name,' '.join(s.stem for s in shots))
    for i in range(0,len(data),4000):print('DATA',folder.name,data[i:i+4000])
