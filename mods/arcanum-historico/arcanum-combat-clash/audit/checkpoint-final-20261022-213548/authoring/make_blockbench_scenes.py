"""Create editable native Blockbench rigs. Textures are read from the user's installed game.
Run once; never overwrites an existing authored scene.
"""
from pathlib import Path
import base64, json, math, struct, uuid, zipfile

ROOT=Path(__file__).resolve().parent
OUT=ROOT/'blockbench'
PROFILE=Path(r'C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0')
MC=zipfile.ZipFile(Path(r'C:\Users\Alan\curseforge\minecraft\Install\versions\1.21.1\1.21.1.jar'))
SS=zipfile.ZipFile(next((PROFILE/'mods').glob('simplyswords*.jar')))
NS=uuid.UUID('50731463-c541-4711-a940-10df9bf923f5')
def uid(s): return str(uuid.uuid5(NS,s))
def add(a,b): return [a[i]+b[i] for i in range(3)]
def mul(a,b): return [[sum(a[i][k]*b[k][j] for k in range(3)) for j in range(3)] for i in range(3)]
def trans(a): return [list(x) for x in zip(*a)]
def norm(a):
 d=math.sqrt(sum(v*v for v in a));return [v/d for v in a]
def cross(a,b): return [a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]]
def matrix(v):
 x,y,z=map(math.radians,v);cx,sx,cy,sy,cz,sz=math.cos(x),math.sin(x),math.cos(y),math.sin(y),math.cos(z),math.sin(z)
 return [[cz*cy,cz*sy*sx-sz*cx,cz*sy*cx+sz*sx],[sz*cy,sz*sy*sx+cz*cx,sz*sy*cx-cz*sx],[-sy,cy*sx,cy*cx]]
def euler(r): return [math.degrees(math.atan2(r[2][1],r[2][2])),math.degrees(math.asin(max(-1,min(1,-r[2][0])))),math.degrees(math.atan2(r[1][0],r[0][0]))]
def sword_rotation(arm,blade):
 y=norm([-blade[0],-blade[1],blade[2]]);normal=[-1,0,0]
 dot=sum(a*b for a,b in zip(y,normal));z=norm([normal[i]-y[i]*dot for i in range(3)]);x=cross(y,z)
 return euler(mul(trans(matrix(arm)),trans([x,y,z])))
def java_rot(v): return [-math.degrees(v[0]),-math.degrees(v[1]),math.degrees(v[2])]

