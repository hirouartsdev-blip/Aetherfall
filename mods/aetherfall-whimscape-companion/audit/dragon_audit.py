"""Read-only installed Tabula mesh and candidate texture audit; JSON outputs only."""
import io, json, math, zipfile, hashlib
from pathlib import Path
import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / 'audit'
MODS = Path(r'C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0\mods')
JAR = next(MODS.glob('IceAndFireCE*.jar'))
SOURCE = Path(r'D:\ALTERAÇÕES DE MODS\mine magic\ice-and-fire-optimized\common\src\main\resources')
z = zipfile.ZipFile(JAR)

def save(name, data):
    (OUT/name).write_text(json.dumps(data, indent=2, ensure_ascii=False), encoding='utf-8')

def flatten(cs):
    return [x for c in cs for x in [c] + flatten(c['children'])]

def model(name):
    path = f'assets/iceandfire/models/tabula/firedragon/firedragon_{name}.tbl'
    raw = z.read(path)
    m = json.loads(zipfile.ZipFile(io.BytesIO(raw)).read('model.json'))
    return m, {'jar_resource': path, 'sha256': hashlib.sha256(raw).hexdigest(),
               'equals_local_source': (SOURCE/path).exists() and (SOURCE/path).read_bytes() == raw}

def rects(c):
    u,v = c['txOffset']; w,h,d = c['dimensions']
    return [('east',[u+d+w,v+d,u+d+w+d,v+d+h],[5,1,2,6]),
            ('west',[u,v+d,u+d,v+d+h],[0,4,7,3]),
            ('down',[u+d,v,u+d+w,v+d],[5,4,0,1]),
            ('up',[u+d+w,v+d,u+d+w+w,v],[2,3,7,6]),
            ('north',[u+d,v+d,u+d+w,v+d+h],[1,0,3,2]),
            ('south',[u+d+w+d,v+d,u+d+w+d+w,v+d+h],[4,5,6,7])]

def mask(c, tw=256, th=128):
    a=np.zeros((th*2,tw*2),bool)
    for face,(u1,v1,u2,v2),_ in rects(c):
        x1,x2=sorted((u1*2,u2*2)); y1,y2=sorted((v1*2,v2*2))
        a[max(0,y1):min(th*2,y2),max(0,x1):min(tw*2,x2)]=True
    return a

def transform(c):
    x,y,z = np.radians(c['rotation']); cx,cy,cz=np.cos((x,y,z)); sx,sy,sz=np.sin((x,y,z))
    rx=np.array([[1,0,0,0],[0,cx,-sx,0],[0,sx,cx,0],[0,0,0,1]])
    ry=np.array([[cy,0,sy,0],[0,1,0,0],[-sy,0,cy,0],[0,0,0,1]])
    rz=np.array([[cz,-sz,0,0],[sz,cz,0,0],[0,0,1,0],[0,0,0,1]])
    t=np.eye(4); t[:3,3]=c['position']
    return t@rz@ry@rx

def quads(cs, parent=np.eye(4), tw=256, th=128):
    result=[]
    for c in cs:
        mat=parent@transform(c)
        x,y,z0=c['offset']; w,h,d=c['dimensions']; xx,yy,zz=x+w,y+h,z0+d
        if c['txMirror']: x,xx=xx,x
        vertices=np.array([[x,y,z0,1],[xx,y,z0,1],[xx,yy,z0,1],[x,yy,z0,1],
                           [x,y,zz,1],[xx,y,zz,1],[xx,yy,zz,1],[x,yy,zz,1]])
        transformed=(mat@vertices.T).T[:,:3]
        for face,(u1,v1,u2,v2),indices in rects(c):
            if u1==u2 or v1==v2: continue
            uv=[[u2/tw,v1/th],[u1/tw,v1/th],[u1/tw,v2/th],[u2/tw,v2/th]]
            points=[transformed[i].tolist() for i in indices]
            if c['txMirror']: points.reverse(); uv.reverse()
            result.append({'part':c['name'],'face':face,'positions':points,'uv_top_origin':uv})
        result.extend(quads(c['children'],mat,tw,th))
    return result

ground, evidence = model('ground')
cubes=flatten(ground['cubes'])
masks={c['name']:mask(c) for c in cubes}
allmask=np.logical_or.reduce(list(masks.values()))
wingmask=np.logical_or.reduce([masks[c['name']] for c in cubes if 'membrane' in c['name'].lower()])
texture_root='assets/iceandfire/textures/entity/firedragon/'
source=np.array(Image.open(io.BytesIO(z.read(texture_root+'red_3.png'))).convert('RGBA'))
stage=[]
for i in range(1,6):
    body=np.array(Image.open(io.BytesIO(z.read(texture_root+f'red_{i}.png'))).convert('RGBA'))
    sleep=np.array(Image.open(io.BytesIO(z.read(texture_root+f'red_{i}_sleeping.png'))).convert('RGBA'))
    eyes=np.array(Image.open(io.BytesIO(z.read(texture_root+f'red_{i}_eyes.png'))).convert('RGBA'))
    stage.append({'stage':i,'body_size':[body.shape[1],body.shape[0]],
                  'body_alpha_differs_from_stage3_pixels':int(np.count_nonzero(body[:,:,3]!=source[:,:,3])),
                  'body_rgba_differs_from_stage3_pixels':int(np.count_nonzero(np.any(body!=source,axis=2))),
                  'body_sleep_rgba_difference_pixels':int(np.count_nonzero(np.any(body!=sleep,axis=2))),
                  'eyes_visible_pixels':int(np.count_nonzero(eyes[:,:,3]>0))})

