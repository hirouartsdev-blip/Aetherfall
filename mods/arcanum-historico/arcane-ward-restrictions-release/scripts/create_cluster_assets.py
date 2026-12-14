"""Build original native OBJ crystal meshes, loot, worldgen and a preview of those exact faces."""
from pathlib import Path
import json
import math
import random
from PIL import Image, ImageDraw, ImageFont, ImageFilter

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / 'src/main/resources'
ASSETS = RES / 'assets/arcane_ward'
DATA = RES / 'data/arcane_ward'
PREVIEW = ROOT / 'delivery/0.4.0'

def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')

# A deliberately pixelated mineral surface; UVs run independently down each facet.
rng = random.Random(280416)
tex = Image.new('RGBA', (32, 32), (222, 247, 248, 255))
draw = ImageDraw.Draw(tex)
for i in range(70):
    x, y = rng.randrange(32), rng.randrange(32)
    shade = rng.choice([(173, 216, 224, 255), (241, 255, 255, 255), (199, 233, 237, 255)])
    draw.rectangle((x, y, min(x + rng.randrange(1, 5), 31), min(y + rng.randrange(1, 3), 31)), fill=shade)
for x in [3, 21]:
    for y in range(32):
        xx = x + int(2 * math.sin(y * .3))
        draw.point((xx, y), fill=(249, 255, 255, 255))
(ASSETS / 'textures/block').mkdir(parents=True, exist_ok=True)
tex.save(ASSETS / 'textures/block/crystal_cluster_facets.png')

COLORS = [(0.21, .60, .67), (.31, .77, .79), (.51, .88, .88), (.23, .66, .73), (.15, .48, .59), (.28, .72, .76)]
MATERIALS = {f'facet{i}': (rgb, .23) for i, rgb in enumerate(COLORS)}
MATERIALS.update({f'tip{i}': (tuple(.36 + c * .64 for c in rgb), 1.0) for i, rgb in enumerate(COLORS)})
MATERIALS['edge'] = ((.65, .98, 1), 1.0)
mtl = []
for name, (rgb, ambient) in MATERIALS.items():
    mtl += [f'newmtl {name}', f'Ka {ambient} {ambient} {ambient}', 'Kd ' + ' '.join(map(str, rgb)),
            'map_Kd arcane_ward:block/crystal_cluster_facets', '']
(ASSETS / 'models/block').mkdir(parents=True, exist_ok=True)
(ASSETS / 'models/block/arcane_crystal_clusters.mtl').write_text('\n'.join(mtl), encoding='utf-8')

ALL_FACES = {}
ALL_TIPS = {}
HEIGHTS = {'small': .95, 'medium': 1.85, 'large': 2.85}
OFFSETS = [(0,0,0)] + [(x,y,z) for y in range(3) for z in range(-1,2) for x in range(-1,2) if (x,y,z) != (0,0,0)]
SHAPE_DATA = []

def obj_file(path, faces):
    lines = ['# Original Arcane Ward geometry; generated mesh', 'mtllib arcane_ward:models/block/arcane_crystal_clusters.mtl', 'g crystal']
    index = 1
    for points, material in faces:
        pieces = [points] if len(points) <= 4 else [[points[0], points[i], points[i+1]] for i in range(1, len(points)-1)]
        for polygon in pieces:
            for p in polygon:
                lines.append('v ' + ' '.join(f'{v:.6f}' for v in p[:3]))
                lines.append('vt ' + ' '.join(f'{v:.6f}' for v in p[3:5]))
            lines += [f'usemtl {material}', 'f ' + ' '.join(f'{index+i}/{index+i}' for i in range(len(polygon)))]
            index += len(polygon)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text('\n'.join(lines)+'\n', encoding='utf-8')

