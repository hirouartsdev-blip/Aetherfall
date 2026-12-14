"""Static native cape UV review. No texture rewriting or profile edits.

ArmorCapeLayer cube dimensions, UV scale and neutral transforms were read from
the installed Iron's Spells class. Minecraft ModelPart box vertex/UV ordering
is used; no GeckoLib box mirroring is applied to this vanilla cape cuboid.
Body animation, cape motion, crouching, suppression conditions and shaders
remain unverified. This optional neutral pose is a geometry/UV inspection.
"""
import argparse,json,math,zipfile,hashlib
from pathlib import Path
from io import BytesIO
import numpy as np
from PIL import Image,ImageDraw,ImageFont
from armor_catalog import CAT,JAR,TEX,paths,load
from build_preview import render

def cape_faces():
    # Native ModelPart coordinates: origin(-5,0,-1), extent(10,16,1).
    p=np.array([[-5,0,-1],[5,0,-1],[5,16,-1],[-5,16,-1],
                [-5,0,0],[5,0,0],[5,16,0],[-5,16,0]],float)
    a=math.radians(6);rx=np.array([[1,0,0],[0,math.cos(a),-math.sin(a)],[0,math.sin(a),math.cos(a)]])
    ry=np.array([[-1,0,0],[0,1,0],[0,0,-1]])
    p=(rx@ry@p.T).T;p[:,2]+=2;p[:,1]=24-p[:,1]
    # Effective texture dimensions: layer64x64 with V texture scale0.5.
    specs=[('west',[0,4,7,3],[0,1,1,17]),('north',[1,0,3,2],[1,1,11,17]),
           ('east',[5,1,2,6],[11,1,12,17]),('south',[4,5,6,7],[12,1,22,17]),
           ('down',[5,4,0,1],[1,0,11,1]),('up',[2,3,7,6],[11,1,21,0])]
    faces=[]
    for face,ids,(u0,v0,u1,v1) in specs:
        uv=[[u1,v0],[u0,v0],[u0,v1],[u1,v1]]
        faces.append({'p':p[ids].round(8).tolist(),'uv':[[u/64*96,v/32*96]for u,v in uv],
                      'bone':'cape','face':face,'layer':'cape'})
    return faces

def review(family,candidate=None,armor_candidate=None):
    paths();spec,geo,armor,faces,gb,tb=load(family)
    with zipfile.ZipFile(JAR) as z:raw=z.read(TEX+family+'_cape.png')
    original=Image.open(BytesIO(raw)).convert('RGBA');image=Image.open(candidate).convert('RGBA') if candidate else original
    if image.size!=original.size:raise ValueError(f'Candidate must retain native cape size {original.size}; no auto-fit')
    if armor_candidate:
        alt=Image.open(armor_candidate).convert('RGBA')
        if alt.size!=armor.size:raise ValueError('Armor candidate size differs')
    else:alt=armor
    quads=cape_faces();combined=faces+quads;rows=2 if candidate or armor_candidate else 1
    board=Image.new('RGB',(1600,80+525*rows),(24,32,32));draw=ImageDraw.Draw(board)
    font=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',19)
    draw.text((18,12),family+' + capa | UV nativo / pose neutra aproximada | '+('original acima / candidato abaixo'if rows==2 else'original'),font=font,fill='#e7e4cf')
    for col,(label,yaw) in enumerate([('Frente',0),('Costas 3/4',math.pi-.55),('Lateral',math.pi/2),('Costas',math.pi)]):
        draw.text((col*400+18,46),label,font=font,fill='#e7e4cf')
        board.paste(render(combined,armor,yaw,.06,(400,500),texture_layers={'cape':original}),(col*400,80))
        if rows==2:board.paste(render(combined,alt,yaw,.06,(400,500),texture_layers={'cape':image}),(col*400,605))
    stem=Path(candidate).stem if candidate else 'original';output=CAT/'reviews'/f'{family}-cape.{stem}.png';board.save(output)
    a=np.asarray(original)[:,:,3]>25;b=np.asarray(image)[:,:,3]>25
    report={'family':family,'capeTexture':TEX+family+'_cape.png','nativePngSize':original.size,
        'logicalUVSize':[64,32],'cubeOrigin':[-5,0,-1],'cubeSize':[10,16,1],
        'pose':'Tz2px, Rx6deg, Ry180deg; neutral illustrative attachment. No animation parity.',
        'quads':quads,'candidate':str(Path(candidate).resolve()) if candidate else None,
        'addedVisiblePixels':int(np.count_nonzero(~a&b)),'missingVisiblePixels':int(np.count_nonzero(a&~b)),
        'originalSha256':hashlib.sha256(raw).hexdigest(),'runtimeTest':False,
        'suppressionConditions':'Cape layer is hidden when entity has a player cape texture or Angel Wings effect, or lacks a cape-providing chest item.'}
    output.with_suffix('.json').write_text(json.dumps(report,indent=2),encoding='utf-8')
    print(json.dumps({'image':str(output),'addedVisiblePixels':report['addedVisiblePixels'],'missingVisiblePixels':report['missingVisiblePixels']}))

if __name__=='__main__':
    ap=argparse.ArgumentParser();ap.add_argument('family',choices=['pyromancer','electromancer']);ap.add_argument('--candidate');ap.add_argument('--armor-candidate');args=ap.parse_args();review(args.family,args.candidate,args.armor_candidate)
