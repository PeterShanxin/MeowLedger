"""Meow ledger • original pocket sketches. Python stdlib only. Coordinates on 180 x 150 paper.
Run from root. Ink strokes, faint construction marks and hatching are baked once at build time.
The small control glyphs after the four scenes are unchanged from 0.2.0.
"""
from pathlib import Path
import json,re,random,math
# graphite, paper, petrol, saffron, rose, shadow, coloured pencil, edge
colors=['39343a','fff9e9','498f83','ecbd5e','df8764','473b37a2','307264','fff5d9bd']
night=['f2e7cc','1d3047','357970','d69742','e08f73','f6e6c48c','acd6bc','efecd3bd']
layers=[]
def reset(seed):
 global rng,ink,marks,hatch
 rng=random.Random(seed)
 layers.clear()
 ink=[];marks=[];hatch=[]
def block(c,d): layers.append([c,0,0,d])
def line(d): ink.append(d)
def free(d): marks.append(d)
def thin(d): hatch.append(d)
def strokes(d,w,c=0):
 if d:layers.append([-1,c,w,d])
def sweep(x,y,width,n,slant=-3,shade=7,step=4):
 # Uneven dry paper at the edge of a coloured pencil fill.
 a=[]
 for i in range(n):
  xx=x+round(i*step+rng.uniform(-1,1));yy=y+rng.randrange(-2,3)
  a.append(f'M{xx} {yy}L{xx+slant} {yy+rng.randrange(2,width)}')
 strokes(''.join(a),.94,shade)
def traces(d):
 # Follow the gesture with an uneven, lightly pressed second pass.
 for seg in re.findall('[MLQC][^MLQCZ]*',d):
  k=seg[0];v=list(map(float,seg[1:].split()))
  if k=='M':p=v;yield None;continue
  points=[p]+[v[j:j+2] for j in range(0,len(v),2)]
  length=sum(math.dist(a,b) for a,b in zip(points,points[1:]))
  n=max(2,round(length/2.25))
  for j in range(n):
   t=j/n
   a=points
   while len(a)>1:a=[[(1-t)*x+t*y for x,y in zip(b,c)] for b,c in zip(a,a[1:])]
   yield a[0]
  p=v[-2:]
def finish(weight=1.72):
 d=''.join(ink)
 rough=[];lead=[];run=0
 for q in traces(d):
  if q is None:run=0;continue
  if run==0:
   offset=rng.choice([-1,1]);run=rng.randint(4,11);k='M'
  else:k='L'
  run-=1
  x,y=q
  if run==0:continue
  rough.append('%s%d %d'%(k,round(x+rng.uniform(-1.0,.95)),round(y+offset*.86+rng.uniform(-.8,.8))))
  if run>4 and rng.random()<.14:lead.append('M%d %dL%d %d'%(round(x),round(y),round(x-.7),round(y+.4)))
 strokes(''.join(rough),1.3,5)
 strokes(d,weight*.78)
 strokes(''.join(lead),2.05)
 strokes(''.join(marks),1.18)
 strokes(''.join(hatch),.93,5)
 return layers.copy()
def scumble(rows,c):
 # Uneven short strokes on the same diagonal give texture without noise in the type area.
 a=[]
 for x,y,n in rows:
  for j in range(n):
   i=x+j*3+rng.randint(-1,1);k=y+rng.randint(-2,2)
   h=rng.choice([3,3,4,5,7])
   a.append(f'M{i} {k}L{i-h//2} {k+h}')
 strokes(''.join(a),.88,c)