def clip(poly, axis, limit, greater):
    result = []
    if not poly: return result
    for a, b in zip(poly, poly[1:]+poly[:1]):
        ia = a[axis] >= limit-1e-9 if greater else a[axis] <= limit+1e-9
        ib = b[axis] >= limit-1e-9 if greater else b[axis] <= limit+1e-9
        if ia: result.append(a)
        if ia != ib:
            t = (limit-a[axis])/(b[axis]-a[axis])
            result.append(tuple(a[k]+t*(b[k]-a[k]) for k in range(5)))
    return result

def native_model(obj):
    return {'parent':'minecraft:block/block', 'loader':'neoforge:obj', 'model':obj,
            'automatic_culling':False, 'shade_quads':False, 'emissive_ambient':True,
            'ambientocclusion':False, 'render_type':'minecraft:cutout',
            'textures':{'particle':'arcane_ward:block/crystal_cluster_facets'}}

def model(size, spikes):
    faces = []
    tips = []

    def add(points, material):
        faces.append((points, material))

    def rim(a, b, center):
        # Thin ribbons following real facet edges, offset outwards to prevent z fighting.
        width = .008 if size == 'large' else .005
        delta = [center[0] - a[0], 0, center[2] - a[2]]
        length = math.sqrt(sum(t*t for t in delta)) or 1
        offset = [t / length * width for t in delta]
        aa = [a[k] - offset[k] * .12 for k in range(3)]
        bb = [b[k] - offset[k] * .12 for k in range(3)]
        add([aa, bb, [bb[k] + offset[k] for k in range(3)], [aa[k] + offset[k] for k in range(3)]], 'edge')

    for cx, cz, height, radius, leanx, leanz, turn in spikes:
        # Rotate each prism around its shared root, rather than shearing upright rings.
        # A slightly raised root keeps tilted lower facets inside the placement cell.
        horizontal = math.hypot(leanx, leanz)
        bottom = .015 + radius * .52 * horizontal / math.hypot(height - .015, horizontal)
        length = math.sqrt(leanx**2 + (height-bottom)**2 + leanz**2)
        axis = (leanx/length, (height-bottom)/length, leanz/length)
        right_len = math.hypot(axis[1], axis[0])
        right = (axis[1]/right_len, -axis[0]/right_len, 0)
        forward = (right[1]*axis[2], -right[0]*axis[2], right[0]*axis[1]-right[1]*axis[0])
        rings = []
        for progress, scale in [(0, .52), (.68, 1), (.9, .3125)]:
            center = (cx+leanx*progress, bottom+(height-bottom)*progress, cz+leanz*progress)
            rings.append([tuple(center[k] + radius*scale*(math.cos(turn+i*math.tau/6)*right[k]
                          + math.sin(turn+i*math.tau/6)*forward[k]) for k in range(3)) for i in range(6)])
        tip = (cx+leanx, height, cz+leanz)
        tips.append(tip)
        for i in range(6):
            j = (i+1) % 6
            add([rings[0][i], rings[1][i], rings[1][j], rings[0][j]], f'facet{i}')
            add([rings[1][i], rings[2][i], rings[2][j], rings[1][j]], f'facet{i}')
            add([rings[2][i], tip, rings[2][j]], f'tip{i}')
            rim(rings[0][i], rings[1][i], (cx, .25, cz))
            rim(rings[1][i], tip, (cx+leanx*.8, height*.85, cz+leanz*.8))
        add(rings[0], 'facet4')

    # OBJ only accepts triangles/quads in the native baker: triangulate the base caps.
    faces = [(p, m) for points, m in faces for p in ([points] if len(points) <= 4 else [[points[0], points[i], points[i+1]] for i in range(1, len(points)-1)])]
    factor = HEIGHTS[size] / max(p[1] for points, _ in faces for p in points)
    faces = [([((p[0]-.5)*factor+.5, p[1]*factor, (p[2]-.5)*factor+.5) for p in points], mat) for points, mat in faces]
    tips = [((p[0]-.5)*factor+.5,p[1]*factor,(p[2]-.5)*factor+.5) for p in tips]
    name = f'{size}_arcane_crystal_cluster'
    uv = [(0,0),(0,1),(1,1),(1,0)]
    textured = [([tuple(p)+uv[i] for i,p in enumerate(points)],mat) for points,mat in faces]
    obj_file(ASSETS / f'models/block/{name}.obj', textured)
    item = native_model(f'arcane_ward:models/block/{name}.obj')
    unit = 1/max(1,HEIGHTS[size])
    item['display'] = {
        'gui': {'rotation':[25,225,0], 'translation':[0,-(HEIGHTS[size]-1)*8*unit,0], 'scale':[.85*unit]*3},
        'ground': {'translation':[0,3,0], 'scale':[.4*unit]*3},
        'fixed': {'rotation':[0,180,0], 'scale':[.65*unit]*3},
        'thirdperson_righthand': {'rotation':[75,45,0], 'translation':[0,2.5,0], 'scale':[.375*unit]*3}}
    write(ASSETS / f'models/item/{name}.json', item)
    variants = {}
    size_shapes = []
    for direction, angle in [('north',0),('east',90),('south',180),('west',270)]:
        a=math.radians(angle); c,s=round(math.cos(a)),round(math.sin(a))
        rotated = [([(.5+(p[0]-.5)*c-(p[2]-.5)*s,p[1],.5+(p[0]-.5)*s+(p[2]-.5)*c,p[3],p[4]) for p in points],mat) for points,mat in textured]
        direction_shapes = []
        for part, offset in enumerate(OFFSETS):
            local_faces = []
            for points, mat in rotated:
                polygon = points
                for axis in range(3):
                    polygon = clip(polygon,axis,offset[axis],True)
                    polygon = clip(polygon,axis,offset[axis]+1,False)
                if len(polygon) < 3: continue
                # Drop zero-area border fragments, which cannot be rendered or selected.
                cross = [(polygon[1][(k+1)%3]-polygon[0][(k+1)%3])*(polygon[2][(k+2)%3]-polygon[0][(k+2)%3])-(polygon[1][(k+2)%3]-polygon[0][(k+2)%3])*(polygon[2][(k+1)%3]-polygon[0][(k+1)%3]) for k in range(3)]
                if sum(v*v for v in cross) < 1e-16: continue
                local_faces.append(([tuple(p[k]-offset[k] for k in range(3))+tuple(p[3:]) for p in polygon],mat))
            key=f'facing={direction},part={part}'
            if local_faces:
                file=f'{name}/{direction}_{part}'
                obj_file(ASSETS / f'models/block/{file}.obj',local_faces)
                write(ASSETS / f'models/block/{file}.json',native_model(f'arcane_ward:models/block/{file}.obj'))
                variants[key]={'model':f'arcane_ward:block/{file}'}
                vertices=[p for points,_ in local_faces for p in points]
                direction_shapes.append([round(min(p[k] for p in vertices),6) for k in range(3)] + [round(max(p[k] for p in vertices),6) for k in range(3)])
            else:
                variants[key]={'model':'arcane_ward:block/empty_crystal_part'}
                direction_shapes.append(None)
        size_shapes.append(direction_shapes)
    write(ASSETS / f'blockstates/{name}.json', {'variants':variants})
    SHAPE_DATA.append(size_shapes)
    ALL_FACES[size] = faces
    ALL_TIPS[size] = tips

