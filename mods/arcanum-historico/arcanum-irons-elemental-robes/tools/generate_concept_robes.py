#!/usr/bin/env python3
"""Build the approved Nature/Ice/Wind concept as actual wearable geometry.

The native Iron armor skeleton is kept only for animation/equipment visibility;
all original garment cubes and UVs are cleared. Solid cloth, leather and crystal
cores carry volume. Purposeful transparent leaf, flower, snow and feather layers
sit outside those cores on the separate Arcanum concept atlas. Both atlases are
128x128 with 32px tiles; no vanilla or Iron bitmap is used by these three sets.

Bone contract: concept.<cloth|trim|accessory|fixed>.<cloth|detail>.<uniqueLabel>.
Other eleven schools are deliberately never written by this generator.
"""
from __future__ import annotations
import argparse, copy, hashlib, json, math
from pathlib import Path
from zipfile import ZipFile

PROJECT=Path(__file__).resolve().parents[1]
OUTPUT=PROJECT/'src/main/resources/assets/arcanum/geo'
JAR=PROJECT/'local-mods/irons_spellbooks-1.21.1-3.16.3.jar'
SCHOOLS={'nature':0,'ice':1,'wind':2}
HASHES={'wizard_armor':'0b29ead4fe7b32f684bcc1b41e7bfa194a204c144f4bda05246562895ee42d0d',
        'wizard_armor_hat':'e8fce9c8b00d88ebdb95c8f4274890af536bec65fc229c57efe28e5e0aa6f15f'}

def uv(u,v,w,h):return {'uv':[u,v],'uv_size':[w,h]}

def tile(col,row):return (col*32,row*32,32,32)

def faces(size,rect,mirror=False):
    w,h,d=size;u,v,tw,th=rect;result={}
    for name,a,b in (('north',w,h),('south',w,h),('east',d,h),('west',d,h),('up',w,d),('down',w,d)):
        if a<=0 or b<=0:continue
        # Solid volume faces sample a proportional part of the cloth, not the
        # entire32px motif compressed onto every tiny corner and short tier.
        sw=min(tw,max(1,round(a*2)));sh=min(th,max(1,round(b*2)))
        left=u+(tw-sw)/2;top=v+(th-sh)/2
        result[name]=uv(left+sw if mirror else left,top,-sw if mirror else sw,sh)
    return result

def box(origin,size,rect,*,mirror=False,rotation=None,pivot=None,inflate=None):
    c={'origin':list(origin),'size':list(size),'uv':faces(size,rect,mirror)}
    if rotation:c.update(rotation=list(rotation),pivot=list(pivot or origin))
    if inflate is not None:c['inflate']=inflate
    return c

def plane(origin,size,rect,*,mirror=False,rotation=None,pivot=None):
    c=box(origin,[size[0],size[1],0],rect,mirror=mirror,rotation=rotation,pivot=pivot)
    # entityCutoutNoCull already makes this one quad visible from both sides.
    # A coplanar south quad would depth-fight with a mirrored copy of the art.
    c['uv']={'north':uv(rect[0]+rect[2] if mirror else rect[0],rect[1],-rect[2] if mirror else rect[2],rect[3])}
    return c

def part(g,channel,atlas,label,cubes,parent='armorBody',pivot=(0,24,0),rotation=None):
    name=f'concept.{channel}.{atlas}.{label}'
    b={'name':name,'parent':parent,'pivot':list(pivot),'cubes':cubes}
    if rotation:b['rotation']=list(rotation)
    g['bones'].append(b)
    return name

def skeleton(source,school,piece):
    out=copy.deepcopy(source);g=out['minecraft:geometry'][0]
    g['description'].update(identifier=f'geometry.arcanum.concept_{school}_{piece}',texture_width=128,
                            texture_height=128,visible_bounds_width=4,visible_bounds_height=6.5,
                            visible_bounds_offset=[0,2.3,0])
    for b in g['bones']:b['cubes']=[];b.pop('rotation',None)
    return out,g

