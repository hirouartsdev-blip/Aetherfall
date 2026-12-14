"""Read-only installed-JAR extraction and offline geometry/UV review.

All outputs stay beside this script. No profile files are changed.
Geometry conventions follow GeckoLib BakedModelFactory/GeoQuad/RenderUtil;
installed 4.9.3 bytecode was checked against locally available 4.7.7 source.
This is a static review renderer, not a game renderer or gameplay test.
"""
from pathlib import Path
from io import BytesIO
import argparse, base64, collections, hashlib, json, math, zipfile
import numpy as np
from PIL import Image, ImageDraw, ImageFont

OUT = Path(__file__).resolve().parent
JAR = Path(r'C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0\mods\irons_spellbooks-1.21.1-3.16.3.jar')
MODELS = ['pyromancer', 'cryomancer', 'wizard', 'wizard_hat']

def matrix(raw):
    p=np.array(raw.get('pivot',[0,0,0]),dtype=float)*[-1,1,1]
    x,y,z=np.radians(np.array(raw.get('rotation',[0,0,0]))*[-1,-1,1])
    cx,sx,cy,sy,cz,sz=math.cos(x),math.sin(x),math.cos(y),math.sin(y),math.cos(z),math.sin(z)
    rx=np.array([[1,0,0],[0,cx,-sx],[0,sx,cx]])
    ry=np.array([[cy,0,sy],[0,1,0],[-sy,0,cy]])
    rz=np.array([[cz,-sz,0],[sz,cz,0],[0,0,1]])
    m=np.eye(4); m[:3,:3]=rz@ry@rx; m[:3,3]=p-m[:3,:3]@p
    return m

def uv_faces(cube):
    uv=cube['uv']
    if isinstance(uv,dict): return uv
    u,v=uv; w,h,d=[math.floor(a) for a in cube['size']]
    return {k:{'uv':[a,b],'uv_size':[c,e]} for k,a,b,c,e in [
        ('west',u+d+w,v+d,d,h),('east',u,v+d,d,h),('north',u+d,v+d,w,h),
        ('south',u+d+w+d,v+d,w,h),('up',u+d,v,w,d),('down',u+d+w,v+d,w,-d)]}

def cube_faces(cube,bone,bone_matrix):
    ox,oy,oz=cube['origin']; w,h,d=cube['size']; f=cube.get('inflate',bone.get('inflate',0))
    x0,x1=-(ox+w)-f,-ox+f; y0,y1=oy-f,oy+h+f; z0,z1=oz-f,oz+d+f
    vertices=np.array([[x0,y0,z0],[x0,y0,z1],[x0,y1,z0],[x0,y1,z1],
                       [x1,y1,z0],[x1,y1,z1],[x1,y0,z0],[x1,y0,z1]],dtype=float)
    transform=bone_matrix@matrix(cube)
    vertices=(transform@np.column_stack([vertices,np.ones(8)]).T).T[:,:3]
    ids={'west':[3,2,0,1], 'east':[4,5,7,6], 'north':[2,4,6,0],
         'south':[5,3,1,7], 'up':[3,5,4,2], 'down':[0,6,7,1]}
    mirror=cube.get('mirror',False); box=isinstance(cube['uv'],list)
    if mirror:
        ids['west'],ids['east']=ids['east'],ids['west']
        if not box: ids['up'],ids['down']=ids['down'],ids['up']
    result=[]
    for name,raw in uv_faces(cube).items():
        u,v=raw['uv']; du,dv=raw['uv_size']; u2,v2=u+du,v+dv
        if not mirror: u,u2=u2,u
        uv=[[u,v],[u2,v],[u2,v2],[u,v2]]
        shift=(raw.get('uv_rotation',0)%360)//90
        uv=uv[shift:]+uv[:shift]
        result.append({'p':vertices[ids[name]].round(8).tolist(),'uv':uv,'bone':bone['name'],'face':name})
    return result

