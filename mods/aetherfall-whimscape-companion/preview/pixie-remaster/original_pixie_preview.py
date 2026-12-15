"""Read-only Java PixieModel extraction and CPU review renderer.

The ModelBox/TexturedQuad layout is transcribed from the installed Uranus2.4
bytecode. Textures are extracted byte-for-byte. No art or profile is edited.
This is an offline static reference, not a Minecraft/shader screenshot.
"""
from pathlib import Path
from io import BytesIO
import hashlib, json, math, re, zipfile
import numpy as np
from PIL import Image, ImageDraw, ImageFont

OUT=Path(__file__).resolve().parent
ROOT=OUT.parents[1]
WORK=ROOT.parent
PROFILE=Path(r'C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0')
JAR=PROFILE/'mods/IceAndFireCE-neoforge-2.0-beta.16-hiro-opt.1.jar'
JAVA=WORK/'ice-and-fire-optimized/common/src/main/java/com/iafenvoy/iceandfire/render/model/PixieModel.java'
AUDIT=ROOT/'audit/pixie-remaster'


def parse_original():
    text=JAVA.read_text(encoding='utf-8').split('public PixieModel() {',1)[1].split('\n    @Override',1)[0]
    bones={}
    def nums(value): return [float(x.strip().rstrip('Ff')) for x in value.split(',')]
    for name,u,v in re.findall(r'this\.(\w+) = new AdvancedModelBox\(this, (\d+), (\d+)\)',text):
        bones[name]={'name':name,'uv':[int(u),int(v)],'pivot':[0,0,0],'rotation':[0,0,0],'cubes':[]}
    for name,val in re.findall(r'this\.(\w+)\.setPos\(([^)]+)\)',text): bones[name]['pivot']=nums(val)
    for name,val in re.findall(r'this\.(\w+)\.addBox\(([^)]+)\)',text):
        n=nums(val);bones[name]['cubes'].append({'origin':n[:3],'size':n[3:6],'inflate':n[6]})
    for name,val in re.findall(r'setRotateAngle\(this\.(\w+), ([^)]+)\)',text):bones[name]['rotation']=nums(val)
    for name in re.findall(r'this\.(\w+)\.mirror = true',text):bones[name]['mirror']=True
    for par,name in re.findall(r'this\.(\w+)\.addChild\(this\.(\w+)\)',text):bones[name]['parent']=par
    return {'textureSize':[32,32],'rotationUnits':'radians','coordinates':'Java model Y down; pivot translations are parent-relative','bones':list(bones.values())}


def matrix(bone):
    x,y,z=bone.get('rotation',[0,0,0]);cx,sx=math.cos(x),math.sin(x);cy,sy=math.cos(y),math.sin(y);cz,sz=math.cos(z),math.sin(z)
    rx=np.array([[1,0,0],[0,cx,-sx],[0,sx,cx]])
    ry=np.array([[cy,0,sy],[0,1,0],[-sy,0,cy]])
    rz=np.array([[cz,-sz,0],[sz,cz,0],[0,0,1]])
    m=np.eye(4);m[:3,:3]=rz@ry@rx@np.diag(bone.get('scale',[1,1,1]));m[:3,3]=bone.get('pivot',[0,0,0])
    return m


