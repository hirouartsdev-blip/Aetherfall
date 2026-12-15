# Todos os cajados lado a lado, com a silhueta do jogador, para comparar a "família":
#   blender -b -P render_familia.py -- <pasta saida>
import bpy, sys, os, math, bmesh
from mathutils import Vector

out = sys.argv[sys.argv.index('--') + 1]
names = sorted(f[:-4] for f in os.listdir(out) if f.endswith('.obj'))
bpy.ops.wm.read_factory_settings(use_empty=True)
sc = bpy.context.scene

x = 0.0
for name in names:
    antes = set(bpy.data.objects)
    bpy.ops.wm.obj_import(filepath=os.path.join(out, name + '.obj'))
    novos = [o for o in bpy.data.objects if o not in antes]
    for o in novos:
        o.location.x += x
    x += 0.9

for m in bpy.data.materials:
    if not m.use_nodes:
        continue
    nt = m.node_tree
    bsdf = nt.nodes.get('Principled BSDF')
    tex = next((n for n in nt.nodes if n.type == 'TEX_IMAGE'), None)
    if tex is None or bsdf is None:
        continue
    tex.interpolation = 'Closest'
    bsdf.inputs['Roughness'].default_value = 0.85
    if m.name.startswith('brilho'):
        nt.links.new(tex.outputs['Color'], bsdf.inputs['Emission Color'])
        bsdf.inputs['Emission Strength'].default_value = 6.0

# jogador (1,8 bloco)
me = bpy.data.meshes.new('jogador'); bm = bmesh.new()
for (x0, z0, x1, z1, y0, y1) in [(-0.25, 0.0, -0.02, 0.75, -0.12, 0.12), (0.02, 0.0, 0.25, 0.75, -0.12, 0.12),
                                  (-0.25, 0.75, 0.25, 1.5, -0.13, 0.13), (-0.5, 0.75, -0.26, 1.5, -0.12, 0.12),
                                  (0.26, 0.75, 0.5, 1.5, -0.12, 0.12), (-0.25, 1.5, 0.25, 2.0, -0.25, 0.25)]:
    for v in bmesh.ops.create_cube(bm, size=1)['verts']:
        v.co.x = x0 if v.co.x < 0 else x1; v.co.y = y0 if v.co.y < 0 else y1; v.co.z = z0 if v.co.z < 0 else z1
bm.to_mesh(me); bm.free()
ref = bpy.data.objects.new('jogador', me); sc.collection.objects.link(ref)
ref.scale = (0.9, 0.9, 0.9); ref.location = (-0.9, 0, 0)
mr = bpy.data.materials.new('ref'); mr.use_nodes = True
mr.node_tree.nodes['Principled BSDF'].inputs['Base Color'].default_value = (0.3, 0.3, 0.36, 1)
me.materials.append(mr)

sc.world = bpy.data.worlds.new('mundo'); sc.world.use_nodes = True
sc.world.node_tree.nodes['Background'].inputs['Color'].default_value = (0.045, 0.04, 0.06, 1)
bpy.context.view_layer.update()
todos = [o for o in sc.objects if o.type == 'MESH']
pts = [o.matrix_world @ Vector(c) for o in todos for c in o.bound_box]
lo = Vector((min(p.x for p in pts), min(p.y for p in pts), min(p.z for p in pts)))
hi = Vector((max(p.x for p in pts), max(p.y for p in pts), max(p.z for p in pts)))
centro = (lo + hi) / 2
largura = max(hi.x - lo.x, (hi.z - lo.z) * 1.9)
def luz(nome, pos, e, cor, tam):
    l = bpy.data.lights.new(nome, 'AREA'); l.energy = e; l.color = cor; l.size = tam
    o = bpy.data.objects.new(nome, l); sc.collection.objects.link(o); o.location = centro + Vector(pos)
    o.rotation_euler = (centro - o.location).to_track_quat('-Z', 'Y').to_euler()
luz('chave', (2.5, -3, 1.5), 500, (1, 0.93, 0.85), 3)
luz('recorte', (-2, 3, 2), 300, (0.7, 0.75, 1), 2)
luz('preench', (-3, -2, -1), 100, (0.9, 0.85, 1), 3)
cd = bpy.data.cameras.new('cam'); cd.lens = 70
cam = bpy.data.objects.new('cam', cd); sc.collection.objects.link(cam); sc.camera = cam
cam.location = centro + Vector((0.3, -largura * 2.25, 0.35))
cam.rotation_euler = (centro - cam.location).to_track_quat('-Z', 'Y').to_euler()
eng = [e.identifier for e in bpy.types.RenderSettings.bl_rna.properties['engine'].enum_items]
sc.render.engine = 'BLENDER_EEVEE_NEXT' if 'BLENDER_EEVEE_NEXT' in eng else 'BLENDER_EEVEE'
sc.render.resolution_x, sc.render.resolution_y = 1900, 1000
sc.render.filepath = os.path.join(out, 'previa_familia.png')
bpy.ops.render.render(write_still=True)
print('RENDER', sc.render.filepath)
