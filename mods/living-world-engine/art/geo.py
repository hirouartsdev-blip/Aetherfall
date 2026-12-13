"""
Mini-biblioteca para escrever modelos GeckoLib (formato de geometria Bedrock 1.12) em código,
com textura pintada proceduralmente e animações por keyframes.

Tudo aqui é original do Aetherfall: nenhum modelo, textura ou animação de terceiros é usado.
Unidades: 1 = 1 pixel do modelo = 1/16 de bloco. O modelo olha para o norte (-Z).
"""
import json
import math
import random
import zlib
from PIL import Image

FACES = ("north", "south", "east", "west", "up", "down")


def rgb(h):
    h = h.lstrip('#')
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def mottle(px, x0, y0, w, h, rng, amount=0.10, cell=3):
    """Manchas de baixa frequência (pele irregular), em vez de cor chapada."""
    grid = {}
    def g(i, j):
        if (i, j) not in grid:
            grid[(i, j)] = (rng.random() - 0.5) * 2
        return grid[(i, j)]
    for y in range(h):
        for x in range(w):
            i, j = x / cell, y / cell
            i0, j0 = int(i), int(j)
            fx, fy = i - i0, j - j0
            v = (g(i0, j0) * (1 - fx) * (1 - fy) + g(i0 + 1, j0) * fx * (1 - fy)
                 + g(i0, j0 + 1) * (1 - fx) * fy + g(i0 + 1, j0 + 1) * fx * fy)
            c = px[x0 + x, y0 + y]
            px[x0 + x, y0 + y] = shade(c[:3], 1 + v * amount) + (c[3],)


