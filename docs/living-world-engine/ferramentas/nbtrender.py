"""Renderiza uma estrutura .nbt do Minecraft em vista isométrica e gera a lista de materiais.
Uso: python3 nbtrender.py <arquivo.nbt | jar:caminho_no_jar> <saida.png> [jar] [--json stats.json]
Cores: média das texturas de bloco (vanilla + jars extras passados em TEXJARS)."""
import gzip, struct, io, sys, os, json, zipfile, re
from collections import Counter
from PIL import Image, ImageDraw

# ---------- NBT ----------
def read_nbt(data):
    f = io.BytesIO(data)
    def r(fmt):
        return struct.unpack('>' + fmt, f.read(struct.calcsize('>' + fmt)))[0]
    def rstr():
        n = r('H'); return f.read(n).decode('utf-8', 'replace')
    def payload(t):
        if t == 1: return r('b')
        if t == 2: return r('h')
        if t == 3: return r('i')
        if t == 4: return r('q')
        if t == 5: return r('f')
        if t == 6: return r('d')
        if t == 7: n = r('i'); return f.read(n)
        if t == 8: return rstr()
        if t == 9:
            et = r('b'); n = r('i'); return [payload(et) for _ in range(n)]
        if t == 10:
            d = {}
            while True:
                tt = r('b')
                if tt == 0: return d
                k = rstr(); d[k] = payload(tt)
        if t == 11: n = r('i'); return list(struct.unpack('>%di' % n, f.read(4 * n)))
        if t == 12: n = r('i'); return list(struct.unpack('>%dq' % n, f.read(8 * n)))
        raise ValueError('tag %d' % t)
    t = r('b'); rstr(); return payload(t)

# ---------- cores ----------
TEX = {}
FULL = {}
MODELS = {}
def load_textures(jars):
    for j in jars:
        z = zipfile.ZipFile(j)
        for n in z.namelist():
            m = re.match(r'assets/([^/]+)/textures/(.+)\.png$', n)
            if m:
                FULL.setdefault((m.group(1), m.group(2)), (z, n))
                if m.group(2).startswith('block/') and '/' not in m.group(2)[6:]:
                    TEX.setdefault((m.group(1), m.group(2)[6:]), (z, n))
            m = re.match(r'assets/([^/]+)/models/block/(.+)\.json$', n)
            if m:
                MODELS.setdefault((m.group(1), m.group(2)), (z, n))

def model_texture(ns, name, depth=0):
    if (ns, name) not in MODELS or depth > 4: return None
    z, n = MODELS[(ns, name)]
    try: mj = json.loads(z.read(n))
    except Exception: return None
    t = mj.get('textures', {})
    for k in ('all', 'side', 'top', 'texture', 'end', 'wool', 'particle', '0', '1'):
        v = t.get(k)
        if isinstance(v, str) and not v.startswith('#'):
            tns, tp = v.split(':', 1) if ':' in v else ('minecraft', v)
            if (tns, tp) in FULL: return FULL[(tns, tp)]
    for v in t.values():
        if isinstance(v, str) and not v.startswith('#'):
            tns, tp = v.split(':', 1) if ':' in v else ('minecraft', v)
            if (tns, tp) in FULL: return FULL[(tns, tp)]
    par = mj.get('parent')
    if par and 'block/' in par:
        pns, pp = par.split(':', 1) if ':' in par else ('minecraft', par)
        return model_texture(pns, pp.split('block/', 1)[1], depth + 1)
    return None

