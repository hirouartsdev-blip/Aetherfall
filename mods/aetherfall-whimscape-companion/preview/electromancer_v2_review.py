"""Independent style comparison and static boot-overlap diagnostic."""
from pathlib import Path
import hashlib,json,math
from PIL import Image,ImageDraw,ImageFont
import numpy as np
from armor_catalog import CAT,load,render,render_named

def main():
    project=Path(__file__).resolve().parent.parent
    candidate=project/'generated/armor-pixel/electromancer-final.png'
    pyro=project/'generated/pyromancer-final.png'
    spec,geo,original,faces,gb,tb=load('electromancer')
    final=Image.open(candidate).convert('RGBA');approved=Image.open(pyro).convert('RGBA')
    ps,pg,pt,pf,_,_=load('pyromancer')
    sha=hashlib.sha256(candidate.read_bytes()).hexdigest()
    result=render_named('electromancer',candidate)
    board=Image.new('RGB',(1500,790),(24,32,32));d=ImageDraw.Draw(board)
    title=ImageFont.truetype('C:/Windows/Fonts/segoeuib.ttf',28)
    font=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',22)
    small=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',17)
    d.text((30,20),'Aetherfall · nova direção em pixel art',font=title,fill='#e7e4cf')
    for col,label in enumerate(['Piromante · referência aprovada','Eletromante · nova versão','Eletromante · costas']):
        d.text((col*500+24,77),label,font=font,fill='#e7e4cf')
    board.paste(render(pf,approved,size=(500,620)),(0,115))
    board.paste(render(faces,final,size=(500,620)),(500,115))
    board.paste(render(faces,final,math.pi-.3,.1,(500,620)),(1000,115))
    d.text((30,752),'Prévia dos modelos fora do jogo. Pontilhado entre as botas: sobreposição na pose estática do modelo original.',font=small,fill='#b8c6af')
    target=CAT/'electromancer-v2-pixel-comparison.png';board.save(target)

    diag=Image.new('RGB',(1200,655),(24,32,32));dd=ImageDraw.Draw(diag)
    dd.text((20,12),'Diagnóstico interno · atlas ORIGINAL · faces nativas / sem mudança de geometria em disco',font=small,fill='#e7e4cf')
    labels=['Duas botas nativas','Somente bota esquerda','Somente bota direita']
    selections=[faces,[f for f in faces if f['bone']!='armorRightBoot'],[f for f in faces if f['bone']!='armorLeftBoot']]
    for col,(label,selection) in enumerate(zip(labels,selections)):
        dd.text((col*400+20,52),label,font=font,fill='#e7e4cf')
        im=render(selection,original,size=(400,500)).crop((120,300,280,500)).resize((360,450),Image.Resampling.NEAREST)
        diag.paste(im,(col*400+20,105))
    dd.text((20,584),'Inflate 0,8 em cada bota → sobreposição x[-0,8; +0,8], com faces no mesmo plano z±2,8.',font=small,fill='#b8c6af')
    dd.text((20,616),'A disputa numérica de profundidade desta prévia não demonstra que o mesmo pontilhado aparece no Minecraft.',font=small,fill='#b8c6af')
    diag.save(CAT/'electromancer-native-boot-overlap-diagnostic.png')
    bounds={}
    for bone in ['armorLeftBoot','armorRightBoot']:
        p=np.array([p for f in faces if f['bone']==bone for p in f['p']]);bounds[bone]=[p.min(axis=0).tolist(),p.max(axis=0).tolist()]
    report={'candidate':str(candidate),'sha256':sha,'previousRejectedSha256':'601d325365c56407870dd60553e1d5204c38f2d0173e3e376f9ca0e9721d398a',
        'approvedPyromancerReference':str(pyro),'comparison':str(target),'structure':result['candidate'],
        'styleAssessment':'Much closer to approved Pyromancer and Whimscape diamond reference: flat areas, discrete stepped highlights, violet shadows, restrained copper accents. User artistic approval remains separate.',
        'bootOverlap':{'sourceBounds':bounds,'overlapX':[-.8,.8],'width':1.6,'frontPlaneZ':-2.8,'backPlaneZ':2.8,
        'explanation':'Native static boot cubes overlap with coplanar front/back surfaces. Numerical depth ties in software renderer create the stipple. Present with original atlas; not generated PNG noise.',
        'geometryChangedOnDisk':False,'gameParityProven':False},'runtimeTest':False}
    (CAT/'electromancer-v2-independent-review.json').write_text(json.dumps(report,indent=2),encoding='utf-8')
    print(json.dumps({'comparison':str(target),'review':str(CAT/'electromancer-v2-independent-review.json'),'uniqueAllViews':result['image']}))

if __name__=='__main__':main()