# All three crowns are distinct compositions, at the same world scale in the preview.
model('small', [(.5,.5,.4375,.085,.015,0,.2), (.46,.49,.29,.06,-.17,-.025,.5),
                (.53,.53,.23,.055,.15,.12,.7)])
model('medium', [(.5,.5,.6875,.115,.015,-.015,.2), (.45,.49,.47,.088,-.22,-.035,.4),
                 (.55,.52,.52,.08,.22,.08,.7), (.48,.55,.29,.065,-.11,.24,.5),
                 (.52,.45,.32,.065,.07,-.23,.1), (.45,.53,.24,.06,-.22,.15,.8)])
model('large', [(.5,.5,1,.15,.015,-.015,.2), (.44,.49,.74,.11,-.25,-.025,.45),
                (.56,.53,.8,.10,.25,.075,.7), (.48,.44,.55,.095,-.06,-.27,.1),
                (.54,.55,.46,.085,.15,.25,.5), (.45,.54,.36,.08,-.22,.22,.7),
                (.55,.46,.39,.075,.25,-.20,.25), (.49,.56,.29,.07,-.035,.30,.6),
                (.44,.47,.27,.07,-.27,-.14,.2)])

write(ASSETS/'models/block/empty_crystal_part.json', {'parent':'minecraft:block/block','textures':{'particle':'arcane_ward:block/crystal_cluster_facets'},'elements':[]})
def java_array(value):
    if value is None: return 'null'
    if isinstance(value,list) or isinstance(value,tuple): return '{'+','.join(java_array(v) for v in value)+'}'
    return str(value)