def bake(geo):
    bones={b['name']:b for b in geo['bones']}; cache={}
    def bm(name):
        if name not in cache:
            b=bones[name]; cache[name]=(bm(b['parent']) if b.get('parent') else np.eye(4))@matrix(b)
        return cache[name]
    faces=[]
    for b in geo['bones']:
        for c in b.get('cubes',[]): faces.extend(cube_faces(c,b,bm(b['name'])))
    return faces

def mannequin():
    faces=[]
    for name,o,s in [('head',[-4,24,-4],[8,8,8]),('body',[-4,12,-2],[8,12,4]),
                     ('right_arm',[-8,12,-2],[4,12,4]),('left_arm',[4,12,-2],[4,12,4]),
                     ('right_leg',[-4,0,-2],[4,12,4]),('left_leg',[0,0,-2],[4,12,4])]:
        for f in cube_faces({'origin':o,'size':s,'uv':[0,0]}, {'name':name}, np.eye(4)):
            f['solid']=[155,161,152] if name=='head' else [85,106,105]
            faces.append(f)
    return faces

def render(faces, texture, yaw=-0.55, pitch=0.13, size=(540,650), zoom=1, texture_layers=None):
    """Orthographic z-buffered review; nearest sampling, two-sided alpha cutout."""
    W,H=size; canvas=np.empty((H,W,4),np.uint8); canvas[:]=[24,32,32,255]
    depth=np.full((H,W),np.inf); base_tex=np.asarray(texture.convert('RGBA'))
    layers={k:np.asarray(v.convert('RGBA')) for k,v in (texture_layers or {}).items()}
    sy,cy,sx,cx=math.sin(yaw),math.cos(yaw),math.sin(pitch),math.cos(pitch)
    ry=np.array([[cy,0,sy],[0,1,0],[-sy,0,cy]])
    rx=np.array([[1,0,0],[0,cx,-sx],[0,sx,cx]])
    rot=rx@ry; scale=H/49*zoom
    for f in mannequin()+faces:
        tex=layers.get(f.get('layer'),base_tex);th,tw=tex.shape[:2]
        p=(np.array(f['p'])-[0,20,0])@rot.T
        normal=np.cross(p[1]-p[0],p[2]-p[0]); norm=np.linalg.norm(normal)
        if norm<1e-9: continue
        shade=.74+.26*abs(np.dot(normal/norm,[-.3,.5,-.8124]))
        p[:,0]=W/2+p[:,0]*scale; p[:,1]=H/2-p[:,1]*scale
        for indices in ([0,1,2],[0,2,3]):
            a,b,c=p[indices]; uv=np.array(f['uv'])[indices]
            xmin=max(0,math.floor(min(a[0],b[0],c[0]))); xmax=min(W-1,math.ceil(max(a[0],b[0],c[0])))
            ymin=max(0,math.floor(min(a[1],b[1],c[1]))); ymax=min(H-1,math.ceil(max(a[1],b[1],c[1])))
            if xmin>xmax or ymin>ymax: continue
            den=(b[1]-c[1])*(a[0]-c[0])+(c[0]-b[0])*(a[1]-c[1])
            if abs(den)<1e-8: continue
            yy,xx=np.mgrid[ymin:ymax+1,xmin:xmax+1]; xx=xx+.5; yy=yy+.5
            wa=((b[1]-c[1])*(xx-c[0])+(c[0]-b[0])*(yy-c[1]))/den
            wb=((c[1]-a[1])*(xx-c[0])+(a[0]-c[0])*(yy-c[1]))/den; wc=1-wa-wb
            dz=wa*a[2]+wb*b[2]+wc*c[2]; dd=depth[ymin:ymax+1,xmin:xmax+1]
            valid=(wa>=-1e-8)&(wb>=-1e-8)&(wc>=-1e-8)&(dz<dd)
            if 'solid' in f:
                colors=np.zeros((*xx.shape,4),dtype=np.uint8); colors[:]=[*f['solid'],255]
            else:
                tu=wa*uv[0,0]+wb*uv[1,0]+wc*uv[2,0]; tv=wa*uv[0,1]+wb*uv[1,1]+wc*uv[2,1]
                colors=tex[np.floor(tv*th/96).astype(int)%th,np.floor(tu*tw/96).astype(int)%tw]
            valid &= colors[:,:,3]>25
            # Per-face tint is an optional rendering property (Wizard dye),
            # never a rewrite of the source atlas. Existing callers are unchanged.
            tint=np.array(f.get('tint',[255,255,255]),dtype=float)/255
            rgb=(colors[:,:,:3]*shade*tint).clip(0,255).astype(np.uint8)
            dest=canvas[ymin:ymax+1,xmin:xmax+1]; dest[:,:,:3][valid]=rgb[valid]; dd[valid]=dz[valid]
    return Image.fromarray(canvas)

