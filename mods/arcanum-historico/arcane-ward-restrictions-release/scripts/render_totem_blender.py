"""Render the exact canonical Minecraft mesh and UVs with studio lighting."""
import bpy, math, json
from pathlib import Path
from mathutils import Vector
ROOT=Path(__file__).resolve().parents[1];ASSETS=ROOT/'src/main/resources/assets/arcane_ward';OUT=ROOT/'artifacts/0.2.0';OUT.mkdir(parents=True,exist_ok=True)
geometry=json.loads((ASSETS/'meshes/totem.json').read_text(encoding='utf8'))
scene=bpy.data.scenes.new('ArcaneWard_Render');bpy.context.window.scene=scene
scene.render.engine='CYCLES';scene.cycles.samples=40;scene.cycles.use_denoising=True
scene.render.resolution_x=800;scene.render.resolution_y=1000;scene.render.resolution_percentage=100
scene.render.image_settings.file_format='PNG';scene.render.film_transparent=False;scene.view_settings.view_transform='AgX'
scene.world=bpy.data.worlds.new('ArcaneWard_StudioWorld');scene.world.use_nodes=True
scene.world.node_tree.nodes['Background'].inputs['Color'].default_value=(.07,.085,.12,1);scene.world.node_tree.nodes['Background'].inputs['Strength'].default_value=.3
def coord(p):return (p[0]-.5,p[2]-.5,p[1])
def object_mesh(name,vertices,faces,material,uvs=None):
    mesh=bpy.data.meshes.new(name);mesh.from_pydata([coord(v) for v in vertices],[],faces);mesh.update()
    obj=bpy.data.objects.new(name,mesh);scene.collection.objects.link(obj);obj.data.materials.append(material)
    if uvs:
        layer=mesh.uv_layers.new(name='UVMap')
        for poly,uv in zip(mesh.polygons,uvs):
            for li,p in zip(poly.loop_indices,uv):layer.data[li].uv=p
    return obj
def texmat(name,path,rgba=(1,1,1,1),emission=0,alpha=1):
    m=bpy.data.materials.new(name);m.use_nodes=True;n=m.node_tree.nodes;l=m.node_tree.links;p=n.get('Principled BSDF')
    p.inputs['Base Color'].default_value=rgba;p.inputs['Roughness'].default_value=.72;p.inputs['Alpha'].default_value=alpha
    if path:
        t=n.new('ShaderNodeTexImage');t.image=bpy.data.images.load(str(path),check_existing=True);t.interpolation='Closest'
        mix=n.new('ShaderNodeMixRGB');mix.blend_type='MULTIPLY';mix.inputs[0].default_value=1;mix.inputs[2].default_value=rgba
        l.new(t.outputs['Color'],mix.inputs[1]);l.new(mix.outputs['Color'],p.inputs['Base Color'])
        if emission:l.new(mix.outputs['Color'],p.inputs['Emission Color'])
        if alpha==1 and 'rune' in name:l.new(t.outputs['Alpha'],p.inputs['Alpha'])
    if emission:p.inputs['Emission Strength'].default_value=emission;p.inputs['Emission Color'].default_value=rgba
    return m
stone_path=ROOT/'artifacts/waystone-texture-reference.png'
if not stone_path.exists():stone_path=ASSETS/'textures/misc/stone_atlas.png'
stone=texmat('Installed Waystones stone texture',stone_path)
for box in geometry['boxes']:
    x,y,z=box['from'];X,Y,Z=box['to'];verts=[(x,y,z),(X,y,z),(X,y,Z),(x,y,Z),(x,Y,z),(X,Y,z),(X,Y,Z),(x,Y,Z)]
    faces=[(0,1,2,3),(4,7,6,5),(0,4,5,1),(1,5,6,2),(2,6,7,3),(3,7,4,0)];uvs=[]
    for index in range(6):
        uv=box['uvTop'] if index<2 else box['uvSide'];u,v,U,V=[c/16 for c in uv];uvs.append([(u,1-V),(u,1-v),(U,1-v),(U,1-V)])
    object_mesh(box['name'],verts,faces,stone,uvs)
def add_runes(powered):
    mat=texmat('powered_runes' if powered else 'dim_runes',ASSETS/'textures/misc/runes.png',(.86,.93,1,1) if powered else (.4,.42,.46,1),1.5 if powered else 0);objects=[]
    for x in (.125,.735):
        for z in (.125,.735):
            for j in range(geometry['runes']['count']):
                y=geometry['runes']['bottom']+j*geometry['runes']['spacing'];h=geometry['runes']['height'];oz=z-.001 if z<.5 else z+.141;ox=x-.001 if x<.5 else x+.141
                g=j%4;v=g*.25;V=v+.25;uv=[(0,1-V),(0,1-v),(1,1-v),(1,1-V)]
                objects.append(object_mesh('rune_z',[(x+.017,y,oz),(x+.017,y+h,oz),(x+.123,y+h,oz),(x+.123,y,oz)],[(0,1,2,3)],mat,[uv]))
                g=(j+2)%4;v=g*.25;V=v+.25;uv=[(0,1-V),(0,1-v),(1,1-v),(1,1-V)]
                objects.append(object_mesh('rune_x',[(ox,y,z+.017),(ox,y+h,z+.017),(ox,y+h,z+.123),(ox,y,z+.123)],[(0,1,2,3)],mat,[uv]))
    return objects
