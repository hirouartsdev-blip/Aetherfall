"""Ogro do Aetherfall: modelo, textura e animações originais."""
import math
import os
import sys
from geo import *

OUT = sys.argv[1] if len(sys.argv) > 1 else "out"

SKIN = rgb("#677f39")
# tons da pele, do mais escuro ao mais claro
SKIN_RAMP = [rgb(c) for c in ("#2f3d1c", "#435526", "#566c30", "#677f39", "#7a9444", "#94ad57")]
DARK = SKIN_RAMP[0]
SHADOW = SKIN_RAMP[1]
LIGHT = SKIN_RAMP[4]
HI = SKIN_RAMP[5]


def warts(px, x0, y0, w, h, f, rng):
    mottle(px, x0, y0, w, h, rng, 0.14, 3)
    for _ in range(max(1, w * h // 22)):
        x, y = x0 + rng.randrange(w), y0 + rng.randrange(h)
        c = px[x, y][:3]
        px[x, y] = shade(c, 0.82) + (255,)
        if x + 1 < x0 + w:
            px[x + 1, y] = shade(c, 1.08) + (255,)


def stitches(px, x0, y0, w, h, f, rng):
    if f in ("north", "south", "east", "west") and h >= 3:
        for x in range(x0, x0 + w, 2):
            px[x, y0] = shade(px[x, y0][:3], 1.25) + (255,)
            px[x, y0 + h - 1] = shade(px[x, y0 + h - 1][:3], 0.78) + (255,)


def rough(px, x0, y0, w, h, f, rng):
    for y in range(h):
        for x in range(w):
            if rng.random() < 0.18:
                px[x0 + x, y0 + y] = shade(px[x0 + x, y0 + y][:3], 0.88) + (255,)


def fringe(px, x0, y0, w, h, rng):
    # Borda de baixo esfarrapada.
    for x in range(w):
        for y in range(h - rng.randrange(0, 3), h):
            px[x0 + x, y0 + y] = (0, 0, 0, 0)


NIP = rgb("#8d5a48")
OUTLINE = 0.62     # contorno de músculo
HAIR_C = rgb("#1f1a17")


def skin_pattern(px, x0, y0, w, h, f, rng):
    ramp_fill(px, x0, y0, w, h, f, rng, SKIN_RAMP[1:5], cell=4, amp=0.8, fine=0.08, light=0.12, ao=0.30)
    warts_only(px, x0, y0, w, h, rng)


def belly_pattern(px, x0, y0, w, h, f, rng):
    ramp_fill(px, x0, y0, w, h, f, rng, SKIN_RAMP[2:5], cell=4, amp=0.6, fine=0.1, light=0.15, ao=0.40)


def warts_only(px, x0, y0, w, h, rng):
    for _ in range(max(1, w * h // 40)):
        x, y = x0 + rng.randrange(w), y0 + rng.randrange(h)
        c = px[x, y][:3]
        px[x, y] = shade(c, 1.12) + (255,)
        if y + 1 < y0 + h:
            px[x, y + 1] = shade(c, 0.80) + (255,)


def cloth_pattern(px, x0, y0, w, h, f, rng):
    rough(px, x0, y0, w, h, f, rng)
    c = Canvas(px, x0, y0, w, h)
    c.strokes(rng, max(1, w * h // 12), 0.85, 1.06, (1, 3))


def leather_pattern(px, x0, y0, w, h, f, rng):
    c = Canvas(px, x0, y0, w, h)
    c.strokes(rng, max(1, w * h // 10), 0.86, 1.10, (1, 3))
    stitches(px, x0, y0, w, h, f, rng)


skin = Material(SKIN, noise=0.04, pattern=skin_pattern, light=0.12, ao=0.24)
skin_dk = Material(SHADOW, noise=0.05)
belly = Material(SKIN, noise=0.03, pattern=belly_pattern)
cloth = Material("#7b4a2c", noise=0.05, pattern=cloth_pattern, ao=0.25)
leather = Material("#5a3a22", noise=0.05, pattern=leather_pattern, light=0.14, ao=0.22)
iron = Material("#7c7f84", noise=0.10, light=0.30, ao=0.28)
bone = Material("#ddd2b0", noise=0.04, light=0.10, ao=0.18)
hair = Material(HAIR_C, noise=0.10)
nail = Material("#4a3b2a", noise=0.05)
strap = Material((0, 0, 0), clear=True)


# ---------------------------------------------------------------- rosto
@painter
def face(c, rng):
    # cabeça 9x8, olhando de frente. Linha 0 é o topo.
    for x in range(1, 8):                       # rugas da testa
        if x % 3: c.tint(x, 0, 0.88)
    c.hline(0, 8, 2, f=0.62)                    # sombra funda sob a testa
    for wx, px_ in ((1, 2), (7, 6)):            # olho: branco amarelado + pupila
        c.put(wx, 3, rgb("#e3d6a6"))
        c.put(px_, 3, rgb("#21140c"))
        c.put(px_, 2, shade(SKIN, 0.55))        # pálpebra/sombra funda
        c.put(wx, 2, shade(SKIN, 0.60))
    c.put(2, 3, rgb("#3a1c10"))
    c.put(6, 3, rgb("#3a1c10"))
    c.put(0, 3, shade(SKIN, 0.70))
    c.put(8, 3, shade(SKIN, 0.70))
    c.hline(0, 2, 4, f=0.82)                    # olheiras
    c.hline(6, 8, 4, f=0.82)
    c.put(1, 5, shade(SKIN, 0.80))              # vincos das bochechas
    c.put(7, 5, shade(SKIN, 0.80))
    c.put(1, 6, shade(SKIN, 0.86))
    c.put(7, 6, shade(SKIN, 0.86))
    c.hline(2, 6, 7, f=0.82)                    # sombra do lábio de cima
    c.line(7, 1, 8, 4, f=0.75)                  # cicatriz
    c.put(8, 2, rgb("#a6a07a"))


@painter
def brows(c, rng):
    # sobrancelhas grossas e franzidas (mais baixas perto do nariz)
    for x in range(c.w):
        for y in range(c.h):
            c.put(x, y, shade(rgb("#2b1d12"), 0.9 + rng.random() * 0.35))
    c.put(c.w // 2, 0, SHADOW)
    c.put(c.w // 2 - 1, 0, SHADOW)


@painter
def nose(c, rng):
    c.hline(0, c.w - 1, 0, f=1.10)
    c.put(0, c.h - 1, rgb("#2a1a10"))
    c.put(c.w - 1, c.h - 1, rgb("#2a1a10"))
    c.tint(1, c.h - 1, 0.82)


@painter
def jaw_front(c, rng):
    c.hline(0, c.w - 1, 0, rgb("#3a2016"))      # boca
    for x in (1, 2, 4, 5, 7, 8):                # dentes de baixo, tortos
        c.put(x, 0, rgb("#d9ceaa") if x not in (4, 8) else rgb("#bfb38c"))
    c.hline(1, c.w - 2, 1, f=0.88)              # lábio de baixo
    for x in range(0, c.w, 2):                  # barba por fazer
        c.tint(x + (rng.random() < 0.5), 2, 0.85)


@painter
def tusk(c, rng):
    c.vline(0, 0, c.h - 1, f=0.85)
    c.put(c.w - 1, 0, rgb("#f3ead0"))
    c.tint(0, c.h - 1, 0.80)


@painter
def ear_inner(c, rng):
    c.rect(1, 1, c.w - 1, c.h - 2, f=0.76)
    c.put(1, 1, shade(SKIN, 0.6))


# ---------------------------------------------------------------- tronco
@painter
def chest(c, rng):
    # Acima da barriga só aparece a parte de cima do peito.
    c.hline(1, 6, 0, HI)                        # clavículas
    c.hline(11, 16, 0, HI)
    c.vline(8, 0, 6, DARK)
    for cx in (4.5, 13.0):
        c.bulge(cx, 4.5, 4.2, 2.5, DARK, LIGHT)
    for x in range(6, 12):                      # pelos no peito
        if rng.random() < 0.6: c.put(x, 3 + rng.randrange(4), DARK)
    for i, x in enumerate((13, 15, 17)):        # pintura de guerra do clã
        c.line(x - 2, 9 + i, x, 6 + i, rgb("#8e2f22"))


@painter
def belly_front(c, rng):
    # A barriga cobre a frente do tronco: em cima o peitoral, embaixo a pança.
    for cx in (3.3, 10.2):                      # peitorais
        c.bulge(cx, 1.4, 3.6, 2.2, DARK, HI)
        c.hline(int(cx) - 2, int(cx) + 2, 3, DARK)
    for nx in (3, 10):                          # mamilos
        c.put(nx, 2, NIP)
        c.put(nx, 1, shade(NIP, 1.15))
    c.vline(6, 0, 3, DARK)                      # esterno
    c.vline(7, 0, 3, SHADOW)
    c.bulge(6.8, 6.6, 6.2, 3.2, SHADOW, LIGHT)  # pança
    c.put(6, 6, rgb("#22200f"))                 # umbigo
    c.put(7, 6, shade(SHADOW, 0.8))
    c.put(6, 5, HI)
    c.put(6, 7, SHADOW)
    for y in (8, 9):                            # trilha de pelos até o cinto
        c.put(6 + (y % 2), y, DARK)
    c.line(1, 5, 2, 7, SHADOW)                  # dobras dos lados
    c.line(12, 5, 11, 7, SHADOW)
    c.hline(0, c.w - 1, c.h - 1, DARK)


@painter
def back(c, rng):
    for cx in (5, 13):                          # omoplatas
        c.bulge(cx, 4, 3.5, 3, DARK, LIGHT)
    for y in range(2, c.h - 1):                 # coluna
        c.put(9, y, DARK if y % 2 else SHADOW)
    c.line(3, 10, 7, 12, f=0.85)                # lombar
    c.line(15, 10, 11, 12, f=0.85)


@painter
def torso_side(c, rng):
    c.line(2, 2, 4, 9, f=0.82)                  # dorsal
    c.bulge(c.w / 2, 6, 3.5, 4, SHADOW, LIGHT)


@painter
def traps(c, rng):
    c.line(2, 4, 7, 0, f=0.84)
    c.line(17, 4, 12, 0, f=0.84)
    c.hline(5, 14, 0, f=1.10)


@painter
def chest_strap(c, rng):
    for y in range(c.h):
        x = int((1 - y / max(1, c.h - 1)) * (c.w - 4))
        for dx in range(3):
            c.put(x + dx, y, shade(rgb("#5a3a22"), 1.12 - 0.15 * dx))
        if y % 4 == 1:
            c.put(x + 1, y, rgb("#a3a6ab"))


@painter
def back_strap(c, rng):
    for y in range(c.h):
        x = int((y / max(1, c.h - 1)) * (c.w - 4))
        for dx in range(3):
            c.put(x + dx, y, shade(rgb("#5a3a22"), 1.0 - 0.15 * dx))
        if y % 4 == 3:
            c.put(x + 1, y, rgb("#8f9297"))


# ---------------------------------------------------------------- roupa e couro
@painter
def belt_front(c, rng):
    for x in range(1, c.w, 3):                  # tachas
        c.put(x, 0, rgb("#b9bcc2"))
    for x in (3, 13):                           # furos
        c.put(x, 1, rgb("#24170d"))
    bx = c.w // 2 - 2                           # fivela de ferro
    c.rect(bx, 0, bx + 3, 2, rgb("#8c9096"))
    c.rect(bx + 1, 1, bx + 2, 1, rgb("#4a3020"))
    c.put(bx, 0, rgb("#c9ccd1"))
    c.put(bx + 1, 1, rgb("#c9ccd1"))            # pino


@painter
def belt_side(c, rng):
    for x in range(1, c.w, 3):
        c.put(x, 0, rgb("#b9bcc2"))


@painter
def loincloth(c, rng):
    c.hline(0, c.w - 1, 0, f=0.70)              # dobra sob o cinto
    for y in range(1, c.h - 2, 2):              # costura nas bordas
        c.put(0, y, shade(rgb("#7b4a2c"), 1.3))
        c.put(c.w - 1, y, shade(rgb("#7b4a2c"), 1.3))
    px0, py0 = 1, 3                             # remendo costurado
    c.rect(px0, py0, px0 + 2, py0 + 2, rgb("#6b5a3a"))
    for x in range(px0, px0 + 3):
        c.put(x, py0 - 0, shade(rgb("#6b5a3a"), 1.25))
    c.put(c.w - 3, 2, rgb("#8e2f22"))           # marca do clã
    c.put(c.w - 2, 3, rgb("#8e2f22"))
    c.put(c.w - 4, 3, rgb("#8e2f22"))
    c.put(c.w - 3, 4, rgb("#8e2f22"))
    for x in range(c.w):                        # manchas e franja
        if rng.random() < 0.25: c.tint(x, rng.randrange(2, c.h - 2), 0.82)
        for y in range(c.h - rng.randrange(1, 3), c.h):
            c.clear(x, y)


@painter
def hip_wrap(c, rng):
    for i in range(0, c.w + c.h, 3):            # dobras diagonais do pano
        c.line(i, 0, i - c.h, c.h, f=0.84)


@painter
def shoulder_pad(c, rng):
    for y in range(1, c.h, 2):                  # placas sobrepostas
        c.hline(0, c.w - 1, y, f=0.72)
    c.hline(0, c.w - 1, 0, f=1.2)
    for x in range(1, c.w, 3):                  # rebites
        c.put(x, 2, rgb("#c3c6cc"))
        c.put(x, 4, rgb("#c3c6cc"))
    c.line(1, 1, 4, 3, f=1.15)                  # arranhões
    c.line(5, 4, 6, 2, f=1.15)


@painter
def bracer(c, rng):
    c.hline(0, c.w - 1, 0, f=1.18)
    c.hline(0, c.w - 1, c.h - 1, f=0.70)
    for x in range(0, c.w, 2):                  # amarração
        c.line(x, 1, x + 1, c.h - 2, rgb("#2e1d10"))


@painter
def pouch(c, rng):
    c.rect(0, 0, c.w - 1, 1, f=0.82)            # aba
    c.put(c.w // 2, 1, rgb("#a3a6ab"))


# ---------------------------------------------------------------- braços, mãos, pernas, pés
@painter
def upper_arm(c, rng):
    c.bulge(c.w / 2 - 0.5, 3, 2.8, 2.5, DARK, HI)    # ombro/deltoide
    c.bulge(c.w / 2 - 0.5, 7, 2.6, 2.6, SHADOW, LIGHT)       # bíceps
    c.line(1, 9, 2, 10, f=0.85)


@painter
def forearm(c, rng):
    c.line(1, 1, 2, 4, f=0.82)                  # músculos
    c.line(c.w - 2, 0, c.w - 3, 3, f=0.86)
    c.line(3, 9, 4, 11, f=0.88)                 # veia
    c.line(4, 9, 3, 7, f=1.12)
    for _ in range(5):                          # pelos
        c.tint(rng.randrange(c.w), rng.randrange(c.h), 0.80)


@painter
def fist_front(c, rng):
    for x in (2, 4, 6):                         # separação dos dedos
        c.vline(x, 1, c.h - 1, DARK)
    for x in (1, 3, 5, 7):                      # nós dos dedos
        c.put(x, 1, HI)
    c.hline(0, c.w - 1, 0, SHADOW)


@painter
def fist_down(c, rng):
    for x in (2, 4, 6):
        c.vline(x, 0, c.h - 1, f=0.72)
    for x in (1, 3, 5, 7):
        c.put(x, 0, rgb("#5a4a32"))             # unhas


@painter
def leg_front(c, rng):
    c.bulge(c.w / 2 - 0.5, 4.5, 2.8, 2.2, DARK, HI)  # joelho
    c.line(c.w // 2, 7, c.w // 2, 10, f=0.86)             # canela
    c.line(1, 0, 2, 2, f=0.84)


@painter
def foot_front(c, rng):
    for x in (2, 4, 6):                         # dedos
        c.vline(x, 0, c.h - 1, DARK)
    for x in (1, 3, 5, 7):
        c.put(x, c.h - 1, rgb("#5a4a32"))       # unhas
        c.put(x, 0, HI)


@painter
def foot_up(c, rng):
    for x in (2, 4, 6):
        c.vline(x, 0, 3, f=0.75)
    c.line(1, 6, 6, 8, f=0.85)                  # tendões


@painter
def topknot(c, rng):
    for x in range(c.w):
        for y in range(c.h):
            if (x + y) % 2: c.tint(x, y, 1.25)


m = Model("ogre", 128, 160, seed=3)
root = m.bone("root", (0, 0, 0))
hips = m.bone("hips", (0, 15, 0), "root")
hips.cube((-8, 13, -5), (16, 6, 10), cloth, decals={f: hip_wrap for f in ("north", "south", "east", "west")})
hips.cube((-8.5, 17, -5.5), (17, 2, 11), leather, decals={"north": belt_front, "south": belt_side, "east": belt_side, "west": belt_side})
lc = m.bone("loincloth", (0, 17, -5.6), "hips")
lc.cube((-4, 8, -5.7), (8, 9, 0.01), cloth, faces=("north", "south"), decals={"north": loincloth, "south": loincloth})
lb = m.bone("loincloth_back", (0, 17, 5.6), "hips")
lb.cube((-5, 9, 5.6), (10, 8, 0.01), cloth, faces=("north", "south"), decals={"north": loincloth, "south": loincloth})
hips.cube((-7.5, 11.4, -7.4), (15, 2.8, 2.6), leather, decals={"north": belt_front, "east": belt_side, "west": belt_side})  # cinto na frente, sob a pança
hips.cube((7.5, 11, -2.5), (2, 4, 5), leather, decals={"east": pouch, "north": pouch})           # bolsa
hips.cube((-9.5, 10.5, -1), (1.5, 5, 1.5), bone)          # osso pendurado

torso = m.bone("torso", (0, 18, 0), "hips", rotation=(16, 0, 0))
torso.cube((-9, 19, -6), (18, 14, 12), skin, decals={"north": chest, "south": back, "east": torso_side, "west": torso_side})
torso.cube((-9, 19, -6), (18, 14, 12), strap, inflate=0.3, faces=("north", "south"),
           decals={"north": chest_strap, "south": back_strap})
torso.cube((-7, 16, -9), (14, 10, 4), belly, decals={"north": belly_front})                                      # barriga
torso.cube((-10, 28, -5), (20, 5, 10), skin, decals={"up": traps})                                      # trapézio/ombros
torso.cube((-1.5, 33, -4), (3, 1, 4), hair)                                       # pelos da nuca

head = m.bone("head", (0, 31, -5), "torso", rotation=(-18, 0, 0))
head.cube((-4.5, 30, -12), (9, 8, 8), skin, decals={"north": face})
head.cube((-5, 28, -12.5), (10, 3, 7), skin, decals={"north": jaw_front})        # mandíbula
head.cube((-4.2, 30.5, -13.2), (1.5, 3, 1.5), bone, decals={"north": tusk})                              # presas
head.cube((2.7, 30.5, -13.2), (1.5, 3, 1.5), bone, decals={"north": tusk})
head.cube((-1.5, 32.5, -13.5), (3, 2.5, 2), skin, decals={"north": nose})                                # nariz
head.cube((-0.5, 31.5, -14), (1, 1, 0.5), iron)                                  # argola no nariz
head.cube((-4.75, 35.5, -12.75), (9.5, 1.5, 1.5), skin_dk, decals={f: brows for f in ("north", "up", "east", "west", "down")})                       # testa
head.cube((-1.5, 38, -8.5), (3, 1.5, 3), hair, decals={f: topknot for f in ("north", "south", "east", "west")})                                   # coque
head.cube((-1, 39.5, -8), (2, 2.5, 2), hair)
head.cube((-1.25, 38.6, -8.25), (2.5, 0.8, 2.5), iron)
for side in (1, -1):
    head.cube((4.5 if side > 0 else -6, 32.5, -8.5), (1.5, 3, 2.5), skin, decals={"east" if side > 0 else "west": ear_inner})         # orelhas

for side in (1, -1):
    n = "l" if side > 0 else "r"
    a = m.bone("arm_" + n, (10 * side, 30, 0), "torso", rotation=(-12, 0, -8 * side))
    ax = 8.5 if side > 0 else -14.5
    a.cube((ax, 20, -3), (6, 11, 6), skin, decals={"north": upper_arm, "east" if side > 0 else "west": upper_arm})
    if side > 0:   # ombreira de couro e ferro só de um lado
        a.cube((ax - 0.5, 27, -3.5), (7, 5, 7), leather, inflate=0.2, decals={f: shoulder_pad for f in ("north", "east", "south", "west")})
        a.cube((ax + 2, 32, -1), (2, 2, 2), iron)
    f = m.bone("forearm_" + n, (11.5 * side, 21, 0), "arm_" + n, rotation=(-12, 0, 0))
    fx = 8 if side > 0 else -15
    f.cube((fx, 9, -3.5), (7, 12, 7), skin, decals={"north": forearm, "east" if side > 0 else "west": forearm})
    f.cube((fx, 13, -3.5), (7, 4, 7), leather, inflate=0.3, decals={f: bracer for f in ("north", "east", "south", "west")})                       # braçadeira
    f.cube((fx - 0.5, 4, -4.5), (8, 5, 8), skin, decals={"north": fist_front, "down": fist_down})  # punho enorme

    l = m.bone("leg_" + n, (4.5 * side, 14, 0), "hips")
    lx = 1 if side > 0 else -8
    l.cube((lx, 3, -3.5), (7, 11, 7), skin, decals={"north": leg_front})
    l.cube((lx, 3, -3.5), (7, 3, 7), cloth, inflate=0.25)                         # faixa
    l.cube((lx - 0.5, 0, -6), (8, 3, 10), skin, decals={"north": foot_front, "up": foot_up})                                    # pé

L1, L2 = (0, 128), (64, 128)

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

_bone("head").cube((-5.5, 31.5, -13), (11, 8.5, 10), ARMOR, fixed=_l1(0, 0, 8, 8, 8))                    # capacete
_bone("torso").cube((-10, 18.5, -7), (20, 15, 14), ARMOR, fixed=_l1(16, 16, 8, 12, 4))                     # peitoral
_bone("torso").cube((-8, 15.5, -10.4), (16, 11, 1.5), ARMOR, fixed={"north": _l1(16, 16, 8, 12, 4)["north"]})  # placa da pança
_bone("hips").cube((-8.7, 12.2, -5.7), (17.4, 7.2, 11.4), ARMOR, fixed=_l2(16, 16, 8, 12, 4, rows=(0, 6)))
for side in (1, -1):
    n = "l" if side > 0 else "r"
    ax = 8.5 if side > 0 else -14.5
    _bone("arm_" + n).cube((ax - 0.7, 23.5, -3.7), (7.4, 8.2, 7.4), ARMOR, fixed=_l1(40, 16, 4, 12, 4, rows=(0, 6)))  # ombreira
    fx = 8 if side > 0 else -15
    _bone("forearm_" + n).cube((fx - 0.4, 12.4, -3.9), (7.8, 6.2, 7.8), ARMOR, fixed=_l1(40, 16, 4, 12, 4, rows=(6, 12)))
    lx = 1 if side > 0 else -8
    _bone("leg_" + n).cube((lx - 0.5, 2.5, -4), (8, 9.2, 8), ARMOR, fixed=_l2(0, 16, 4, 12, 4))
    _bone("leg_" + n).cube((lx - 1, -0.3, -6.6), (9, 4, 11.2), ARMOR, fixed=_l1(0, 16, 4, 12, 4, rows=(7, 12)))   # bota

used = m.pack(region=(0, 0, 128, 128))
img = m.paint()
for d in ("geo", "animations", "textures"):
    os.makedirs(f"{OUT}/{d}/entity", exist_ok=True)
write(f"{OUT}/geo/entity/ogre.geo.json", m.geo_json(visible=(4, 4, 1.5)))
img.crop((0, 0, 128, 128)).save(f"{OUT}/textures/entity/ogre.png")

S, R = math.sin, math.radians


def deg(t, L):
    return 360 * t / L


anims = {}
L = 3.0
anims["idle"] = {"loop": True, "animation_length": L, "bones": {
    "torso": {"rotation": cyc(lambda t: [2.5 * S(R(deg(t, L))), 0, 0], L)},
    "head": {"rotation": cyc(lambda t: [-2 * S(R(deg(t, L))), 6 * S(R(deg(t, L) / 2)), 0], L)},
    "arm_l": {"rotation": cyc(lambda t: [0, 0, -3 * S(R(deg(t, L)))], L)},
    "arm_r": {"rotation": cyc(lambda t: [0, 0, 3 * S(R(deg(t, L)))], L)},
    "loincloth": {"rotation": cyc(lambda t: [1.5 * S(R(deg(t, L))), 0, 0], L)},
}}
L = 1.4   # passos pesados, o tronco balança de um lado para o outro
anims["walk"] = {"loop": True, "animation_length": L, "bones": {
    "hips": {"position": cyc(lambda t: [0, -0.8 * abs(S(R(deg(t, L)))), 0], L),
             "rotation": cyc(lambda t: [0, 5 * S(R(deg(t, L))), 4 * S(R(deg(t, L)))], L)},
    "torso": {"rotation": cyc(lambda t: [3, -4 * S(R(deg(t, L))), -5 * S(R(deg(t, L)))], L)},
    "head": {"rotation": cyc(lambda t: [0, 0, 4 * S(R(deg(t, L)))], L)},
    "leg_l": {"rotation": cyc(lambda t: [26 * S(R(deg(t, L))), 0, 0], L)},
    "leg_r": {"rotation": cyc(lambda t: [-26 * S(R(deg(t, L))), 0, 0], L)},
    "arm_l": {"rotation": cyc(lambda t: [-22 * S(R(deg(t, L))), 0, 0], L)},
    "arm_r": {"rotation": cyc(lambda t: [22 * S(R(deg(t, L))), 0, 0], L)},
    "loincloth": {"rotation": cyc(lambda t: [-6 - 6 * abs(S(R(deg(t, L)))), 0, 0], L)},
    "loincloth_back": {"rotation": cyc(lambda t: [6 + 4 * abs(S(R(deg(t, L)))), 0, 0], L)},
}}
L = 0.9
anims["run"] = {"loop": True, "animation_length": L, "bones": {
    "hips": {"position": cyc(lambda t: [0, -1.2 * abs(S(R(deg(t, L)))), 0], L)},
    "torso": {"rotation": cyc(lambda t: [16, -6 * S(R(deg(t, L))), -6 * S(R(deg(t, L)))], L)},
    "head": {"rotation": cyc(lambda t: [-12, 0, 0], L, samples=2)},
    "leg_l": {"rotation": cyc(lambda t: [40 * S(R(deg(t, L))), 0, 0], L)},
    "leg_r": {"rotation": cyc(lambda t: [-40 * S(R(deg(t, L))), 0, 0], L)},
    "arm_l": {"rotation": cyc(lambda t: [-40 * S(R(deg(t, L))), 0, -6], L)},
    "arm_r": {"rotation": cyc(lambda t: [40 * S(R(deg(t, L))), 0, 6], L)},
    "loincloth": {"rotation": cyc(lambda t: [-25, 0, 0], L, samples=2)},
}}
L = 1.8   # carregando um peso: levanta e baixa com as duas mãos
anims["work"] = {"loop": True, "animation_length": L, "bones": {
    "torso": {"rotation": keys([(0, [30, 0, 0]), (0.7, [-5, 0, 0]), (1.1, [-5, 0, 0]), (1.8, [30, 0, 0])])},
    "hips": {"position": keys([(0, [0, -2, 0]), (0.7, [0, 0, 0]), (1.1, [0, 0, 0]), (1.8, [0, -2, 0])])},
    "leg_l": {"rotation": keys([(0, [-25, 0, 0]), (0.7, [0, 0, 0]), (1.1, [0, 0, 0]), (1.8, [-25, 0, 0])])},
    "leg_r": {"rotation": keys([(0, [-25, 0, 0]), (0.7, [0, 0, 0]), (1.1, [0, 0, 0]), (1.8, [-25, 0, 0])])},
    "arm_l": {"rotation": keys([(0, [-40, 0, 10]), (0.7, [-150, 0, 15]), (1.1, [-150, 0, 15]), (1.8, [-40, 0, 10])])},
    "arm_r": {"rotation": keys([(0, [-40, 0, -10]), (0.7, [-150, 0, -15]), (1.1, [-150, 0, -15]), (1.8, [-40, 0, -10])])},
    "forearm_l": {"rotation": keys([(0, [-20, 0, 0]), (0.7, [-10, 0, 0]), (1.8, [-20, 0, 0])])},
    "forearm_r": {"rotation": keys([(0, [-20, 0, 0]), (0.7, [-10, 0, 0]), (1.8, [-20, 0, 0])])},
    "head": {"rotation": keys([(0, [-15, 0, 0]), (0.7, [10, 0, 0]), (1.8, [-15, 0, 0])])},
}}
L = 4.0   # dorme sentado, cabeça caída, roncando
anims["sleep"] = {"loop": True, "animation_length": L, "bones": {
    "hips": {"position": cyc(lambda t: [0, -9, 0], L, samples=2)},
    "leg_l": {"rotation": cyc(lambda t: [-80, -15, 0], L, samples=2)},
    "leg_r": {"rotation": cyc(lambda t: [-80, 15, 0], L, samples=2)},
    "torso": {"rotation": cyc(lambda t: [22 + 3 * S(R(deg(t, L))), 0, 0], L)},
    "head": {"rotation": cyc(lambda t: [30 + 4 * S(R(deg(t, L))), 0, 8], L)},
    "arm_l": {"rotation": cyc(lambda t: [-20, 0, 10], L, samples=2)},
    "arm_r": {"rotation": cyc(lambda t: [-20, 0, -10], L, samples=2)},
    "loincloth": {"rotation": cyc(lambda t: [-70, 0, 0], L, samples=2)},
}}
L = 1.2
anims["eat"] = {"loop": True, "animation_length": L, "bones": {
    "arm_l": {"rotation": cyc(lambda t: [-45 - 6 * S(R(deg(t, L))), -35, 0], L)},
    "arm_r": {"rotation": cyc(lambda t: [-45 - 6 * S(R(deg(t, L))), 35, 0], L)},
    "forearm_l": {"rotation": cyc(lambda t: [-85, 0, 0], L, samples=2)},
    "forearm_r": {"rotation": cyc(lambda t: [-85, 0, 0], L, samples=2)},
    "head": {"rotation": cyc(lambda t: [4 + 6 * S(R(2 * deg(t, L))), 0, 0], L)},
}}
anims["attack"] = {"loop": False, "animation_length": 0.9, "bones": {
    "torso": {"rotation": keys([(0, [0, 0, 0]), (0.35, [-25, 0, 0]), (0.55, [35, 0, 0]), (0.9, [0, 0, 0])])},
    "arm_l": {"rotation": keys([(0, [0, 0, 0]), (0.35, [-170, 0, 20]), (0.55, [-40, 0, 10]), (0.9, [0, 0, 0])])},
    "arm_r": {"rotation": keys([(0, [0, 0, 0]), (0.35, [-170, 0, -20]), (0.55, [-40, 0, -10]), (0.9, [0, 0, 0])])},
    "hips": {"position": keys([(0, [0, 0, 0]), (0.55, [0, -2, 0]), (0.9, [0, 0, 0])])},
}}
write(f"{OUT}/animations/entity/ogre.animation.json", anim_file(anims))
print("ogre: textura usada", used, "linhas de", m.th)