def purse():
 reset(157)
 # A sparrow has just landed on the clasp. Her bill points down to the coin.
 block(2,'M49 82Q63 65 88 67Q117 64 127 91C147 122 126 132 85 130C26 134 17 116 49 82Z')
 block(1,'M50 76Q60 60 88 62Q119 60 125 83Q103 65 85 69Q60 68 50 76Z')
 # irregular short parallel strokes in the pouch
 scumble([(55,87,5),(79,84,4),(45,94,6),(69,93,3),(39,102,5),(54,107,3),(79,102,8),(110,96,4),(72,116,5),(91,110,6),(44,115,5),(104,120,4)],7)
 scumble([(36,110,4),(50,120,6),(71,124,12),(112,107,5),(110,115,3),(108,83,4)],6)
 strokes('M61 106Q74 85 94 93Q109 99 105 112Q93 126 71 115Q62 112 61 106',1.05,6)
 strokes('M70 111Q85 110 94 96M85 106Q85 95 91 93M85 106Q99 98 100 102Q94 109 85 106M78 110Q73 104 79 99L78 110',1.75,7)
 strokes('M51 81Q38 93 36 103M39 98L44 91M43 118Q49 124 65 125M68 125L76 126',1.75,7)
 strokes('M107 78Q119 93 119 99M111 79Q118 85 124 101M120 104L120 111M74 72Q65 77 63 81M82 72L80 77M93 74L96 78M43 118Q48 126 75 127',1.4,6)
 line('M47 82C59 56 99 58 113 67Q124 73 126 84M48 82C57 78 61 66 90 68Q113 67 126 85M45 83C17 111 28 133 77 131C103 130 142 135 134 103Q132 92 125 84')
 free('M57 78L49 90M65 74Q59 82 58 84M104 73Q112 81 112 86M96 75L100 82M43 80Q38 84 43 88Q49 88 47 82M122 82Q124 78 128 81L128 86')
 block(3,'M78 63C67 56 83 48 84 58L84 62L90 61C86 51 100 52 97 60L94 63Z')
 line('M78 62C67 57 80 48 84 56Q86 60 83 62M90 62C84 52 102 50 97 60L94 63')
 # crown, back, long tail and half-folded wing
 block(1,'M70 49C64 20 91 3 116 25Q125 31 136 34L158 20L149 35C133 53 113 63 96 57L84 51L76 55Z')
 block(3,'M70 44Q73 6 105 18L119 30Q99 26 86 34L78 44Z')
 block(2,'M105 32Q113 30 137 37Q136 42 111 48Q96 50 105 32Z')
 block(4,'M84 47Q87 42 94 43Q97 47 88 49Z')
 block(3,'M68 42L61 54L72 50Z')
 line('M70 45C66 25 85 8 103 16C119 19 122 36 136 33L159 19Q157 26 148 33L159 30Q146 43 132 43C123 53 104 65 84 52Q78 49 73 50M70 42L61 54L73 50M104 36C101 54 121 48 137 37Q120 37 114 31')
 free('M85 18Q84 11 77 11M86 17L88 9M91 32Q94 29 99 29M116 41Q121 42 128 39M108 52L111 51M99 57L101 62L97 64M111 55L115 62L110 62M145 33L150 29')
 strokes('M76 39Q80 45 85 37',2.2)
 scumble([(83,22,6),(79,28,3),(108,37,4)],7)
 thin('M94 27L97 23M99 27L103 24M104 27L106 25M74 37L77 32M97 51L96 54M100 52L99 55M104 53L103 56M114 33L111 37M120 35L118 38')
 # Two loose stacked coins, a bent sprig
 block(3,'M121 118Q135 112 153 118L153 125Q146 132 119 126Z')
 line('M119 120C118 114 149 112 153 118C157 123 126 125 119 120M119 121L119 126Q137 132 153 125L153 119')
 free('M126 123L126 126M130 124L130 127M143 124L143 126M148 123L148 125M36 95Q29 80 16 76M28 86Q32 79 28 72Q24 75 28 86M24 82Q19 83 13 78Q21 78 24 82M31 91Q25 86 18 89Q21 92 31 92')
 thin('M13 132Q36 130 50 132M29 135L41 134M55 134Q97 132 125 135M108 137L138 134M129 132Q144 130 163 131M147 134L153 133M60 30L54 26M57 38L49 37')
 return finish()