def trim_region(school):
    if school=='nature':return tile(1,0)
    if school=='ice':return (24,32,8,32)
    return (0,64,16,32)

def coat_front(origin,size,school):
    c=box(origin,size,tile(0,SCHOOLS[school]))
    # One coherent32px front texture spans the entire jacket and split skirt.
    # The coat's opening removes its middle; it never duplicates both halves.
    x,y,z=origin;w,h,d=size
    u=(x+4.45)/8.9*32;du=w/8.9*32
    v=SCHOOLS[school]*32+(23.7-(y+h))/21.7*32;dv=h/21.7*32
    c['uv']['north']=uv(max(0,u),max(SCHOOLS[school]*32,v),du,dv)
    return c

def cone_cubes(y,width,height,rect):
    cut=min(1,width/5)
    return [box([-width/2+cut,y,-width/2],[width-2*cut,height,width],rect),
            box([-width/2,y,-width/2+cut],[cut,height,width-2*cut],rect),
            box([width/2-cut,y,-width/2+cut],[cut,height,width-2*cut],rect)]

def belt(g,school):
    leather=tile(0,3);metal=tile(1 if school=='nature' else 2,3)
    shapes=[box([-4.55,12.6,-3.05],[9.1,1.55,0.5],leather),box([-4.55,12.6,2.6],[9.1,1.55,0.45],leather),
            box([-4.6,12.6,-2.6],[0.45,1.55,5.2],leather),box([4.15,12.6,-2.6],[0.45,1.55,5.2],leather)]
    part(g,'accessory','cloth','LeatherBelt',shapes)
    buckle=[box([-1.25,12.45,-3.6],[2.5,0.4,0.45],metal),box([-1.25,13.9,-3.6],[2.5,0.4,0.45],metal),
            box([-1.25,12.8,-3.6],[0.4,1.1,0.45],metal),box([0.85,12.8,-3.6],[0.4,1.1,0.45],metal)]
    part(g,'accessory','cloth','BuckleFrame',buckle)
    part(g,'accessory','detail','BuckleGem',[plane([-0.9,12.6,-3.85],[1.8,1.7],tile(0 if school=='nature' else 2,3))])

