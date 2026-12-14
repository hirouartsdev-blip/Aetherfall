"""Build a rear-cloth comparison and the narrowly scoped verified installer."""
from pathlib import Path
import json,math
from PIL import Image,ImageDraw,ImageFont
from review_remaster import OUT,ADDON,ART,WORK,load_model,registered_faces
from original_pixie_preview import render

def main():
    model=load_model();tex=Image.open(ART)
    old=json.loads((ADDON/'revisions/0.1.2/pixie-art-uv.json').read_text())
    new=json.loads((ADDON/'model/pixie-art-uv.json').read_text())
    font=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',25)
    board=Image.new('RGB',(1800,830),'#182020');d=ImageDraw.Draw(board)
    d.text((24,16),'Costas com mais textura · sombras em blocos e costura discreta',font=font,fill='#e7e4cf')
    for i,(label,mapping,yaw) in enumerate([('Anterior · 0.1.2',old,math.pi),('Revisada · 0.1.3',new,math.pi),('Vista de lado',new,2.6)]):
        d.text((i*600+24,70),label,font=font,fill='#bcc8b8')
        board.paste(render(registered_faces(model,mapping),tex,logical=mapping['sourceSize'],yaw=yaw,pitch=.05,
                          size=(600,660),units=27,center=(0,11,0)),(i*600,110))
    d.text((24,784),'Prévia fora do jogo · tecido em pixel art, sem degradê ou dobras realistas.',font=font,fill='#bcc8b8')
    board.save(OUT/'back-cloth-before-after-0.1.3.png')
    colors=[('Rosa','pink-v2-raw.png'),('Lilás','purple-raw.png'),('Azul','blue-raw.png'),('Marfim','ivory-raw.png'),('Amarela','yellow-raw.png')]
    board=Image.new('RGB',(2000,780),'#182020');d=ImageDraw.Draw(board)
    d.text((24,16),'Costas · cinco cores · revisão 0.1.3',font=font,fill='#e7e4cf')
    for i,(name,file) in enumerate(colors):
        image=Image.open(ART.parent/file)
        d.text((i*400+24,68),name,font=font,fill='#bcc8b8')
        board.paste(render(registered_faces(model,new),image,logical=new['sourceSize'],yaw=math.pi,pitch=0,
                          size=(400,620),units=29,center=(0,11,0)),(i*400,108))
    board.save(OUT/'five-rear-colors-0.1.3.png')
    frames=[];faces=registered_faces(model,new)
    for i in range(32):
        im=render(faces,tex,logical=new['sourceSize'],yaw=-.55-i*2*math.pi/32,pitch=.1,
                  size=(700,730),units=29,center=(0,11,0)).convert('RGB')
        ImageDraw.Draw(im).text((22,15),'Tecido das costas · 0.1.3 · prévia',font=font,fill='#e7e4cf')
        frames.append(im)
    frames[0].save(OUT/'fairy-review-0.1.3.gif',save_all=True,append_images=frames[1:],duration=110,loop=0)
    installer=(ADDON/'scripts/upgrade_wings_012.py').read_text(encoding='utf-8')
    installer=installer.replace('0.1.2','0.1.3').replace('0.1.1','0.1.2')
    installer=installer.replace('0b945a8d7ea68f4052f710137f56e6967d8f5c581c736f3644dab91c8e8c61cd',
                                '60fc44d3fc0abf103ca5bfdd1924ce6036c9b5098d38e058aaf8542685da4527')
    (ADDON/'scripts/upgrade_back_013.py').write_text(installer,encoding='utf-8')
    print(OUT/'back-cloth-before-after-0.1.3.png')

if __name__=='__main__':main()
