"""Offline model review, applying unedited textures to installed Tabula quads."""
import importlib.util
import io
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw, ImageFont

ROOT=Path(__file__).resolve().parent.parent
spec=importlib.util.spec_from_file_location('dragon_audit',ROOT/'audit/dragon_audit.py')
dragon=importlib.util.module_from_spec(spec);spec.loader.exec_module(dragon)
spec=importlib.util.spec_from_file_location('armor_render_api',ROOT/'preview/build_preview.py')
api=importlib.util.module_from_spec(spec);spec.loader.exec_module(api)
api.mannequin=lambda:[]
original=Image.open(io.BytesIO(dragon.z.read(dragon.texture_root+'red_3.png'))).convert('RGBA')
candidate=Image.open(ROOT/'generated/firedragon-stage3-candidate.png').convert('RGBA')
font=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',24)
small=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',18)
board=Image.new('RGB',(1400,1460),(24,32,32)); pen=ImageDraw.Draw(board)
pen.text((24,14),'Fire Dragon stage 3 | installed mesh | static offline UV review',font=font,fill='#e7e4cf')
pen.text((24,52),'Source textures are unedited. Two-sided nearest sampling, alpha > 25. No eyes/male overlay, shaders, or live animation.',font=small,fill='#bfc9b6')
for row,(pose,yaw,pitch) in enumerate([('ground',-0.85,0.35),('flight3',-0.45,0.90)]):
    model,_=dragon.model(pose); quads=dragon.quads(model['cubes'])
    positions=np.array([p for q in quads for p in q['positions']])*[1,-1,-1]
    lo=positions.min(axis=0); hi=positions.max(axis=0); center=(lo+hi)/2
    fit=39/max(hi-lo)
    faces=[]
    for q in quads:
        pts=(np.array(q['positions'])*[1,-1,-1]-center)*fit+[0,20,0]
        faces.append({'p':pts.tolist(),'uv':(np.array(q['uv_top_origin'])*96).tolist(),'bone':q['part'],'face':q['face']})
    for col,(label,tex) in enumerate([('Original instalado',original),('Candidato V2 — WIP',candidate)]):
        render=api.render(faces,tex,yaw=yaw,pitch=pitch,size=(700,640),zoom=1)
        render.save(ROOT/'audit'/f'dragon-{pose}-{col}.render.png')
        y=100+row*680
        board.paste(render,(col*700,y+36))
        pen.text((col*700+25,y),f'{pose}: {label}',font=font,fill='#e7e4cf')
board.save(ROOT/'audit/dragon-model-comparison.png')
print(ROOT/'audit/dragon-model-comparison.png')
