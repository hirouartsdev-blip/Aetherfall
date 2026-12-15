# Renderiza a prévia dos cajados (gerados por gerar_cajados.js) no Blender, sem abrir a janela:
#   blender -b -P render_previa.py -- <pasta saida>
import bpy, sys, os, math
from mathutils import Vector

out = sys.argv[sys.argv.index('--') + 1]
names = [f[:-4] for f in os.listdir(out) if f.endswith('.obj')]

def limpar():
    bpy.ops.wm.read_factory_settings(use_empty=True)

def material(mat, glow):
    mat.use_nodes = True
    nt = mat.node_tree
    bsdf = nt.nodes.get('Principled BSDF')
    tex = next(n for n in nt.nodes if n.type == 'TEX_IMAGE')
    tex.interpolation = 'Closest'  # pixel-art nítido
    bsdf.inputs['Roughness'].default_value = 0.85
    if 'Specular IOR Level' in bsdf.inputs:
        bsdf.inputs['Specular IOR Level'].default_value = 0.2
    if glow:
        nt.links.new(tex.outputs['Color'], bsdf.inputs['Emission Color'])
        bsdf.inputs['Emission Strength'].default_value = 6.0

for name in names:
    limpar()
    sc = bpy.context.scene
    bpy.ops.wm.obj_import(filepath=os.path.join(out, name + '.obj'))
    objs = [o for o in sc.objects if o.type == 'MESH']
    for m in bpy.data.materials:
        material(m, m.name.startswith('brilho'))
    lo = Vector((1e9, 1e9, 1e9)); hi = -lo
    for o in objs:
        for v in o.data.vertices:
            w = o.matrix_world @ v.co
            lo = Vector(map(min, lo, w)); hi = Vector(map(max, hi, w))
    center = (lo + hi) / 2
    height = hi.z - lo.z

    # fundo escuro levemente violeta, luz principal quente + recorte frio atrás
    sc.world = bpy.data.worlds.new('mundo')
    sc.world.use_nodes = True
    sc.world.node_tree.nodes['Background'].inputs['Color'].default_value = (0.045, 0.04, 0.06, 1)
    sc.world.node_tree.nodes['Background'].inputs['Strength'].default_value = 1.0
    def luz(nome, tipo, pos, energia, cor, tam=1.0):
        l = bpy.data.lights.new(nome, tipo); l.energy = energia; l.color = cor
        if tipo == 'AREA': l.size = tam
        o = bpy.data.objects.new(nome, l); sc.collection.objects.link(o)
        o.location = center + Vector(pos)
        o.rotation_euler = (center - o.location).to_track_quat('-Z', 'Y').to_euler()
    luz('chave', 'AREA', (2.5, -3, 1.5), 400, (1, 0.93, 0.85), 3)
    luz('recorte', 'AREA', (-2, 3, 2), 300, (0.7, 0.75, 1), 2)
    luz('preench', 'AREA', (-3, -2, -1), 80, (0.9, 0.85, 1), 3)

    cam_d = bpy.data.cameras.new('cam'); cam_d.lens = 85
    cam = bpy.data.objects.new('cam', cam_d); sc.collection.objects.link(cam); sc.camera = cam

    sc.render.engine = 'BLENDER_EEVEE_NEXT' if 'BLENDER_EEVEE_NEXT' in [e.identifier for e in bpy.types.RenderSettings.bl_rna.properties['engine'].enum_items] else 'BLENDER_EEVEE'
    sc.render.resolution_x, sc.render.resolution_y = 900, 1400
    sc.render.film_transparent = False
    sc.view_settings.view_transform = 'AgX' if 'AgX' in [i.identifier for i in sc.view_settings.bl_rna.properties['view_transform'].enum_items] else 'Filmic'
    try:
        sc.eevee.use_bloom = True
    except Exception:
        pass

    # luz colorida saindo de cada parte que brilha (o cristal ilumina a madeira em volta)
    cores = {'cristal_ciano': (0.4, 1, 0.9), 'cristal': (0.75, 0.55, 1), 'gema': (1, 0.3, 0.3), 'frasco': (0.4, 1, 0.55), 'conta': (0.75, 0.55, 1)}
    for o in objs:
        nome = o.name.lower()
        cor = next((c for k, c in cores.items() if nome.startswith(k)), None)
        if cor is None or not any(s.material and s.material.name.startswith('brilho') for s in o.material_slots):
            continue
        cc = sum((o.matrix_world @ v.co for v in o.data.vertices), Vector()) / len(o.data.vertices)
        l = bpy.data.lights.new('brilho_' + nome, 'POINT'); l.energy = 6; l.color = cor; l.shadow_soft_size = 0.05
        lo_ = bpy.data.objects.new('brilho_' + nome, l); sc.collection.objects.link(lo_); lo_.location = cc
    # silhueta do jogador (1,8 bloco) ao lado, para comparar o tamanho
    import bmesh
    me = bpy.data.meshes.new('jogador'); bm = bmesh.new()
    for (x0, z0, x1, z1, y0, y1) in [(-0.25, 0.0, -0.02, 0.75, -0.12, 0.12), (0.02, 0.0, 0.25, 0.75, -0.12, 0.12),
                                      (-0.25, 0.75, 0.25, 1.5, -0.13, 0.13), (-0.5, 0.75, -0.26, 1.5, -0.12, 0.12),
                                      (0.26, 0.75, 0.5, 1.5, -0.12, 0.12), (-0.25, 1.5, 0.25, 2.0, -0.25, 0.25)]:
        r = bmesh.ops.create_cube(bm, size=1)['verts']
        for v in r:
            v.co.x = x0 if v.co.x < 0 else x1; v.co.y = y0 if v.co.y < 0 else y1; v.co.z = z0 if v.co.z < 0 else z1
    bm.to_mesh(me); bm.free()
    ref = bpy.data.objects.new('jogador', me); sc.collection.objects.link(ref)
    ref.scale = (0.9, 0.9, 0.9)  # 2.0 * 0.9 = 1,8 bloco
    ref.location = (lo.x - 0.75, center.y, lo.z)
    mat_ref = bpy.data.materials.new('ref'); mat_ref.diffuse_color = (0.35, 0.35, 0.4, 1)
    mat_ref.use_nodes = True; mat_ref.node_tree.nodes['Principled BSDF'].inputs['Base Color'].default_value = (0.3, 0.3, 0.36, 1)
    me.materials.append(mat_ref)
    staff_top = Vector((center.x, center.y, hi.z))
    center = Vector((center.x - 0.4, center.y, center.z)); height = max(height, 1.8)
    dist = height * 3.4
    for vista, ang, elev in [('frente', 0, 0.05), ('tres_quartos', 40, 0.18), ('cabeca', 25, 0.1)]:
        if vista == 'cabeca':
            alvo = staff_top - Vector((0, 0, 0.3)); d = 2.3
        else:
            alvo = center; d = dist
        a = math.radians(ang)
        cam.location = alvo + Vector((math.sin(a) * d, -math.cos(a) * d, elev * d))
        cam.rotation_euler = (alvo - cam.location).to_track_quat('-Z', 'Y').to_euler()
        sc.render.filepath = os.path.join(out, f'previa_{name}_{vista}.png')
        bpy.ops.render.render(write_still=True)
        print('RENDER', sc.render.filepath)