def mix(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


def shade(c, f):
    """f > 1 clareia, f < 1 escurece, preservando um pouco a saturação."""
    if f >= 1:
        return mix(c, (255, 250, 235), min(1, f - 1))
    return tuple(int(round(v * f)) for v in c)


class Material:
    """Cor base + variação. `noise` é a amplitude do granulado; `pattern` desenha detalhes."""

    def __init__(self, base, noise=0.06, pattern=None, light=0.10, ao=0.18, clear=False):
        self.clear = clear   # camada transparente: só os detalhes (decals) aparecem
        self.base = rgb(base) if isinstance(base, str) else base
        self.noise = noise
        self.pattern = pattern
        self.light = light
        self.ao = ao


class Cube:
    def __init__(self, origin, size, material, inflate=0.0, faces=FACES, decals=None, name=None, fixed=None):
        self.origin = origin
        self.size = size
        self.material = material
        self.inflate = inflate
        self.faces = faces
        self.decals = decals or {}   # face -> função(img, x, y, w, h, rng)
        self.uv = {}
        self.name = name
        # UV fixo por face {face: (x, y, largura, altura)} numa textura que não é pintada aqui (ex.: a textura do
        # Villager ou da armadura do jogo, montadas no jogo). Largura/altura negativas espelham, como no Blockbench.
        self.fixed = fixed
        if fixed:
            self.faces = tuple(f for f in FACES if f in fixed)


class Bone:
    def __init__(self, name, pivot, parent=None, rotation=None):
        self.name = name
        self.pivot = pivot
        self.parent = parent
        self.rotation = rotation
        self.cubes = []

    def cube(self, origin, size, material, **kw):
        c = Cube(origin, size, material, **kw)
        self.cubes.append(c)
        return c


def face_size(c, face):
    w, h, d = c.size
    return {"north": (w, h), "south": (w, h), "east": (d, h), "west": (d, h),
            "up": (w, d), "down": (w, d)}[face]


class Model:
    def __init__(self, name, tex_w, tex_h, seed=1):
        self.name = name
        self.tw, self.th = tex_w, tex_h
        self.bones = []
        self.rng = random.Random(seed)

    def bone(self, name, pivot, parent=None, rotation=None):
        b = Bone(name, pivot, parent, rotation)
        self.bones.append(b)
        return b

    # -------------------------------------------------------------- empacota as faces na textura
    def pack(self, region=None):
        """Empacota as faces pintadas aqui. {@code region} = (x, y, largura, altura) da parte da textura a usar."""
        rx, ry, rw, rh = region or (0, 0, self.tw, self.th)
        rects = []
        for b in self.bones:
            for c in b.cubes:
                if c.fixed:
                    c.uv = dict(c.fixed)
                    continue
                for f in c.faces:
                    w, h = face_size(c, f)
                    w, h = max(1, math.ceil(w)), max(1, math.ceil(h))
                    rects.append((h, w, c, f))
        rects.sort(key=lambda r: (-r[0], -r[1]))
        x = y = row_h = 0
        for h, w, c, f in rects:
            if x + w > rw:
                x, y, row_h = 0, y + row_h, 0
            if y + h > rh:
                raise RuntimeError(f"Textura {rw}x{rh} pequena demais para {self.name}")
            c.uv[f] = (rx + x, ry + y, w, h)
            x += w
            row_h = max(row_h, h)
        return y + row_h

    # -------------------------------------------------------------- pinta
    def paint(self):
        img = Image.new("RGBA", (self.tw, self.th), (0, 0, 0, 0))
        px = img.load()
        for b in self.bones:
            for c in b.cubes:
                if c.fixed:
                    continue
                m = c.material
                for f, (x0, y0, w, h) in c.uv.items():
                    rng = random.Random(zlib.crc32(f"{b.name}|{f}|{x0}|{y0}".encode()))
                    if m.clear:
                        if f in c.decals:
                            c.decals[f](px, x0, y0, w, h, rng)
                        continue
                    for yy in range(h):
                        for xx in range(w):
                            col = m.base
                            # luz de cima nas laterais, sombra embaixo (oclusão)
                            if f in ("north", "south", "east", "west"):
                                t = yy / max(1, h - 1)
                                col = shade(col, 1 + m.light * (1 - t) - m.ao * (t ** 2.2))
                            elif f == "down":
                                col = shade(col, 1 - m.ao)
                            elif f == "up":
                                col = shade(col, 1 + m.light)
                            n = (rng.random() - 0.5) * 2 * m.noise
                            col = shade(col, 1 + n)
                            px[x0 + xx, y0 + yy] = col + (255,)
                    if m.pattern:
                        m.pattern(px, x0, y0, w, h, f, rng)
                    if f in c.decals:
                        c.decals[f](px, x0, y0, w, h, rng)
        return img

    # -------------------------------------------------------------- exporta
    def geo_json(self, visible=(3, 3, 1.5)):
        bones = []
        for b in self.bones:
            jb = {"name": b.name, "pivot": list(b.pivot)}
            if b.parent:
                jb["parent"] = b.parent
            if b.rotation:
                jb["rotation"] = list(b.rotation)
            cubes = []
            for c in b.cubes:
                jc = {"origin": list(c.origin), "size": list(c.size), "uv": {}}
                if c.inflate:
                    jc["inflate"] = c.inflate
                for f in FACES:
                    if f in c.uv:
                        x, y, w, h = c.uv[f]
                        fw, fh = (w, h) if c.fixed else face_size(c, f)
                        jc["uv"][f] = {"uv": [x, y], "uv_size": [fw, fh]}
                cubes.append(jc)
            if cubes:
                jb["cubes"] = cubes
            bones.append(jb)
        return {"format_version": "1.12.0", "minecraft:geometry": [{
            "description": {"identifier": "geometry." + self.name, "texture_width": self.tw,
                            "texture_height": self.th, "visible_bounds_width": visible[0],
                            "visible_bounds_height": visible[1], "visible_bounds_offset": [0, visible[2], 0]},
            "bones": bones}]}


# ------------------------------------------------------------------ animação

def cyc(fn, length, samples=8, digits=2):
    """Keyframes suaves (catmull-rom) de uma função periódica fn(t) em [0, length]."""
    out = {}
    for i in range(samples + 1):
        t = length * i / samples
        v = fn(t)
        out[f"{t:.4f}".rstrip('0').rstrip('.') if t else "0.0"] = {
            "post": [round(a, digits) for a in v], "lerp_mode": "catmullrom"}
    return out


def keys(pairs):
    """Keyframes lineares [(tempo, [x, y, z]), ...]."""
    return {f"{t:.4f}".rstrip('0').rstrip('.') if t else "0.0": {"post": list(v), "lerp_mode": "catmullrom"} for t, v in pairs}


def anim_file(anims):
    return {"format_version": "1.8.0", "animations": anims}


def write(path, data):
    with open(path, "w") as f:
        json.dump(data, f, indent=1)


# ------------------------------------------------------------------ desenho à mão (pixel a pixel)

class Canvas:
    """Desenha dentro da área de uma face na textura, em coordenadas da própria face."""

    def __init__(self, px, x0, y0, w, h):
        self.px, self.x0, self.y0, self.w, self.h = px, x0, y0, w, h

    def inside(self, x, y):
        return 0 <= x < self.w and 0 <= y < self.h

    def get(self, x, y):
        return self.px[self.x0 + x, self.y0 + y][:3]

    def put(self, x, y, c, a=255):
        x, y = int(round(x)), int(round(y))
        if self.inside(x, y):
            self.px[self.x0 + x, self.y0 + y] = tuple(c[:3]) + (a,)

    def tint(self, x, y, f):
        x, y = int(round(x)), int(round(y))
        if self.inside(x, y):
            self.put(x, y, shade(self.get(x, y), f))

    def clear(self, x, y):
        x, y = int(round(x)), int(round(y))
        if self.inside(x, y):
            self.px[self.x0 + x, self.y0 + y] = (0, 0, 0, 0)

    def hline(self, x0, x1, y, c=None, f=None):
        for x in range(int(x0), int(x1) + 1):
            self.put(x, y, c) if c else self.tint(x, y, f)

    def vline(self, x, y0, y1, c=None, f=None):
        for y in range(int(y0), int(y1) + 1):
            self.put(x, y, c) if c else self.tint(x, y, f)

    def rect(self, x0, y0, x1, y1, c=None, f=None):
        for y in range(int(y0), int(y1) + 1):
            self.hline(x0, x1, y, c, f)

    def line(self, xa, ya, xb, yb, c=None, f=None):
        n = int(max(abs(xb - xa), abs(yb - ya))) + 1
        for i in range(n + 1):
            t = i / max(1, n)
            x, y = xa + (xb - xa) * t, ya + (yb - ya) * t
            self.put(x, y, c) if c else self.tint(x, y, f)

    def bulge(self, cx, cy, rx, ry, dark=0.80, light=1.10):
        """Volume arredondado (músculo, barriga): luz em cima, contorno escuro embaixo."""
        for y in range(int(cy - ry) - 1, int(cy + ry) + 2):
            for x in range(int(cx - rx) - 1, int(cx + rx) + 2):
                d = ((x - cx) / rx) ** 2 + ((y - cy) / ry) ** 2
                if d <= 1:
                    up = (cy - y) / ry
                    if d > 0.72 and y >= cy:
                        self.put(x, y, dark) if isinstance(dark, tuple) else self.tint(x, y, dark)
                    elif up > 0.35 and d < 0.6:
                        self.put(x, y, light) if isinstance(light, tuple) else self.tint(x, y, light)

    def strokes(self, rng, n, f_lo=0.88, f_hi=1.08, length=(2, 4)):
        """Pinceladas curtas: dão textura de pele/couro em vez de cor chapada."""
        for _ in range(n):
            x, y = rng.randrange(self.w), rng.randrange(self.h)
            L = rng.randint(*length)
            f = f_lo if rng.random() < 0.6 else f_hi
            dx = 1 if rng.random() < 0.7 else 0
            for i in range(L):
                self.tint(x + i * dx, y + (0 if dx else i), f)


def painter(fn):
    """Adapta uma função fn(canvas, rng) para o formato de decal."""
    return lambda px, x0, y0, w, h, rng: fn(Canvas(px, x0, y0, w, h), rng)


def value_noise(rng, w, h, cell=3):
    """Ruído suave (grade aleatória interpolada) com valores em 0..1."""
    gw, gh = w // cell + 2, h // cell + 2
    g = [[rng.random() for _ in range(gw)] for _ in range(gh)]
    out = [[0.0] * w for _ in range(h)]
    for y in range(h):
        for x in range(w):
            fx, fy = x / cell, y / cell
            ix, iy = int(fx), int(fy)
            tx, ty = fx - ix, fy - iy
            tx, ty = tx * tx * (3 - 2 * tx), ty * ty * (3 - 2 * ty)
            a = g[iy][ix] * (1 - tx) + g[iy][ix + 1] * tx
            b = g[iy + 1][ix] * (1 - tx) + g[iy + 1][ix + 1] * tx
            out[y][x] = a * (1 - ty) + b * ty
    return out


def ramp_fill(px, x0, y0, w, h, f, rng, ramp, cell=3, light=0.25, ao=0.35, amp=1.1, fine=0.35):
    """Pinta a face com poucos tons (ramp, do escuro ao claro), em manchas, como pintura à mão."""
    n = value_noise(rng, w, h, cell)
    n2 = value_noise(rng, w, h, 1)
    k = len(ramp)
    for y in range(h):
        t = y / max(1, h - 1)
        if f in ("north", "south", "east", "west"):
            grad = light * (1 - t) - ao * t * t
        elif f == "down":
            grad = -ao
        else:
            grad = light
        for x in range(w):
            v = 0.5 + (n[y][x] - 0.5) * amp + (n2[y][x] - 0.5) * fine + grad
            i = max(0, min(k - 1, int(v * k)))
            px[x0 + x, y0 + y] = tuple(ramp[i]) + (255,)


# ------------------------------------------------------------------ UV de caixa do Minecraft/Blockbench

def box_faces(u, v, w, h, d, rows=None):
    """
    UV por face de uma caixa (largura w, altura h, profundidade d) com o canto em (u, v), no mesmo arranjo que o
    Minecraft usa nas texturas de mob e de armadura (e o Blockbench no formato Bedrock). Serve para pôr numa peça de
    outro tamanho a textura de uma caixa padrão (ela estica). {@code rows} = (de, até) pega só uma faixa da altura
    (ex.: só a parte de cima do braço); nesse caso a face de cima só entra se de == 0 e a de baixo se até == h.
    """
    r0, r1 = rows or (0, h)
    out = {
        "east": (u, v + d + r0, d, r1 - r0),
        "north": (u + d, v + d + r0, w, r1 - r0),
        "west": (u + d + w, v + d + r0, d, r1 - r0),
        "south": (u + 2 * d + w, v + d + r0, w, r1 - r0),
    }
    if r0 == 0:
        out["up"] = (u + d + w, v + d, -w, -d)
    if r1 == h:
        out["down"] = (u + d + 2 * w, v, -w, d)
    return out
