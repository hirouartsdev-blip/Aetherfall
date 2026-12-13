"""Guarda Villager do Aetherfall: modelo, textura e animações originais.

Segue a imagem de referência do dono (2026-12-13; só estilo, nenhum pixel copiado): Villager com chapéu de ferro de
aba, coifa e cota de malha até o joelho, ombreiras, cinto de couro, tabardo verde da Liga, luvas e botas de couro.

A armadura faz parte do modelo (a armadura comum do Minecraft não encaixa no corpo do Villager: o manto e os braços
ficavam tortos). O metal fica numa segunda textura em tons de cinza (villager_guard_armor.png) que o jogo pinta com a
cor do material vestido: couro, malha, ferro, diamante, netherite. O guarda evolui e a cor muda junto.

Proporções e nomes de ossos iguais aos do nosso Villager, para as mesmas animações servirem.

Uso: python3 guard.py <pasta de saída>
"""
import json
import math
import os
import sys
from geo import *

OUT = sys.argv[1] if len(sys.argv) > 1 else "out"
HERE = os.path.dirname(os.path.abspath(__file__))
VILLAGER_ANIMS = os.path.join(HERE, "..", "lwe-neoforge", "src", "main", "resources", "assets", "livingworld",
                              "animations", "entity", "villager.animation.json")

SKIN_RAMP = [rgb(c) for c in ("#5e3d2b", "#7d533b", "#9a6a4c", "#b07d5c", "#c4936f", "#d6a983")]
SKIN = SKIN_RAMP[3]
BROW = rgb("#3b2416")
GREEN, EMERALD, EMERALD_HI = rgb("#3f6b2a"), rgb("#2fbf62"), rgb("#9ff0c0")
GOLD = rgb("#c9a640")
METAL, TRIM, TRIM_HI = rgb("#9a9a9a"), rgb("#e6e6e6"), rgb("#ffffff")


def skin_pattern(px, x0, y0, w, h, f, rng):
    ramp_fill(px, x0, y0, w, h, f, rng, SKIN_RAMP[1:5], cell=4, amp=0.6, fine=0.05, light=0.14, ao=0.26)


def mail_pattern(px, x0, y0, w, h, f, rng):
    c = Canvas(px, x0, y0, w, h)
    for y in range(h):
        for x in range(w):
            c.tint(x, y, 1.18 if (x + y) % 2 == 0 else 0.72)


