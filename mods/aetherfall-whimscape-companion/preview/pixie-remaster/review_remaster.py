"""Render generated art on model through explicit UV registration, no raster edits."""
from pathlib import Path
import json, math, hashlib
from PIL import Image, ImageDraw, ImageFont
from original_pixie_preview import model_faces, render

OUT = Path(__file__).resolve().parent
WORK = OUT.parents[2]
ADDON = WORK / 'aetherfall-fairy-remaster'
ART = WORK / 'aetherfall-whimscape-companion/generated/pixie-remaster/pink-v2-raw.png'
UV_PATH = ADDON / 'model/pixie-art-uv.json'


def all_faces(front, side=None, top=None, bottom=None, back=None):
    return {'north':front, 'south':back or front, 'east':side or front,
            'west':side or front, 'top':top or front, 'bottom':bottom or top or front}


def mapping():
    m = {}
    m['head'] = all_faces([138,111,261,222], [0,111,110,222],
                          [112,1,221,109], [183,189,204,205], [112,1,221,109])
    m['body'] = all_faces([111,387,223,553], [55,400,81,477],
                          [60,335,111,385], [116,490,165,508], [1650,800,1651,801])
    m['backPanel'] = all_faces([154,724,303,816])
    m['backBelt'] = all_faces([116,490,165,508])
    m['backSeam'] = all_faces([155,742,173,806])
    m['backCollar'] = all_faces([434,500,478,514])
    for name in ('backPanel','backBelt','backSeam','backCollar'):
        x0,y0,x1,y1=m[name]['north']
        m[name]['south']=[x1,y0,x0,y1]
    for name in ('beltLeft','beltRight'):
        m[name] = all_faces([116,490,165,508])
        m[name]['west']=[165,490,116,508]
    m['hairCap'] = all_faces([112,15,280,50], [112,15,221,50],
                             [112,1,280,109], [112,15,280,50])
    m['hairBack'] = all_faces([112,1,280,109])
    m['hairBackTip'] = all_faces([112,60,280,109])
    for name in ('hairLeft','hairRight','hairLeftTip','hairRightTip'):
        m[name] = all_faces([112,1,157,109], [112,1,221,109], [112,1,157,35])
    m['fringeLeft'] = all_faces([112,15,180,50], top=[112,15,180,35])
    m['fringeRight'] = all_faces([180,15,265,55], top=[180,15,265,35])
    for name in ('leftArm','rightArm'):
        m[name] = all_faces([431,389,481,550], top=[435,390,480,438], bottom=[435,528,480,550])
    for name in ('leftLeg','rightLeg'):
        m[name] = all_faces([787,462,839,566], [735,462,780,566],
                            [788,333,839,382], [790,540,838,566], [892,462,935,566])
    for name in ('robeRight','robeLeft'):
        m[name] = all_faces([82,724,150,850], [1,724,79,850],
                            [83,666,154,718], [1650,800,1651,801], [82,724,150,850])
    for name in ('leftWing','rightWing'):
        m[name] = all_faces([1337,10,1131,437])
        m[name]['south'] = [1131,10,1337,437]
    return {'sourceSize':[1774,887], 'sourceSha256':hashlib.sha256(ART.read_bytes()).hexdigest(),
            'rectangleConvention':'[left,top,right,bottom] source pixels; preserve native face orientation', 'parts':m}


def load_model():
    src=json.loads((ADDON/'model/pixie-remaster.geometry.json').read_text())
    bones=[]
    for p in src['parts']:
        bones.append({**p,'pivot':p['position'],'rotation':p['rotationRadians']})
    return {'textureSize':[128,64], 'bones':bones}


def registered_faces(model, uv):
    faces=model_faces(model)
    for f in faces:
        box=uv['parts'].get(f['bone'],{}).get(f['face'])
        if box is None:continue
        old=f['uv'];x0=min(p[0] for p in old);x1=max(p[0] for p in old)
        y0=min(p[1] for p in old);y1=max(p[1] for p in old)
        if x0==x1 or y0==y1:continue
        f['uv']=[[box[0]+(u-x0)/(x1-x0)*(box[2]-box[0]),
                  box[1]+(v-y0)/(y1-y0)*(box[3]-box[1])] for u,v in old]
    return faces


def main():
    uv=mapping();UV_PATH.write_text(json.dumps(uv,indent=2),encoding='utf-8')
    model=load_model();tex=Image.open(ART);faces=registered_faces(model,uv)
    board=Image.new('RGB',(1600,780),'#182020');draw=ImageDraw.Draw(board)
    font=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',24)
    draw.text((24,16),'Fada maga · tecido das costas em pixel art · versão 0.1.3',font=font,fill='#e7e4cf')
    for i,(label,yaw,pitch) in enumerate([('Frente',0,0),('3/4',-.55,.12),('Costas',math.pi,0)]):
        draw.text((i*533+22,60),label,font=font,fill='#bcc8b8')
        board.paste(render(faces,tex,logical=uv['sourceSize'],yaw=yaw,pitch=pitch,
                          size=(533,650),units=23,center=(0,11,0)),(i*533,95))
    board.save(OUT/'remaster-uv-review.png')
    print(OUT/'remaster-uv-review.png')


if __name__=='__main__':main()
