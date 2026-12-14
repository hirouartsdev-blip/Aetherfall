"""All-family static armor inspection. Read-only profile access.

Examples:
  python armor_catalog.py build
  python armor_catalog.py render archevoker --candidate ../generated/example.png

Every output is under preview/catalog/. No raster source asset is edited.
Source atlas positions are normalized into the existing renderer's 96-unit
coordinate space, independent of model-declared and actual PNG dimensions.
"""
from pathlib import Path
from io import BytesIO
from collections import deque
import argparse, base64, copy, hashlib, json, math, re, zipfile
import numpy as np
from PIL import Image, ImageDraw, ImageFont
from build_preview import OUT, JAR, bake, render, mannequin

CAT=OUT/'catalog'
GEO='assets/irons_spellbooks/geo/'
TEX='assets/irons_spellbooks/textures/models/armor/'

# Direct paths are verified by the matching installed model classes. Extra
# runtime mappings are supplied after the parallel installed-JAR inventory.
SPECS={name:{'model':name+'_armor.geo.json','texture':name+'.png'} for name in [
    'archevoker','cryomancer','cultist','electromancer','netherite','plagued',
    'priest','pyromancer','shadowwalker','tarnished','wandering_magician','wizard']}
SPECS.update({
    'wizard_hat':{'model':'wizard_armor_hat.geo.json','texture':'wizard.png'},
    'infernal_sorcerer':{'model':'infernal_sorcerer.geo.json','texture':'infernal_sorcerer.png'},
    'boots_of_speed':{'model':'boots_of_speed.geo.json','texture':'boots_of_speed.png'},
    'paladin_chestplate':{'model':'paladin_chestplate.geo.json','texture':'paladin_chestplate.png'},
    'gold_crown':{'model':'tarnished_armor.geo.json','texture':'gold_crown.png'},
    'pumpkin':{'model':'pumpkin_armor.geo.json','texture':'pumpkin.png'},
})
for name in ['tarnished','gold_crown','wizard_hat']:SPECS[name]['activeRoots']=['armorHead']
for name in ['infernal_sorcerer','paladin_chestplate']:SPECS[name]['activeRoots']=['armorBody','armorRightArm','armorLeftArm']
SPECS['boots_of_speed']['activeRoots']=['armorRightBoot','armorLeftBoot']
SPECS['wizard']['defaultDye']=[184,229,243]
SPECS['wizard_hat']['defaultDye']=[184,229,243]
SPECS['netherite']['defaultDye']=[140,65,65]
SPECS['pyromancer']['cape']='pyromancer_cape.png'
SPECS['electromancer']['cape']='electromancer_cape.png'
ALIASES={'netherite_mage':'netherite','speed_boots':'boots_of_speed',
         'infernal_sorcerer_chestplate':'infernal_sorcerer','tarnished_helmet':'tarnished'}

def paths():
    CAT.mkdir(exist_ok=True)
    for name in ['models','textures','renders','reviews','audit']:(CAT/name).mkdir(exist_ok=True)

def load(name,dye=None):
    name=ALIASES.get(name,name)
    spec=SPECS[name]
    with zipfile.ZipFile(JAR) as z:
        gb=z.read(GEO+spec['model']);tb=z.read(TEX+spec['texture'])
    geo=json.loads(gb)['minecraft:geometry'][0];texture=Image.open(BytesIO(tb)).convert('RGBA')
    w,h=geo['description']['texture_width'],geo['description']['texture_height'];faces=bake(geo)
    dye=dye or spec.get('defaultDye')
    if spec.get('activeRoots'):
        bones={b['name']:b for b in geo['bones']}
        def visible(bone):
            while bone:
                if bone in spec['activeRoots']:return True
                bone=bones.get(bone,{}).get('parent')
            return False
        faces=[f for f in faces if visible(f['bone'])]
    for f in faces:
        f['uv']=[[u*96/w,v*96/h] for u,v in f['uv']]
        if dye and f['bone'].startswith('dye'):f['tint']=list(dye)
    return spec,geo,texture,faces,gb,tb

