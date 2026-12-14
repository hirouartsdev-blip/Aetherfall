"""Inspect a candidate and render views, without changing its image bytes."""
import argparse, json, math
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw, ImageFont
from build_preview import OUT, render

def audit(path,model='pyromancer'):
    path=Path(path);candidate=Image.open(path).convert('RGBA')
    original=Image.open(OUT/(model+'.original.png')).convert('RGBA')
    # Only an in-memory display sample, never exported as a texture.
    native=candidate.resize((96,96),Image.Resampling.NEAREST)
    arr=np.asarray(native);old=np.asarray(original)
    data=json.loads((OUT/'models.json').read_text(encoding='utf-8'))[model]
    faces=data['faces'];pixels=[]
    for y,x in np.argwhere((arr[:,:,3]>25)&(old[:,:,3]==0)):
        used=[]
        for f in faces:
            us=[p[0] for p in f['uv']];vs=[p[1] for p in f['uv']]
            if min(us)<=x+.5<max(us) and min(vs)<=y+.5<max(vs):used.append([f['bone'],f['face']])
        pixels.append({'x':int(x),'y':int(y),'rgba':arr[y,x].tolist(),'usedBy':used})
    cutoff=arr[:,:,3]>25;prior=old[:,:,3]>25
    report={'path':str(path.resolve()),'model':model,'size':candidate.size,'sampledSize':[96,96],
        'sampling':'Native 96x96 unchanged' if candidate.size==(96,96) else 'Pillow nearest (in-memory analysis only, no exported texture)',
        'alphaCutoff':25,'addedPixels':pixels,
        'addedPixelCount':len(pixels),'addedPixelsInsideUV':sum(bool(p['usedBy']) for p in pixels),
        'missingPixels':int(np.count_nonzero(prior&~cutoff)),
        'alphaMaskIoU':float(np.count_nonzero(prior&cutoff)/np.count_nonzero(prior|cutoff)),
        'originalOpaqueCandidateAlphaRange':[int(arr[:,:,3][prior].min()),int(arr[:,:,3][prior].max())],
        'alphaHistogram':{int(k):int(v) for k,v in zip(*np.unique(arr[:,:,3],return_counts=True))},
        'defaultRenderPath':'PyromancerArmorItem -> GenericCustomArmorRenderer -> GeoArmorRenderer.armorCutoutNoCull' if model=='pyromancer' else 'Not separately traced for this candidate',
        'defaultShaderEvidence':r'C:\Users\Alan\curseforge\minecraft\Install\versions\1.21.1\1.21.1.jar!assets/minecraft/shaders/core/rendertype_armor_cutout_no_cull.fsh: color.a < 0.1 -> discard',
        'runtimeTest':False}
    stem=path.stem
    (OUT/(stem+'.candidate-audit.json')).write_text(json.dumps(report,indent=2),encoding='utf-8')
    views=[('Frente',0,0),('3/4',-.55,.13),('Lateral',-math.pi/2,0),('Costas',math.pi,0)]
    sheet=Image.new('RGB',(1600,1130),(24,32,32));draw=ImageDraw.Draw(sheet)
    font=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',19)
    draw.text((20,12),'Original (acima) / candidato amostrado a 96 x 96 (abaixo) — revisão offline, sem capa',font=font,fill='#e7e4cf')
    for col,(label,yaw,pitch) in enumerate(views):
        draw.text((col*400+20,48),label,font=font,fill='#e7e4cf')
        sheet.paste(render(faces,original,yaw,pitch,(400,500)),(col*400,80))
        sheet.paste(render(faces,native,yaw,pitch,(400,500)),(col*400,605))
    sheet.save(OUT/(stem+'.all-views.png'))
    print(json.dumps({**report,'addedPixels':pixels[:10],'addedPixelCount':len(pixels),'addedPixelsInsideUV':sum(bool(p['usedBy']) for p in pixels)},indent=2))

if __name__=='__main__':
    parser=argparse.ArgumentParser();parser.add_argument('candidate');parser.add_argument('--model',default='pyromancer',choices=['pyromancer','cryomancer','wizard']);args=parser.parse_args();audit(args.candidate,args.model)
