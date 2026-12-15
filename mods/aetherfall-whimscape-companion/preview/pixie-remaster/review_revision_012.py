"""Geometry-only comparison of complete wings and separately mapped rear clothing."""
from copy import deepcopy
import json, math
from PIL import Image,ImageDraw,ImageFont
from review_remaster import OUT,ADDON,ART,load_model,registered_faces
from original_pixie_preview import render

def main():
    model=load_model();uv=json.loads((ADDON/'model/pixie-art-uv.json').read_text());tex=Image.open(ART)
    old=json.loads((ADDON/'revisions/0.1.1/pixie-remaster.geometry.json').read_text())
    oldmodel={'textureSize':[128,64],'bones':[{**p,'pivot':p['position'],'rotation':p['rotationRadians']} for p in old['parts']]}
    olduv=json.loads((ADDON/'revisions/0.1.1/pixie-art-uv.json').read_text())
    font=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',25)
    board=Image.new('RGB',(1800,830),'#182020');d=ImageDraw.Draw(board)
    d.text((24,16),'Asas e costas · revisão 0.1.2',font=font,fill='#e7e4cf')
    for i,(label,m,mapping,yaw) in enumerate([
        ('Anterior · costas',oldmodel,olduv,math.pi),
        ('Revisada · costas',model,uv,math.pi),
        ('Revisada · frente',model,uv,-.4)]):
        d.text((i*600+24,70),label,font=font,fill='#bcc8b8')
        board.paste(render(registered_faces(m,mapping),tex,logical=mapping['sourceSize'],yaw=yaw,pitch=.05,
                          size=(600,660),units=28,center=(0,11,0)),(i*600,110))
    d.text((24,783),'Prévia fora do jogo · mesma arte e cores; corrigidos recortes, encaixe e desenho das costas.',font=font,fill='#bcc8b8')
    board.save(OUT/'wings-back-before-after-0.1.2.png')
    sheet=Image.new('RGB',(1800,800),'#182020');d=ImageDraw.Draw(sheet)
    for i,(label,angle,yaw) in enumerate([('Asas abertas',-.75,0),('Asas recolhidas',.75,0),('Por trás',.75,math.pi)]):
        m=deepcopy(model)
        for p in m['bones']:
            if p['name'] in ('leftWing','rightWing'):
                phase=max(-1,min(1,angle/.75))
                fold=.1+(.5+.5*phase)*.6
                p['rotation'][0]=0
                p['rotation'][1]=fold if p['name']=='rightWing' else -fold
        d.text((i*600+22,20),label,font=font,fill='#e7e4cf')
        sheet.paste(render(registered_faces(m,uv),tex,logical=uv['sourceSize'],yaw=yaw,pitch=.05,
                          size=(600,680),units=29,center=(0,11,0)),(i*600,70))
    d.text((24,755),'Revisão geométrica do movimento · fora do Minecraft.',font=font,fill='#bcc8b8')
    sheet.save(OUT/'wing-motion-review-0.1.2.png')
    frames=[]
    faces=registered_faces(model,uv)
    for i in range(32):
        im=render(faces,tex,logical=uv['sourceSize'],yaw=-.55-i*2*math.pi/32,pitch=.1,
                  size=(700,730),units=29,center=(0,11,0)).convert('RGB')
        ImageDraw.Draw(im).text((22,15),'Asas e costas · 0.1.2 · prévia',font=font,fill='#e7e4cf')
        frames.append(im)
    frames[0].save(OUT/'fairy-review-0.1.2.gif',save_all=True,append_images=frames[1:],duration=110,loop=0)
    print(OUT/'wings-back-before-after-0.1.2.png')

if __name__=='__main__':main()