def plate_pattern(px, x0, y0, w, h, f, rng):
    c = Canvas(px, x0, y0, w, h)
    c.strokes(rng, max(1, w * h // 14), 0.90, 1.12, (1, 2))
    if f in ("north", "south", "east", "west"):
        c.hline(0, w - 1, 0, f=1.25)
        c.hline(0, w - 1, h - 1, TRIM)


def cloth_pattern(px, x0, y0, w, h, f, rng):
    Canvas(px, x0, y0, w, h).strokes(rng, max(1, w * h // 12), 0.86, 1.06, (1, 3))


skin = Material(SKIN, noise=0.03, pattern=skin_pattern, light=0.12, ao=0.22)
mail = Material(METAL, noise=0.04, pattern=mail_pattern, light=0.18, ao=0.30)
plate = Material(METAL, noise=0.06, pattern=plate_pattern, light=0.30, ao=0.25)
leather = Material("#5a3a22", noise=0.05, pattern=cloth_pattern, light=0.14, ao=0.22)
boot = Material("#3d2717", noise=0.05, pattern=cloth_pattern, light=0.12, ao=0.25)
trousers = Material("#4a3424", noise=0.05, pattern=cloth_pattern, ao=0.30)
tabard = Material(GREEN, noise=0.05, pattern=cloth_pattern, ao=0.20)
tunic = Material("#6b4a2e", noise=0.05, pattern=cloth_pattern, ao=0.25)
brow = Material(BROW, noise=0.10)


@painter
def face(c, rng):
    # cabeça 8x10; o chapéu cobre as linhas 0 a 4
    c.hline(1, 6, 5, BROW)
    for wx, pupil in ((1, 2), (6, 5)):
        c.put(wx, 6, rgb("#e8e0cf"))
        c.put(pupil, 6, rgb("#2f8a3e"))
    c.hline(2, 5, 9, rgb("#4a2a1c"))


@painter
def nose_front(c, rng):
    c.vline(0, 0, c.h - 1, f=0.88)
    c.put(0, c.h - 1, rgb("#5a3527"))
    c.put(c.w - 1, c.h - 1, rgb("#5a3527"))


@painter
def hat_front(c, rng):
    c.hline(0, c.w - 1, c.h - 1, TRIM)
    for x in (1, c.w - 2): c.put(x, 1, TRIM_HI)
    c.vline(c.w // 2, 0, c.h - 2, TRIM)          # friso do meio


@painter
def tabard_front(c, rng):
    for y in range(c.h):
        c.put(0, y, GOLD)
        c.put(c.w - 1, y, GOLD)
    cx, cy = c.w // 2, 3
    for dx, dy in ((0, -1), (-1, 0), (0, 0), (1, 0), (0, 1)):
        if 0 <= cx + dx < c.w: c.put(cx + dx, cy + dy, EMERALD_HI if (dx, dy) == (0, 0) else EMERALD)
    for x in range(c.w):
        for y in range(c.h - rng.randrange(1, 3), c.h): c.clear(x, y)


@painter
def belt_front(c, rng):
    bx = c.w // 2 - 1
    c.rect(bx - 1, 0, bx + 2, c.h - 1, rgb("#8c9096"))
    c.rect(bx, 0, bx + 1, c.h - 1, rgb("#3a2414"))


@painter
def boot_front(c, rng):
    c.hline(0, c.w - 1, 0, f=1.25)
    c.hline(0, c.w - 1, c.h - 1, rgb("#1e140c"))


m = Model("villager_guard", 128, 64, seed=11)
root = m.bone("root", (0, 0, 0))
hips = m.bone("hips", (0, 12, 0), "root")
hips.cube((-4.5, 5, -3.5), (9, 7, 7), mail)                                         # barra da cota até o joelho
lc = m.bone("loincloth", (0, 12, -3.6), "hips")
lc.cube((-2.5, 3, -3.65), (5, 9, 0.01), tabard, faces=("north", "south"), decals={"north": tabard_front, "south": tabard_front})

torso = m.bone("torso", (0, 12, 0), "hips")
torso.cube((-4, 12, -3), (8, 12, 6), mail)
torso.cube((-4.3, 12, -3.3), (8.6, 1.6, 6.6), leather, decals={"north": belt_front})
torso.cube((-3, 23, -3.2), (6, 1.5, 6.4), tunic)                                     # gola da túnica

head = m.bone("head", (0, 24, 0), "torso")
head.cube((-4, 24, -4), (8, 10, 8), skin, decals={"north": face})
head.cube((-1, 23, -6), (2, 4, 2), skin, decals={"north": nose_front})               # nariz de Villager
head.cube((-4.5, 29, -4.5), (9, 5.5, 9), plate, decals={"north": hat_front})         # chapéu de ferro
head.cube((-5.75, 29, -5.75), (11.5, 0.8, 11.5), plate)                              # aba
head.cube((-4.6, 24.5, -4.6), (9.2, 4.6, 9.2), mail, faces=("east", "west", "south"))  # coifa (rosto aberto)

for side in (1, -1):
    n = "l" if side > 0 else "r"
    a = m.bone("arm_" + n, (6 * side, 22, 0), "torso")
    ax = 4 if side > 0 else -8
    a.cube((ax, 14, -2), (4, 8, 4), mail)
    a.cube((ax - 0.5, 19.5, -2.5), (5, 3.5, 5), plate)                                # ombreira
    f = m.bone("forearm_" + n, (6 * side, 16, 0), "arm_" + n)
    f.cube((ax, 10, -2), (4, 4, 4), leather)                                         # luva
    l = m.bone("leg_" + n, (2 * side, 12, 0), "hips")
    lx = 0 if side > 0 else -4
    l.cube((lx, 0, -2), (4, 12, 4), trousers)
    l.cube((lx - 0.2, 0, -2.2), (4.4, 4, 4.4), boot, decals={"north": boot_front})

used = m.pack()
img = m.paint()
METALS = (mail, plate)
CLEAR = Material((0, 0, 0), clear=True)
saved = []
for b in m.bones:
    for c in b.cubes:
        saved.append((c, c.material, c.decals))
        if c.material not in METALS:
            c.material, c.decals = CLEAR, {}
armor_img = m.paint()
for c, mat, dec in saved:
    c.material, c.decals = mat, dec

for d in ("geo", "animations", "textures"):
    os.makedirs(f"{OUT}/{d}/entity", exist_ok=True)
write(f"{OUT}/geo/entity/villager_guard.geo.json", m.geo_json(visible=(3, 3, 1.5)))
img.save(f"{OUT}/textures/entity/villager_guard.png")
armor_img.save(f"{OUT}/textures/entity/villager_guard_armor.png")
# Animações: as mesmas do nosso Villager (mesmos ossos).
with open(VILLAGER_ANIMS) as fp:
    anims = json.load(fp)["animations"]
write(f"{OUT}/animations/entity/villager_guard.animation.json", anim_file(anims))
print("villager_guard: textura usada", used, "linhas de", m.th)