def components(mask,x0,y0):
    seen=np.zeros(mask.shape,bool);result=[]
    for y,x in np.argwhere(mask):
        if seen[y,x]:continue
        q=deque([(int(y),int(x))]);seen[y,x]=True;points=[]
        while q:
            py,px=q.popleft();points.append((py,px))
            for dy,dx in [(0,1),(0,-1),(1,0),(-1,0)]:
                yy,xx=py+dy,px+dx
                if 0<=yy<mask.shape[0] and 0<=xx<mask.shape[1] and mask[yy,xx] and not seen[yy,xx]:
                    seen[yy,xx]=True;q.append((yy,xx))
        ys,xs=zip(*points);result.append({'boundsXYXY':[min(xs)+x0,min(ys)+y0,max(xs)+x0+1,max(ys)+y0+1],
            'pixelCount':len(points),'pixelsXY':[[px+x0,py+y0] for py,px in points]})
    return result

def protection(geo,texture,faces):
    """Transparent texels on front-of-head quads are protected, not their bbox."""
    a=np.asarray(texture)[:,:,3];tw,th=texture.size
    byname={b['name']:b for b in geo['bones']}
    def headbone(name):
        while name:
            if name in ('bipedHead','armorHead','altArmorHood','armorBodyHeadLayer'):return True
            # Priest's GEO chains body/limb roots below bipedHead. Those are
            # equipment roots, not facial regions despite that ancestry.
            if name.startswith('biped') or name in ('armorBody','armorRightArm','armorLeftArm'):return False
            name=byname.get(name,{}).get('parent')
        return False
    entries=[];allpixels=set()
    for i,f in enumerate(faces):
        p=np.array(f['p'])
        if not headbone(f['bone']) or f['face']!='north':continue
        if p[:,1].max()<=24 or p[:,1].min()>=32 or p[:,0].max()<=-4 or p[:,0].min()>=4 or p[:,2].min()>0:continue
        uv=np.array(f['uv']);x0=max(0,int(math.floor(uv[:,0].min()*tw/96)));x1=min(tw,int(math.ceil(uv[:,0].max()*tw/96)))
        y0=max(0,int(math.floor(uv[:,1].min()*th/96)));y1=min(th,int(math.ceil(uv[:,1].max()*th/96)))
        if x0>=x1 or y0>=y1:continue
        comp=components(a[y0:y1,x0:x1]<=25,x0,y0)
        for c in comp:allpixels.update(map(tuple,c['pixelsXY']))
        entries.append({'bone':f['bone'],'face':'north','faceIndex':i,'uvBoundsPixelsXYXY':[x0,y0,x1,y1],
                        'transparentComponents':comp})
    return {'rule':'Keep original transparent texels transparent. Component rectangles are guides, not masks; preserve listed pixels, not all pixels inside the rectangles.',
        'scope':'Front-facing head quads overlapping the neutral wearer head region. No claim of animated occlusion parity.',
        'nativePngSize':texture.size,'protectedPixelCount':len(allpixels),'protectedPixelsXY':sorted(allpixels,key=lambda p:(p[1],p[0])),
        'headFrontFaces':entries}

def audit(name,geo,texture,faces,gb,tb):
    arr=np.asarray(texture);w,h=geo['description']['texture_width'],geo['description']['texture_height']
    return {'name':name,'sourceJar':str(JAR),'model':GEO+SPECS[name]['model'],'texture':TEX+SPECS[name]['texture'],
        'modelPath':GEO+SPECS[name]['model'],'texturePath':TEX+SPECS[name]['texture'],
        'logicalAtlasSize':[w,h],'pngSize':texture.size,'bones':len(geo['bones']),
        'cubes':sum(len(b.get('cubes',[])) for b in geo['bones']),'faces':len(faces),
        'modelSha256':hashlib.sha256(gb).hexdigest(),'textureSha256':hashlib.sha256(tb).hexdigest(),
        'dyeBones':[b['name'] for b in geo['bones'] if b['name'].startswith('dye')],
        'defaultDye':SPECS[name].get('defaultDye'),'activeRoots':SPECS[name].get('activeRoots','all wearable slots'),
        'cape':SPECS[name].get('cape'),'capeIncludedInModelPreview':False,
        'alphaHistogram':{int(k):int(v) for k,v in zip(*np.unique(arr[:,:,3],return_counts=True))},
        'protection':protection(geo,texture,faces),'runtimeTest':False}