def make_body(source,school):
    out,g=skeleton(source,school,'robe_armor');row=SCHOOLS[school]
    main=tile(0,row);inner=tile(1,row);trim=trim_region(school);leather=tile(0,3)
    # A lined open jacket: solid back/sides, real front panels and an inner shirt.
    part(g,'cloth','cloth','JacketBack',[box([-4.4,13.5,1.9],[8.8,10.3,0.8],main),
         box([-4.4,13.5,-2.2],[0.7,10.3,4.1],main),box([3.7,13.5,-2.2],[0.7,10.3,4.1],main)])
    part(g,'trim','cloth','InnerShirt',[box([-3.8,13.5,-2.3],[7.6,10.2,0.55],inner)])
    part(g,'cloth','cloth','OpenJacketFront',[coat_front([-4.4,13.8,-2.85],[3.35,9.9,0.65],school),
         coat_front([1.05,13.8,-2.85],[3.35,9.9,0.65],school)])
    lapel_width=1.4 if school=='nature' else 1.1
    part(g,'trim','cloth','BroadLapels',[box([-0.3-lapel_width,14.3,-3.05],[lapel_width,9,0.3],trim),
         box([0.3,14.3,-3.05],[lapel_width,9,0.3],trim)])
    # Four substantial overlapping panels. Cream lining is a second volume,
    # rather than dozens of repeated strips along every exposed edge.
    flare=7 if school=='nature' else 8 if school=='ice' else 9
    for side in (-1,1):
        label='Left' if side<0 else 'Right';x=-4.45 if side<0 else 0.45
        n=part(g,'cloth','cloth','CoatFront'+label,[coat_front([x,2,-2.9],[4,11.7,0.75],school)],
               pivot=(side*2.4,13.7,-2.55),rotation=[0,0,side*flare])
        lining_width=1.2 if school=='nature' else 0.85
        part(g,'trim','cloth','CoatLining'+label,[box([-0.2-lining_width if side<0 else 0.2,1.75,-3.18],[lining_width,11.85,0.3],trim),
             box([x,1.8,-3.15],[4,0.65,0.28],trim)],parent=n)
        part(g,'cloth','cloth','CoatBack'+label,[box([-4.6 if side<0 else 0.25,2.35,2.4],[4.35,11.35,0.75],main,mirror=side<0)],
             pivot=(side*2.4,13.7,2.6),rotation=[0,0,side*(flare-1)])
        part(g,'cloth','cloth','CoatSideFill'+label,[box([-4.6 if side<0 else 3.85,2.35,-2.2],[0.75,11.35,4.9],main)],
             pivot=(side*4.2,13.7,0),rotation=[0,0,side*(flare-1)])
    part(g,'cloth','cloth','PointedTabard',[box([-1.3,3,-3.3],[2.6,9.5,0.45],tile(3,row)),
         box([-0.9,2.4,-3.3],[1.8,0.75,0.45],tile(3,row)),box([-0.45,1.95,-3.3],[0.9,0.55,0.45],tile(3,row))])
    # Standard player arms are enclosed by lined cloth, with one shoulder cape
    # and one cuff each. The sleeve silhouette stays broad and uninterrupted.
    for side in (-1,1):
        label='Left' if side>0 else 'Right';parent='armor'+label+'Arm'
        part(g,'trim' if school=='nature' else 'cloth','cloth','Sleeve'+label,
             [box([side*6-2.4,12.15,-2.4],[4.8,11.5,4.8],inner if school=='nature' else main)],parent)
        part(g,'cloth','cloth','Cuff'+label,[box([side*6-2.65,12.15,-2.65],[5.3,1.8,5.3],main)],parent)
        part(g,'trim','cloth','CuffLining'+label,[box([side*6-2.7,11.8,-2.7],[5.4,0.65,5.4],trim)],parent)
        mantle=part(g,'cloth','cloth','ShortMantle'+label,
                    [box([side*5.8-2.9,22.6,-2.95],[5.8,1.45,5.9],main)],parent,
                    pivot=(side*4.2,23.2,0),rotation=[0,0,side*7])
        if school=='nature':
            part(g,'accessory','detail','LeafMantle'+label,[plane([side*5.8-3.2,20.5,-3.25],[6.4,4.1],tile(2,0)),
                 plane([side*5.8-3,21,3.25],[6,3.4],tile(2,0))],mantle)
        elif school=='ice':
            part(g,'trim','detail','SnowMantle'+label,[plane([side*5.8-3.15,20.8,-3.3],[6.3,4.2],tile(1,1))],mantle)
    # A short neck shawl has enough volume to meet the player's neck cleanly.
    part(g,'trim','cloth','SoftCollar',[box([-4.5,22.9,1.45],[9,1.25,1.3],trim),
         box([-4.5,22.3,-3.15],[4.65,1.6,0.75],trim,rotation=[0,0,-16],pivot=[-4.5,23.5,-3.15]),
         box([-0.15,22.3,-3.15],[4.65,1.6,0.75],trim,rotation=[0,0,16],pivot=[4.5,23.5,-3.15])])
    belt(g,school)
    # Solid, independent trouser legs and boots: no alpha mask can erase feet.
    for side in (-1,1):
        label='Left' if side>0 else 'Right';x=0 if side>0 else -4
        part(g,'fixed','cloth','Trouser'+label,[box([x,0.3,-2],[4,11.7,4],tile(3,3),inflate=0.04)],'armor'+label+'Leg')
        # Cover the vanilla4px leg on its outer/back surfaces while keeping an
        # explicit0.1px dark centre seam between independent left/right toes.
        bx=0.05 if side>0 else -4.35
        boot_region=tile(3,3) if school=='ice' else leather
        shaft_x=bx if side>0 else bx+0.1
        part(g,'accessory','cloth','Boot'+label,[box([bx,0,-2.8],[4.3,2.5,5.1],boot_region),
             box([shaft_x,2.3,-2.35],[4.2,3.2,4.7],boot_region),box([bx,4.8,-2.4],[4.3,0.65,4.8],boot_region)],'armor'+label+'Boot')
    gemcol=0 if school=='nature' else 2
    part(g,'accessory','cloth','PendantCore',[box([-0.65,19.65,-3.8],[1.3,1.3,0.5],tile(1 if school=='nature' else 2,3),
         rotation=[0,0,45],pivot=[0,20.3,-3.55])])
    part(g,'accessory','detail','PendantFace',[plane([-1.35,19,-4.1],[2.7,2.7],tile(gemcol,3))])
    if school=='nature':
        part(g,'accessory','detail','CollarLeaves',[plane([-4.5,21.3,-3.55],[3.5,3.5],tile(0,0)),
             plane([1.5,21.3,-3.55],[3.5,3.5],tile(0,0),mirror=True)])
        for side in (-1,1):
            label='Left' if side<0 else 'Right';parent='concept.cloth.cloth.CoatFront'+label
            part(g,'accessory','detail','CoatVine'+label,[plane([-4.5 if side<0 else 2.4,2.5,-3.35],[2.2,9.5],tile(3,0),mirror=side>0)],parent)
        part(g,'accessory','cloth','HerbPouchCore',[box([-6.4,8.8,-2.2],[2.3,3.1,2.3],leather)])
        part(g,'accessory','detail','HerbPouchFace',[plane([-6.55,8.9,-2.5],[2.6,3],tile(1,3))])
    elif school=='ice':
        part(g,'trim','detail','SnowCollar',[plane([-4.5,21.65,-3.5],[4.5,3.3],tile(1,1)),plane([0,21.65,-3.5],[4.5,3.3],tile(1,1),mirror=True)])
        part(g,'accessory','detail','ChestSnowflake',[plane([-1.6,20.1,-4.3],[3.2,3.2],tile(2,1))])
    else:
        # Three broad scarf segments curve from the same right-shoulder knot.
        a=part(g,'trim','cloth','ScarfUpper',[box([2.1,19.9,3.15],[3.1,3.7,0.65],tile(3,2))],
               pivot=(3.6,23.4,3.15),rotation=[-9,0,12])
        b=part(g,'trim','cloth','ScarfMiddle',[box([2.4,14.3,3.3],[3.1,5.8,0.65],tile(3,2))],a,
               pivot=(3.9,20,3.3),rotation=[-12,0,15])
        c=part(g,'trim','cloth','ScarfLower',[box([2.8,8.9,3.5],[3,5.6,0.6],tile(3,2))],b,
               pivot=(4.3,14.4,3.5),rotation=[-9,0,10])
        part(g,'trim','detail','ScarfTaper',[plane([2.75,5.3,3.1],[3.1,4.2],tile(2,2))],c)
    return out

