"""Compose the four reviewed pixel-style variants; never edits textures."""
from pathlib import Path
import hashlib,json
import numpy as np
from PIL import Image,ImageDraw,ImageFont
from armor_catalog import CAT,load,render

NAMES={'electromancer':'Eletromante','archevoker':'Arqui-invocador','priest':'Sacerdote','shadowwalker':'Andarilho das Sombras'}
REVIEWED={
 'electromancer':('ff17d0c0e6819182b619fcfdc3aa1cc4ac0f7054c26d201f2f82f83e07a3ea9b','Flat blue-violet masses, angular stepped shadows and copper accents; closer to approved Pyromancer.'),
 'archevoker':('175e21848dbe4e636032f609bade31796cf6dbe339059216bc237f1961a0f802','Large violet-black flat masses and restrained gold trim; no realistic rounded drapery observed.'),
 'priest':('d51f7615f79bef73a578e977aa5be95ad3714bc7c94ade4b38b433d6d3ccb0dc','Broad cream/gold planes and blocky stepped shadows; mask volume comes from native geometry. No realistic folds observed.'),
 'shadowwalker':('2dcbf5c6c7f90d9e992937448478a2b6a8cd788ad87ce67a968d436c3a57875d','Simplified purple cloth with existing segmented straps preserved. Busy silhouette belongs to native model; no smooth realistic folds observed.')}

def main():
    project=Path(__file__).resolve().parent.parent;folder=project/'generated/armor-pixel'
    board=Image.new('RGB',(1600,1260),(24,32,32));d=ImageDraw.Draw(board)
    title=ImageFont.truetype('C:/Windows/Fonts/segoeuib.ttf',29)
    font=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',21)
    small=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',18)
    d.text((25,18),'Aetherfall · quatro armaduras refeitas em pixel art',font=title,fill='#e7e4cf')
    d.text((25,61),'Originais em cima. Novas versões embaixo.',font=small,fill='#b8c6af')
    d.text((25,132),'ORIGINAIS',font=small,fill='#b8c6af');d.text((25,677),'NOVAS VERSÕES',font=small,fill='#d2d9a8')
    review=[]
    for col,(name,label) in enumerate(NAMES.items()):
        spec,geo,original,faces,gb,tb=load(name);path=folder/(name+'-final.png');candidate=Image.open(path).convert('RGBA')
        sha=hashlib.sha256(path.read_bytes()).hexdigest()
        if sha!=REVIEWED[name][0]:raise ValueError(f'{name}: unreviewed new candidate hash; inspect before updating this assessment')
        d.text((col*400+20,97),label,font=font,fill='#e7e4cf')
        board.paste(render(faces,original,size=(400,500)),(col*400,165))
        board.paste(render(faces,candidate,size=(400,500)),(col*400,710))
        a=np.asarray(candidate);o=np.asarray(original);rgb,count=np.unique(a[:,:,:3][a[:,:,3]>25],axis=0,return_counts=True)
        review.append({'family':name,'label':label,'candidate':str(path),'sha256':sha,
            'exactSourceAlpha':bool(np.array_equal(a[:,:,3],o[:,:,3])),
            'visibleRGBCount':len(rgb),'top14ColorCoverage':float(sum(sorted(count,reverse=True)[:14])/sum(count)),
            'manualVisualAssessment':REVIEWED[name][1],'userArtApprovalRecorded':False})
    d.text((25,1227),'Prévia fora do jogo. Pontilhado entre as botas: superfícies nativas sobrepostas na pose estática.',font=small,fill='#aebea9')
    tag=hashlib.sha256(''.join(r['sha256'] for r in review).encode()).hexdigest()[:12]
    target=CAT/f'armor-pixel-first4-comparison-{tag}.png';board.save(target)
    report={'comparison':str(target),'models':review,
        'references':['generated/pyromancer-final.png','references/whim-diamond.png'],
        'visualConclusion':'New candidates use flat masses and stepped shadows comparable to approved Pyromancer, avoiding the rejected realistic cloth treatment.',
        'paletteQualification':'Literal 14-color requirement is not met: generated atlases retain many subtle RGB variations. Approved Pyromancer has779 visible RGB colors; actual Whimscape diamond reference has14. Do not claim exact14-color authoring.',
        'runtimeTest':False,'geometryChanged':False}
    target.with_suffix('.json').write_text(json.dumps(report,indent=2),encoding='utf-8')
    print(target)

if __name__=='__main__':main()