def render_named(name,candidate=None,dye=None):
    name=ALIASES.get(name,name)
    paths();spec,geo,tex,faces,gb,tb=load(name,dye)
    review=audit(name,geo,tex,faces,gb,tb)
    font=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',20)
    if candidate:
        image=Image.open(candidate).convert('RGBA')
        if image.size!=tex.size:raise ValueError(f'Candidate size {image.size} must equal native PNG {tex.size}; no silent resize')
        prior=np.asarray(tex)[:,:,3]>25;after=np.asarray(image)[:,:,3]>25
        p=review['protection']['protectedPixelsXY'];filled=[(x,y) for x,y in p if after[y,x]]
        review['candidate']={'path':str(Path(candidate).resolve()),'sha256':hashlib.sha256(Path(candidate).read_bytes()).hexdigest(),
            'missingVisiblePixels':int(np.count_nonzero(prior&~after)),'addedVisiblePixels':int(np.count_nonzero(~prior&after)),
            'filledProtectedHeadPixels':filled,'filledProtectedHeadPixelCount':len(filled)}
    else:image=tex
    views=[('Frente',0,0),('3/4',-.55,.13),('Lateral',-math.pi/2,0),('Costas',math.pi,0)]
    rows=2 if candidate else 1
    board=Image.new('RGB',(1600,90+525*rows),(24,32,32));draw=ImageDraw.Draw(board)
    draw.text((22,10),name+' | '+('original acima / candidato abaixo' if candidate else 'original instalado')+' | revisão offline',font=font,fill='#e7e4cf')
    for c,(label,yaw,pitch) in enumerate(views):
        draw.text((c*400+20,45),label,font=font,fill='#e7e4cf')
        board.paste(render(faces,tex,yaw,pitch,(400,500)),(c*400,80))
        if candidate:board.paste(render(faces,image,yaw,pitch,(400,500)),(c*400,605))
    candidate_tag=(Path(candidate).stem+'-'+review['candidate']['sha256'][:12]) if candidate else 'original'
    target=CAT/'reviews'/f'{name}.{candidate_tag}.all-views.png'
    board.save(target);review_path=target.with_suffix('.json');review_path.write_text(json.dumps(review,indent=2),encoding='utf-8')
    return {'image':str(target),'report':str(review_path),'candidate':review.get('candidate')}

