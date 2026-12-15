#!/usr/bin/env python3
"""Rebuild fourteen tailored wizard sets from the user's latest references.

Iron's original animation/slot skeleton is retained, with every garment cube
replaced. New geometry has ankle-length overlapping panels, embossed piping,
folded sleeves, graduated mantles, V collars, belts, pointed tabards and crooked
six-segment cones on thick octagonal brims. The Arcanum-owned grayscale96 atlas
uses 24x24tiles. Explicit UV crops give about2texels per modelpixel; embroidered
strips use reviewed motif regions. Accessories select external vanilla textures.
Source skeleton: Iron431, Iron's Spells 'n Spellbooks1.21.1-3.16.3,
https://github.com/iron431/irons-spells-n-spellbooks . No bitmap is copied.
Run: python tools/generate_elemental_models.py [--check]
"""
from __future__ import annotations
import argparse,copy,hashlib,json,math
from pathlib import Path
from zipfile import ZipFile
from elemental_accessories import SUMMARY,add_accessories,add_reference_ornaments

PROJECT=Path(__file__).resolve().parents[1]
OUTPUT=PROJECT/'src/main/resources/assets/arcanum/geo'
SOURCE_JAR=PROJECT/'local-mods/irons_spellbooks-1.21.1-3.16.3.jar'
SOURCE_HASHES={'wizard_armor':'0b29ead4fe7b32f684bcc1b41e7bfa194a204c144f4bda05246562895ee42d0d','wizard_armor_hat':'e8fce9c8b00d88ebdb95c8f4274890af536bec65fc229c57efe28e5e0aa6f15f'}
DESIGNS={
 'arcane':dict(brim=21,bend=(-5,-8,-12,-18,-24,-30),lean=(0,0,-3,-4,-5,-7),flare=5,floor=2.1,fabric=(1,2)),
 'earth':dict(brim=22,bend=(-3,-5,-10,-17,-23,-25),lean=(0,2,3,4,4,5),flare=6,floor=2.3,fabric=(2,2)),
 'fire':dict(brim=21,bend=(0,-3,-7,-12,-19,-24),lean=(0,0,-2,-3,-4,-4),flare=7,floor=2.2,fabric=(0,1)),
 'gravity':dict(brim=22,bend=(-3,-6,-10,-16,-23,-28),lean=(0,0,1,3,5,6),flare=6,floor=2.1,fabric=(3,1)),
 'holy':dict(brim=21,bend=(-2,-4,-8,-13,-19,-25),lean=(0,0,0,1,2,3),flare=5,floor=1.9,fabric=(3,0)),
 'ice':dict(brim=22,bend=(0,0,-2,-4,-6,-8),lean=(0,0,0,0,0,0),flare=7,floor=2.1,fabric=(0,3)),
 'lightning':dict(brim=21,bend=(-1,-3,-6,-10,-12,-18),lean=(0,2,5,9,-5,-7),flare=6,floor=2.1,fabric=(0,1)),
 'nature':dict(brim=23,bend=(-3,-7,-12,-17,-24,-28),lean=(0,0,2,3,4,6),flare=8,floor=1.9,fabric=(2,2)),
 'necromancy':dict(brim=22,bend=(-3,-7,-12,-18,-24,-31),lean=(0,-1,-2,-4,-6,-8),flare=6,floor=1.7,fabric=(1,2)),
 'summoning':dict(brim=22,bend=(-3,-6,-10,-15,-21,-26),lean=(0,0,1,2,3,5),flare=7,floor=2.1,fabric=(2,2)),
 'time':dict(brim=21,bend=(-3,-5,-10,-15,-20,-27),lean=(0,0,-1,-2,-3,-5),flare=7,floor=2,fabric=(1,2)),
 'void':dict(brim=23,bend=(-2,-5,-9,-15,-21,-28),lean=(0,-2,-3,-5,-7,-9),flare=8,floor=1.7,fabric=(1,2)),
 'water':dict(brim=23,bend=(-3,-6,-10,-15,-20,-26),lean=(0,1,2,3,4,5),flare=8,floor=2,fabric=(3,2)),
 'wind':dict(brim=23,bend=(0,-4,-9,-15,-22,-30),lean=(0,1,2,3,5,7),flare=9,floor=1.9,fabric=(0,3)),
}