def model_faces(model):
    """Return source pixel UV and world model vertices with Y up."""
    bones={b['name']:b for b in model['bones']};cache={};faces=[]
    def bm(name):
        if name not in cache:
            b=bones[name];cache[name]=(bm(b['parent']) if b.get('parent') else np.eye(4))@matrix(b)
        return cache[name]
    for b in model['bones']:
        for c in b.get('cubes',[]):
            x,y,z=c['origin'];w,h,d=c['size'];f=c.get('inflate',0)
            x0,y0,z0=x-f,y-f,z-f;x1,y1,z1=x+w+f,y+h+f,z+d+f
            mirror=c.get('mirror',b.get('mirror',False))
            if mirror:x0,x1=x1,x0
            verts=np.array([[x0,y0,z0],[x1,y0,z0],[x1,y1,z0],[x0,y1,z0],[x0,y0,z1],[x1,y0,z1],[x1,y1,z1],[x0,y1,z1]])
            verts=(bm(b['name'])@np.column_stack([verts,np.ones(8)]).T).T[:,:3]
            verts[:,1]=24-verts[:,1]
            u,v=c.get('uv',b['uv'])
            quads=[('east',[5,1,2,6],u+d+w,v+d,u+d+w+d,v+d+h),
                   ('west',[0,4,7,3],u,v+d,u+d,v+d+h),
                   ('top',[5,4,0,1],u+d,v,u+d+w,v+d),
                   ('bottom',[2,3,7,6],u+d+w,v+d,u+d+w+w,v),
                   ('north',[1,0,3,2],u+d,v+d,u+d+w,v+d+h),
                   ('south',[4,5,6,7],u+d+w+d,v+d,u+d+w+d+w,v+d+h)]
            for name,ids,u0,v0,u1,v1 in quads:
                uv=[[u1,v0],[u0,v0],[u0,v1],[u1,v1]]
                if mirror:ids=ids[::-1];uv=uv[::-1]
                faces.append({'bone':b['name'],'face':name,'p':verts[ids].tolist(),'uv':uv})
    return faces


def render(faces,texture,logical=(32,32),yaw=-.55,pitch=.12,size=(500,600),center=(0,11,0),units=35,fullbright=False):
    W,H=size;canvas=np.empty((H,W,4),np.uint8);canvas[:]=[24,32,32,255];depth=np.full((H,W),np.inf)
    tex=np.asarray(texture.convert('RGBA'));th,tw=tex.shape[:2]
    sy,cy,sx,cx=math.sin(yaw),math.cos(yaw),math.sin(pitch),math.cos(pitch)
    rot=np.array([[1,0,0],[0,cx,-sx],[0,sx,cx]])@np.array([[cy,0,sy],[0,1,0],[-sy,0,cy]])
    for f in faces:
        p=(np.array(f['p'])-center)@rot.T;n=np.cross(p[1]-p[0],p[2]-p[0]);norm=np.linalg.norm(n)
        if norm<1e-9:continue
        shade=1 if fullbright else .78+.22*abs(np.dot(n/norm,[-.3,.5,-.8124]))
        p[:,0]=W/2+p[:,0]*H/units;p[:,1]=H/2-p[:,1]*H/units
        for ids in ([0,1,2],[0,2,3]):
            a,b,c=p[ids];uv=np.array(f['uv'])[ids]
            xmin=max(0,math.floor(min(a[0],b[0],c[0])));xmax=min(W-1,math.ceil(max(a[0],b[0],c[0])))
            ymin=max(0,math.floor(min(a[1],b[1],c[1])));ymax=min(H-1,math.ceil(max(a[1],b[1],c[1])))
            if xmin>xmax or ymin>ymax:continue
            den=(b[1]-c[1])*(a[0]-c[0])+(c[0]-b[0])*(a[1]-c[1])
            if abs(den)<1e-8:continue
            yy,xx=np.mgrid[ymin:ymax+1,xmin:xmax+1];xx=xx+.5;yy=yy+.5
            wa=((b[1]-c[1])*(xx-c[0])+(c[0]-b[0])*(yy-c[1]))/den
            wb=((c[1]-a[1])*(xx-c[0])+(a[0]-c[0])*(yy-c[1]))/den;wc=1-wa-wb
            dz=wa*a[2]+wb*b[2]+wc*c[2];dd=depth[ymin:ymax+1,xmin:xmax+1]
            valid=(wa>=-1e-8)&(wb>=-1e-8)&(wc>=-1e-8)&(dz<dd)
            tu=wa*uv[0,0]+wb*uv[1,0]+wc*uv[2,0];tv=wa*uv[0,1]+wb*uv[1,1]+wc*uv[2,1]
            colors=tex[np.floor(tv*th/logical[1]).astype(int)%th,np.floor(tu*tw/logical[0]).astype(int)%tw]
            valid&=colors[:,:,3]>25;rgb=(colors[:,:,:3]*shade).clip(0,255).astype(np.uint8)
            dest=canvas[ymin:ymax+1,xmin:xmax+1];dest[:,:,:3][valid]=rgb[valid];dd[valid]=dz[valid]
    return Image.fromarray(canvas)