common = '''package dev.minezinho.ward.crystal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
/** Generated from the exact clipped world meshes by create_cluster_assets.py. */
public final class ClusterShapeData {
    public static final int[][] OFFSETS = %s;
    private static final double[][][][] BOUNDS = %s;
    private static final double[] HEIGHTS = {.95,1.85,2.85};
    public static int facing(Direction d) { return switch(d) { case NORTH -> 0; case EAST -> 1; case SOUTH -> 2; default -> 3; }; }
    public static double height(int size) { return HEIGHTS[size]; }
    public static boolean used(int size, Direction d, int part) { return BOUNDS[size][facing(d)][part] != null; }
    public static BlockPos offset(int part) { var p=OFFSETS[part]; return new BlockPos(p[0],p[1],p[2]); }
    public static int partFor(BlockPos pos) { for(int i=0;i<OFFSETS.length;i++) if(offset(i).equals(pos)) return i; throw new IllegalArgumentException("Crystal part offset"); }
    private static final VoxelShape[][][] SHAPES = new VoxelShape[3][4][27];
    static { for(int s=0;s<3;s++) for(int d=0;d<4;d++) for(int p=0;p<27;p++) {
        var b=BOUNDS[s][d][p]; SHAPES[s][d][p]=b==null ? Shapes.empty() : Block.box(b[0]*16,b[1]*16,b[2]*16,b[3]*16,b[4]*16,b[5]*16);
    } }
    public static VoxelShape shape(int size, Direction d, int part) { return SHAPES[size][facing(d)][part]; }
    private ClusterShapeData() {}
}
''' % (java_array(OFFSETS),java_array(SHAPE_DATA))
(ROOT/'src/main/java/dev/minezinho/ward/crystal/ClusterShapeData.java').write_text(common,encoding='utf-8')

silk = {'condition':'minecraft:match_tool','predicate': {'predicates': {'minecraft:enchantments': [
    {'enchantments':'minecraft:silk_touch','levels':{'min':1}}]}}}
for size, low, high in [('small',1,2), ('medium',3,5), ('large',6,9)]:
    name = f'{size}_arcane_crystal_cluster'
    shard = {'type':'minecraft:item','name':'arcane_ward:arcane_crystal_shard','functions': [
        {'function':'minecraft:set_count','count':{'type':'minecraft:uniform','min':low,'max':high}},
        {'function':'minecraft:apply_bonus','enchantment':'minecraft:fortune','formula':'minecraft:uniform_bonus_count',
         'parameters':{'bonusMultiplier':1}}, {'function':'minecraft:explosion_decay'}]}
    children = [{'type':'minecraft:item','name':f'arcane_ward:{name}','conditions':[silk]}]
    if size == 'large':
        children.append({'type':'minecraft:item','name':'arcane_ward:arcane_crystal',
                         'conditions':[{'condition':'minecraft:random_chance','chance':.25}]})
    children.append(shard)
    write(DATA / f'loot_table/blocks/{name}.json', {'type':'minecraft:block','pools':[{'rolls':1,
        'conditions':[{'condition':'minecraft:block_state_property','block':f'arcane_ward:{name}','properties':{'part':'0'}},
                      {'condition':'minecraft:match_tool','predicate': {'items':'#minecraft:cluster_max_harvestables'}}],
        'entries':[{'type':'minecraft:alternatives','children':children}]}]})

