"""Guarda Villager e Campeão Villager: modelos que vestem as texturas do próprio jogo.

Pedido do dono (2026-12-13): armadura "com cara de Minecraft", seguindo as imagens de referência e o pacote de
texturas que ele usa (Whimscape); "não altera o rosto dos villagers [...] a única coisa que você pode alterar é o
braço e as roupas".

Como funciona: a textura destes modelos é montada dentro do jogo (VillagerArmorAtlas.java), numa folha de 128x128:

    (0, 0)   textura do Villager do jogo (rosto, nariz, braços, manto, pernas)   64x64
    (64, 0)  camada 1 da armadura vestida (capacete, peito, braços, botas)        64x32
    (64, 32) camada 2 da armadura vestida (calça)                                 64x32
    (0, 64)  enfeites nossos (capa, tabardo, cinto, esmeralda): <nome>_extra.png 128x64

As três primeiras vêm do pacote de texturas ativo (Whimscape, se estiver ligado; senão as do Minecraft): nada delas é
copiado para o mod. Este script só gera a forma (geo), as animações e a parte dos enfeites.

Uso: python3 armored_villagers.py <pasta de saída>
"""
import json
import math
import os
import sys
from geo import *

OUT = sys.argv[1] if len(sys.argv) > 1 else "out"
HERE = os.path.dirname(os.path.abspath(__file__))
ANIMS = os.path.join(HERE, "..", "lwe-neoforge", "src", "main", "resources", "assets", "livingworld", "animations", "entity")

L1 = (64, 0)    # camada 1 da armadura na folha montada
L2 = (64, 32)   # camada 2


def vil(u, v, w, h, d, rows=None):
    """Caixa da textura do Villager do jogo."""
    return box_faces(u, v, w, h, d, rows)


def arm1(u, v, w, h, d, rows=None):
    return box_faces(L1[0] + u, L1[1] + v, w, h, d, rows)


def arm2(u, v, w, h, d, rows=None):
    return box_faces(L2[0] + u, L2[1] + v, w, h, d, rows)


SKIN_FIXED = Material((0, 0, 0))   # material de mentira para peças de UV fixo (não são pintadas aqui)

RED, RED_DK = rgb("#9b2323"), rgb("#5e1414")
GREEN = rgb("#3f6b2a")
GOLD, GOLD_HI, GOLD_DK = rgb("#d4a62a"), rgb("#f1d16a"), rgb("#8a6514")
EMERALD, EMERALD_HI = rgb("#2fbf62"), rgb("#9ff0c0")