def build():
    OUT.mkdir(exist_ok=True);AUDIT.mkdir(parents=True,exist_ok=True);texdir=OUT/'original-textures';texdir.mkdir(exist_ok=True)
    model=parse_original();faces=model_faces(model);(OUT/'original-pixie-model.json').write_text(json.dumps(model,indent=2),encoding='utf-8')
    (OUT/'original-pixie-faces.json').write_text(json.dumps(faces,indent=2),encoding='utf-8')
    inventory={};textures=[]
    with zipfile.ZipFile(JAR) as z:
        names=z.namelist()
        for n in names:
            if re.fullmatch(r'assets/iceandfire/textures/entity/pixie/pixie_[0-5]\.png',n):
                data=z.read(n);(texdir/Path(n).name).write_bytes(data);im=Image.open(BytesIO(data)).convert('RGBA');textures.append((n,im))
                inventory[n]={'sha256':hashlib.sha256(data).hexdigest(),'size':im.size}
        other=[n for n in names if n.startswith('assets/iceandfire/textures/entity/') and n.endswith('.png') and any(x in n.lower() for x in ['gorgon','dragon'])]
    textures.sort()
    font=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',22);small=ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf',16)
    board=Image.new('RGB',(1500,1350),'#182020');draw=ImageDraw.Draw(board)
    draw.text((24,14),'Fadas originais · cinco variantes existentes · prévia fora do jogo',font=font,fill='#e7e4cf')
    for i,(name,im) in enumerate(textures):
        x=i%3*500;y=i//3*640+60
        draw.text((x+18,y),Path(name).stem,font=font,fill='#e7e4cf')
        shot=render(faces,im);board.paste(shot,(x,y+30));shot.save(OUT/(Path(name).stem+'.original-3quarter.png'))
    draw.text((1020,760),'A variante 5 não possui PNG no mod.',font=small,fill='#bcc8b8')
    draw.text((1020,790),'As cores naturais vão de 0 a 4.',font=small,fill='#bcc8b8')
    board.save(OUT/'original-five-variants.png')
    board=Image.new('RGB',(1500,700),'#182020');draw=ImageDraw.Draw(board)
    for i,(label,yaw,pitch) in enumerate([('Frente',0,0),('3/4',-.55,.12),('Costas',math.pi,0)]):
        draw.text((i*500+20,20),label,font=font,fill='#e7e4cf');board.paste(render(faces,textures[0][1],yaw=yaw,pitch=pitch),(i*500,60))
    draw.text((20,672),'Modelo original estático · textura extraída do mod instalado · sem shaders ou efeito de brilho',font=small,fill='#bcc8b8');board.save(OUT/'original-views.png')
    atlas=Image.new('RGB',(1200,850),'#182020');draw=ImageDraw.Draw(atlas)
    for i,(name,im) in enumerate(textures):
        x=i%3*400+30;y=i//3*410+50
        draw.text((x,y-35),Path(name).stem+' · 32 × 32',font=font,fill='#e7e4cf')
        # A display-only enlargement, the extracted source is unchanged.
        preview=Image.new('RGBA',(320,320),(110,119,110,255));preview.alpha_composite(im.resize((320,320),Image.Resampling.NEAREST));atlas.paste(preview,(x,y))
    atlas.save(OUT/'original-atlases-contact.png')
    audit={'installedJar':str(JAR),'jarSha256':hashlib.sha256(JAR.read_bytes()).hexdigest(),'modelSource':str(JAVA),'modelSourceSha256':hashlib.sha256(JAVA.read_bytes()).hexdigest(),'textures':inventory,'missingTextureReferencedByRenderer':'assets/iceandfire/textures/entity/pixie/pixie_5.png; natural entities use random.nextInt(5), so normal variants are0..4. No pixie_5 override found in profile mods or resourcepacks.','glow':'No separate glow PNG: PixieGlowFeatureRenderer uses the same pixie_0..5 texture with eyes RenderLayer.','nativeRendererScale':0.55,'runtimeTest':False,'otherDragonGorgonTextures':other}
    (AUDIT/'original-assets.json').write_text(json.dumps(audit,indent=2),encoding='utf-8')
    print(json.dumps({'output':str(OUT),'variants':len(textures),'otherDragonGorgonTextures':len(other)}))


if __name__=='__main__':build()
