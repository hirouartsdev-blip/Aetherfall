"""Original native textures; canonical stone geometry consumed by both Minecraft and Blender."""
from pathlib import Path
from PIL import Image, ImageDraw
import json, random, math

ROOT=Path(__file__).resolve().parents[1]
ASSETS=ROOT/'src/main/resources/assets/arcane_ward'
for folder in ('textures/misc','textures/item','meshes'):(ASSETS/folder).mkdir(parents=True,exist_ok=True)
Image.new('RGBA',(2,2),'white').save(ASSETS/'textures/misc/white.png')
mote=Image.new('RGBA',(16,16));d=ImageDraw.Draw(mote)
for y in range(16):
    for x in range(16):
        distance=math.hypot((x+.5-8)/8,(y+.5-8)/8)
        alpha=round(255*max(0,1-distance)**1.5)
        d.point((x,y),fill=(255,255,255,alpha))
mote.save(ASSETS/'textures/misc/mana_mote.png')

# Original grey stone fallback. Installed Waystones is referenced without bundling its artwork.
random.seed(37)
stone=Image.new('RGBA',(64,32));d=ImageDraw.Draw(stone)
for y in range(32):
    for x in range(64):
        n=random.randrange(-9,10);d.point((x,y),fill=(75+n,77+n,86+n,255))
for y in range(0,32,8):
    d.line([(0,y),(64,y)],fill=(43,45,53,255))
    d.line([(0,y+1),(64,y+1)],fill=(103,107,117,255))
    for x in range(-8 if y%16 else 0,64,16):
        d.line([(x,y),(x,y+8)],fill=(44,47,54,255));d.line([(x+1,y+2),(x+1,y+7)],fill=(92,97,105,255))
stone.save(ASSETS/'textures/misc/stone_atlas.png')
runes=Image.new('RGBA',(16,64));d=ImageDraw.Draw(runes)
patterns=[['0011100','0010100','1110110','1000010','1011110','1010000','1110111'],['1001001','1111001','0010001','0011111','1010100','1010111','1110001'],['0001000','0011100','0110110','1100011','0110110','0011100','0001000'],['1100111','1000101','1110101','0011100','1010001','1011111','1110000']]
for k,p in enumerate(patterns):
    for y,row in enumerate(p):
        for x,c in enumerate(row):
            if c=='1':d.rectangle((1+x*2,k*16+1+y*2,2+x*2,k*16+2+y*2),fill='white')
runes.save(ASSETS/'textures/misc/runes.png')
facets=Image.new('RGBA',(16,32));d=ImageDraw.Draw(facets)
for y in range(32):
    for x in range(16):
        n=210+int(20*(x/15))+random.randrange(-12,13);d.point((x,y),fill=(n,n,n,255))
for i in range(20):
    x,y=random.randrange(14),random.randrange(30);s=random.randrange(1,3);v=random.choice([155,184,246,255]);d.rectangle((x,y,x+s,y+s),fill=(v,v,v,255))
d.line((0,0,0,31),fill='white');d.line((15,0,15,31),fill=(245,245,245,255))
facets.save(ASSETS/'textures/misc/crystal_facets.png')

boxes=[]
def box(name,f,t,side,top):boxes.append(dict(name=name,**{'from':[v/16 for v in f],'to':[v/16 for v in t]},uvSide=side,uvTop=top))
box('waystone_style_base_bottom',[0,0,0],[16,3,16],[0,8,4,9.5],[0,0,4,8])
box('waystone_style_base_middle',[1,3,1],[15,7,15],[4,7,7.5,9],[4,0,7.5,7])
box('waystone_style_base_top',[2,7,2],[14,9,14],[7.5,6,10.5,7],[7.5,0,10.5,6])
box('waystone_style_crown_bottom',[2,24,2],[14,26,14],[7.5,6,10.5,7],[7.5,0,10.5,6])
box('waystone_style_crown_middle',[1,26,1],[15,28,15],[4,9,7.5,10],[4,0,7.5,7])
box('waystone_style_crown_top',[3,28,3],[13,30,13],[10.5,5,13,6],[10.5,0,13,5])
box('waystone_style_crown_tip',[4,30,4],[12,32,12],[13,4,15,5],[13,0,15,4])
for x in (2,11.76):
    for z in (2,11.76):
        box('pillar_foot',[x-.28,9,z-.28],[x+2.52,11,z+2.52],[7.5,6,10.5,7],[7.5,0,10.5,6])
        for section in range(4):
            yy=11+section*2.75;box('rune_pillar',[x,yy,z],[x+2.24,yy+2.75,z+2.24],[10.5,6,11.15,7.7],[10.5,0,11.15,1.12])
        box('pillar_cap',[x-.25,22,z-.25],[x+2.49,24,z+2.49],[7.5,6,10.5,7],[7.5,0,10.5,6])
box('crystal_pedestal',[6.7,9,6.7],[9.3,11,9.3],[10.5,5,11.2,6],[10.5,0,11.2,1.12])
(ASSETS/'meshes/totem.json').write_text(json.dumps({
    'heightBlocks':2,'boxes':boxes,
    'crystals':[
        {'radius':.19,'bottom':.725,'lower':.87,'upper':1.13,'top':1.275,'alpha':205},
        {'radius':.085,'bottom':.835,'lower':.945,'upper':1.055,'top':1.165,'alpha':235}
    ],
    'rings':[
        {'radius':.244,'height':.925,'tilt':.095,'turnRate':.007,'rgb':0x66ADFF,'alpha':135},
        {'radius':.238,'height':1.09,'tilt':-.095,'turnRate':-.009,'rgb':0x9AD8FF,'alpha':125}
    ],
    'runes':{'count':4,'bottom':.715,'spacing':.171875,'height':.135},
    'floatAmplitude':.02
},indent=2),encoding='utf8')
print(f'Created original textures and canonical model with {len(boxes)} stone elements.')
