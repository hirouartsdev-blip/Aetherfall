"""Compare existing cloth UV regions on the unchanged rear geometry."""
from copy import deepcopy
import math,json
from PIL import Image,ImageDraw,ImageFont
from review_remaster import OUT,ADDON,ART,load_model,registered_faces
from original_pixie_preview import render

def main():
    model=load_model();uv=json.loads((ADDON/'model/pixie-art-uv.json').read_text());tex=Image.open(ART)
    rects=[('Atual',[55,400,106,477]),('Sombras amplas',[82,724,224,816]),
           ('Painel lateral',[225,724,303,816]),('Sombras centrais',[154,724,303,816])]
    board=Image.new('RGB',(2000,800),'#182020');d=ImageDraw.Draw(board)
    font=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',23)
    for i,(name,rect) in enumerate(rects):
        coords=deepcopy(uv);coords['parts']['backPanel']['north']=rect
        coords['parts']['backPanel']['south']=[rect[2],rect[1],rect[0],rect[3]]
        d.text((i*500+22,20),name,font=font,fill='#e7e4cf')
        board.paste(render(registered_faces(model,coords),tex,logical=coords['sourceSize'],yaw=math.pi,pitch=0,
                          size=(500,700),units=26,center=(0,11,0)),(i*500,60))
    board.save(OUT/'back-cloth-candidates-0.1.3.png')

if __name__=='__main__':main()