def build():
    paths();catalog={};images=[]
    for name in SPECS:
        spec,geo,tex,faces,gb,tb=load(name)
        (CAT/'models'/spec['model']).write_bytes(gb);(CAT/'textures'/spec['texture']).write_bytes(tb)
        info=audit(name,geo,tex,faces,gb,tb)
        (CAT/'audit'/(name+'.json')).write_text(json.dumps(info,indent=2),encoding='utf-8')
        shot=render(faces,tex,size=(360,440));shot.save(CAT/'renders'/(name+'.original.png'));images.append((name,shot,info))
        catalog[name]={'meta':info,'faces':faces,'image':'data:image/png;base64,'+base64.b64encode(tb).decode()}
    font=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',19);small=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',13)
    columns=4;rows=math.ceil(len(images)/columns);board=Image.new('RGB',(1440,rows*510+65),(24,32,32));draw=ImageDraw.Draw(board)
    draw.text((20,18),'Iron’s Spells · originais instalados · geometria e atlas de cada família',font=font,fill='#e7e4cf')
    for i,(name,im,meta) in enumerate(images):
        x=i%columns*360;y=i//columns*510+65
        draw.text((x+14,y+5),name.replace('_',' ').title(),font=font,fill='#e7e4cf')
        draw.text((x+14,y+32),f"PNG {meta['pngSize'][0]}×{meta['pngSize'][1]} · UV {meta['logicalAtlasSize'][0]}×{meta['logicalAtlasSize'][1]}",font=small,fill='#b8c6af')
        board.paste(im,(x,y+65))
    board.save(CAT/'all-original-families.png')
    # The existing renderer expects UV expressed on a 96x96 reference square.
    # Here only coordinates are normalized, never the source image pixels.
    catalog['_mannequin']=mannequin()
    (CAT/'models.json').write_text(json.dumps(catalog,separators=(',',':')),encoding='utf-8')
    template=(OUT/'preview.template.html').read_text(encoding='utf-8')
    choices=''.join(f'<option value="{n}">{n.replace("_"," ").title()}</option>' for n in SPECS)
    template=re.sub(r'(<select id="model">).*?(</select>)',lambda m:m[1]+choices+m[2],template,count=1,flags=re.S)
    template=template.replace('Atlas 96 × 96 · transparência preservada','Atlas nativo · coordenadas UV normalizadas na prévia')
    template=re.sub(r'function status\(\)\{.*?\}\nasync function choose',"function status(){const n=$('model').value,t=candidates[n],m=DATA[n].meta;$('status').textContent='PNG original '+m.pngSize.join(' × ')+' / atlas lógico '+m.logicalAtlasSize.join(' × ')+(t?' / candidato '+t.w+' × '+t.h:'');}\nasync function choose",template,count=1,flags=re.S)
    template=template.replace('/*__MODEL_DATA__*/',json.dumps(catalog,separators=(',',':')))
    template=template.replace('Armaduras de Iron’s Spells','Todas as famílias de armadura de Iron’s Spells')
    template=template.replace('<p><small>Atlas nativo', '<label>Cor de tingimento <input id="dye" type="color" value="#ffffff"></label><p><small>Aplicada somente aos ossos dye; o atlas original não é alterado.</small></p><p><small>Atlas nativo')
    template=template.replace('status();drawAtlas();request();}',"$('dye').value='#'+(DATA[n].meta.defaultDye||[255,255,255]).map(v=>v.toString(16).padStart(2,'0')).join('');applyDye();status();drawAtlas();request();}")
    template=template.replace('out[j]=r*shade;out[j+1]=g*shade;out[j+2]=bl*shade;',"const tint=f.tint||[255,255,255];out[j]=r*shade*tint[0]/255;out[j+1]=g*shade*tint[1]/255;out[j+2]=bl*shade*tint[2]/255;")
    template=template.replace("$('model').onchange=choose;", "function applyDye(){const hex=$('dye').value;const rgb=[1,3,5].map(i=>parseInt(hex.slice(i,i+2),16));for(const f of DATA[$('model').value].faces)if(f.bone.startsWith('dye'))f.tint=rgb;request();}$('dye').oninput=applyDye;$('model').onchange=choose;")
    (CAT/'all-armor-preview.html').write_text(template,encoding='utf-8')
    summary={n:{k:v for k,v in entry['meta'].items() if k!='protection'} for n,entry in catalog.items() if n!='_mannequin'}
    (CAT/'catalog.json').write_text(json.dumps(summary,indent=2),encoding='utf-8')
    print(json.dumps({'families':len(SPECS),'contactSheet':str(CAT/'all-original-families.png'),'preview':str(CAT/'all-armor-preview.html')}))

if __name__=='__main__':
    ap=argparse.ArgumentParser();sub=ap.add_subparsers(dest='cmd',required=True)
    sub.add_parser('build');rp=sub.add_parser('render');rp.add_argument('name',choices=list(SPECS)+list(ALIASES));rp.add_argument('--candidate');rp.add_argument('--dye',help='Preview-only RGB tint in six-digit hex')
    a=ap.parse_args()
    if a.cmd=='build':build()
    else:
        dye=tuple(int(a.dye[i:i+2],16) for i in (0,2,4)) if a.dye else None
        print(json.dumps(render_named(a.name,a.candidate,dye)))