_cache = {}
def tex_color(ns, name):
    key = (ns, name)
    if key in _cache: return _cache[key]
    c = None
    src = TEX.get(key) or model_texture(ns, name)
    if src:
        z, n = src
        try:
            im = Image.open(io.BytesIO(z.read(n))).convert('RGBA')
            im = im.crop((0, 0, im.width, min(im.height, im.width)))
            px = [p for p in (im.get_flattened_data() if hasattr(im,'get_flattened_data') else im.getdata()) if p[3] > 40]
            if px:
                c = tuple(sum(p[i] for p in px) // len(px) for i in range(3))
        except Exception:
            c = None
    _cache[key] = c
    return c

TINT_FOLIAGE = (0.45, 0.75, 0.35)
TINT_GRASS = (0.55, 0.8, 0.4)
SUFFIXES = ['_stairs', '_slab', '_wall', '_fence_gate', '_fence', '_pressure_plate', '_button', '_trapdoor', '_door', '_sign', '_wall_sign', '_hanging_sign', '_wall_hanging_sign', '_carpet', '_pane']

def candidates(name):
    yield name
    for top in (name + '_top', name + '_side', name + '_front'):
        yield top
    base = name
    for s in SUFFIXES:
        if base.endswith(s):
            base = base[: -len(s)]; break
    if base != name:
        for b in (base, base + '_planks', base + 's', base + '_block', base + '_top', base + '_side'):
            yield b
        if base.endswith('brick'): yield base + 's'
    if name.startswith('stripped_') and name.endswith('_wood'): yield name[:-5] + '_log'
    if name.endswith('_wood'): yield name[:-5] + '_log'
    if name.endswith('_hyphae'): yield name[:-7] + '_stem'
    if 'glass_pane' in name: yield name.replace('_pane', '')
    if name.startswith('potted_'): yield name[7:]
    if name.startswith('waxed_'): yield name[6:]

def block_color(full):
    ns, name = full.split(':', 1) if ':' in full else ('minecraft', full)
    if name in ('water', 'bubble_column'): return (60, 90, 200)
    if name == 'lava': return (220, 100, 20)
    c = None
    for cand in candidates(name):
        c = tex_color(ns, cand) or (tex_color('minecraft', cand) if ns != 'minecraft' else None)
        if c: break
    if c is None: c = (150, 140, 130)
    if 'leaves' in name and 'cherry' not in name and 'azalea' not in name:
        g = sum(c) / 3; c = tuple(int(g * t) for t in TINT_FOLIAGE)
    if name in ('grass_block', 'short_grass', 'tall_grass', 'fern', 'vine'):
        g = sum(c) / 3; c = tuple(int(g * t) for t in TINT_GRASS)
    return c

THIN = re.compile(r'(fence|wall$|_wall$|pane|iron_bars|torch|lantern|chain|rod|flower|sapling|rose|tulip|daisy|orchid|allium|bluet|poppy|dandelion|cornflower|lily|grass$|fern|vine|ladder|sign|button|lever|tripwire|rail|candle|bush$|campfire|pot$|potted|banner|head|skull|bell)')
FLAT = re.compile(r'(carpet|pressure_plate|snow$|lily_pad|redstone_wire)')
SKIP = {'minecraft:air', 'minecraft:cave_air', 'minecraft:void_air', 'minecraft:structure_void', 'minecraft:jigsaw', 'minecraft:barrier', 'minecraft:light', 'minecraft:structure_block'}

def shade(c, k): return tuple(max(0, min(255, int(v * k))) for v in c)

def render(nbt, out, max_px=1100, rotate=0):
    palette = nbt.get('palette') or (nbt.get('palettes') or [[]])[0]
    names = [p['Name'] for p in palette]
    props = [p.get('Properties', {}) for p in palette]
    sx, sy, sz = nbt['size']
    blocks = []
    mats = Counter()
    for b in nbt['blocks']:
        n = names[b['state']]
        if n in SKIP: continue
        x, y, z = b['pos']
        if rotate == 1: x, z = sz - 1 - z, x
        elif rotate == 2: x, z = sx - 1 - x, sz - 1 - z
        elif rotate == 3: x, z = z, sx - 1 - x
        blocks.append((x, y, z, n, props[b['state']]))
        mats[n] += 1
    if rotate in (1, 3): sx, sz = sz, sx
    occ = {(x, y, z) for x, y, z, n, p in blocks if not THIN.search(n.split(':')[-1]) and not FLAT.search(n.split(':')[-1])}
    # escala
    w_units = (sx + sz) * 0.866
    h_units = (sx + sz) * 0.5 + sy
    s = max(3, min(28, int(max_px / max(w_units, h_units * 1.0))))
    W = int(w_units * s) + 2 * s + 40
    H = int(h_units * s) + 2 * s + 40
    img = Image.new('RGB', (W, H), (238, 236, 230))
    d = ImageDraw.Draw(img)
    ox = sz * 0.866 * s + 20 + s
    oy = sy * s + 20 + s
    def proj(x, y, z):
        return (ox + (x - z) * 0.866 * s, oy + (x + z) * 0.5 * s - y * s)
    blocks.sort(key=lambda b: (b[0] + b[2], b[1], b[0]))
    for x, y, z, n, p in blocks:
        short = n.split(':')[-1]
        c = block_color(n)
        h0, h1, inset = 0.0, 1.0, 0.0
        if short.endswith('_slab') and p.get('type') != 'double':
            if p.get('type') == 'top': h0 = 0.5
            else: h1 = 0.5
        elif FLAT.search(short): h1 = 0.08
        elif THIN.search(short): inset = 0.36
        def P(dx, dy, dz): return proj(x + dx, y + dy, z + dz)
        a, b_ = inset, 1 - inset
        top = [P(a, h1, a), P(b_, h1, a), P(b_, h1, b_), P(a, h1, b_)]
        left = [P(a, h1, b_), P(b_, h1, b_), P(b_, h0, b_), P(a, h0, b_)]
        right = [P(b_, h1, a), P(b_, h1, b_), P(b_, h0, b_), P(b_, h0, a)]
        if inset or (x, y + 1, z) not in occ or h1 < 1:
            d.polygon(top, fill=shade(c, 1.0))
        if inset or (x, y, z + 1) not in occ or h1 < 1:
            d.polygon(left, fill=shade(c, 0.78))
        if inset or (x + 1, y, z) not in occ or h1 < 1:
            d.polygon(right, fill=shade(c, 0.62))
    from PIL import ImageChops
    bg = Image.new('RGB', img.size, (238, 236, 230))
    bb = ImageChops.difference(img, bg).getbbox()
    if bb: img = img.crop((max(0,bb[0]-16), max(0,bb[1]-16), min(W,bb[2]+16), min(H,bb[3]+16)))
    img.save(out, optimize=True)
    return {'size': [sx, sy, sz], 'blocks': sum(mats.values()), 'materials': mats.most_common()}

if __name__ == '__main__':
    src, out = sys.argv[1], sys.argv[2]
    jars = [p for p in os.environ.get('TEXJARS', '').split(':') if p]
    load_textures(jars)
    rot = int(os.environ.get('ROT', '0'))
    if src.startswith('jar:'):
        jar, inner = src[4:].split('!', 1)
        data = zipfile.ZipFile(jar).read(inner)
    else:
        data = open(src, 'rb').read()
    try: data = gzip.decompress(data)
    except OSError: pass
    st = render(read_nbt(data), out, rotate=rot)
    print(json.dumps({'size': st['size'], 'blocks': st['blocks'], 'top': st['materials'][:8]}))
    if len(sys.argv) > 3:
        json.dump(st, open(sys.argv[3], 'w'))
