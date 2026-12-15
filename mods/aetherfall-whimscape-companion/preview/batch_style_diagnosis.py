"""Compose already-renderable outfits for style diagnosis, not approval."""
from pathlib import Path
import hashlib,json
from PIL import Image,ImageDraw,ImageFont
from armor_catalog import CAT,load,render,paths

def main():
    paths();names=['electromancer','archevoker','priest','shadowwalker']
    folder=Path(__file__).resolve().parent.parent/'generated'/'armor-batch'
    board=Image.new('RGB',(1600,1190),(24,32,32));d=ImageDraw.Draw(board)
    font=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',21)
    small=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',17)
    d.text((20,15),'DIAGNÓSTICO DE ESTILO · lote rejeitado pelo usuário · não instalar',font=font,fill='#efbb97')
    d.text((20,52),'Originais instalados (acima) / candidatos rejeitados (abaixo). Alfa corrigido não valida o estilo.',font=small,fill='#dbdcc8')
    rejected=[]
    for col,name in enumerate(names):
        spec,geo,original,faces,gb,tb=load(name);path=folder/(name+'-final.png');candidate=Image.open(path).convert('RGBA')
        d.text((col*400+20,90),name.title(),font=font,fill='#e7e4cf')
        board.paste(render(faces,original,size=(400,500)),(col*400,130))
        board.paste(render(faces,candidate,size=(400,500)),(col*400,660))
        rejected.append({'family':name,'candidatePath':str(path),'sha256':hashlib.sha256(path.read_bytes()).hexdigest(),
                         'styleStatus':'rejected_by_user','reason':'Too realistic / excessive fine shading compared with Whimscape and approved first Pyromancer style',
                         'structuralOnly':'Native alpha restored; zero filled protected facial pixels. This does not approve artwork.'})
    target=CAT/'first4-style-rejected-diagnosis.png';board.save(target)
    (CAT/'first4-style-rejected-diagnosis.json').write_text(json.dumps(rejected,indent=2),encoding='utf-8')
    for f in (CAT/'reviews').glob('*.all-views.json'):
        doc=json.loads(f.read_text());c=doc.get('candidate')
        if c and any(c.get('sha256')==r['sha256'] for r in rejected):
            c['styleStatus']='rejected_by_user';c['styleReason']='Too realistic compared with target Whimscape / approved Pyromancer'
            f.write_text(json.dumps(doc,indent=2),encoding='utf-8')
    print(target)

if __name__=='__main__':main()
