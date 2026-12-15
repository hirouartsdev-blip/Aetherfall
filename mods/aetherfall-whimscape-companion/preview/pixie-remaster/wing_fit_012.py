"""Read-only candidate geometry comparison; never rewrites source art or Java."""
from copy import deepcopy
import math
from PIL import Image,ImageDraw,ImageFont
from review_remaster import OUT,ART,load_model,registered_faces,mapping
from original_pixie_preview import render

def main():
    model=load_model();uv=mapping();tex=Image.open(ART)
    board=Image.new('RGB',(1800,1240),'#182020');pen=ImageDraw.Draw(board)
    font=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',20)
    for c,(width,height,angle) in enumerate([(14,20,.25),(16,22,.35),(18,22,0),(16,20,.65)]):
        m=deepcopy(model)
        for p in m['bones']:
            if p['name'] not in ('leftWing','rightWing'):continue
            left=p['name']=='leftWing';p['rotation'][2]=-angle if left else angle
            p['cubes'][0]['origin']=[-width*.25 if left else -width*.75,-height*.56,0]
            p['cubes'][0]['size']=[width,height,0]
        for r,yaw in enumerate([0,math.pi]):
            pen.text((c*450+15,r*620+10),f'{width} x {height} / {angle}',font=font,fill='#e7e4cf')
            board.paste(render(registered_faces(m,uv),tex,logical=uv['sourceSize'],yaw=yaw,pitch=.05,
                              size=(450,570),units=30,center=(0,11,0)),(c*450,r*620+45))
    board.save(OUT/'wing-fit-0.1.2.png')

if __name__=='__main__':main()