def entry():
 reset(42)
 # Short bill slip with a ragged edge, and a pencil almost twice the width of the bird.
 block(1,'M34 90Q68 91 99 82L143 110L76 139L65 132L58 135L36 113L25 109Z')
 line('M34 89Q27 100 27 108Q40 111 56 135L66 132L75 139Q106 123 144 111L121 89M64 90L89 85')
 free('M55 108L80 102M61 115L71 112M67 124L91 116M101 110L115 105M100 116L117 109')
 block(1,'M47 79Q59 76 67 49C76 19 111 15 123 41Q127 51 127 66C123 89 82 106 53 89L26 97Z')
 block(2,'M46 80Q69 69 71 48Q95 68 68 79Q56 83 46 80Z')
 block(3,'M74 37Q106 5 124 48C109 38 96 42 91 46Z')
 block(4,'M98 62Q96 55 105 56Q110 62 98 62Z')
 line('M121 67C132 36 108 15 86 25C64 34 70 64 52 74L19 89L37 89L27 98L56 89Q74 100 93 89M49 78Q76 89 81 59')
 block(0,'M108 51Q106 44 111 45Q116 47 113 52Q110 55 108 51Z')
 free('M94 25Q90 17 82 17M95 24L98 16M77 38L86 42M48 85L39 88M68 72L62 77M81 93L79 100L75 100')
 # Pencil held in the bill.
 block(3,'M88 92L149 37L158 47L97 102L80 106Z')
 block(4,'M147 40L157 31L166 41L155 51Z')
 line('M80 107L88 91L155 31Q161 28 166 40L98 102L80 107M89 92Q96 92 98 101M145 41L155 51M120 61L128 56L126 65')
 free('M117 69L141 49M98 88L108 79M149 38L156 45M84 100L88 104')
 block(0,'M80 107L84 99L89 104Z')
 scumble([(89,29,5),(70,62,3),(118,74,3),(137,57,3)],7)
 thin('M72 53L77 49M75 56L78 52M89 80L85 85M93 80L89 86M134 80L147 69M16 135L51 134M121 130L158 127M143 133L151 132M133 24L137 13M140 26L148 20')
 return finish(2.3)
def stairs():
 reset(75)
 # A tiny sparrow on a stack of three slim journals.
 block(2,'M17 107L126 92L156 105L157 121L53 134L18 123Z')
 block(1,'M50 119L155 106L155 119L51 132Z')
 block(3,'M36 83L143 79L154 93L150 107L43 110L27 97Z')
 block(1,'M41 96L149 95L147 105L41 108Z')
 line('M17 107L32 103M17 108L51 118L157 105Q153 114 158 120L52 134L17 123Q12 115 17 107M151 104L152 93L128 79L50 80L25 84Q20 93 26 98L40 110L151 106M24 84L40 96L152 94M42 96Q36 102 41 110M51 118Q46 129 52 134')
 free('M56 126L97 120M91 124L121 120M101 100L138 98M78 100L62 101M85 107L86 119L93 114L98 119L96 107')
 block(1,'M49 68Q48 26 84 31C111 31 104 61 122 61L154 54Q138 70 103 78Q68 87 49 68Z')
 block(3,'M50 55C52 27 88 21 100 43Q69 38 50 55Z')
 block(2,'M84 56L119 62Q88 79 84 56Z')
 line('M49 64C43 33 83 16 99 40Q107 59 123 60L153 52L144 62L148 63Q127 68 108 75C92 82 69 82 52 69M49 56L39 65L51 65M84 55Q86 78 119 62')
 block(0,'M61 54Q63 47 67 52Q69 57 63 57Z')
 free('M68 33L63 25M70 32L72 23M83 80L81 85L77 86M97 79L99 84L95 85M28 53L17 46M27 61L15 62')
 scumble([(58,43,5),(87,59,3),(52,84,9),(105,86,6),(31,112,4)],7)
 thin('M85 74L83 77M88 74L87 78M92 74L91 77M9 135L40 133M120 133L169 130M129 136L143 134')
 return finish(2.1)