for tag in ['mineable/pickaxe','needs_iron_tool']:
    path = RES / f'data/minecraft/tags/block/{tag}.json'
    value = json.loads(path.read_text(encoding='utf-8'))
    for size in ALL_FACES:
        key = f'arcane_ward:{size}_arcane_crystal_cluster'
        if key not in value['values']: value['values'].append(key)
    write(path, value)
write(DATA/'tags/block/arcane_crystal_clusters.json', {'replace':False,'values':[
    f'arcane_ward:{size}_arcane_crystal_cluster' for size in ALL_FACES]})
write(DATA/'worldgen/configured_feature/arcane_crystal_clusters.json', {'type':'arcane_ward:arcane_crystal_clusters','config':{}})
write(DATA/'worldgen/placed_feature/arcane_crystal_clusters.json', {'feature':'arcane_ward:arcane_crystal_clusters','placement':[
    {'type':'minecraft:rarity_filter','chance':8}, {'type':'minecraft:in_square'},
    {'type':'minecraft:height_range','height':{'type':'minecraft:uniform','min_inclusive':{'absolute':-56},'max_inclusive':{'absolute':-8}}},
    {'type':'minecraft:biome'}]})
write(DATA/'neoforge/biome_modifier/add_arcane_crystal_clusters.json', {'type':'neoforge:add_features',
    'biomes':'#minecraft:is_overworld','features':'arcane_ward:arcane_crystal_clusters','step':'underground_decoration'})

for lang, names, info in [
    ('pt_br',['Aglomerado Pequeno de Cristal Arcano','Aglomerado Médio de Cristal Arcano','Aglomerado Grande de Cristal Arcano'],
     'Aglomerados luminosos nascem no chão de cavernas do Overworld entre Y -56 e -8, em regiões novas. Use picareta de ferro ou melhor. Pequeno: 1–2 fragmentos; médio: 3–5; grande: 25% de chance de um Cristal Arcano inteiro, senão 6–9 fragmentos. Fortuna acrescenta até um fragmento por nível; Toque Suave recolhe o aglomerado para decoração. Os fragmentos e cristais são os mesmos usados na Barreira Arcana.'),
    ('en_us',['Small Arcane Crystal Cluster','Medium Arcane Crystal Cluster','Large Arcane Crystal Cluster'],
     'Glowing clusters appear on dry Overworld cave floors from Y -56 to -8 in new chunks. Mine with an iron pickaxe or better. Small: 1–2 shards; medium: 3–5; large: 25% chance of one whole Arcane Crystal, otherwise 6–9 shards. Fortune adds up to one shard per level; Silk Touch collects the decorative cluster. These are the same shards and crystals used by the Arcane Ward.')]:
    path = ASSETS / f'lang/{lang}.json'
    value = json.loads(path.read_text(encoding='utf-8'))
    for size, name in zip(ALL_FACES, names): value[f'block.arcane_ward.{size}_arcane_crystal_cluster'] = name
    value['jei.arcane_ward.crystal.clusters'] = info
    write(path, value)