def hat_band(g,parent,school):
    leather=tile(0,3)
    part(g,'accessory','cloth','HatLeatherBand',[box([-5.2,31.6,-5.2],[10.4,1.5,0.45],leather),
         box([-5.2,31.6,4.75],[10.4,1.5,0.45],leather),box([-5.2,31.6,-4.75],[0.45,1.5,9.5],leather),
         box([4.75,31.6,-4.75],[0.45,1.5,9.5],leather)],parent)

def make_hat(source,school):
    out,g=skeleton(source,school,'robe_hat');row=SCHOOLS[school];fabric=tile(2,row)
    w=21 if school=='nature' else 20
    brim=[]
    for x,width,depth in ((-w/2,2,w-5),(-w/2+2,w-4,w),(w/2-2,2,w-5)):
        brim.append(box([x,30.7,-depth/2],[width,0.55,depth],fabric))
    brimnode=part(g,'cloth','cloth','WideBrim',brim,'armorHead',pivot=(0,31,0),rotation=[-3,0,-2])
    if school=='ice':
        base=part(g,'cloth','cloth','HatBase',[box([-5,31.2,-5],[10,3.8,10],fabric)],'armorHead')
        mid=part(g,'cloth','cloth','HatCrown',[box([-3.6,34.8,-3.6],[7.2,3.8,7.2],fabric)],base,pivot=(0,34.8,0),rotation=[-2,0,-3])
        # The entire tip is crystal, not a normal cone with a fence glued on.
        # This reviewed opaque central facet of the shard texture supplies
        # real icy volume without borrowing the diagonal fabric folds.
        crystal_facet=(13,42,9,17)
        tip=part(g,'accessory','detail','CrystalTipCore',[box([-2.2,38.2,-2.2],[4.4,2.6,4.4],crystal_facet),
             box([-1.3,40.7,-1.3],[2.6,2.9,2.6],crystal_facet),box([-0.45,43.4,-0.45],[0.9,2.8,0.9],crystal_facet)],mid,
             pivot=(0,38.2,0),rotation=[0,0,-8])
        part(g,'accessory','detail','CrystalTipFacet',[plane([-2.75,38.15,-2.55],[5.5,8.2],tile(0,1))],tip)
        for side in (-1,1):
            shard=part(g,'accessory','detail','IntegratedShard'+str(side),[box([side*3-1,34.3,-3.8],[2,2.8,2],crystal_facet),
                 box([side*3-0.5,37,-3.35],[1,2.7,1.1],crystal_facet)],base,pivot=(side*3,34.3,-3.5),rotation=[0,0,side*13])
            part(g,'accessory','detail','ShardFacet'+str(side),[plane([side*3-1.6,34.2,-4.15],[3.2,5.7],tile(0,1))],shard)
        part(g,'accessory','detail','IceBrimFringe',[plane([-9.5,27.6,-9.2],[9.5,4.1],tile(3,1)),
             plane([0,27.6,-9.2],[9.5,4.1],tile(3,1),mirror=True)],brimnode)
        part(g,'accessory','detail','HatSnowflake',[plane([1.7,31.1,-5.6],[3.8,3.8],tile(2,1))],base)
    else:
        base=part(g,'cloth','cloth','HatBase',cone_cubes(31.2,10,3.8,fabric),'armorHead',pivot=(0,31.2,0),rotation=[-2,0,-2])
        middle=part(g,'cloth','cloth','HatMiddle',cone_cubes(34.9,7.6,4,fabric),base,pivot=(0,34.9,0),rotation=[-2,0,-5])
        crown=part(g,'cloth','cloth','HatCurve',cone_cubes(38.8,5.2,3.8,fabric),middle,pivot=(0,38.8,0),rotation=[-2,0,-11])
        tip=part(g,'cloth','cloth','HatHook',[box([-1.6,42.5,-1.6],[3.2,1.5,3.2],fabric),
             box([-0.95,43.9,-0.95],[1.9,1.25,1.9],fabric),box([-0.4,45.05,-0.4],[0.8,1.2,0.8],fabric)],
             crown,pivot=(0,42.5,0),rotation=[-2,0,-18])
    hat_band(g,base,school)
    if school=='nature':
        part(g,'accessory','detail','FlowersLeft',[plane([-5.9,31.4,-5.7],[5.5,4],tile(1,0))],base)
        part(g,'accessory','detail','LeafClusterBand',[plane([2.1,31.8,-5.65],[4.2,3.5],tile(0,0))],base)
        part(g,'accessory','detail','BrimLeaves',[plane([-8.6,29.8,-8.7],[4.7,3.4],tile(0,0)),
             plane([4.1,30,-8.7],[4.7,3.4],tile(0,0),mirror=True)],brimnode)
        part(g,'accessory','detail','TrailingHatVine',[plane([-8.8,25.7,-2],[2.7,6.1],tile(3,0))],brimnode)
        part(g,'accessory','detail','ClimbingHatVine',[plane([-4.6,34,-4.05],[3.6,7.2],tile(3,0))],middle)
    elif school=='wind':
        # Both shafts begin at this single clasp on the same side of the band.
        clasp=part(g,'accessory','cloth','FeatherClaspCore',[box([3.4,31.65,-5.9],[1.7,1.8,0.65],tile(1,3))],base)
        part(g,'accessory','detail','FeatherClaspFace',[plane([3.15,31.45,-6.3],[2.2,2.2],tile(0,3))],clasp)
        part(g,'accessory','detail','LongPlume',[plane([1.7,32.1,-5.8],[6,9],tile(0,2),rotation=[0,18,-14],pivot=[4.55,32.1,-5.8])],clasp)
        part(g,'accessory','detail','ShortPlume',[plane([2.6,32.1,-6],[4,6],tile(1,2),rotation=[0,-16,-35],pivot=[4.55,32.1,-6])],clasp)
    return out