def cloth_pattern(px, x0, y0, w, h, f, rng):
    Canvas(px, x0, y0, w, h).strokes(rng, max(1, w * h // 12), 0.86, 1.06, (1, 3))


red = Material(RED, noise=0.05, pattern=cloth_pattern, light=0.10, ao=0.30)
green = Material(GREEN, noise=0.05, pattern=cloth_pattern, ao=0.20)
leather = Material("#5a3a22", noise=0.05, pattern=cloth_pattern, light=0.14, ao=0.22)
gold = Material(GOLD, noise=0.06, light=0.35, ao=0.25)
gem = Material(EMERALD, noise=0.08, light=0.40, ao=0.10)


@painter
def emblem_tabard(c, rng):
    for y in range(c.h):
        c.put(0, y, GOLD)
        c.put(c.w - 1, y, GOLD)
    cx, cy = c.w // 2, 3
    for dx, dy in ((0, -1), (-1, 0), (0, 0), (1, 0), (0, 1)):
        if 0 <= cx + dx < c.w: c.put(cx + dx, cy + dy, EMERALD_HI if (dx, dy) == (0, 0) else EMERALD)
    for x in range(c.w):
        for y in range(c.h - rng.randrange(1, 3), c.h): c.clear(x, y)


@painter
def cape_out(c, rng):
    for x in range(1, c.w, 3): c.vline(x, 0, c.h - 1, f=0.82)
    c.hline(0, c.w - 1, 0, GOLD)
    for x in range(c.w):
        if rng.random() < 0.4: c.clear(x, c.h - 1)


@painter
def cape_in(c, rng):
    for x in range(c.w):
        for y in range(c.h): c.tint(x, y, 0.72)


@painter
def belt_front(c, rng):
    bx = c.w // 2 - 1
    c.rect(bx - 1, 0, bx + 2, c.h - 1, GOLD)
    c.rect(bx, 0, bx + 1, c.h - 1, rgb("#3a2414"))


def villager_body(m, wide):
    """Corpo de Villager com a armadura do jogo por cima. {@code wide} = Campeão (ombros e braços mais largos)."""
    s = 1.25 if wide else 1.0
    bw, bd = (10, 7) if wide else (8, 6)           # largura e profundidade do tronco
    aw = 5 if wide else 4                          # grossura do braço
    root = m.bone("root", (0, 0, 0))
    hips = m.bone("hips", (0, 12, 0), "root")
    # Saiote de armadura (a calça do jogo esticada em duas abas), por cima do manto.
    for side in (-1, 1):
        x0 = -bw / 2 - 1 if side < 0 else 0
        hips.cube((x0, 4.5, -bd / 2 - 1), (bw / 2 + 1, 7.5, bd + 2), SKIN_FIXED, fixed=arm2(0, 16, 4, 12, 4))
    lc = m.bone("loincloth", (0, 12, -bd / 2 - 1.1), "hips")
    lc.cube((-2.5, 3, -bd / 2 - 1.15), (5, 9, 0.01), red if wide else green, faces=("north", "south"),
            decals={"north": emblem_tabard, "south": emblem_tabard})

    torso = m.bone("torso", (0, 12, 0), "hips")
    torso.cube((-bw / 2, 12, -bd / 2), (bw, 12, bd), SKIN_FIXED, fixed=vil(16, 20, 8, 12, 6))          # corpo
    torso.cube((-bw / 2, 4, -bd / 2), (bw, 20, bd), SKIN_FIXED, inflate=0.5, fixed=vil(0, 38, 8, 20, 6))  # manto
    torso.cube((-bw / 2 - 1, 11.5, -bd / 2 - 1), (bw + 2, 13.5, bd + 2), SKIN_FIXED, fixed=arm1(16, 16, 8, 12, 4))  # peitoral
    torso.cube((-bw / 2 - 1.2, 12, -bd / 2 - 1.2), (bw + 2.4, 1.6, bd + 2.4), leather, decals={"north": belt_front})

    head = m.bone("head", (0, 24, 0), "torso")
    head.cube((-4, 24, -4), (8, 10, 8), SKIN_FIXED, fixed=vil(0, 0, 8, 10, 8))                        # rosto do Villager
    head.cube((-1, 23, -6), (2, 4, 2), SKIN_FIXED, fixed=vil(24, 0, 2, 4, 2))                          # nariz
    head.cube((-5, 25, -5), (10, 10, 10), SKIN_FIXED, fixed=arm1(0, 0, 8, 8, 8))                       # capacete

    for side in (1, -1):
        n = "l" if side > 0 else "r"
        px = (bw / 2 + aw / 2) * side
        a = m.bone("arm_" + n, (px, 22, 0), "torso")
        ax = bw / 2 if side > 0 else -bw / 2 - aw
        a.cube((ax, 14, -aw / 2), (aw, 8, aw), SKIN_FIXED, fixed=vil(44, 22, 4, 8, 4))
        a.cube((ax - 0.5, 13.5, -aw / 2 - 0.5), (aw + 1, 9.5, aw + 1), SKIN_FIXED, fixed=arm1(40, 16, 4, 12, 4, rows=(0, 8)))
        f = m.bone("forearm_" + n, (px, 14, 0), "arm_" + n)
        f.cube((ax, 10, -aw / 2), (aw, 4, aw), SKIN_FIXED, fixed=vil(40, 38, 4, 4, 4))
        f.cube((ax - 0.5, 9.5, -aw / 2 - 0.5), (aw + 1, 5, aw + 1), SKIN_FIXED, fixed=arm1(40, 16, 4, 12, 4, rows=(8, 12)))
        l = m.bone("leg_" + n, (2 * side * s, 12, 0), "hips")
        lx = 0 if side > 0 else -4 * s
        l.cube((lx, 0, -2), (4 * s, 12, 4), SKIN_FIXED, fixed=vil(0, 22, 4, 12, 4))
        l.cube((lx - 0.5, -0.5, -2.5), (4 * s + 1, 13, 5), SKIN_FIXED, fixed=arm1(0, 16, 4, 12, 4))   # bota
    return torso, head


def save(m, name, extra_bones=None):
    m.pack(region=(0, 64, 128, 64))
    img = m.paint()
    for d in ("geo", "textures"):
        os.makedirs(f"{OUT}/{d}/entity", exist_ok=True)
    write(f"{OUT}/geo/entity/{name}.geo.json", m.geo_json(visible=(3, 3.5, 1.5)))
    img.crop((0, 64, 128, 128)).save(f"{OUT}/textures/entity/{name}_extra.png")


# ---------------------------------------------------------------- guarda
g = Model("villager_guard", 128, 128, seed=11)
villager_body(g, wide=False)
save(g, "villager_guard")

# ---------------------------------------------------------------- Campeão
c = Model("villager_champion", 128, 128, seed=7)
torso, head = villager_body(c, wide=True)
cape = c.bone("cape", (0, 24.5, 4.7), "torso", rotation=(8, 0, 0))
cape.cube((-5.5, 5, 4.7), (11, 19.5, 0.01), red, faces=("north", "south"), decals={"south": cape_out, "north": cape_in})
head.cube((-0.75, 34.5, -5.6), (1.5, 1.5, 11.2), gold)                                # crista dourada
head.cube((-0.75, 29, -5.4), (1.5, 6, 0.5), gold)                                     # tira da testa
head.cube((-0.5, 31, -5.7), (1, 1.6, 0.4), gem)                                       # esmeralda da Liga
save(c, "villager_champion")

# Animações: as do Villager para o guarda; as do Campeão continuam as dele (mesmos ossos, mais a capa).
with open(os.path.join(ANIMS, "villager.animation.json")) as fp:
    anims = json.load(fp)["animations"]
os.makedirs(f"{OUT}/animations/entity", exist_ok=True)
write(f"{OUT}/animations/entity/villager_guard.animation.json", anim_file(anims))
print("ok")