variants=[]
for name in ['ground','base_female','base_male','sleeping','flight1','flight2','flight3','flight4','flight5','flight6']:
    try:
        m,e=model(name); mc=flatten(m['cubes'])
        layout={c['name']:[c['dimensions'],c['txOffset'],c['txMirror']] for c in mc}
        base_layout={c['name']:[c['dimensions'],c['txOffset'],c['txMirror']] for c in cubes}
        variants.append({'name':name,**e,'cubes':len(mc),'uv_layout_equal_ground':layout==base_layout,
                         'different_geometry_or_uv_parts':[n for n in set(layout)|set(base_layout) if layout.get(n)!=base_layout.get(n)]})
    except KeyError: pass

results=[]
for file in [ROOT/'generated/firedragon-v1.png',ROOT/'generated/firedragon-stage3-candidate.png']:
    if not file.exists(): continue
    im=Image.open(file).convert('RGBA')
    original_size=im.size
    # In-memory nearest sampling for numerical audit only; no texture image is written.
    ca=np.array(im.resize((512,256),Image.Resampling.NEAREST))
    row={'candidate':str(file),'input_size':list(original_size),'sampled_to':[512,256],
         'sha256':hashlib.sha256(file.read_bytes()).hexdigest(),'thresholds':{}}
    for threshold in [0,25,127,254]:
        old=source[:,:,3]>threshold; new=ca[:,:,3]>threshold
        added=new&~old; lost=old&~new
        parts=[]
        for c in cubes:
            cm=masks[c['name']]
            ap=int(np.count_nonzero(added&cm)); lp=int(np.count_nonzero(lost&cm))
            if ap or lp: parts.append({'name':c['name'],'added_visible':ap,'lost_visible':lp})
        row['thresholds'][str(threshold)]={
            'total_added_visible':int(added.sum()),'total_lost_visible':int(lost.sum()),
            'added_inside_used_uv':int(np.count_nonzero(added&allmask)),
            'lost_inside_used_uv':int(np.count_nonzero(lost&allmask)),
            'added_on_membrane_uv':int(np.count_nonzero(added&wingmask)),
            'lost_on_membrane_uv':int(np.count_nonzero(lost&wingmask)),
            'affected_parts':sorted(parts,key=lambda p:p['added_visible']+p['lost_visible'],reverse=True)}
    results.append(row)

report={'installed_jar':str(JAR),'mesh':evidence,'logical_texture_size':[ground['textureWidth'],ground['textureHeight']],
        'actual_texture_size':[512,256],'cube_count':len(cubes),'nondegenerate_quad_count':len(quads(ground['cubes'])),
        'uv_pixels_used':int(allmask.sum()),'membrane_uv_pixels':int(wingmask.sum()),
        'variants':variants,'stages':stage,'candidates':results,
        'reference_equals_installed':(ROOT/'references/iaf-fire-red-3.png').read_bytes()==z.read(texture_root+'red_3.png'),
        'runtime_notes':[
            'Registry uses firedragon_ground.tbl; all stages reuse this mesh with age scaling.',
            'Body changes to red_STAGE_sleeping.png while sleeping, blinking, or nonskeletal dead.',
            'Eyes overlay red_STAGE_eyes.png only renders awake, living, not blinking, not stone.',
            'Males add translucent male_red.png when not skeletal; this must be reviewed against new body.',
            'Uranus TabulaModel.createBox uses offset, dimensions, texture offset, texture mirror and rotation degrees; inflation is hardcoded 0.',
            'AdvancedModelBox hierarchy transform order is translation then Z, Y, X rotation. Export positions use native model units with Y down.',
            'Mesh JSON is a static ground-pose export; live animation, shader lighting and age-dependent articulation are not validated.']}
save('dragon-audit.json',report)
save('dragon-ground-model.json',ground)
save('dragon-ground-mesh.json',{'source':evidence,'coordinates':'Minecraft model units, Y down; UV origin top-left',
                               'texture_width':256,'texture_height':128,'quads':quads(ground['cubes'])})
save('dragon-uv-parts.json',[{k:c[k] for k in ('name','dimensions','txOffset','txMirror','position','offset','rotation')} for c in cubes])
print(json.dumps({'cube_count':len(cubes),'uv_pixels_used':int(allmask.sum()),'stages':stage,
                  'candidates':[{**r,'thresholds':{k:{a:b for a,b in t.items() if a!='affected_parts'} for k,t in r['thresholds'].items()}} for r in results]},indent=2))
