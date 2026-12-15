"""Mechanical native export, authorized alpha restoration, and offline review.

ImageGen is the only artwork source. No color edits, quantization, registration,
or atlas relayout are performed here. This script never writes to a game profile.
"""
from pathlib import Path
import sys, json, math, shutil, hashlib
import numpy as np
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
sys.path[:0] = [str(ROOT), str(ROOT / 'preview')]
from restore_texture_alpha import restore
from armor_catalog import load, audit, render

GEN = ROOT / 'generated' / 'accessories-pixel'
REV = ROOT / 'preview' / 'accessories-pixel'
AUD = ROOT / 'audit' / 'accessories-pixel'
SOURCES = {
    'paladin_chestplate':'exec-a5e7d9b2-10d1-44c2-96ad-c194a19ea43e.png',
    'boots_of_speed':'exec-72409904-35be-44f8-93af-41b2cc310fd2.png',
    'infernal_sorcerer':'exec-ffe101d9-1cd7-49ba-9b53-0e5812507a3a.png',
    'tarnished':'exec-5976252e-1631-4b36-b15a-31ae1f52541d.png',
    'gold_crown':'exec-4e0f7076-dfef-4580-afc5-83a56646bc45.png',
}
CACHE = Path('C:/Users/Alan/.codex/generated_images/01a165d2-9f96-7593-b01f-21d3e43659b2')

def bbox(mask):
    pts=np.argwhere(mask)
    return [int(pts[:,1].min()),int(pts[:,0].min()),int(pts[:,1].max()+1),int(pts[:,0].max()+1)] if len(pts) else None

def shifted(mask, dx, dy):
    output=np.zeros_like(mask)
    h,w=mask.shape
    x0,x1=max(0,-dx),min(w,w-dx);y0,y1=max(0,-dy),min(h,h-dy)
    output[y0+dy:y1+dy,x0+dx:x1+dx]=mask[y0:y1,x0:x1]
    return output

def alignment(prior,after):
    scores=[]
    for dy in range(-3,4):
        for dx in range(-3,4):
            m=shifted(after,dx,dy)
            scores.append({'dx':dx,'dy':dy,'iou':float(np.sum(prior&m)/np.sum(prior|m))})
    return sorted(scores,key=lambda s:(-s['iou'],abs(s['dx'])+abs(s['dy'])))[:5]

def main():
    for d in [GEN,REV,AUD]:d.mkdir(parents=True,exist_ok=True)
    font=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',20)
    small=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',16)
    reports=[]
    contact=Image.new('RGB',(1800,650),(24,32,32));cd=ImageDraw.Draw(contact)
    cd.text((20,14),'Acessórios | original acima / arte nova abaixo | prévia offline',font=font,fill='#e7e4cf')
    for index,(name,filename) in enumerate(SOURCES.items()):
        raw=GEN/(name+'-raw.png');native=GEN/(name+'-native.png');final=GEN/(name+'-final.png')
        original=ROOT/'references'/'irons-armor'/(name+'.png')
        if not raw.exists():shutil.copy2(CACHE/filename,raw)
        spec,geo,tex,faces,gb,tb=load(name)
        with Image.open(raw) as im:
            rawsize=im.size
            if not native.exists():im.convert('RGBA').resize(tex.size,Image.Resampling.NEAREST).save(native)
        receipt_path=AUD/(name+'.alpha-restoration.json')
        if not final.exists():
            receipt=restore(original,native,final)
            receipt_path.write_text(json.dumps(receipt,indent=2),encoding='utf8')
        else:receipt=json.loads(receipt_path.read_text(encoding='utf8'))
        art=Image.open(final).convert('RGBA');candidate=Image.open(native).convert('RGBA')
        p=np.asarray(tex);c=np.asarray(candidate);f=np.asarray(art)
        prior=p[:,:,3]>25;before=c[:,:,3]>25;after=f[:,:,3]>25
        report=audit(name,geo,tex,faces,gb,tb)
        report['generation']={'tool':'built-in image_gen.imagegen','sourceOutput':str(CACHE/filename),'raw':str(raw),'rawSize':rawsize,'native':str(native),'final':str(final),'resampling':'nearest, complete canvas; no crop/shift','artworkColorEdits':False}
        report['nativeBeforeRestore']={'sourceVisible':int(prior.sum()),'missingVisible':int(np.sum(prior&~before)),'addedVisible':int(np.sum(~prior&before)),'sourceBoundsXYXY':bbox(prior),'candidateBoundsXYXY':bbox(before),'bestIntegerAlphaOffsets':alignment(prior,before)}
        report['finalValidation']={'nativeDimensionsEqual':tex.size==art.size,'alphaExact':bool(np.array_equal(p[:,:,3],f[:,:,3])),'missingVisible':int(np.sum(prior&~after)),'addedVisible':int(np.sum(~prior&after)),'changedVisibleRgbPixels':int(np.sum(prior&np.any(p[:,:,:3]!=f[:,:,:3],axis=2))),'visibleUniqueRgbColors':int(len(np.unique(f[:,:,:3][prior],axis=0))),'sourceRgbFallbackPixels':receipt['source_rgb_fallback_pixels'],'sha256':hashlib.sha256(final.read_bytes()).hexdigest(),'runtimeTested':False,'artReview':'pending visual review; metrics alone do not establish style fidelity or UV registration'}
        (AUD/(name+'.review.json')).write_text(json.dumps(report,indent=2),encoding='utf8')
        reports.append(report)
        board=Image.new('RGB',(1600,1140),(24,32,32));bd=ImageDraw.Draw(board)
        bd.text((22,10),name+' | original acima / arte nova abaixo | revisão offline',font=font,fill='#e7e4cf')
        for i,(label,yaw,pitch) in enumerate([('Frente',0,0),('3/4',-.55,.13),('Lateral',-math.pi/2,0),('Costas',math.pi,0)]):
            bd.text((i*400+20,45),label,font=font,fill='#e7e4cf')
            board.paste(render(faces,tex,yaw,pitch,(400,500)),(i*400,80))
            board.paste(render(faces,art,yaw,pitch,(400,500)),(i*400,605))
        board.save(REV/(name+'.all-views.png'))
        atlas=Image.new('RGB',(1566,840),(35,43,43));ad=ImageDraw.Draw(atlas)
        ad.text((20,12),name+' | atlas original (esquerda) / novo (direita) | pixels nativos ampliados',font=font,fill='#eee4cf')
        for i,im in enumerate([tex,art]):
            native_up=im.resize((768,768),Image.Resampling.NEAREST)
            atlas.paste(native_up,(10+i*778,58),native_up)
        atlas.save(REV/(name+'.atlases.png'))
        cd.text((index*360+12,45),name,font=small,fill='#e7e4cf')
        contact.paste(render(faces,tex,size=(360,275)),(index*360,75))
        contact.paste(render(faces,art,size=(360,275)),(index*360,365))
        print(name,json.dumps(report['nativeBeforeRestore']),json.dumps(report['finalValidation']))
    contact.save(REV/'all-accessories-original-new.png')
    (AUD/'all-accessories.review.json').write_text(json.dumps(reports,indent=2),encoding='utf8')

if __name__=='__main__':main()