class Scene:
 def __init__(self,name,style,wa,wb,hammer=False):
  self.name=name;self.style=style;self.weapon_a=wa;self.weapon_b=wb;self.hammer=hammer
  self.groups=[];self.elements=[];self.outliner=[];self.textures=[];self.animations=[];self.map={};self.nodes={};self.bindings={}
 def texture(self,name,data):
  w,h=struct.unpack('>II',data[16:24]);i=len(self.textures)
  self.textures.append({'uuid':uid(self.name+name),'name':name,'id':str(i),'width':w,'height':h,'uv_width':w,'uv_height':h,'internal':True,'source':'data:image/png;base64,'+base64.b64encode(data).decode()})
  return i
 def group(self,key,name,origin,parent=None,rotation=None):
  g={'uuid':uid(self.name+key),'name':name,'origin':origin,'rotation':rotation or [0,0,0],'export':True,'visibility':True}
  self.groups.append(g);self.map[key]=g;node={'uuid':g['uuid'],'isOpen':True,'children':[]};self.nodes[key]=node
  (self.nodes[parent]['children'] if parent else self.outliner).append(node);return g
 def cube(self,key,lo,hi,texture,uv=(0,0),parent=None):
  w,h,d=[hi[i]-lo[i] for i in range(3)];u,v=uv
  rects={'north':[u+d,v+d,u+d+w,v+d+h],'south':[u+d+w+d,v+d,u+d+w+d+w,v+d+h],
   'east':[u,v+d,u+d,v+d+h],'west':[u+d+w,v+d,u+d+w+d,v+d+h],
   'up':[u+d,v,u+d+w,v+d],'down':[u+d+w,v,u+d+w+w,v+d]}
  cube={'uuid':uid(self.name+key),'name':key,'type':'cube','from':lo,'to':hi,'origin':[0,0,0],'rotation':[0,0,0],'box_uv':False,'faces':{k:{'uv':r,'texture':texture} for k,r in rects.items()}}
  self.elements.append(cube);self.nodes[parent]['children'].append(cube['uuid']);return cube
 def actor(self,role,z,weapon):
  tex=self.texture(role+'_skin.png',MC.read('assets/minecraft/textures/entity/player/wide/steve.png' if role=='A' else 'assets/minecraft/textures/entity/zombie/zombie.png'))
  root=self.group(role,role+' • '+('JOGADOR' if role=='A' else 'OPONENTE'),[0,0,z],rotation=[0,0,0] if role=='A' else [0,180,0])
  parts={'head':([0,24,z],[-4,24,z-4],[4,32,z+4],(0,0)),
   'body':([0,24,z],[-4,12,z-2],[4,24,z+2],(16,16)),
   'main_arm':([5,22,z],[4,12,z-2],[8,24,z+2],(40,16)),
   'support_arm':([-5,22,z],[-8,12,z-2],[-4,24,z+2],(32,48) if role=='A' else (40,16)),
   'right_leg':([1.9,12,z],[0,0,z-2],[4,12,z+2],(0,16)),
   'left_leg':([-1.9,12,z],[-4,0,z-2],[0,12,z+2],(16,48) if role=='A' else (0,16))}
  for part,(pivot,lo,hi,uv) in parts.items():
   self.group(role+'_'+part,part,pivot,role);self.cube(role+'_'+part+'_mesh',lo,hi,tex,uv,role+'_'+part)
  self.group(role+'_weapon','ARMA • mover e girar pelo cabo',[5,12,z],role+'_main_arm')
  if weapon.endswith('diamond_greathammer'):
   self.hammer_mesh(role,z,weapon)
   return
  if weapon.startswith('minecraft:'):
   data=MC.read('assets/minecraft/textures/item/'+weapon.split(':')[1]+'.png');scale=.85
  else:
   data=SS.read('assets/simplyswords/textures/item/'+weapon.split(':')[1]+'.png');scale=2.55 if 'arcanethyst' in weapon else 1.7
  ti=self.texture(role+'_'+weapon.replace(':','_')+'.png',data);tw,th=struct.unpack('>II',data[16:24])
  # A native generated-item card, with its real sprite and grip; dimensions remain editable.
  self.group(role+'_sprite','Visual da arma (preservar proporções)',[5,12,z],role+'_weapon',[0,0,45])
  c=self.cube(role+'_weapon_mesh',[5-3.5*scale,12-3.5*scale,z-.3],[5+12.5*scale,12+12.5*scale,z+.3],ti,parent=role+'_sprite')
  for face in c['faces'].values(): face['uv']=[0,0,tw,th]
  # Native ItemModelGenerator uses the reversed U coordinates on NORTH, never SOUTH.
  # The exporter also reads existing cards' UVs so previously edited scenes are preserved exactly.
  c['faces']['north']['uv']=[tw,0,0,th]
 def hammer_mesh(self,role,z,weapon):
  model=json.loads(SS.read('assets/simplyswords/models/item/template_reworked_greathammer.json'))
  self.group(role+'_sprite','Martelo 3D original',[5,12,z],role+'_weapon',[0,0,-45])
  textures={}
  for key,name in [('texture','diamond_greathammer'),('layer','greathammer_layer')]:
   data=SS.read('assets/simplyswords/textures/item/'+name+'.png')
   textures[key]=(self.texture(role+'_'+name+'.png',data),struct.unpack('>II',data[16:24]))
  # Match the native third-person item display scale around the measured handle grip.
  def local(p):return [(p[0]-8)*.85+5,(p[1]-4)*.85+12,(p[2]-8)*.85+z]
  for n,element in enumerate(model['elements']):
   cube=self.cube(role+'_hammer_'+str(n),local(element['from']),local(element['to']),textures['texture'][0],parent=role+'_sprite')
   rot=element.get('rotation',{});angles=[0,0,0]
   if rot:angles['xyz'.index(rot['axis'])]=rot['angle']
   cube.update(origin=local(rot.get('origin',[8,4,8])),rotation=angles)
   # Blockbench expects all six CubeFace entries even when the native Minecraft model omits a face.
   # A null texture preserves that face as disabled, without adding visible surfaces.
   cube['faces']={face:{'texture':None,'uv':[0,0,0,0]} for face in ['north','south','east','west','up','down']}
   for face,entry in element['faces'].items():
    texture,(w,h)=textures[entry['texture'].lstrip('#')]
    cube['faces'][face]={'texture':texture,'uv':[entry['uv'][0]*w/16,entry['uv'][1]*h/16,entry['uv'][2]*w/16,entry['uv'][3]*h/16],'rotation':entry.get('rotation',0)}
 def animation(self,label,key,pose,loop=False,length=1):
  a={'uuid':uid(self.name+label),'name':label,'loop':'loop' if loop else 'hold','length':length,'snapping':20,'animators':{}}
  for role in ['A','B']:
   for part,rot in pose.items():
    if part=='blade':continue
    self.track(a,role+'_'+part,'rotation',rot)
   arm=pose['main_arm'];self.track(a,role+'_weapon','rotation',sword_rotation(arm,pose['blade']))
  self.animations.append(a);self.bindings[a['uuid']]={'label':label,'key':key,'roles':{'A':key,'B':key+'_opponent'},'length':length}
 def track(self,a,bone,channel,value,time=0):
  g=self.map[bone];an=a['animators'].setdefault(g['uuid'],{'name':g['name'],'type':'bone','keyframes':[]})
  an['keyframes'].append({'uuid':uid(self.name+a['name']+bone+channel+str(time)),'channel':channel,'time':time,'interpolation':'linear','data_points':[dict(zip(['x','y','z'],[str(round(v,5)) for v in value]))]})
 def finish(self):
  two=self.style not in ['one_handed','rapier']
  lock={'main_arm':java_rot([-1.15,-.43,-.28]),'support_arm':java_rot([-1,.57,.30] if two else [.22,-.05,.08]),'body':java_rot([.13,0,0]),'right_leg':java_rot([.15,0,0]),'left_leg':java_rot([-.15,0,0]),'blade':[.22,-.80,-.95]}
  if not self.hammer:self.animation('01 • CRUZAMENTO — ajustar os dois', 'lock_'+self.style,lock,True)
  idle={'main_arm':java_rot([-1.85,.05,-.12] if two else [-.32,-.15,-.08]),'support_arm':java_rot([.08,0,.04]),'body':[0,0,0],'right_leg':[0,0,0],'left_leg':[0,0,0],'blade':[-.08,-.08,1] if two else [.10,-.65,-.75]}
  if self.style=='rapier':idle.update(main_arm=java_rot([-.90,-.15,-.10]),support_arm=java_rot([.54,-.48,.16]),blade=[0,-.16,-1])
  self.animation('02 • REPOUSO — como segura a arma','idle_'+self.style,idle,True)
  guard=dict(lock);guard['blade']=[-.48,-1,-.18]
  self.animation('03 • BLOQUEIO / PARRY — referência','reference_guard_'+self.style,guard)
  stagger=dict(lock);stagger.update(main_arm=java_rot([-.66,-.24,-.92]),support_arm=java_rot([-.66,.24,.92]),body=java_rot([-.24,0,0]),blade=[.8,-.45,-.25])
  self.animation('04 • RECUO — perde a disputa','stagger_'+self.style,stagger)
  charge=dict(lock);charge.update(main_arm=java_rot([-2.65,-.12,.36]),support_arm=java_rot([-2.58,.12,-.36]),body=java_rot([-.12,0,0]),blade=[0,-1,.5])
  self.animation('05 • CARREGAR SALTO','charge_'+self.style,charge,False,1)
  rise=dict(charge);rise.update(body=java_rot([-.20,0,0]),right_leg=java_rot([.68,0,0]),left_leg=java_rot([.48,0,0]))
  self.animation('06 • SUBIDA — arma levantada','rise_'+self.style,rise,True)
  plunge=dict(rise);plunge.update(main_arm=java_rot([-.52,-.38,-.24]),support_arm=java_rot([-.48,.38,.24]),body=java_rot([.44,0,0]),right_leg=java_rot([.92,0,0]),left_leg=java_rot([.72,0,0]),blade=[0,.75,-1])
  self.animation('07 • MERGULHO — ataque para baixo','plunge_'+self.style,plunge,False,.4)
  recovery=dict(plunge);recovery.update(right_leg=java_rot([.28,0,0]),left_leg=java_rot([-.28,0,0]))
  self.animation('08 • POUSO — fim do impacto','recovery_'+self.style,recovery,False,.6)
  model={'meta':{'format_version':'5.0','model_format':'free','box_uv':False},'name':self.name,'model_identifier':self.name,
   'resolution':{'width':64,'height':64},'elements':self.elements,'groups':self.groups,'outliner':self.outliner,'textures':self.textures,'animations':self.animations,
   'animation_variable_placeholders':'','unhandled_root_fields':{}}
  file=OUT/(self.name+'.bbmodel');manifest=file.with_suffix('.arcanum.json')
  if file.exists():raise FileExistsError('Preservando cena já existente: '+str(file))
  file.write_text(json.dumps(model,ensure_ascii=False,indent=2),encoding='utf-8')
  manifest.write_text(json.dumps({'version':1,'scene':file.name,'style':self.style,'weapons':{'A':self.weapon_a,'B':self.weapon_b},
   'bones':{k:v['uuid'] for k,v in self.map.items()},'bind':{k:v for k,v in self.map.items()},'animations':self.bindings,
   'referenceOnly':self.name.startswith('07_'),'unitsPerBlock':16,'initialCenterDistance':2,'guardReferenceOnly':True},ensure_ascii=False,indent=2),encoding='utf-8')
  return file

def main():
 OUT.mkdir(parents=True,exist_ok=True)
 specs=[('01_Espada_uma_mao','one_handed','minecraft:diamond_sword','minecraft:iron_sword',False),
  ('02_Espada_duas_maos','two_handed','simplyswords:diamond_katana','simplyswords:diamond_katana',False),
  ('03_Espada_grande','greatsword','simplyswords:diamond_claymore','simplyswords:diamond_claymore',False),
  ('04_Espada_pesada','heavy_sword','simplyswords:brimstone_claymore','simplyswords:brimstone_claymore',False),
  ('05_Rapieira','rapier','simplyswords:diamond_rapier','simplyswords:diamond_rapier',False),
  ('06_Martelo','hammer','simplyswords:diamond_greathammer','minecraft:diamond_sword',True),
  ('07_Arcanethyst_referencia','two_handed','simplyswords:arcanethyst','minecraft:diamond_sword',False)]
 for name,style,wa,wb,hammer in specs:
  s=Scene(name,style,wa,wb,hammer);s.actor('A',16,wa);s.actor('B',-16,wb);print(s.finish())

if __name__=='__main__':main()