# A software orthographic render of the exported geometry, not a concept illustration.
PREVIEW.mkdir(parents=True, exist_ok=True)
S=2
im=Image.new('RGB',(1440*S,900*S),(10,20,30))
d=ImageDraw.Draw(im)
def font(n, bold=False):
    return ImageFont.truetype(str(Path('C:/Windows/Fonts') / ('segoeuib.ttf' if bold else 'segoeui.ttf')), n*S)
d.text((64*S,45*S),'CRISTAIS ARCANOS',font=font(36,True),fill='#dcfaff')
d.text((64*S,102*S),'Arcane Ward 0.4.0  ·  Três modelos 3D na mesma escala',font=font(20),fill='#7fa3b3')
glow=Image.new('RGB',im.size,(0,0,0)); gd=ImageDraw.Draw(glow)
for idx,(size,label,loot) in enumerate([('small','PEQUENO','1–2 fragmentos'),('medium','MÉDIO','3–5 fragmentos'),('large','GRANDE','6–9 fragmentos ou 1 cristal inteiro')]):
    center=260+idx*460
    base=663
    scale=152
    def project(v):
        x,y,z=v[0]-.5,v[1],v[2]-.5
        return ((center+(x-z)*.81*scale)*S,(base-y*scale+(x+z)*.29*scale)*S)
    # Simple stone pedestal for scale.
    top=[(center-145,base),(center,base-52),(center+145,base),(center,base+52)]
    d.polygon([(x*S,y*S) for x,y in top], fill='#1c3543')
    d.polygon([(x*S,y*S) for x,y in [(center-145,base),(center,base+52),(center,base+72),(center-145,base+20)]],fill='#142734')
    d.polygon([(x*S,y*S) for x,y in [(center,base+52),(center+145,base),(center+145,base+20),(center,base+72)]],fill='#101e2b')
    visible=[]
    for pts,mat in ALL_FACES[size]:
        a,b,c=pts[:3]
        u=[b[k]-a[k] for k in range(3)];v=[c[k]-a[k] for k in range(3)]
        normal=(u[1]*v[2]-u[2]*v[1],u[2]*v[0]-u[0]*v[2],u[0]*v[1]-u[1]*v[0])
        if sum(normal[k]*[1,.72,1][k] for k in range(3)) <= 0: continue
        depth=sum(sum(p[k]*[1,.72,1][k] for k in range(3)) for p in pts)/len(pts)
        visible.append((depth,pts,mat))
    for _,pts,mat in sorted(visible):
        rgb,_=MATERIALS[mat]
        color=tuple(int(c*255) for c in rgb)
        pixels=[project(p) for p in pts]
        d.polygon(pixels,fill=color)
        if mat=='edge' or mat.startswith('tip'):
            gd.polygon(pixels,fill=tuple(int(c*90) for c in rgb))
    for tip in ALL_TIPS[size][:3]:
        x,y=project(tip); r=5*S
        d.line((x-r,y,x+r,y),fill='#eeffff',width=2*S)
        d.line((x,y-r,x,y+r),fill='#eeffff',width=2*S)
        gd.ellipse((x-r*2,y-r*2,x+r*2,y+r*2),fill='#549599')
    d.text((center*S,772*S),label,font=font(22,True),fill='#cef6fb',anchor='mm')
    d.text((center*S,809*S),loot,font=font(17),fill='#83abb9',anchor='mm')
    d.text((center*S,742*S),f'{HEIGHTS[size]:.2f} blocos de altura',font=font(17),fill='#75c8d4',anchor='mm')
d.text((64*S,861*S),'Prévia dos modelos exportados · pontas emissivas · faíscas no jogo · sons de cristal',font=font(16),fill='#6d8f9d')
from PIL import ImageChops
im=ImageChops.add(im,glow.filter(ImageFilter.GaussianBlur(9*S)))
im.resize((1440,900),Image.Resampling.LANCZOS).save(PREVIEW/'cristais-arcanos.png')
print('Generated three OBJ meshes, emissive materials, loot, tags, worldgen, translations and exact-geometry preview.')
