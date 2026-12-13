"""Campeão Villager do Aetherfall: modelo, textura e animações originais.

Um cavaleiro do povo Villager, seguindo as imagens de referência do dono (2026-12-13): nariz grande, olhos verdes e
braços cruzados de Villager; capacete de ferro escuro com friso dourado e uma esmeralda na testa, capa vermelha, cota
de malha sobre túnica vermelha, ombreiras escuras com borda dourada, cinto de couro com fivela dourada, joelheiras
douradas e botas escuras. As imagens são só referência de estilo: modelo e pixels são feitos aqui, do zero.

As peças de metal (capacete, crista, ombreiras, manoplas, joelheiras) ficam numa segunda textura em tons de cinza
(villager_champion_armor.png), que o renderer pinta com a cor do material que o Campeão está vestindo: ferro, ouro,
diamante, netherite... Quando ele troca de armadura, os detalhes mudam de cor junto.

Uso: python3 champion.py <pasta de saída>  (gera geo/, textures/ e animations/ em <saída>).
As poses de escalar, manivela e timão (climb, crank, helm) são as do nosso Villager (mesmos nomes de ossos).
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
DARK, SHADOW, LIGHT, HI = SKIN_RAMP[0], SKIN_RAMP[1], SKIN_RAMP[4], SKIN_RAMP[5]
BROW = rgb("#3b2416")
GOLD, GOLD_HI, GOLD_DK = rgb("#d4a62a"), rgb("#f1d16a"), rgb("#8a6514")
EMERALD, EMERALD_HI = rgb("#2fbf62"), rgb("#9ff0c0")
RED, RED_DK = rgb("#9b2323"), rgb("#5e1414")
STEEL_DK = rgb("#3b3843")


def skin_pattern(px, x0, y0, w, h, f, rng):
    ramp_fill(px, x0, y0, w, h, f, rng, SKIN_RAMP[1:5], cell=4, amp=0.6, fine=0.05, light=0.14, ao=0.26)


def mail_pattern(px, x0, y0, w, h, f, rng):
    # cota de malha: anéis em xadrez, claro em cima de cada anel e escuro embaixo
    c = Canvas(px, x0, y0, w, h)
    for y in range(h):
        for x in range(w):
            if (x + (y // 1) % 2) % 2 == 0: c.tint(x, y, 1.18)
            else: c.tint(x, y, 0.72)


def cloth_pattern(px, x0, y0, w, h, f, rng):
    c = Canvas(px, x0, y0, w, h)
    c.strokes(rng, max(1, w * h // 12), 0.86, 1.06, (1, 3))


def plate_pattern(px, x0, y0, w, h, f, rng):
    c = Canvas(px, x0, y0, w, h)
    c.strokes(rng, max(1, w * h // 14), 0.90, 1.12, (1, 2))
    if f in ("north", "south", "east", "west"):
        c.hline(0, w - 1, 0, f=1.25)                   # luz na borda de cima


def leather_pattern(px, x0, y0, w, h, f, rng):
    c = Canvas(px, x0, y0, w, h)
    c.strokes(rng, max(1, w * h // 10), 0.84, 1.10, (1, 3))


def gold_trim(px, x0, y0, w, h, f, rng):
    """Borda dourada embaixo (ombreira, capacete, manopla)."""
    if f in ("north", "south", "east", "west"):
        c = Canvas(px, x0, y0, w, h)
        c.hline(0, w - 1, h - 1, TRIM)
        for x in range(0, w, 3): c.put(x, h - 1, TRIM_HI)


skin = Material(SKIN, noise=0.03, pattern=skin_pattern, light=0.12, ao=0.22)
mail = Material("#8d9096", noise=0.04, pattern=mail_pattern, light=0.18, ao=0.30)
red = Material(RED, noise=0.05, pattern=cloth_pattern, ao=0.25)
cape_m = Material(RED, noise=0.04, pattern=cloth_pattern, light=0.10, ao=0.35)
# Metal em tons de cinza: o renderer multiplica pela cor do material (ferro, ouro, diamante...).
METAL, TRIM, TRIM_HI, TRIM_DK = rgb("#9a9a9a"), rgb("#e6e6e6"), rgb("#ffffff"), rgb("#6e6e6e")
plate = Material(METAL, noise=0.06, pattern=plate_pattern, light=0.30, ao=0.25)
plate_trim = Material(METAL, noise=0.06, pattern=lambda *a: (plate_pattern(*a), gold_trim(*a)), light=0.30, ao=0.25)
gold = Material(TRIM, noise=0.05, light=0.25, ao=0.25)
gem = Material(EMERALD, noise=0.08, light=0.40, ao=0.10)
leather = Material("#4a3020", noise=0.05, pattern=leather_pattern, light=0.14, ao=0.22)
boot = Material("#2e2420", noise=0.05, pattern=leather_pattern, light=0.12, ao=0.25)
brow = Material(BROW, noise=0.10)
trousers = Material("#3a2c26", noise=0.05, pattern=cloth_pattern, ao=0.30)


# ---------------------------------------------------------------- rosto
@painter
def face(c, rng):
    # cabeça 8x10 de frente; linha 0 é o topo (o capacete cobre as linhas 0 a 4).
    c.hline(1, 6, 5, BROW)                             # sobrancelha única, logo abaixo da aba
    for wx, pupil in ((1, 2), (6, 5)):                 # olhos: branco e íris verde
        c.put(wx, 6, rgb("#e8e0cf"))
        c.put(pupil, 6, rgb("#2f8a3e"))
    c.put(1, 7, shade(SKIN, 0.84))
    c.put(6, 7, shade(SKIN, 0.84))
    c.hline(2, 5, 9, rgb("#4a2a1c"))                   # boca firme
    c.line(6, 5, 7, 8, f=0.74)                         # cicatriz


@painter
def head_side(c, rng):
    c.vline(c.w - 2, 6, 9, f=0.84)


@painter
def nose_front(c, rng):
    c.vline(0, 0, c.h - 1, f=0.88)
    c.put(0, c.h - 1, rgb("#5a3527"))
    c.put(c.w - 1, c.h - 1, rgb("#5a3527"))
    c.put(1, 0, shade(SKIN, 1.12))


@painter
def helm_front(c, rng):
    c.hline(0, c.w - 1, c.h - 1, TRIM)                 # friso dourado na aba
    c.hline(0, c.w - 1, c.h - 2, TRIM_DK)
    for x in range(0, c.w, 2): c.put(x, c.h - 1, TRIM_HI)
    for x in (1, c.w - 2):                             # rebites
        c.put(x, 1, rgb("#b9bcc2"))


@painter
def helm_side(c, rng):
    c.hline(0, c.w - 1, c.h - 1, TRIM)
    c.hline(0, c.w - 1, c.h - 2, TRIM_DK)
    c.put(c.w // 2, 2, rgb("#b9bcc2"))


@painter
def crest_front(c, rng):
    for y in range(c.h):                               # tira dourada do topo até a testa
        c.put(0, y, TRIM_HI if y % 3 == 0 else TRIM)


@painter
def cheek_guard(c, rng):
    c.hline(0, c.w - 1, c.h - 1, TRIM)


# ---------------------------------------------------------------- tronco
@painter
def coat_front(c, rng):
    # cota de malha aberta na frente mostrando a túnica vermelha, peitoral escuro em cima
    cx = c.w // 2
    for y in range(c.h):
        for x in (cx - 1, cx):
            c.put(x, y, shade(RED, 0.95 + 0.1 * ((x + y) % 2)))
    c.rect(1, 0, c.w - 2, 3, STEEL_DK)                 # peitoral
    c.hline(1, c.w - 2, 3, GOLD)
    c.put(cx - 1, 1, GOLD_HI)
    c.put(cx, 1, GOLD_HI)


@painter
def coat_back(c, rng):
    c.rect(1, 0, c.w - 2, 3, STEEL_DK)
    c.hline(1, c.w - 2, 3, GOLD)


@painter
def belt_front(c, rng):
    for x in range(1, c.w, 3): c.put(x, 0, rgb("#7a5a3a"))
    bx = c.w // 2 - 1                                  # fivela dourada
    c.rect(bx - 1, 0, bx + 2, c.h - 1, GOLD)
    c.rect(bx, 0, bx + 1, c.h - 1, rgb("#3a2414"))


@painter
def skirt(c, rng):
    for x in range(0, c.w, 3): c.vline(x, 0, c.h - 1, f=0.84)
    c.hline(0, c.w - 1, c.h - 1, f=0.70)


@painter
def tabard_front(c, rng):
    for y in range(c.h):                               # bordas douradas
        c.put(0, y, GOLD)
        c.put(c.w - 1, y, GOLD)
    cx, cy = c.w // 2, 3                               # losango de esmeralda bordado
    for dx, dy in ((0, -1), (-1, 0), (0, 0), (1, 0), (0, 1)):
        c.put(cx + dx, cy + dy, EMERALD_HI if (dx, dy) == (0, 0) else EMERALD)
    c.hline(0, c.w - 1, c.h - 1, GOLD)


@painter
def cape_out(c, rng):
    for x in range(1, c.w, 3): c.vline(x, 0, c.h - 1, f=0.82)   # dobras
    c.hline(0, c.w - 1, 0, GOLD)                       # presilha dourada
    for x in range(c.w):                               # barra gasta
        if rng.random() < 0.4: c.clear(x, c.h - 1)


@painter
def cape_in(c, rng):
    for x in range(c.w):
        for y in range(c.h): c.tint(x, y, 0.72)
    for x in range(c.w):
        if rng.random() < 0.4: c.clear(x, c.h - 1)


@painter
def gauntlet(c, rng):
    c.hline(0, c.w - 1, 0, TRIM)                       # punho dourado
    for x in range(1, c.w, 2): c.put(x, c.h - 1, rgb("#6b6870"))


@painter
def hands_front(c, rng):
    # meio dos braços cruzados: duas manoplas, uma sobre a outra
    c.vline(c.w // 2, 0, c.h - 1, rgb("#1e1c22"))
    c.hline(0, c.w - 1, 0, GOLD)
    for x in (1, 2, c.w - 3, c.w - 2): c.put(x, c.h - 1, rgb("#6b6870"))


@painter
def knee(c, rng):
    c.rect(0, 0, c.w - 1, c.h - 1, TRIM)
    c.hline(0, c.w - 1, 0, TRIM_HI)
    c.put(c.w // 2, c.h // 2, TRIM_DK)


@painter
def boot_front(c, rng):
    c.hline(0, c.w - 1, 0, f=1.25)
    c.hline(0, c.w - 1, c.h - 1, rgb("#161210"))


m = Model("villager_champion", 128, 128, seed=7)
root = m.bone("root", (0, 0, 0))

hips = m.bone("hips", (0, 12, 0), "root")
# Barra da cota de malha até o joelho (primeiro cubo: referência para calças de armadura).
hips.cube((-5, 7, -3.5), (10, 5, 7), mail, decals={f: skirt for f in ("north", "south", "east", "west")})

lc = m.bone("loincloth", (0, 12, -3.6), "hips")
lc.cube((-2.5, 4, -3.7), (5, 9, 0.01), red, faces=("north", "south"), decals={"north": tabard_front, "south": tabard_front})

torso = m.bone("torso", (0, 12, 0), "hips")
torso.cube((-5, 12, -3.5), (10, 13, 7), mail, decals={"north": coat_front, "south": coat_back})
torso.cube((-5.4, 12, -3.9), (10.8, 2, 7.8), leather, decals={"north": belt_front})
torso.cube((-4.5, 24, -4), (9, 2, 8), red)                                       # gola da túnica
for side in (1, -1):                                                             # ombreiras
    ox = 4 if side > 0 else -9
    torso.cube((ox, 21.5, -4.2), (5, 4.5, 8.4), plate_trim)

# Capa: para trás das costas (rotação positiva afasta a barra do corpo).
cape = m.bone("cape", (0, 25, 4.4), "torso", rotation=(8, 0, 0))
cape.cube((-5.5, 5, 4.4), (11, 20, 0.01), cape_m, faces=("north", "south"), decals={"south": cape_out, "north": cape_in})

head = m.bone("head", (0, 25, 0), "torso")
head.cube((-4, 25, -4), (8, 10, 8), skin, decals={"north": face, "east": head_side, "west": head_side})
head.cube((-1, 24, -6), (2, 4, 2), skin, decals={"north": nose_front})            # nariz de Villager
head.cube((-4.5, 30, -4.5), (9, 5.5, 9), plate, decals={"north": helm_front, "east": helm_side, "west": helm_side, "south": helm_side})
head.cube((-0.75, 30.5, -4.8), (1.5, 5.5, 0.5), gold, decals={"north": crest_front})
head.cube((-0.75, 35.5, -4.5), (1.5, 0.6, 9), gold)                              # crista sobre o capacete
head.cube((-0.5, 32, -5.1), (1, 1.5, 0.4), gem)                                   # a esmeralda da Liga, na testa
for side in (1, -1):                                                              # protetores das bochechas
    head.cube((4 if side > 0 else -4.6, 26.5, -4.4), (0.6, 4, 4), plate, decals={f: cheek_guard for f in ("east", "west", "north")})

for side in (1, -1):
    n = "l" if side > 0 else "r"
    a = m.bone("arm_" + n, (6.5 * side, 23, 0), "torso")
    ax = 4 if side > 0 else -9
    a.cube((ax, 17, -2.5), (5, 6, 5), mail)
    f = m.bone("forearm_" + n, (6.5 * side, 17, 0), "arm_" + n)
    f.cube((ax, 12, -2.5), (5, 5, 5), plate, decals={g: gauntlet for g in ("north", "east", "south", "west")})
    f.cube((ax - 0.25, 10.5, -2.75), (5.5, 2, 5.5), leather)

    l = m.bone("leg_" + n, (2.5 * side, 12, 0), "hips")
    lx = 0 if side > 0 else -5
    l.cube((lx, 0, -2.5), (5, 12, 5), trousers)
    l.cube((lx - 0.25, 5, -2.9), (5.5, 3, 1), gold, decals={"north": knee})
    l.cube((lx - 0.25, 0, -2.75), (5.5, 3.5, 5.5), boot, decals={"north": boot_front})

used = m.pack()
img = m.paint()

# Segunda textura: só o metal (o resto transparente), para o renderer tingir com a cor do material vestido.
METALS = (plate, plate_trim, gold)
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
write(f"{OUT}/geo/entity/villager_champion.geo.json", m.geo_json(visible=(3, 3.5, 1.5)))
img.save(f"{OUT}/textures/entity/villager_champion.png")
armor_img.save(f"{OUT}/textures/entity/villager_champion_armor.png")

S, R = math.sin, math.radians


def deg(t, L):
    return 360 * t / L


anims = {}
L = 3.2   # respira fundo, peito estufado, braços afastados do corpo
anims["idle"] = {"loop": True, "animation_length": L, "bones": {
    "torso": {"rotation": cyc(lambda t: [-2 + 2 * S(R(deg(t, L))), 0, 0], L)},
    "head": {"rotation": cyc(lambda t: [1.5 * S(R(deg(t, L))), 8 * S(R(deg(t, L) / 2)), 0], L)},
    "arm_l": {"rotation": cyc(lambda t: [0, 0, -3 - 2 * S(R(deg(t, L)))], L)},
    "arm_r": {"rotation": cyc(lambda t: [0, 0, 3 + 2 * S(R(deg(t, L)))], L)},
    "forearm_l": {"rotation": cyc(lambda t: [-12, 0, 0], L, samples=2)},
    "forearm_r": {"rotation": cyc(lambda t: [-12, 0, 0], L, samples=2)},
    "loincloth": {"rotation": cyc(lambda t: [1.5 * S(R(deg(t, L))), 0, 0], L)},
}}
L = 1.2   # passo firme e pesado, ombros balançando
anims["walk"] = {"loop": True, "animation_length": L, "bones": {
    "hips": {"position": cyc(lambda t: [0, -0.5 * abs(S(R(deg(t, L)))), 0], L),
             "rotation": cyc(lambda t: [0, 6 * S(R(deg(t, L))), 0], L)},
    "torso": {"rotation": cyc(lambda t: [2, -8 * S(R(deg(t, L))), -2 * S(R(deg(t, L)))], L)},
    "leg_l": {"rotation": cyc(lambda t: [30 * S(R(deg(t, L))), 0, 0], L)},
    "leg_r": {"rotation": cyc(lambda t: [-30 * S(R(deg(t, L))), 0, 0], L)},
    "arm_l": {"rotation": cyc(lambda t: [-28 * S(R(deg(t, L))), 0, -4], L)},
    "arm_r": {"rotation": cyc(lambda t: [28 * S(R(deg(t, L))), 0, 4], L)},
    "forearm_l": {"rotation": cyc(lambda t: [-15 - 10 * max(0, -S(R(deg(t, L)))), 0, 0], L)},
    "forearm_r": {"rotation": cyc(lambda t: [-15 - 10 * max(0, S(R(deg(t, L)))), 0, 0], L)},
    "loincloth": {"rotation": cyc(lambda t: [-5 - 6 * abs(S(R(deg(t, L)))), 0, 0], L)},
}}
L = 0.75  # carga: tronco para a frente, braços socando o ar
anims["run"] = {"loop": True, "animation_length": L, "bones": {
    "hips": {"position": cyc(lambda t: [0, -1.0 * abs(S(R(deg(t, L)))), 0], L)},
    "torso": {"rotation": cyc(lambda t: [14, -8 * S(R(deg(t, L))), 0], L)},
    "head": {"rotation": cyc(lambda t: [-12, 0, 0], L, samples=2)},
    "leg_l": {"rotation": cyc(lambda t: [48 * S(R(deg(t, L))), 0, 0], L)},
    "leg_r": {"rotation": cyc(lambda t: [-48 * S(R(deg(t, L))), 0, 0], L)},
    "arm_l": {"rotation": cyc(lambda t: [-50 * S(R(deg(t, L))), 0, -6], L)},
    "arm_r": {"rotation": cyc(lambda t: [50 * S(R(deg(t, L))), 0, 6], L)},
    "forearm_l": {"rotation": cyc(lambda t: [-60, 0, 0], L, samples=2)},
    "forearm_r": {"rotation": cyc(lambda t: [-60, 0, 0], L, samples=2)},
    "loincloth": {"rotation": cyc(lambda t: [-30, 0, 0], L, samples=2)},
}}
L = 1.6   # trabalho pesado: ergue e baixa uma carga com as duas mãos
anims["work"] = {"loop": True, "animation_length": L, "bones": {
    "torso": {"rotation": keys([(0, [28, 0, 0]), (0.6, [-4, 0, 0]), (1.0, [-4, 0, 0]), (1.6, [28, 0, 0])])},
    "hips": {"position": keys([(0, [0, -1.5, 0]), (0.6, [0, 0, 0]), (1.0, [0, 0, 0]), (1.6, [0, -1.5, 0])])},
    "leg_l": {"rotation": keys([(0, [-22, 0, 0]), (0.6, [0, 0, 0]), (1.0, [0, 0, 0]), (1.6, [-22, 0, 0])])},
    "leg_r": {"rotation": keys([(0, [-22, 0, 0]), (0.6, [0, 0, 0]), (1.0, [0, 0, 0]), (1.6, [-22, 0, 0])])},
    "arm_l": {"rotation": keys([(0, [-40, 0, 8]), (0.6, [-150, 0, 12]), (1.0, [-150, 0, 12]), (1.6, [-40, 0, 8])])},
    "arm_r": {"rotation": keys([(0, [-40, 0, -8]), (0.6, [-150, 0, -12]), (1.0, [-150, 0, -12]), (1.6, [-40, 0, -8])])},
    "head": {"rotation": keys([(0, [-12, 0, 0]), (0.6, [8, 0, 0]), (1.6, [-12, 0, 0])])},
}}
L = 4.0   # dorme sentado no chão, braços cruzados, cabeça caída
anims["sleep"] = {"loop": True, "animation_length": L, "bones": {
    "hips": {"position": cyc(lambda t: [0, -9, 0], L, samples=2)},
    "leg_l": {"rotation": cyc(lambda t: [-80, -12, 0], L, samples=2)},
    "leg_r": {"rotation": cyc(lambda t: [-80, 12, 0], L, samples=2)},
    "torso": {"rotation": cyc(lambda t: [12 + 2 * S(R(deg(t, L))), 0, 0], L)},
    "head": {"rotation": cyc(lambda t: [28 + 3 * S(R(deg(t, L))), 0, 6], L)},
    "arm_l": {"rotation": cyc(lambda t: [-40, -20, 0], L, samples=2)},
    "arm_r": {"rotation": cyc(lambda t: [-40, 20, 0], L, samples=2)},
    "forearm_l": {"rotation": cyc(lambda t: [-70, 0, 0], L, samples=2)},
    "forearm_r": {"rotation": cyc(lambda t: [-70, 0, 0], L, samples=2)},
    "loincloth": {"rotation": cyc(lambda t: [-70, 0, 0], L, samples=2)},
}}
L = 1.2
anims["eat"] = {"loop": True, "animation_length": L, "bones": {
    "arm_r": {"rotation": cyc(lambda t: [-50 - 8 * S(R(deg(t, L))), 20, 0], L)},
    "forearm_r": {"rotation": cyc(lambda t: [-80, 0, 0], L, samples=2)},
    "head": {"rotation": cyc(lambda t: [6 + 6 * S(R(2 * deg(t, L))), 0, 0], L)},
}}
# Golpe de machado por cima da cabeça, com o peso do corpo inteiro.
anims["attack"] = {"loop": False, "animation_length": 0.7, "bones": {
    "torso": {"rotation": keys([(0, [0, 0, 0]), (0.25, [-18, 15, 0]), (0.42, [22, -10, 0]), (0.7, [0, 0, 0])])},
    "arm_r": {"rotation": keys([(0, [0, 0, 0]), (0.25, [-175, 0, 15]), (0.42, [-35, 0, -5]), (0.7, [0, 0, 0])])},
    "forearm_r": {"rotation": keys([(0, [0, 0, 0]), (0.25, [-35, 0, 0]), (0.42, [0, 0, 0]), (0.7, [0, 0, 0])])},
    "arm_l": {"rotation": keys([(0, [0, 0, 0]), (0.25, [-30, 0, -15]), (0.42, [20, 0, -10]), (0.7, [0, 0, 0])])},
    "hips": {"position": keys([(0, [0, 0, 0]), (0.42, [0, -1.5, 0]), (0.7, [0, 0, 0])])},
    "leg_r": {"rotation": keys([(0, [0, 0, 0]), (0.42, [-18, 0, 0]), (0.7, [0, 0, 0])])},
    "leg_l": {"rotation": keys([(0, [0, 0, 0]), (0.42, [14, 0, 0]), (0.7, [0, 0, 0])])},
}}
# Escalar, manivela e timão: as mesmas poses do nosso Villager (os ossos têm os mesmos nomes).
with open(VILLAGER_ANIMS) as fp:
    villager = json.load(fp)["animations"]
for name in ("climb", "crank", "helm", "fish"):
    anims[name] = villager[name]
# A capa balança com o passo.
anims["walk"]["bones"]["cape"] = {"rotation": cyc(lambda t: [6 + 5 * abs(S(R(deg(t, 1.2)))), 0, 0], 1.2)}
anims["run"]["bones"]["cape"] = {"rotation": cyc(lambda t: [22 + 6 * abs(S(R(deg(t, 0.75)))), 0, 0], 0.75)}
write(f"{OUT}/animations/entity/villager_champion.animation.json", anim_file(anims))
print("villager_champion: textura usada", used, "linhas de", m.th)