def tile_faces(size,tile=(0,0),motif=None):
 w,h,d=size;result={}
 for face,a,b in (('north',w,h),('south',w,h),('east',d,h),('west',d,h),('up',w,d),('down',w,d)):
  if not a or not b:continue
  if motif=='vertical':uv,extent=[9,24],[6,24]
  elif motif=='horizontal':uv,extent=[24,32],[24,8]
  elif motif=='diamond':uv,extent=[48,24],[24,24]
  else:
   tw,th=min(24,max(1,round(a*2))),min(24,max(1,round(b*2)))
   uv=[tile[0]*24+(24-tw)//2,tile[1]*24+(24-th)//2];extent=[tw,th]
  result[face]={'uv':uv,'uv_size':extent}
 return result

def cube(origin,size,*,tile=(0,0),motif=None,rotation=None,pivot=None):
 item={'origin':list(origin),'size':list(size),'uv':tile_faces(size,tile,motif)}
 if rotation:item.update(rotation=list(rotation),pivot=list(pivot or origin))
 return item

def bone(geo,name,parent,cubes,pivot=(0,24,0),rotation=None):
 existing=next((b for b in geo['bones'] if b['name']==name),None)
 item=existing if existing is not None else {'name':name,'parent':parent}
 item.update(pivot=list(pivot),cubes=cubes)
 if rotation:item['rotation']=list(rotation)
 else:item.pop('rotation',None)
 if existing is None:geo['bones'].append(item)

def skeleton(source,school,suffix):
 result=copy.deepcopy(source);geo=result['minecraft:geometry'][0]
 geo['description'].update(identifier=f'geometry.arcanum.{school}_robe_{suffix}',texture_width=96,texture_height=96,visible_bounds_width=4,visible_bounds_height=7,visible_bounds_offset=[0,2.5,0])
 for item in geo['bones']:item['cubes']=[];item.pop('rotation',None)
 return result,geo

def make_hat(source,school,design):
 result,geo=skeleton(source,school,'hat');width=design['brim'];brim=[]
 # Five non-overlapping slices give the brim an octagonal outline and0.5depth.
 for x,w,d in ((-width/2,2,width-6),(-width/2+2,2,width-2),(-width/2+4,width-8,width),(width/2-4,2,width-2),(width/2-2,2,width-6)):
  brim.append(cube([x,31.1,-d/2],[w,0.5,d],tile=(0,3) if school=='ice' else (0,0)))
 bone(geo,'dyeTailoredBrim','armorHead',brim,(0,31.35,0),[-2,0,design['lean'][0]])
 rim=[]
 for side in (-1,1):
  rim += [cube([-width/2+4,31.56,side*width/2-0.25],[width-8,0.22,0.4],tile=(1,3)),cube([-width/2+2,31.56,side*(width-2)/2-0.2],[2,0.22,0.35]),cube([width/2-4,31.56,side*(width-2)/2-0.2],[2,0.22,0.35]),cube([side*width/2-0.2,31.56,-(width-6)/2],[0.35,0.22,width-6])]
 bone(geo,'armorTailoredBrimPiping','dyeTailoredBrim',rim)
 y=31.6;parent='armorHead'
 for i,(w,h) in enumerate(zip((10.8,9.1,7.3,5.6,3.8,2),(3.4,3.2,3,2.8,2.5,2))):
  name=f'dyeHat{i+1}' if i<3 else f'dyeTailoredCone{i+1}';cut=min(1,w/5)
  shapes=[cube([-w/2+cut,y,-w/2],[w-2*cut,h,w],tile=(0,3) if school=='ice' else (3,0)),cube([-w/2,y,-w/2+cut],[cut,h,w-2*cut],tile=(0,3) if school=='ice' else (1,0)),cube([w/2-cut,y,-w/2+cut],[cut,h,w-2*cut],tile=(0,3) if school=='ice' else (1,0))]
  # The references curl sideways in the front view. X adds only a mild lean;
  # progressive Z bends carry the recognizable wizard-hat hook.
  direction=1 if school in {'arcane','earth','holy','lightning','summoning','water'} else -1
  bone(geo,name,parent,shapes,(0,y,0),[design['lean'][i]*0.4,0,design['bend'][i]*direction])
  seam=[cube([-w/2+cut,y+h-0.2,-w/2-0.12],[w-2*cut,0.24,0.22]),cube([-w/2+cut,y+h-0.2,w/2-0.08],[w-2*cut,0.24,0.22]),cube([-w/2-0.08,y+h-0.2,-w/2+cut],[0.2,0.24,w-2*cut]),cube([w/2-0.12,y+h-0.2,-w/2+cut],[0.2,0.24,w-2*cut])]
  bone(geo,f'dyeConeRaisedSeam{i+1}',name,seam);parent=name;y+=h-0.1
 band=[cube([-5.6,32,-5.6],[11.2,1.35,0.4],tile=(2,0)),cube([-5.6,32,5.2],[11.2,1.35,0.4],tile=(2,0)),cube([-5.6,32,-5.2],[0.4,1.35,10.4],tile=(2,0)),cube([5.2,32,-5.2],[0.4,1.35,10.4],tile=(2,0))]
 bone(geo,'elementAccessory.leather.TailoredHatBand','dyeHat1',band)
 clasp=[cube([-1.3,32,-6],[2.6,0.35,0.35],tile=(1,3)),cube([-1.3,33.15,-6],[2.6,0.35,0.35],tile=(1,3)),cube([-1.3,32.25,-6],[0.35,1.1,0.35],tile=(1,3)),cube([0.95,32.25,-6],[0.35,1.1,0.35],tile=(1,3))]
 bone(geo,'armorHatEmbossedClasp','dyeHat1',clasp)
 add_accessories(geo,school,hat=True)
 for b in geo['bones']:
  if b['name'].startswith('elementAccessory.'):
   for c in b['cubes']:
    if c['origin'][2]<-3:
     c['origin'][2]-=0.65
     if 'pivot' in c:c['pivot'][2]-=0.65
 add_reference_ornaments(geo,school,hat=True)
 return result

def coat_panel(geo,name,origin,size,rotation,pivot,design,front=False):
 bone(geo,'dyeCoatPanel'+name,'armorBody',[cube(origin,size,tile=design['fabric'])],pivot,rotation)
 x,y,z=origin;w,h,d=size
 if front or name.startswith('Back'):
  face=z-0.22 if front else z+d+0.02
  borders=[cube([x-0.05,y,face],[0.55,h,0.2],motif='vertical'),cube([x+w-0.5,y,face],[0.55,h,0.2],motif='vertical'),cube([x,y-0.08,face],[w,0.55,0.2],motif='horizontal')]
 else:
  edge=x-0.2 if x<0 else x+w
  borders=[cube([edge,y,z],[0.2,h,0.5],motif='vertical'),cube([edge,y,z+d-0.5],[0.2,h,0.5],motif='vertical'),cube([edge,y-0.08,z],[0.2,0.55,d],motif='horizontal')]
 bone(geo,'armorCoatPiping'+name,'dyeCoatPanel'+name,borders)
 fold=cube([x+w/2-0.25,y+0.5,z-0.11 if front else z+0.08],[0.5,h-1,0.28 if front else max(0.25,d-0.15)],tile=(1,0))
 if name.startswith('Side'):fold=cube([x-0.08,y+0.5,z+d/2-0.28],[w+0.16,h-1,0.55],tile=(1,0))
 bone(geo,'dyeCoatFold'+name,'dyeCoatPanel'+name,[fold])

def sleeves_and_mantle(geo):
 for side in (-1,1):
  label='Left' if side>0 else 'Right';parent=f'armor{label}Arm';sleeves=[];seams=[]
  for i in range(4):
   y=12+i*2.7;width=5.7-i*0.3
   sleeves.append(cube([side*6-width/2,y,-width/2],[width,2.8,width],tile=(1,0)))
   if i in (0,2):seams += [cube([side*6-width/2-0.08,y-0.05,-width/2-0.12],[width+0.16,0.65,0.25],motif='horizontal'),cube([side*6-width/2-0.08,y-0.05,width/2-0.12],[width+0.16,0.65,0.25],motif='horizontal'),cube([side*6-width/2-0.12,y-0.05,-width/2],[0.25,0.65,width],motif='horizontal'),cube([side*6+width/2-0.12,y-0.05,-width/2],[0.25,0.65,width],motif='horizontal')]
  bone(geo,'dyeTailoredSleeve'+label,parent,sleeves);bone(geo,'armorSleeveBraids'+label,parent,seams)
  mantle=[];border=[]
  for level in range(3):
   width=5.8-level*0.55;y=22.7+level*0.65;x=side*5.7-width/2
   mantle.append(cube([x,y,-2.9+level*0.2],[width,0.8,5.8-level*0.4],tile=(3,0)))
   border += [cube([x,y+0.1,-3+level*0.2],[width,0.35,0.2],motif='horizontal'),cube([side*5.7+side*width/2-0.2,y+0.1,-2.8+level*0.2],[0.4,0.35,5.6-level*0.4])]
  bone(geo,'dyeSteppedMantle'+label,parent,mantle,(side*4.5,23.5,0),[0,0,side*5]);bone(geo,'armorMantlePiping'+label,'dyeSteppedMantle'+label,border)

def make_armor(source,school,design):
 result,geo=skeleton(source,school,'armor')
 for side in (-1,1):
  label='Left' if side>0 else 'Right';x=0 if side>0 else -4
  trouser=cube([x,0.3,-2],[4,11.5,4],tile=(2,0));trouser['inflate']=0.045
  bone(geo,'elementAccessory.dark.TailoredTrouser'+label,'armor'+label+'Leg',[trouser])
  bone(geo,'elementAccessory.leather.TailoredBoot'+label,'armor'+label+'Boot',[cube([x-0.2,0,-2.65],[4.4,3.2,5.1],tile=(2,0))])
  bone(geo,'armorBootCuff'+label,'armor'+label+'Boot',[cube([x-0.25,2.7,-2.7],[4.5,0.55,0.3],motif='horizontal')])
 torso=[cube([-4.25,13.1,-2.25],[8.5,10.5,4.5],tile=(1,0)),cube([-4.35,14.2,-2.85],[3.75,9.5,0.65],tile=design['fabric']),cube([0.6,14.2,-2.85],[3.75,9.5,0.65],tile=design['fabric']),cube([-3.9,15,2.3],[7.8,8.3,0.4],tile=design['fabric'])]
 bone(geo,'dyeTailoredTorso','armorBody',torso)
 lapels=[]
 for side in (-1,1):lapels += [cube([side*1.8-0.45,16,-3.12],[0.9,7.4,0.32],motif='vertical'),cube([side*3.7-0.3,14.5,-3.08],[0.6,8.8,0.25],tile=(1,3))]
 bone(geo,'armorEmbroideredLapels','armorBody',lapels)
 collar=[cube([-4.4,23,1.5],[8.8,1.2,1.2],tile=(3,0)),cube([-4.5,22.25,-3.1],[4.5,1.55,0.65],rotation=[0,0,-18],pivot=[-4.4,23.2,-3.1],tile=(3,0)),cube([0,22.25,-3.1],[4.5,1.55,0.65],rotation=[0,0,18],pivot=[4.4,23.2,-3.1],tile=(3,0))]
 bone(geo,'dyeFoldedVCollar','armorBody',collar)
 bone(geo,'armorVCollarBraid','armorBody',[cube([-4.5,22.1,-3.37],[4.7,0.5,0.25],rotation=[0,0,-18],pivot=[-4.4,23.2,-3.1],motif='horizontal'),cube([-0.2,22.1,-3.37],[4.7,0.5,0.25],rotation=[0,0,18],pivot=[4.4,23.2,-3.1],motif='horizontal')])
 floor=design['floor'];h=14-floor
 for side in (-1,1):
  label='Left' if side<0 else 'Right';angle=side*design['flare']
  coat_panel(geo,'Front'+label,[-4.3 if side<0 else 0.3,floor,-2.9],[4,h,0.7],[0,0,angle],[side*2.3,14,-2.6],design,True)
  coat_panel(geo,'Back'+label,[-4.5 if side<0 else 0.2,floor+0.25,2.55],[4.3,h-0.25,0.7],[0,0,angle],[side*2.3,14,2.8],design)
  coat_panel(geo,'Side'+label,[-4.8 if side<0 else 4.1,floor+0.4,-2.1],[0.7,h-0.4,4.5],[0,0,angle],[side*4.4,14,0],design)
 tabard=[cube([-1.35,floor+0.6,-3.25],[2.7,10.2,0.45],motif='diamond'),cube([-1.05,floor+0.15,-3.25],[2.1,0.6,0.45]),cube([-0.7,floor-0.2,-3.25],[1.4,0.5,0.45]),cube([-0.35,floor-0.45,-3.25],[0.7,0.45,0.45])]
 bone(geo,'dyePointedTabard','armorBody',tabard)
 bone(geo,'armorTabardSideBraid','armorBody',[cube([-1.45,floor+0.5,-3.51],[0.4,10.4,0.25],motif='vertical'),cube([1.05,floor+0.5,-3.51],[0.4,10.4,0.25],motif='vertical')])
 sleeves_and_mantle(geo)
 belt=[cube([-4.6,12.65,-3.1],[9.2,1.5,0.5],tile=(2,0)),cube([-4.6,12.65,2.7],[9.2,1.5,0.45],tile=(2,0)),cube([-4.65,12.65,-2.7],[0.5,1.5,5.4],tile=(2,0)),cube([4.15,12.65,-2.7],[0.5,1.5,5.4],tile=(2,0))]
 bone(geo,'elementAccessory.leather.TailoredWaistBelt','armorBody',belt)
 buckle=[cube([-1.5,12.45,-3.65],[3,0.45,0.4],tile=(1,3)),cube([-1.5,14,-3.65],[3,0.45,0.4],tile=(1,3)),cube([-1.5,12.8,-3.65],[0.45,1.3,0.4],tile=(1,3)),cube([1.05,12.8,-3.65],[0.45,1.3,0.4],tile=(1,3)),cube([-0.25,12.8,-3.85],[0.5,1.2,0.3],tile=(1,3))]
 bone(geo,'armorEmbossedBuckle','armorBody',buckle)
 add_accessories(geo,school)
 for b in geo['bones']:
  if b['name'].startswith('elementAccessory.') and b.get('parent')=='armorBody':
   for c in b['cubes']:
    if abs(c['origin'][0])>4.2 and c['origin'][1]<17 and 'TailoredWaistBelt' not in b['name']:
     c['origin'][1]-=1.5;c['origin'][2]-=1.6
     if 'pivot' in c:c['pivot'][1]-=1.5;c['pivot'][2]-=1.6
    if c['origin'][2]<-3:
     c['origin'][2]-=0.4
     if 'pivot' in c:c['pivot'][2]-=0.4
 add_reference_ornaments(geo,school)
 return result

def validate(model,source):
 geo=model['minecraft:geometry'][0];bones=geo['bones'];by_name={b['name']:b for b in bones};count=0
 assert len(by_name)==len(bones),'Duplicate bone'
 assert {b['name'] for b in source['minecraft:geometry'][0]['bones']}.issubset(by_name),'Lost native skeleton'
 for b in bones:
  seen={b['name']};current=b
  while 'parent' in current:
   assert current['parent'] in by_name and current['parent'] not in seen,'Invalid hierarchy'
   seen.add(current['parent']);current=by_name[current['parent']]
  for c in b.get('cubes',[]):
   count+=1;assert all(math.isfinite(x) for x in c['origin']+c['size']),'Nonfinite cube'
   assert all(x>=0 for x in c['size']),'Negative size';assert isinstance(c['uv'],dict),'Explicit UV required'
   for f in c['uv'].values():
    for a,d in zip(f['uv'],f['uv_size']):assert 0<=min(a,a+d)<=max(a,a+d)<=96,'UV outside texture'
 return len(bones),count

def main():
 parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('--source-jar',type=Path,default=SOURCE_JAR);parser.add_argument('--output',type=Path,default=OUTPUT);parser.add_argument('--check',action='store_true');args=parser.parse_args();sources={}
 with ZipFile(args.source_jar) as jar:
  for name,expected in SOURCE_HASHES.items():
   data=jar.read(f'assets/irons_spellbooks/geo/{name}.geo.json');assert hashlib.sha256(data).hexdigest()==expected,'Unreviewed source';sources[name]=json.loads(data)
 if not args.check:args.output.mkdir(parents=True,exist_ok=True)
 for school,design in DESIGNS.items():
  totals=[]
  for suffix,factory,src in (('armor',make_armor,'wizard_armor'),('hat',make_hat,'wizard_armor_hat')):
   model=factory(sources[src],school,design);counts=validate(model,sources[src]);totals.append(counts[1]);data=json.dumps(model,indent=2,ensure_ascii=False)+'\n';target=args.output/f'{school}_robe_{suffix}.geo.json'
   if args.check:assert target.is_file() and target.read_text(encoding='utf-8')==data,f'Stale geometry {target}'
   else:target.write_text(data,encoding='utf-8',newline='\n')
  assert sum(totals)<=400,'Outfit too dense';print(f'{school:11} body{totals[0]:3} + hat{totals[1]:3} = {sum(totals):3} cubes; {SUMMARY[school]}')
 print('28 fully rebuilt tailored models validated: native skeleton, explicit96UV, hierarchy and400-cube outfit maximum.')

if __name__=='__main__':main()