def build(candidate=None):
    OUT.mkdir(exist_ok=True); data={}; audit={'sourceJar':str(JAR),'sourceJarSha256':hashlib.sha256(JAR.read_bytes()).hexdigest(),'models':{}}
    with zipfile.ZipFile(JAR) as z:
        for name in MODELS:
            model_path='assets/irons_spellbooks/geo/'+ ('wizard_armor_hat' if name=='wizard_hat' else name+'_armor')+'.geo.json'
            texture_path='assets/irons_spellbooks/textures/models/armor/'+ ('wizard' if name=='wizard_hat' else name)+'.png'
            model_bytes=z.read(model_path); texture_bytes=z.read(texture_path)
            geo=json.loads(model_bytes)['minecraft:geometry'][0]; tex=Image.open(BytesIO(texture_bytes)).convert('RGBA'); faces=bake(geo)
            (OUT/(name+'.geo.json')).write_bytes(model_bytes); (OUT/(name+'.original.png')).write_bytes(texture_bytes)
            alpha=collections.Counter(np.asarray(tex)[:,:,3].flat); bounds=[]; negative=0
            for b in geo['bones']:
                for i,c in enumerate(b.get('cubes',[])):
                    for fn,f in uv_faces(c).items():
                        u,v=f['uv']; w,h=f['uv_size']; negative+=int(w<0 or h<0)
                        if min(u,u+w)<0 or max(u,u+w)>96 or min(v,v+h)<0 or max(v,v+h)>96: bounds.append([b['name'],i,fn,f])
            audit['models'][name]={'modelPath':model_path,'texturePath':texture_path,'textureSize':tex.size,
                'textureSha256':hashlib.sha256(texture_bytes).hexdigest(),'modelSha256':hashlib.sha256(model_bytes).hexdigest(),
                'bones':len(geo['bones']),'cubes':sum(len(b.get('cubes',[])) for b in geo['bones']),
                'faces':len(faces),'negativeUVFaces':negative,'outOfBoundsUV':bounds,'alphaHistogram':{int(k):v for k,v in alpha.items()},
                'zeroDimensionCubes':sum(0 in c['size'] for b in geo['bones'] for c in b.get('cubes',[])),
                'dyeBones':[b['name'] for b in geo['bones'] if b['name'].startswith('dye')]}
            data[name]={'faces':faces,'image':'data:image/png;base64,'+base64.b64encode(texture_bytes).decode(),'meta':audit['models'][name]}
            render(faces,tex).save(OUT/(name+'.original.render.png'))
    # A technical reference sheet: source pixels remain unmodified, enlarged
    # only for display. Labels and axes lie outside the complete atlas extent.
    native=Image.open(OUT/'pyromancer.original.png').convert('RGBA')
    sheet=Image.new('RGB',(1536,1536),(232,230,215)); pen=ImageDraw.Draw(sheet)
    font=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',26)
    small=ImageFont.truetype('C:/Windows/Fonts/consola.ttf',19)
    pen.text((96,38),'PYROMANCER · full atlas registration reference',font=font,fill=(35,47,39))
    pen.text((96,82),'96 × 96 original pixels, displayed at 12×. Keep every UV island in its exact position.',font=small,fill=(35,47,39))
    left,top,scale=192,240,12
    for yy in range(96):
        for xx in range(96):
            shade=(191,201,185) if (xx//4+yy//4)%2 else (217,220,205)
            pen.rectangle([left+xx*scale,top+yy*scale,left+(xx+1)*scale-1,top+(yy+1)*scale-1],fill=shade)
    scaled=native.resize((1152,1152),Image.Resampling.NEAREST);sheet.paste(scaled,(left,top),scaled)
    for k in range(0,97,8):
        px=left+k*scale;py=top+k*scale
        pen.text((px-12,top-33),str(k),font=small,fill=(35,47,39));pen.text((left-44,py-10),str(k),font=small,fill=(35,47,39))
        pen.line((px,top-8,px,top-1),fill=(35,47,39),width=2);pen.line((left-8,py,left-1,py),fill=(35,47,39),width=2)
    pen.rectangle((left-2,top-2,left+1153,top+1153),outline=(35,47,39),width=2)
    pen.text((96,1450),'CHECKER = transparent pixels / not part of the texture. No artwork omitted or cropped.',font=small,fill=(35,47,39))
    sheet.save(OUT/'pyromancer.registration-reference.png')
    board=Image.new('RGB',(2160,710),(24,32,32));pen=ImageDraw.Draw(board)
    for i,name in enumerate(MODELS):
        pen.text((i*540+24,15),name.replace('_',' ').title()+' · original',font=font,fill='#e7e4cf')
        board.paste(Image.open(OUT/(name+'.original.render.png')),(i*540,55))
    board.save(OUT/'original-models.overview.png')
    if candidate:
        candidate=Path(candidate); tex=Image.open(candidate).convert('RGBA'); original=Image.open(OUT/'pyromancer.original.png').convert('RGBA')
        ar=np.asarray(tex); oa=np.asarray(original)
        report={'path':str(candidate),'size':tex.size,'exactNativeSize':tex.size==original.size}
        if tex.size==original.size:
            report.update(alphaChangedPixels=int(np.count_nonzero(ar[:,:,3]!=oa[:,:,3])),
                          changedOpaqueRGB=int(np.count_nonzero(np.any(ar[:,:,:3]!=oa[:,:,:3],axis=2)&(oa[:,:,3]>0))))
        audit['candidate']=report
        data['pyromancer']['candidate']='data:image/png;base64,'+base64.b64encode(candidate.read_bytes()).decode()
        data['pyromancer']['candidateName']=candidate.name
        render(data['pyromancer']['faces'],tex).save(OUT/'pyromancer.candidate.render.png')
        comparison=Image.new('RGB',(1080,710),(24,32,32)); d=ImageDraw.Draw(comparison)
        font=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',22)
        d.text((25,16),'Original instalado',font=font,fill='#e7e4cf');d.text((565,16),'Candidato — prévia offline',font=font,fill='#e7e4cf')
        comparison.paste(Image.open(OUT/'pyromancer.original.render.png'),(0,55));comparison.paste(Image.open(OUT/'pyromancer.candidate.render.png'),(540,55));comparison.save(OUT/'pyromancer.comparison.png')
    data['_mannequin']=mannequin()
    (OUT/'models.json').write_text(json.dumps(data,separators=(',',':')),encoding='utf-8')
    (OUT/'uv-audit.json').write_text(json.dumps(audit,ensure_ascii=False,indent=2),encoding='utf-8')
    template=(OUT/'preview.template.html').read_text(encoding='utf-8')
    (OUT/'armor-preview.html').write_text(template.replace('/*__MODEL_DATA__*/',json.dumps(data,separators=(',',':'))),encoding='utf-8')
    print(json.dumps({'preview':str(OUT/'armor-preview.html'),'audit':str(OUT/'uv-audit.json'),'candidate':audit.get('candidate')},ensure_ascii=False))

if __name__=='__main__':
    ap=argparse.ArgumentParser();ap.add_argument('--candidate');args=ap.parse_args();build(args.candidate)