def book():
 reset(19)
 # A sleeping bird on the fold of a first blank double spread, fern and bookmark.
 block(2,'M10 89L83 91L156 75L171 114L95 134L20 129Z')
 block(1,'M15 85Q62 76 86 91Q110 67 156 75L165 109Q129 107 94 129Q53 116 24 124Z')
 line('M14 85Q49 77 85 91Q110 67 155 74L165 109C139 108 110 117 94 129C72 118 52 118 24 124L14 85M85 93L94 128M16 93L9 90L20 129L69 128Q92 130 95 134Q126 122 170 114L160 83L156 84')
 block(4,'M118 115L128 136L132 130L139 132L127 112Z')
 free('M119 116L128 136L132 130L139 133L128 113M28 125L40 124M114 119Q130 114 151 112M109 124L115 122M28 95Q49 90 68 97M32 103Q42 100 57 103M38 111L66 112M100 94L117 87M104 101Q129 90 138 91')
 block(1,'M46 70C40 52 67 35 87 43C99 47 101 59 115 61L138 44Q130 73 106 77Q65 95 46 70Z')
 block(3,'M46 61Q54 34 87 43Q74 51 72 63L62 54Z')
 block(2,'M86 52C71 63 84 81 116 62Z')
 block(4,'M64 69Q62 63 70 62Q75 69 64 69Z')
 line('M46 68C41 50 64 34 85 42C97 45 102 60 115 60L138 43L132 58L137 57C118 78 94 84 69 80Q52 77 46 69M85 54C73 70 95 76 115 62M48 64L40 72L51 71')
 free('M59 42Q52 36 46 38M62 43L58 34M53 58Q56 65 63 59M90 62Q95 66 103 65M125 59L129 53M26 83Q24 61 14 51M21 67Q11 64 10 60Q17 59 21 67M23 71Q21 55 26 52Q30 60 23 71M27 80Q31 69 36 69Q36 75 27 80M90 29L98 26L93 35L101 32M108 20L118 17L112 27L122 24')
 scumble([(54,51,4),(72,46,3),(91,57,5)],7)
 thin('M69 75L66 78M74 75L72 78M76 77L75 79M28 108Q35 107 39 108M149 78L156 104M12 133L54 132M40 136L78 135M107 135L118 134M139 130L166 127M144 132L154 131')
 return finish(1.78)
scenes=[purse(),entry(),stairs(),book()]
# Stroke-based navigation and receipt symbols.
for d in [
 'M5 3 L19 3 L19 21 L15 18 L12 21 L9 18 L5 21 Z M9 8 L15 8 M9 12 L13 12',
 'M4 19 L4 13 M12 19 L12 4 M20 19 L20 9','M12 4 L12 20 M4 12 L20 12',
 'M3 8 L18 3 L18 8 M3 8 L21 8 L21 20 L3 20 Z M21 12 L15 12 L15 16 L21 16',
 'M4 12 L4.2 12 M12 12 L12.2 12 M20 12 L20.2 12',
 'M5 3 L5 9 Q8 13 11 9 L11 3 M8 3 L8 21 M18 21 L18 3 Q12 10 14 13 L18 13',
 'M5 17 L5 6 Q5 3 12 3 Q19 3 19 6 L19 17 Z M5 10 L19 10 M9 14 L9.2 14 M15 14 L15.2 14 M7 17 L6 20 M17 17 L18 20',
 'M4 7 L20 7 L21 21 L3 21 Z M8 9 Q7 2 12 2 Q17 2 16 9',
 'M12 21 L12 3 M5 10 L12 3 L19 10',
 'M3 11 L12 3 L21 11 M6 10 L6 20 L18 20 L18 10',
 'M4 8 L20 8 L15 3 M20 16 L4 16 L9 21',
 'M3 6 L21 6 L21 18 L3 18 Z M10 10 L14 12 L10 14 Z',
 'M5 20 L8 14 L18 3 L21 6 L11 17 Z M4 21 L19 21'
]:
 scenes.append([[-1,8,3.6 if len(scenes)==8 else 1.9,d]])
def ring(x,y,r):
 k=round(r*.5523,2)
 return (f'M{x} {y-r} C{x+k} {y-r} {x+r} {y-k} {x+r} {y} C{x+r} {y+k} {x+k} {y+r} {x} {y+r} '
         f'C{x-k} {y+r} {x-r} {y+k} {x-r} {y} C{x-r} {y-k} {x-k} {y-r} {x} {y-r} Z ')
def icon(d,w=1.9):
 return [[-1,8,w,re.sub(r'(\d+\.\d{3,})',lambda m:str(round(float(m[1]),2)),d)]]
