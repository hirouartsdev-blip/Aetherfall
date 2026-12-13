"""Goblin do Aetherfall: modelo, textura e animações originais."""
import math
import os
import sys
from geo import *

OUT = sys.argv[1] if len(sys.argv) > 1 else "out"

# ------------------------------------------------------------------ paleta
SKIN = rgb("#6f9c3f")
SKIN_DK = shade(SKIN, 0.72)
# tons da pele, do mais escuro ao mais claro
SKIN_RAMP = [rgb(c) for c in ("#34501f", "#4a6d2b", "#5d8635", "#6f9c3f", "#84b04c", "#a0c562")]
DARK, SHADOW, LIGHT, HI = SKIN_RAMP[0], SKIN_RAMP[1], SKIN_RAMP[4], SKIN_RAMP[5]


def freckles(px, x0, y0, w, h, f, rng):
    ramp_fill(px, x0, y0, w, h, f, rng, SKIN_RAMP[1:5], cell=3, amp=0.7, fine=0.08, light=0.14, ao=0.30)
    for _ in range(max(1, w * h // 14)):
        x, y = x0 + rng.randrange(w), y0 + rng.randrange(h)
        px[x, y] = shade(px[x, y][:3], 0.86) + (255,)


def stitches(px, x0, y0, w, h, f, rng):
    if f in ("north", "south", "east", "west") and h >= 3:
        for x in range(x0, x0 + w, 2):
            px[x, y0] = shade(px[x, y0][:3], 1.25) + (255,)
            px[x, y0 + h - 1] = shade(px[x, y0 + h - 1][:3], 0.8) + (255,)


def weave(px, x0, y0, w, h, f, rng):
    for y in range(h):
        for x in range(w):
            if (x + y) % 2 == 0:
                c = px[x0 + x, y0 + y]
                px[x0 + x, y0 + y] = shade(c[:3], 0.94) + (255,)


def bands(px, x0, y0, w, h, f, rng):
    for y in range(h):
        if y % 2 == 1:
            for x in range(w):
                px[x0 + x, y0 + y] = shade(px[x0 + x, y0 + y][:3], 0.82) + (255,)


skin = Material(SKIN, noise=0.05, pattern=freckles, light=0.12, ao=0.22)
skin_dark = Material(SKIN_DK, noise=0.05)
ear = Material(shade(SKIN, 0.95), noise=0.04, light=0.15, ao=0.25)
shirt = Material("#8b7350", noise=0.05, pattern=weave)
pants = Material("#4d5a66", noise=0.05, pattern=weave, ao=0.28)
leather = Material("#6b4126", noise=0.07, pattern=stitches, light=0.14, ao=0.22)
leather_dk = Material("#4a2c19", noise=0.06, pattern=stitches)
metal = Material("#b49545", noise=0.10, light=0.25, ao=0.25)
hair = Material("#2a221d", noise=0.10)
wrap = Material("#a39066", noise=0.05, pattern=bands)
nail = Material("#3a3022", noise=0.05)
tooth = Material("#e7dcc0", noise=0.03, light=0.05, ao=0.08)
brass = Material("#a7823a", noise=0.08, light=0.30, ao=0.25)


def lens(px, x0, y0, w, h, rng):
    for y in range(1, h):
        for x in range(1, w - 1 if w > 2 else w):
            px[x0 + x, y0 + y] = rgb("#7fb7c9") + (255,)
    px[x0 + 1, y0 + 1] = rgb("#e6f6fb") + (255,)

# ------------------------------------------------------------------ rosto


@painter
def face(c, rng):
    # w=7, h=6. Linha 0 testa, 1 sombra da sobrancelha, 2 olhos, 3 bochechas, 4 boca, 5 queixo.
    c.hline(0, 6, 0, LIGHT)
    c.put(2, 0, SHADOW)                          # rugas da testa
    c.put(4, 0, SHADOW)
    c.hline(0, 6, 1, SHADOW)
    c.put(3, 1, DARK)                            # cenho franzido
    eye, pupil = rgb("#f0d34e"), rgb("#1c1410")
    for ex in (1, 4):
        c.put(ex, 2, eye)
        c.put(ex + 1, 2, eye)
    c.put(2, 2, pupil)
    c.put(4, 2, pupil)
    c.put(1, 2, rgb("#fbeea0"))                  # brilho
    c.put(5, 2, rgb("#fbeea0"))
    c.put(0, 2, DARK)
    c.put(6, 2, DARK)
    c.put(0, 3, rgb("#7f9a3c"))                  # bochechas coradas
    c.put(6, 3, rgb("#7f9a3c"))
    c.put(1, 3, SHADOW)                          # olheiras
    c.put(5, 3, SHADOW)
    mouth = rgb("#2b1a14")
    c.hline(1, 5, 4, mouth)
    c.put(2, 4, rgb("#e8ddc2"))
    c.put(4, 4, rgb("#e8ddc2"))
    c.put(5, 4, rgb("#c9bc98"))                  # dente torto
    c.put(0, 4, SHADOW)                          # canto da boca
    c.put(6, 4, SHADOW)
    c.hline(2, 4, 5, SHADOW)                     # queixo
    c.put(3, 5, LIGHT)


@painter
def nose_front(c, rng):
    c.hline(0, c.w - 1, 0, HI)
    c.put(0, c.h - 1, rgb("#22170e"))           # narinas
    c.put(c.w - 1, c.h - 1, rgb("#22170e"))


@painter
def ear_in(c, rng):
    c.rect(1, 1, c.w - 2, c.h - 1, rgb("#8a5a46"))
    c.hline(1, c.w - 2, 1, rgb("#6a3f30"))


@painter
def hand(c, rng):
    for x in range(1, c.w, 1):
        c.vline(x, 0, c.h - 1, DARK) if x % 2 == 0 else None
    c.hline(0, c.w - 1, 0, LIGHT)


@painter
def foot(c, rng):
    for x in (1,):
        c.vline(x, 0, c.h - 1, DARK)
    c.hline(0, c.w - 1, 0, LIGHT)


@painter
def arm_skin(c, rng):
    c.put(0, 1, LIGHT)
    c.vline(1, 2, c.h - 1, SHADOW)


def back_of_head(px, x0, y0, w, h, rng):
    for x in range(w):
        for y in range(0, 2):
            px[x0 + x, y0 + y] = shade(rgb("#2a221d"), 1 + (rng.random() - 0.5) * 0.2) + (255,)


def vest_front(px, x0, y0, w, h, rng):
    c = Canvas(px, x0, y0, w, h)
    # Abertura do colete em V: o meio fica transparente para mostrar a camisa.
    for y in range(h):
        half = max(0, 1 - y // 3)
        for x in range(w // 2 - half, w // 2 + half + 1):
            c.clear(x, y)
    for y in (1, 3):                             # botões de latão
        c.put(w // 2 - 2, y, rgb("#d9bd62"))
        c.put(w // 2 + 2, y, rgb("#d9bd62"))
    c.put(0, 0, rgb("#8a5634"))                  # gola dobrada
    c.put(w - 1, 0, rgb("#8a5634"))
    c.put(0, 4, rgb("#3e2616"))                  # bolso
    c.put(1, 4, rgb("#3e2616"))
    c.put(0, 3, rgb("#7a4a2c"))
    c.put(w - 1, 5, rgb("#8b7a55"))              # remendo
    c.put(w - 2, 5, rgb("#8b7a55"))
    c.put(w - 1, 4, rgb("#a39066"))


@painter
def vest_back(c, rng):
    for y in range(c.h):                         # alça diagonal
        x = int((y / max(1, c.h - 1)) * (c.w - 1))
        c.put(x, y, rgb("#3e2616"))
    c.rect(1, 1, 2, 2, rgb("#8b7a55"))           # remendo costurado
    c.put(1, 1, rgb("#c9b27a"))


@painter
def pants_patch(c, rng):
    if c.w >= 2 and c.h >= 2:
        c.put(0, c.h - 1, rgb("#7a6a4a"))
        c.put(1, c.h - 1, rgb("#7a6a4a"))


def buckle(px, x0, y0, w, h, rng):
    cx = x0 + w // 2
    for x in range(cx - 1, cx + 1):
        px[x, y0] = rgb("#d9bd62") + (255,)


def strap_diag(px, x0, y0, w, h, rng):
    for y in range(h):
        x = int((y / max(1, h - 1)) * (w - 1))
        px[x0 + x, y0 + y] = rgb("#3e2616") + (255,)


# ------------------------------------------------------------------ modelo
m = Model("goblin", 128, 96, seed=7)
root = m.bone("root", (0, 0, 0))
hips = m.bone("hips", (0, 7, 0), "root")
hips.cube((-3, 5.5, -1.75), (6, 2.5, 3.5), pants)
hips.cube((-3.5, 7, -2.25), (7, 1, 4.5), leather_dk, decals={"north": buckle})
hips.cube((3.25, 4.5, -1.5), (2, 3, 3), leather, name="bolsa")
cloth = m.bone("loincloth", (0, 7, -2.25), "hips")
cloth.cube((-2, 3.5, -2.3), (4, 3.5, 0.01), leather, faces=("north", "south"))

torso = m.bone("torso", (0, 8, 0), "hips", rotation=(14, 0, 0))
torso.cube((-3.5, 8, -2), (7, 6, 4), shirt)
torso.cube((-3.5, 8, -2), (7, 6, 4), leather, inflate=0.3, faces=("north", "south", "east", "west"),
           decals={"north": vest_front, "south": vest_back})

head = m.bone("head", (0, 14, -0.5), "torso", rotation=(-12, 0, 0))
head.cube((-3.5, 14, -4.5), (7, 6, 6), skin, decals={"north": face, "south": back_of_head})
head.cube((-3.5, 18.6, -5.2), (7, 1, 1), skin_dark)                      # sobrancelha pesada
head.cube((-1, 15.2, -6.5), (2, 2.5, 2), skin, decals={"north": nose_front})                            # nariz
head.cube((-0.5, 14.6, -7.5), (1, 1.5, 1), skin)                          # ponta do nariz
head.cube((-3, 13.4, -4.8), (6, 1.4, 5), skin)                            # mandíbula
head.cube((-2.6, 14.6, -5.1), (1, 1, 0.5), tooth)                         # presas
head.cube((1.6, 14.6, -5.1), (1, 1, 0.5), tooth)
head.cube((-2.5, 19.6, -2), (5, 1, 5), hair)                              # cabelo ralo
head.cube((-3.5, 18, -4.5), (7, 1.2, 6), leather_dk, inflate=0.25)        # tira dos óculos
for gx in (-3, 0.5):                                                      # óculos de engenheiro na testa
    head.cube((gx, 18.7, -5.6), (2.5, 2, 1), brass, decals={"north": lens})

for side in (1, -1):
    n = "l" if side > 0 else "r"
    e = m.bone("ear_" + n, (3.5 * side, 17.5, -1.5), "head", rotation=(-12, -32 * side, 18 * side))
    ex = 3.5 if side > 0 else -7.5
    e.cube((ex, 16, -2), (4, 3, 1), ear, decals={"north": ear_in})                                   # base da orelha
    e.cube((ex + (4 if side > 0 else -2), 16.5, -1.8), (2, 2, 0.8), ear)   # meio
    e.cube((ex + (6 if side > 0 else -3.5), 17, -1.6), (1.5, 1, 0.6), ear) # ponta
    a = m.bone("arm_" + n, (4.6 * side, 13.2, 0), "torso", rotation=(-9, 0, -6 * side))
    a.cube((3.6 if side > 0 else -5.6, 9.2, -1), (2, 4.5, 2), skin, decals={"north": arm_skin})
    a.cube((3.6 if side > 0 else -5.6, 12, -1), (2, 1.7, 2), shirt, inflate=0.25)   # manga
    f = m.bone("forearm_" + n, (4.6 * side, 9.6, 0), "arm_" + n, rotation=(-10, 0, 0))
    f.cube((3.6 if side > 0 else -5.6, 5.3, -1), (2, 4.5, 2), skin)
    f.cube((3.6 if side > 0 else -5.6, 6.8, -1), (2, 2.4, 2), leather, inflate=0.3)  # braçadeira
    f.cube((3.3 if side > 0 else -6.3, 3.6, -1.4), (3, 2, 3), skin, decals={"north": hand})                 # mão grande
    f.cube((3.3 if side > 0 else -6.3, 3.2, -1.9), (3, 0.6, 0.6), nail)              # garras

    l = m.bone("leg_" + n, (1.75 * side, 7, 0), "hips")
    lx = 0.75 if side > 0 else -2.75
    l.cube((lx, 1.5, -1), (2, 5.5, 2), skin)
    l.cube((lx, 4.2, -1), (2, 2.8, 2), pants, inflate=0.35, decals={"north": pants_patch} if side > 0 else None)
    l.cube((lx, 1.4, -1), (2, 1.6, 2), wrap, inflate=0.2)
    l.cube((lx - 0.5, 0, -3.5), (3, 1.6, 5), skin, decals={"north": foot})                    # pé comprido
    l.cube((lx - 0.5, 0, -3.5), (3, 0.6, 0.5), nail)

L1, L2 = (0, 64), (64, 64)

# ---------------------------------------------------------------- armadura do jogo, sob medida (2026-12-13)
# Peças com UV fixo nas camadas da armadura vestida, que o jogo monta abaixo desta textura (VillagerArmorAtlas):
# camada 1 (capacete, peito, braços, botas) em L1 e camada 2 (calça) em L2. Sem a peça, a parte fica transparente.
def _bone(name):
    return next(b for b in m.bones if b.name == name)


def _l1(u, v, w, h, d, rows=None):
    return box_faces(L1[0] + u, L1[1] + v, w, h, d, rows)


def _l2(u, v, w, h, d, rows=None):
    return box_faces(L2[0] + u, L2[1] + v, w, h, d, rows)


ARMOR = Material((0, 0, 0))

_bone("head").cube((-4.2, 16, -5.3), (8.4, 5.2, 7.6), ARMOR, fixed=_l1(0, 0, 8, 8, 8))                  # capacete
_bone("torso").cube((-4.2, 7.5, -2.7), (8.4, 7.2, 5.4), ARMOR, fixed=_l1(16, 16, 8, 12, 4))              # peitoral
_bone("hips").cube((-3.6, 5.1, -2.3), (7.2, 3.1, 4.6), ARMOR, fixed=_l2(16, 16, 8, 12, 4, rows=(0, 6)))  # cintura da calça
for side in (1, -1):
    n = "l" if side > 0 else "r"
    ax = 3.6 if side > 0 else -5.6
    _bone("arm_" + n).cube((ax - 0.4, 8.9, -1.4), (2.8, 5.0, 2.8), ARMOR, fixed=_l1(40, 16, 4, 12, 4, rows=(0, 6)))
    _bone("forearm_" + n).cube((ax - 0.4, 5.0, -1.4), (2.8, 4.9, 2.8), ARMOR, fixed=_l1(40, 16, 4, 12, 4, rows=(6, 12)))
    lx = 0.75 if side > 0 else -2.75
    _bone("leg_" + n).cube((lx - 0.4, 1.4, -1.4), (2.8, 5.8, 2.8), ARMOR, fixed=_l2(0, 16, 4, 12, 4))
    _bone("leg_" + n).cube((lx - 0.8, -0.2, -3.8), (3.6, 2.4, 5.6), ARMOR, fixed=_l1(0, 16, 4, 12, 4, rows=(7, 12)))  # bota

used = m.pack(region=(0, 0, 128, 64))
img = m.paint()
os.makedirs(f"{OUT}/geo/entity", exist_ok=True)
os.makedirs(f"{OUT}/animations/entity", exist_ok=True)
os.makedirs(f"{OUT}/textures/entity", exist_ok=True)
write(f"{OUT}/geo/entity/goblin.geo.json", m.geo_json(visible=(3, 2.5, 1)))
img.crop((0, 0, 128, 64)).save(f"{OUT}/textures/entity/goblin.png")

# ------------------------------------------------------------------ animações
S = math.sin
C = math.cos
R = math.radians


def deg(t, period):
    return 360 * t / period


anims = {}

L = 2.0
anims["idle"] = {"loop": True, "animation_length": L, "bones": {
    "torso": {"rotation": cyc(lambda t: [2 * S(R(deg(t, L))), 0, 0], L)},
    "head": {"rotation": cyc(lambda t: [-1.5 * S(R(deg(t, L))), 4 * S(R(deg(t, L) / 2)), 0], L)},
    "ear_l": {"rotation": keys([(0, [0, 0, 0]), (1.3, [0, 0, 0]), (1.4, [0, -8, 6]), (1.55, [0, 0, 0]), (2.0, [0, 0, 0])])},
    "ear_r": {"rotation": cyc(lambda t: [0, 2 * S(R(deg(t, L))), -2 * S(R(deg(t, L)))], L)},
    "arm_l": {"rotation": cyc(lambda t: [0, 0, -2 * S(R(deg(t, L)))], L)},
    "arm_r": {"rotation": cyc(lambda t: [0, 0, 2 * S(R(deg(t, L)))], L)},
}}

L = 0.8
anims["walk"] = {"loop": True, "animation_length": L, "bones": {
    "hips": {"position": cyc(lambda t: [0, 0.5 * abs(S(R(deg(t, L)))), 0], L),
             "rotation": cyc(lambda t: [0, 6 * S(R(deg(t, L))), 0], L)},
    "torso": {"rotation": cyc(lambda t: [4, -5 * S(R(deg(t, L))), 0], L)},
    "leg_l": {"rotation": cyc(lambda t: [34 * S(R(deg(t, L))), 0, 0], L)},
    "leg_r": {"rotation": cyc(lambda t: [-34 * S(R(deg(t, L))), 0, 0], L)},
    "arm_l": {"rotation": cyc(lambda t: [-30 * S(R(deg(t, L))), 0, 0], L)},
    "arm_r": {"rotation": cyc(lambda t: [30 * S(R(deg(t, L))), 0, 0], L)},
    "forearm_l": {"rotation": cyc(lambda t: [-15 - 10 * S(R(deg(t, L))), 0, 0], L)},
    "forearm_r": {"rotation": cyc(lambda t: [-15 + 10 * S(R(deg(t, L))), 0, 0], L)},
    "ear_l": {"rotation": cyc(lambda t: [0, 0, 5 * S(R(2 * deg(t, L)))], L)},
    "ear_r": {"rotation": cyc(lambda t: [0, 0, -5 * S(R(2 * deg(t, L)))], L)},
    "loincloth": {"rotation": cyc(lambda t: [-8 - 6 * abs(S(R(deg(t, L)))), 0, 0], L)},
}}

L = 0.5
anims["run"] = {"loop": True, "animation_length": L, "bones": {
    "hips": {"position": cyc(lambda t: [0, 1.0 * abs(S(R(deg(t, L)))), 0], L)},
    "torso": {"rotation": cyc(lambda t: [14, -8 * S(R(deg(t, L))), 0], L)},
    "head": {"rotation": cyc(lambda t: [-10, 0, 0], L)},
    "leg_l": {"rotation": cyc(lambda t: [50 * S(R(deg(t, L))), 0, 0], L)},
    "leg_r": {"rotation": cyc(lambda t: [-50 * S(R(deg(t, L))), 0, 0], L)},
    "arm_l": {"rotation": cyc(lambda t: [-50 * S(R(deg(t, L))), 0, -10], L)},
    "arm_r": {"rotation": cyc(lambda t: [50 * S(R(deg(t, L))), 0, 10], L)},
    "forearm_l": {"rotation": cyc(lambda t: [-40, 0, 0], L)},
    "forearm_r": {"rotation": cyc(lambda t: [-40, 0, 0], L)},
    "ear_l": {"rotation": cyc(lambda t: [0, 20, 10 * S(R(2 * deg(t, L)))], L)},
    "ear_r": {"rotation": cyc(lambda t: [0, -20, -10 * S(R(2 * deg(t, L)))], L)},
    "loincloth": {"rotation": cyc(lambda t: [-25, 0, 0], L)},
}}

L = 1.2   # martelando ou mexendo em algo à frente
anims["work"] = {"loop": True, "animation_length": L, "bones": {
    "torso": {"rotation": keys([(0, [10, 0, 0]), (0.35, [18, 0, 0]), (0.45, [22, 0, 0]), (1.2, [10, 0, 0])])},
    "arm_r": {"rotation": keys([(0, [-60, 0, 0]), (0.3, [-150, 10, 0]), (0.45, [-40, 0, 0]), (0.6, [-55, 0, 0]), (1.2, [-60, 0, 0])])},
    "forearm_r": {"rotation": keys([(0, [-20, 0, 0]), (0.3, [-40, 0, 0]), (0.45, [-5, 0, 0]), (1.2, [-20, 0, 0])])},
    "arm_l": {"rotation": keys([(0, [-45, -15, 0]), (0.45, [-50, -15, 0]), (1.2, [-45, -15, 0])])},
    "forearm_l": {"rotation": keys([(0, [-30, 0, 0]), (1.2, [-30, 0, 0])])},
    "head": {"rotation": keys([(0, [15, 0, 0]), (0.45, [20, 0, 0]), (1.2, [15, 0, 0])])},
    "ear_l": {"rotation": keys([(0, [0, 0, 0]), (0.45, [0, 0, 8]), (0.7, [0, 0, 0])])},
    "ear_r": {"rotation": keys([(0, [0, 0, 0]), (0.45, [0, 0, -8]), (0.7, [0, 0, 0])])},
}}

L = 4.0   # dorme sentado, abraçando os joelhos
anims["sleep"] = {"loop": True, "animation_length": L, "bones": {
    "hips": {"position": cyc(lambda t: [0, -5, 0], L, samples=2)},
    "leg_l": {"rotation": cyc(lambda t: [-75, -10, 0], L, samples=2)},
    "leg_r": {"rotation": cyc(lambda t: [-75, 10, 0], L, samples=2)},
    "torso": {"rotation": cyc(lambda t: [20 + 3 * S(R(deg(t, L))), 0, 0], L)},
    "head": {"rotation": cyc(lambda t: [30 + 3 * S(R(deg(t, L))), 0, 6], L)},
    "arm_l": {"rotation": cyc(lambda t: [-55, -20, 0], L, samples=2)},
    "arm_r": {"rotation": cyc(lambda t: [-55, 20, 0], L, samples=2)},
    "forearm_l": {"rotation": cyc(lambda t: [-30, 0, 0], L, samples=2)},
    "forearm_r": {"rotation": cyc(lambda t: [-30, 0, 0], L, samples=2)},
    "ear_l": {"rotation": cyc(lambda t: [0, 0, -25 + 3 * S(R(deg(t, L)))], L)},
    "ear_r": {"rotation": cyc(lambda t: [0, 0, 25 - 3 * S(R(deg(t, L)))], L)},
    "loincloth": {"rotation": cyc(lambda t: [-70, 0, 0], L, samples=2)},
}}

L = 1.0   # mão na boca, mastigando
anims["eat"] = {"loop": True, "animation_length": L, "bones": {
    "arm_r": {"rotation": cyc(lambda t: [-75 - 8 * S(R(deg(t, L))), 20, 0], L)},
    "forearm_r": {"rotation": cyc(lambda t: [-70, 0, 0], L, samples=2)},
    "head": {"rotation": cyc(lambda t: [-5 + 4 * S(R(2 * deg(t, L))), 0, 0], L)},
    "ear_l": {"rotation": cyc(lambda t: [0, 0, 4 * S(R(2 * deg(t, L)))], L)},
    "ear_r": {"rotation": cyc(lambda t: [0, 0, -4 * S(R(2 * deg(t, L)))], L)},
}}

anims["attack"] = {"loop": False, "animation_length": 0.5, "bones": {
    "torso": {"rotation": keys([(0, [0, 0, 0]), (0.15, [-10, 25, 0]), (0.3, [15, -30, 0]), (0.5, [0, 0, 0])])},
    "arm_r": {"rotation": keys([(0, [0, 0, 0]), (0.15, [-160, 0, 20]), (0.3, [-30, 0, -10]), (0.5, [0, 0, 0])])},
    "forearm_r": {"rotation": keys([(0, [0, 0, 0]), (0.15, [-30, 0, 0]), (0.3, [0, 0, 0]), (0.5, [0, 0, 0])])},
}}

write(f"{OUT}/animations/entity/goblin.animation.json", anim_file(anims))
print("goblin: textura usada", used, "linhas de", m.th)