def validate(model,source):
    g=model['minecraft:geometry'][0];by_name={b['name']:b for b in g['bones']};count=0;planes=0
    assert g['description']['texture_width']==g['description']['texture_height']==128
    assert len(by_name)==len(g['bones'])
    native={b['name'] for b in source['minecraft:geometry'][0]['bones']}
    assert native.issubset(by_name)
    for b in g['bones']:
        if b['name'] in native:assert not b.get('cubes'), 'Native garment cube leaked into concept'
        seen={b['name']};p=b
        while 'parent' in p:
            assert p['parent'] in by_name and p['parent'] not in seen
            seen.add(p['parent']);p=by_name[p['parent']]
        if b.get('cubes'):assert b['name'].startswith('concept.')
        for c in b.get('cubes',[]):
            count+=1;planes+=0 in c['size'];assert all(math.isfinite(v) for v in c['origin']+c['size'])
            assert all(v>=0 for v in c['size'])
            for face in c['uv'].values():
                for a,d in zip(face['uv'],face['uv_size']):assert 0<=min(a,a+d)<=max(a,a+d)<=128
            if 0 in c['size']:assert tuple(c['uv'])==('north',), 'Duplicate cutout surface'
    return count,planes

def main():
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('--schools',nargs='+',choices=tuple(SCHOOLS));parser.add_argument('--check',action='store_true');args=parser.parse_args()
    source={}
    with ZipFile(JAR) as z:
        for stem,digest in HASHES.items():
            data=z.read('assets/irons_spellbooks/geo/'+stem+'.geo.json');assert hashlib.sha256(data).hexdigest()==digest;source[stem]=json.loads(data)
    for school in args.schools or tuple(SCHOOLS):
        total=0
        for piece,factory,stem in (('armor',make_body,'wizard_armor'),('hat',make_hat,'wizard_armor_hat')):
            model=factory(source[stem],school);count,planes=validate(model,source[stem]);total+=count
            data=json.dumps(model,indent=2,ensure_ascii=False)+'\n';path=OUTPUT/f'{school}_robe_{piece}.geo.json'
            if args.check:assert path.read_text(encoding='utf-8')==data,f'Stale {path}'
            else:path.write_text(data,encoding='utf-8',newline='\n')
            print(f'{school}/{piece}: {count} geometry pieces, {planes} cutout planes, original cubes cleared, atlas128')
        assert 60<=total<=130, f'Concept density unexpected: {total}'
    print('Concept robe geometry validated; only selected Nature/Ice/Wind files written.')

if __name__=='__main__':main()