# Interface symbols. Keep the order: Icons in android/Look.java names these positions.
for d in [
 ring(10.5,10.5,6.5)+'M15.5 15.5 L20.5 20.5',
 'M3.5 7 L13 7 M19 7 L20.5 7 M3.5 17 L5 17 M11 17 L20.5 17 '+ring(16,7,3)+ring(8,17,3),
 'M6 9.5 L12 15.5 L18 9.5','M9.5 6 L15.5 12 L9.5 18','M14.5 6 L8.5 12 L14.5 18',
 'M6 6 L18 18 M18 6 L6 18',
 'M9 5 L20.5 5 L20.5 19 L9 19 L3 12 Z M12 9.5 L17 14.5 M17 9.5 L12 14.5',
 'M4 6 L20 6 L20 20 L4 20 Z M4 10.5 L20 10.5 M8 3.5 L8 7 M16 3.5 L16 7',
 'M4 5 L20 5 L20 19 L4 19 Z M4 16 L9 11 L13.5 15.5 L16 13 L20 17 '+ring(15,9,1.2),
 ring(12,12,8.5)+'M12 3.5 L12 20.5 M15.5 5 L15.5 19 M18.5 7 L18.5 17',
 ring(12,12,8.5)+'M3.5 12 L20.5 12 M12 3.5 C8 8 8 16 12 20.5 C16 16 16 8 12 3.5',
 'M5 11 L5 7 L19 7 L16 4 M19 13 L19 17 L5 17 L8 20',
 'M12 4 L12 15 M7.5 10.5 L12 15 L16.5 10.5 M4 16 L4 20 L20 20 L20 16',
 'M12 15 L12 4 M7.5 8.5 L12 4 L16.5 8.5 M4 16 L4 20 L20 20 L20 16',
 ring(12,12,8.5)+'M12 7.5 L12 12 L15.5 14',
 'M7 18.5 C2.5 18.5 2.5 12.5 7 12.5 C7 6 15.5 5.5 16.5 11 C21.5 11 21.5 18.5 17 18.5 Z',
 ring(12,12,8.5)+'M12 11 L12 16 M12 8 L12.2 8',
 'M5 7 L19 7 M9 7 L9.5 4 L14.5 4 L15 7 M7 7 L8 20 L16 20 L17 7',
 'M9 5 L4.5 9.5 L9 14 M4.5 9.5 L15 9.5 C21 9.5 21 18.5 15 18.5 L10 18.5',
 'M4 12 L12 4 L20 4 L20 12 L12 20 Z M16 8 L16.2 8',
 'M5 12.5 L10 17.5 L19 7',
 'M12 20 C4 14 3 10 5 7 C7.5 4 11 5.5 12 8 C13 5.5 16.5 4 19 7 C21 10 20 14 12 20 Z',
 'M12 6 C9 4 6 4 3.5 5 L3.5 19 C6 18 9 18 12 20 C15 18 18 18 20.5 19 L20.5 5 C18 4 15 4 12 6 Z M12 6 L12 20',
 'M7 3 L17 3 L17 21 L7 21 Z M11 18 L13 18',
 'M4 10 L20 10 L20 20 L4 20 Z M12 10 L12 20 M12 10 C7 10 6 4 9.5 4 C12 4 12 8 12 10 C12 8 12 4 14.5 4 C18 4 17 10 12 10',
 'M3 13 L21 4 L15.5 20 L11.5 14 Z M11.5 14 L21 4',
 ring(6.5,11,1.5)+ring(10,6.5,1.5)+ring(14,6.5,1.5)+ring(17.5,11,1.5)+'M12 12 C8 12 6 20 10 19.5 C11.5 19 12.5 19 14 19.5 C18 20 16 12 12 12 Z',
 'M6 4 L18 4 M6 4 L6 20 M18 4 L18 20 M6 20 L18 20 M9 8 L15 8 M9 12 L15 12 M9 16 L12 16',
]:
 scenes.append(icon(d))
# Java stores path data once. Parsing is lazy and bounded to these fixed, trusted shapes.
template=Path('tests/PocketArt.template').read_text()
rows=['{'+','.join('"'+str(f)+' '+str(s)+' '+str(w)+' '+d+'"' for f,s,w,d in scene)+'}' for scene in scenes]
Path('android/PocketArt.java').write_text(template.replace('@SHAPES@',',\n'.join(rows)).replace('@DAY@',','.join('0x'+(x[6:] or 'ff')+x[:6] for x in colors)).replace('@NIGHT@',','.join('0x'+(x[6:] or 'ff')+x[:6] for x in night)))
app=Path('web/app.js')
base=app.read_text().split('// end illustrations\n')[-1]
app.write_text('// Generated by tests/illustrate.py\nconst scenes='+json.dumps(scenes[:4],separators=(',',':'))+', pigments='+json.dumps([colors,night])+';\n// end illustrations\n'+base)
