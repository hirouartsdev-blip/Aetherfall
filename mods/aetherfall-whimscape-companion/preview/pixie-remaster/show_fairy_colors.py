"""Review all five generated atlases on the same Java geometry and UV mapping."""
from pathlib import Path
import hashlib, json, math
from PIL import Image, ImageDraw, ImageFont
from original_pixie_preview import model_faces, render
from review_remaster import OUT, WORK, ADDON, load_model, registered_faces

ART = WORK/'aetherfall-whimscape-companion/generated/pixie-remaster'
VARIANTS = [('Rosa', 'pink-v2-raw.png'),('Lilás','purple-raw.png'),('Azul','blue-raw.png'),
            ('Marfim','ivory-raw.png'),('Amarela','yellow-raw.png')]
font=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',26)
small=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',18)


def main():
    uv=json.loads((ADDON/'model/pixie-art-uv.json').read_text())
    model=load_model();faces=registered_faces(model,uv)
    board=Image.new('RGB',(2000,770),'#182020');draw=ImageDraw.Draw(board)
    draw.text((24,16),'Fadas magas · cinco cores · prévia fora do jogo',font=font,fill='#e7e4cf')
    report=[]
    for i,(name,file) in enumerate(VARIANTS):
        texture=Image.open(ART/file)
        draw.text((i*400+24,65),name,font=font,fill='#e7e4cf')
        shot=render(faces,texture,logical=uv['sourceSize'],size=(400,620),units=30,center=(0,11,0))
        board.paste(shot,(i*400,100));shot.save(OUT/f'fairy-color-{i}.png')
        report.append({'variant':i,'name':name,'file':str(ART/file),'sha256':hashlib.sha256((ART/file).read_bytes()).hexdigest(),'size':texture.size})
    draw.text((24,735),'Modelo humanoide reduzido ao tamanho de fada. Animações nativas mantidas; visual em jogo ainda em verificação.',font=small,fill='#bcc8b8')
    board.save(OUT/'five-remastered-fairies.png')
    native=json.loads((OUT/'original-pixie-model.json').read_text())
    native_faces=model_faces(native)
    compare=Image.new('RGB',(1500,790),'#182020');draw=ImageDraw.Draw(compare)
    draw.text((24,16),'Fada do Ice and Fire · antes e depois',font=font,fill='#e7e4cf')
    samples=[('Original',native_faces,Image.open(OUT/'original-textures/pixie_0.png'),[32,32]),
             ('Nova · rosa',faces,Image.open(ART/'pink-v2-raw.png'),uv['sourceSize']),
             ('Nova · marfim',faces,Image.open(ART/'ivory-raw.png'),uv['sourceSize'])]
    for i,(name,f,texture,size) in enumerate(samples):
        draw.text((i*500+24,66),name,font=font,fill='#e7e4cf')
        compare.paste(render(f,texture,logical=size,size=(500,640),units=35,center=(0,11,0)),(i*500,110))
    draw.text((24,755),'Mesma escala de comparação · prévia do modelo e das texturas, fora do Minecraft e sem shaders.',font=small,fill='#bcc8b8')
    compare.save(OUT/'fairy-before-after.png')
    (OUT/'art-review.json').write_text(json.dumps({'variants':report,'runtimeTest':False},indent=2),encoding='utf-8')
    print(OUT/'five-remastered-fairies.png')


if __name__=='__main__':main()
