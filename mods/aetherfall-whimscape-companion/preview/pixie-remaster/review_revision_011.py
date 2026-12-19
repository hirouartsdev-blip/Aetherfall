"""Static and moving geometry review. Source artwork is read without edits."""
from copy import deepcopy
import json, math
from PIL import Image,ImageDraw,ImageFont
from review_remaster import OUT, ADDON, ART, load_model, registered_faces
from original_pixie_preview import render

def pose(model, name):
    m=deepcopy(model); b={p['name']:p for p in m['bones']}
    if name=='walk':
        b['leftLeg']['rotation'][0]=.9;b['rightLeg']['rotation'][0]=-.9
        b['leftArm']['rotation'][0]=-.7;b['rightArm']['rotation'][0]=.7
    if name=='sit':
        b['rightLeg']['rotation']=[-1.4137167,math.pi/10,.07853982]
        b['leftLeg']['rotation']=[-1.4137167,-math.pi/10,-.07853982]
        for part in ('rightArm','leftArm'):b[part]['rotation'][0]-=math.pi/5
        for part,angle in [('leftWing',-28),('rightWing',28),('leftWing2',-8),('rightWing2',8)]:
            b[part]['rotation'][2]=math.radians(angle)
    return m

def main():
    model=load_model();uv=json.loads((ADDON/'model/pixie-art-uv.json').read_text());tex=Image.open(ART)
    f=registered_faces(model,uv);font=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',23)
    board=Image.new('RGB',(2000,770),'#182020');d=ImageDraw.Draw(board)
    d.text((24,15),'Revisão 0.1.1 · rosto, cabelo em volume e roupa articulada',font=font,fill='#e7e4cf')
    cases=[('Frente',model,0,0),('Cabelo de perfil',model,-math.pi/2,.08),
           ('Vista de baixo',model,-.25,.5),('Passo aberto',pose(model,'walk'),-.55,.12),
           ('Sentada',pose(model,'sit'),-.65,.15)]
    for i,(label,m,yaw,pitch) in enumerate(cases):
        d.text((i*400+20,64),label,font=font,fill='#bcc8b8')
        board.paste(render(registered_faces(m,uv),tex,logical=uv['sourceSize'],yaw=yaw,pitch=pitch,
                          size=(400,620),units=31,center=(0,11,0)),(i*400,105))
    d.text((24,734),'Prévia fora do jogo · poses para conferir a geometria; não é uma captura do Minecraft.',font=font,fill='#bcc8b8')
    board.save(OUT/'revision-0.1.1-poses.png')
    previous=json.loads((ADDON/'revisions/0.1.0/pixie-remaster.geometry.json').read_text())
    oldmodel={'textureSize':[128,64],'bones':[{**p,'pivot':p['position'],'rotation':p['rotationRadians']} for p in previous['parts']]}
    olduv=json.loads((ADDON/'revisions/0.1.0/pixie-art-uv.json').read_text())
    comparison=Image.new('RGB',(1500,780),'#182020');pen=ImageDraw.Draw(comparison)
    pen.text((24,16),'Antes e depois · rosto, pernas e cabelo 3D',font=font,fill='#e7e4cf')
    for i,(label,m,coords,yaw) in enumerate([('Anterior · 0.1.0',oldmodel,olduv,-.55),
                                            ('Corrigida · 0.1.1',model,uv,-.55),
                                            ('Cabelo em volume',model,uv,2.45)]):
        pen.text((i*500+22,64),label,font=font,fill='#bcc8b8')
        comparison.paste(render(registered_faces(m,coords),tex,logical=coords['sourceSize'],yaw=yaw,pitch=.12,
                                size=(500,640),units=28,center=(0,11,0)),(i*500,105))
    pen.text((24,744),'Prévia fora do jogo · cores e asas preservadas.',font=font,fill='#bcc8b8')
    comparison.save(OUT/'correction-before-after-0.1.1.png')
    frames=[]
    for i in range(32):
        frame=render(f,tex,logical=uv['sourceSize'],yaw=-.55-i*2*math.pi/32,pitch=.12,
                     size=(650,700),units=27,center=(0,11,0)).convert('RGB')
        ImageDraw.Draw(frame).text((22,15),'Cabelo 3D · prévia do modelo',font=font,fill='#e7e4cf')
        frames.append(frame)
    frames[0].save(OUT/'fairy-hair-3d-0.1.1.gif',save_all=True,append_images=frames[1:],duration=110,loop=0)
    print(OUT/'revision-0.1.1-poses.png')

if __name__=='__main__':main()