def add_crystal(powered):
    objects=[]
    for crystal in geometry['crystals']:
        rr,bot,lo,hi,top,alpha=(crystal[k] for k in ('radius','bottom','lower','upper','top','alpha'));alpha/=255
        for i in range(8):
            a=i*math.pi/4+.4;b=(i+1)*math.pi/4+.4
            va=(.5+math.cos(a)*rr,lo,.5+math.sin(a)*rr);vb=(.5+math.cos(b)*rr,lo,.5+math.sin(b)*rr)
            vc=(.5+math.cos(b)*rr,hi,.5+math.sin(b)*rr);vd=(.5+math.cos(a)*rr,hi,.5+math.sin(a)*rr)
            rgb=([0x9BDCFF,0x3C88DD,0x2263AF,0x74B5F0][i%4] if rr>.15 else 0xBDEFFF) if powered else [0x8D929A,0x777D85,0x636A72,0xA0A6AD][i%4]
            col=tuple((((rgb>>s)&255)/255)**2.2 for s in (16,8,0))+(1,);mat=texmat('crystal_facet',ASSETS/'textures/misc/crystal_facets.png',col,1.1 if powered else 0,alpha)
            mat.node_tree.nodes['Principled BSDF'].inputs['Roughness'].default_value=.4;mat.node_tree.nodes['Principled BSDF'].inputs['Transmission Weight'].default_value=0
            uv=[(0,0),(0,1),(1,1),(1,0)]
            objects.append(object_mesh('crystal',[(.5,bot,.5),va,vb,vd,vc,(.5,top,.5)],[(0,1,2),(1,3,4,2),(4,3,5)],mat,[uv[:3],uv,uv[:3]]))
    if powered:
        for ring in geometry['rings']:
            yy,tilt,rgb,rr=(ring[k] for k in ('height','tilt','rgb','radius'))
            col=tuple(((rgb>>s)&255)/255 for s in (16,8,0))+(1,);mat=texmat('ring',None,col,1,.53)
            for i in range(48):
                a=i*math.pi/24;b=(i+1)*math.pi/24;c=(.5+math.cos(a)*rr,yy+math.sin(a)*tilt,.5+math.sin(a)*rr);d=(.5+math.cos(b)*rr,yy+math.sin(b)*tilt,.5+math.sin(b)*rr)
                objects.append(object_mesh('smooth_crystal_ring',[(c[0],c[1]-.008,c[2]),(d[0],d[1]-.008,d[2]),(d[0],d[1]+.008,d[2]),(c[0],c[1]+.008,c[2])],[(0,1,2,3)],mat))
    return objects
def light(name,location,energy,color,size):
    data=bpy.data.lights.new(name,'AREA');data.energy=energy;data.color=color;data.shape='DISK';data.size=size
    ob=bpy.data.objects.new(name,data);scene.collection.objects.link(ob);ob.location=location;ob.rotation_euler=(Vector((0,0,1))-ob.location).to_track_quat('-Z','Y').to_euler()
light('large_soft_key',(3,-4,6),190,(.74,.82,1),4);light('rim',(-3,2,4),230,(.39,.53,1),3);light('fill',(-2,-3,2.5),50,(.8,.78,.9),2)
ground=texmat('studio_floor',None,(.019,.022,.031,1));floor=object_mesh('floor',[(-20,-.008,-20),(20,-.008,-20),(20,-.008,20),(-20,-.008,20)],[(0,3,2,1)],ground)
cam=bpy.data.cameras.new('ArcaneWardCamera');co=bpy.data.objects.new('ArcaneWardCamera',cam);scene.collection.objects.link(co)
co.location=(1.6,-8,3.15);co.rotation_euler=(Vector((0,0,1.04))-co.location).to_track_quat('-Z','Y').to_euler();cam.type='ORTHO';cam.ortho_scale=2.65;scene.camera=co
dynamic=add_runes(True)+add_crystal(True)
scene.render.filepath=str(OUT/'totem-waystone-compact-blue.png');bpy.ops.render.render(write_still=True)
bpy.ops.wm.save_as_mainfile(filepath=str(OUT/'totem-waystone-compact-blue.blend'))
floor.hide_render=True;scene.render.film_transparent=True;scene.render.resolution_x=128;scene.render.resolution_y=128
scene.render.filepath=str(ASSETS/'textures/item/totem.png');bpy.ops.render.render(write_still=True)
floor.hide_render=False;scene.render.film_transparent=False;scene.render.resolution_x=800;scene.render.resolution_y=1000
for ob in dynamic:ob.hide_render=True
dynamic=add_runes(False)+add_crystal(False);scene.render.filepath=str(OUT/'totem-waystone-compact-gray.png');bpy.ops.render.render(write_still=True)
print('Rendered exact two-block textured totem geometry: blue with mana, gray without mana.')
