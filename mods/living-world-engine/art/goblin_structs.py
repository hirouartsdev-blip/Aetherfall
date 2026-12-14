"""Gera estruturas originais dos Goblins e Ogros (Living World). Uso: python3 goblin_structs.py <pasta_saida>"""
import sys, os, nbtlib
from nbtlib import Compound, List, Int, String
OUT = sys.argv[1]

class S:
    def __init__(s, w, h, d): s.size = (w, h, d); s.b = {}
    def set(s, x, y, z, st):
        if 0 <= x < s.size[0] and 0 <= y < s.size[1] and 0 <= z < s.size[2]: s.b[(x, y, z)] = st
    def box(s, x0, y0, z0, x1, y1, z1, st, hollow=False):
        for x in range(x0, x1 + 1):
            for y in range(y0, y1 + 1):
                for z in range(z0, z1 + 1):
                    if hollow and x0 < x < x1 and z0 < z < z1: continue
                    s.set(x, y, z, st)
    def air(s, x0, y0, z0, x1, y1, z1): s.box(x0, y0, z0, x1, y1, z1, 'minecraft:air')
    def save(s, name):
        pal, idx, blocks = [], {}, []
        for x in range(s.size[0]):
            for y in range(s.size[1]):
                for z in range(s.size[2]):
                    st = s.b.get((x, y, z))
                    if st is None: continue
                    if st not in idx:
                        idx[st] = len(pal)
                        n, _, props = st.partition('[')
                        c = Compound({'Name': String(n)})
                        if props:
                            c['Properties'] = Compound({k: String(v) for k, v in (p.split('=') for p in props.rstrip(']').split(','))})
                        pal.append(c)
                    blocks.append(Compound({'pos': List[Int]([Int(x), Int(y), Int(z)]), 'state': Int(idx[st])}))
        f = nbtlib.File(Compound({'DataVersion': Int(3955), 'size': List[Int]([Int(v) for v in s.size]),
                                  'palette': List[Compound](pal), 'blocks': List[Compound](blocks), 'entities': List[Compound]([])}),
                        gzipped=True)
        f.save(os.path.join(OUT, name + '.nbt'))
        print(name, s.size, len(blocks), 'blocos')

def roof(s, x0, x1, z0, z1, y, mat, axis='x'):
    """Telhado de duas águas de escadas, ao longo do eixo dado."""
    if axis == 'x':
        lo, hi = z0, z1; k = 0
        while lo <= hi:
            for x in range(x0, x1 + 1):
                if lo == hi: s.set(x, y + k, lo, mat + '_slab[type=bottom]')
                else:
                    s.set(x, y + k, lo, mat + '_stairs[facing=south]'); s.set(x, y + k, hi, mat + '_stairs[facing=north]')
            lo += 1; hi -= 1; k += 1
    else:
        lo, hi = x0, x1; k = 0
        while lo <= hi:
            for z in range(z0, z1 + 1):
                if lo == hi: s.set(lo, y + k, z, mat + '_slab[type=bottom]')
                else:
                    s.set(lo, y + k, z, mat + '_stairs[facing=east]'); s.set(hi, y + k, z, mat + '_stairs[facing=west]')
            lo += 1; hi -= 1; k += 1

def gable(s, ends, lo, hi, y, mat, axis='x'):
    """Fecha as pontas do telhado (o triângulo embaixo das escadas), nas linhas de parede dadas."""
    k = 0
    while lo + 1 <= hi - 1:
        for e in ends:
            for t in range(lo + 1, hi):
                if axis == 'x': s.set(e, y + k, t, mat)
                else: s.set(t, y + k, e, mat)
        lo += 1; hi -= 1; k += 1

# 1) Cabana goblin: pequena, torta, telhado de palha (feno) e beiral de abeto, 2 camas
s = S(7, 7, 7)
s.box(0, 0, 0, 6, 0, 6, 'minecraft:coarse_dirt')
s.box(1, 0, 1, 5, 0, 5, 'minecraft:spruce_planks')
for x, z in [(1, 1), (5, 1), (1, 5), (5, 5)]: s.box(x, 1, z, x, 3, z, 'minecraft:stripped_spruce_log[axis=y]')
s.box(1, 1, 1, 5, 3, 5, 'minecraft:cobblestone', hollow=True)
for x, z in [(1, 1), (5, 1), (1, 5), (5, 5)]: s.box(x, 1, z, x, 3, z, 'minecraft:stripped_spruce_log[axis=y]')
s.box(2, 3, 1, 4, 3, 1, 'minecraft:spruce_planks'); s.box(2, 3, 5, 4, 3, 5, 'minecraft:spruce_planks')
s.air(2, 1, 2, 4, 3, 4)
s.set(3, 1, 1, 'minecraft:spruce_door[facing=north,half=lower,hinge=left,open=false]'); s.set(3, 2, 1, 'minecraft:spruce_door[facing=north,half=upper,hinge=left,open=false]')
s.set(1, 2, 3, 'minecraft:spruce_trapdoor[facing=west,half=bottom,open=true]'); s.set(5, 2, 3, 'minecraft:spruce_trapdoor[facing=east,half=bottom,open=true]')
s.set(2, 1, 4, 'minecraft:white_bed[facing=west,part=head]'); s.set(3, 1, 4, 'minecraft:white_bed[facing=west,part=foot]')
s.set(4, 1, 2, 'minecraft:barrel[facing=up]'); s.set(4, 1, 4, 'minecraft:crafting_table')
s.box(0, 4, 0, 6, 4, 6, 'minecraft:spruce_slab[type=bottom]')
s.box(1, 4, 1, 5, 4, 5, 'minecraft:hay_block[axis=y]')
s.box(2, 5, 2, 4, 5, 4, 'minecraft:hay_block[axis=y]')
s.set(3, 6, 3, 'minecraft:spruce_fence')
s.set(3, 3, 3, 'minecraft:lantern[hanging=true]')
s.set(0, 1, 2, 'minecraft:composter[level=0]')
s.save('goblin_hut')

# 2) Oficina goblin: galpão aberto com bancada, forja e barris
s = S(9, 8, 7)
s.box(0, 0, 0, 8, 0, 6, 'minecraft:cobblestone')
for x in (0, 4, 8):
    for z in (0, 6): s.box(x, 1, z, x, 3, z, 'minecraft:spruce_log[axis=y]')
s.box(0, 4, 0, 8, 4, 0, 'minecraft:stripped_spruce_log[axis=x]'); s.box(0, 4, 6, 8, 4, 6, 'minecraft:stripped_spruce_log[axis=x]')
s.box(0, 1, 6, 8, 2, 6, 'minecraft:spruce_planks')
for x in (0, 4, 8): s.box(x, 1, 6, x, 3, 6, 'minecraft:spruce_log[axis=y]')
roof(s, -1, 9, 0, 6, 4, 'minecraft:spruce')
gable(s, (0, 8), 0, 6, 4, 'minecraft:spruce_planks')
s.set(1, 1, 5, 'minecraft:smithing_table'); s.set(2, 1, 5, 'minecraft:blast_furnace[facing=north,lit=false]'); s.set(3, 1, 5, 'minecraft:anvil[facing=east]')
s.set(5, 1, 5, 'minecraft:grindstone[face=floor,facing=north]'); s.set(6, 1, 5, 'minecraft:crafting_table'); s.set(7, 1, 5, 'minecraft:stonecutter[facing=north]')
s.set(7, 1, 1, 'minecraft:barrel[facing=up]'); s.set(7, 2, 1, 'minecraft:barrel[facing=up]'); s.set(6, 1, 1, 'minecraft:barrel[facing=up]')
s.set(1, 1, 1, 'minecraft:chest[facing=south,type=single]')
s.set(2, 3, 3, 'minecraft:chain[axis=y]'); s.set(2, 2, 3, 'minecraft:lantern[hanging=true]')
s.set(6, 3, 3, 'minecraft:chain[axis=y]'); s.set(6, 2, 3, 'minecraft:lantern[hanging=true]')
s.save('goblin_workshop')

# 3) Torre de vigia goblin: palafita alta com plataforma e cerca
s = S(5, 12, 5)
for x, z in [(0, 0), (4, 0), (0, 4), (4, 4)]: s.box(x, 0, z, x, 8, z, 'minecraft:spruce_log[axis=y]')
for y in (3, 6):
    s.box(0, y, 1, 0, y, 3, 'minecraft:spruce_fence'); s.box(4, y, 1, 4, y, 3, 'minecraft:spruce_fence')
s.box(0, 9, 0, 4, 9, 4, 'minecraft:spruce_planks')
s.set(2, 9, 2, 'minecraft:spruce_trapdoor[facing=north,half=top,open=false]')
for y in range(0, 9): s.set(2, y, 3, 'minecraft:ladder[facing=north]')
s.box(2, 0, 4, 2, 8, 4, 'minecraft:spruce_planks')
for x in range(5):
    s.set(x, 10, 0, 'minecraft:spruce_fence'); s.set(x, 10, 4, 'minecraft:spruce_fence')
for z in range(1, 4):
    s.set(0, 10, z, 'minecraft:spruce_fence'); s.set(4, 10, z, 'minecraft:spruce_fence')
s.set(0, 11, 0, 'minecraft:lantern[hanging=false]'); s.set(4, 11, 4, 'minecraft:lantern[hanging=false]')
s.set(2, 10, 2, 'minecraft:barrel[facing=up]')
s.save('goblin_lookout')

# 4) Depósito goblin: barracão de pedra e abeto cheio de baús e barris
s = S(7, 8, 9)
s.box(0, 0, 0, 6, 0, 8, 'minecraft:cobblestone')
s.box(0, 1, 0, 6, 3, 8, 'minecraft:spruce_planks', hollow=True)
for x, z in [(0, 0), (6, 0), (0, 8), (6, 8), (0, 4), (6, 4)]: s.box(x, 1, z, x, 3, z, 'minecraft:spruce_log[axis=y]')
s.air(1, 1, 1, 5, 3, 7)
s.air(3, 1, 0, 3, 2, 0)
s.set(3, 1, 0, 'minecraft:spruce_door[facing=north,half=lower,hinge=left,open=false]'); s.set(3, 2, 0, 'minecraft:spruce_door[facing=north,half=upper,hinge=left,open=false]')
for z in (2, 4, 6):
    s.set(1, 1, z, 'minecraft:chest[facing=east,type=single]'); s.set(5, 1, z, 'minecraft:chest[facing=west,type=single]')
    s.set(1, 2, z, 'minecraft:barrel[facing=up]'); s.set(5, 2, z, 'minecraft:barrel[facing=up]')
s.set(3, 1, 7, 'minecraft:hay_block[axis=y]'); s.set(2, 1, 7, 'minecraft:hay_block[axis=y]')
s.set(3, 3, 4, 'minecraft:lantern[hanging=true]')
roof(s, 0, 6, -1, 9, 4, 'minecraft:spruce', axis='z')
gable(s, (0, 8), 0, 6, 4, 'minecraft:spruce_planks', axis='z')
s.save('goblin_storehouse')

# 5) Casa comprida dos Ogros: grande, troncos grossos, base de pedra, 3 camas e fogueira
s = S(13, 11, 9)
s.box(0, 0, 0, 12, 0, 8, 'minecraft:cobblestone')
s.box(0, 1, 0, 12, 1, 8, 'minecraft:cobblestone_wall', hollow=True)
s.box(0, 2, 0, 12, 4, 8, 'minecraft:spruce_log[axis=y]', hollow=True)
s.air(1, 1, 1, 11, 4, 7)
s.box(1, 0, 1, 11, 0, 7, 'minecraft:coarse_dirt')
for x in (2, 10): s.set(x, 3, 0, 'minecraft:air')
for x in (3, 6, 9): s.set(x, 3, 8, 'minecraft:air')
s.air(5, 1, 0, 7, 3, 0)
# Porta dupla e vão de 3 de altura: o Ogro tem 1,3 de largura e 2,7 de altura.
s.air(4, 1, 0, 8, 3, 0)
s.set(5, 1, 0, 'minecraft:spruce_door[facing=north,half=lower,hinge=left,open=false]'); s.set(5, 2, 0, 'minecraft:spruce_door[facing=north,half=upper,hinge=left,open=false]'); s.set(6, 1, 0, 'minecraft:spruce_door[facing=north,half=lower,hinge=right,open=false]'); s.set(6, 2, 0, 'minecraft:spruce_door[facing=north,half=upper,hinge=right,open=false]')
s.box(4, 1, 0, 4, 3, 0, 'minecraft:stripped_spruce_log[axis=y]'); s.box(7, 1, 0, 7, 3, 0, 'minecraft:stripped_spruce_log[axis=y]')
for x in (2, 6, 10):
    s.set(x, 1, 7, 'minecraft:white_bed[facing=north,part=head]'); s.set(x, 1, 6, 'minecraft:white_bed[facing=north,part=foot]')
s.set(6, 1, 4, 'minecraft:campfire[facing=north,lit=true]')
s.set(1, 1, 1, 'minecraft:barrel[facing=up]'); s.set(11, 1, 1, 'minecraft:chest[facing=south,type=single]'); s.set(1, 1, 3, 'minecraft:smoker[facing=east,lit=false]')
s.set(11, 1, 3, 'minecraft:hay_block[axis=y]'); s.set(11, 2, 3, 'minecraft:hay_block[axis=y]')
roof(s, 0, 12, 0, 8, 5, 'minecraft:dark_oak')
gable(s, (0, 12), 0, 8, 5, 'minecraft:stripped_spruce_log[axis=y]')

s.save('ogre_longhouse')

# ---------------------------------------------------------------------------------------------
# Tendas de osso e couro (pedido do dono, 2026-12-13): cobertura de lã marrom (o "couro") com faixas
# verdes, varas de abeto e ossos (bloco de osso) nas pontas e na entrada, como presas.

HIDE, STRIPE, BONE = 'minecraft:brown_wool', 'minecraft:green_wool', 'minecraft:bone_block[axis=y]'

def cone(s, cx, cz, top):
    """Tenda cônica (como uma oca): base redonda de 2 de altura, depois anéis que fecham até a ponta."""
    rings = [(3, 1, 2, True), (2, 3, 2, False), (1, 5, 2, False)]
    for rr, y0, h, round_ in rings:
        for yy in range(y0, y0 + h):
            for x in range(cx - rr, cx + rr + 1):
                for z in range(cz - rr, cz + rr + 1):
                    if max(abs(x - cx), abs(z - cz)) != rr: continue
                    if round_ and abs(x - cx) == rr and abs(z - cz) == rr: continue
                    s.set(x, yy, z, STRIPE if yy == 2 and (x + z) % 3 == 0 else HIDE)
    s.set(cx, 7, cz, HIDE)
    # Feixe de varas saindo da ponta.
    for dx, dz in [(0, 0), (1, 0), (0, 1), (-1, 0), (0, -1)]:
        for yy in range(8 if (dx, dz) != (0, 0) else 8, top + (1 if (dx, dz) == (0, 0) else 0)):
            s.set(cx + dx, yy, cz + dz, 'minecraft:spruce_fence')

# 6) Tenda goblin: pequena, cônica, 2 camas
s = S(9, 11, 9)
s.box(0, 0, 0, 8, 0, 8, 'minecraft:coarse_dirt')
s.box(2, 0, 2, 6, 0, 6, 'minecraft:packed_mud')
cone(s, 4, 4, 10)
s.air(2, 1, 2, 6, 2, 6); s.air(3, 3, 3, 5, 4, 5); s.air(4, 5, 4, 4, 6, 4)
for x, z in [(1, 1), (7, 1), (1, 7), (7, 7)]: s.set(x, 1, z, 'minecraft:spruce_fence'); s.set(x, 2, z, 'minecraft:spruce_fence')
s.set(4, 1, 1, 'minecraft:spruce_door[facing=north,half=lower,hinge=left,open=false]'); s.set(4, 2, 1, 'minecraft:spruce_door[facing=north,half=upper,hinge=left,open=false]')
# Presas de osso dos dois lados da entrada.
s.set(3, 1, 0, BONE); s.set(5, 1, 0, BONE); s.set(3, 2, 0, BONE); s.set(5, 2, 0, BONE)
s.set(3, 3, 0, 'minecraft:bone_block[axis=z]'); s.set(5, 3, 0, 'minecraft:bone_block[axis=z]')
s.set(2, 1, 5, 'minecraft:brown_bed[facing=north,part=head]'); s.set(2, 1, 4, 'minecraft:brown_bed[facing=north,part=foot]')
s.set(6, 1, 5, 'minecraft:green_bed[facing=north,part=head]'); s.set(6, 1, 4, 'minecraft:green_bed[facing=north,part=foot]')
s.set(4, 1, 6, 'minecraft:barrel[facing=up]'); s.set(4, 4, 4, 'minecraft:lantern[hanging=true]')
s.set(4, 1, 4, 'minecraft:brown_carpet'); s.set(3, 1, 3, 'minecraft:brown_carpet'); s.set(5, 1, 3, 'minecraft:brown_carpet')
s.set(8, 1, 4, 'minecraft:campfire[facing=north,lit=false]')
s.save('goblin_tent')

# 7) Tenda grande dos Ogros: comprida, de duas águas, com arcos de osso na entrada e no fundo, 3 camas
s = S(13, 9, 9)
s.box(0, 0, 0, 12, 0, 8, 'minecraft:coarse_dirt')
s.box(1, 0, 1, 11, 0, 7, 'minecraft:packed_mud')
H = {1: 2, 2: 3, 3: 4, 4: 5, 5: 4, 6: 3, 7: 2}   # altura da lona em cada linha
for x in range(1, 12):
    for z, h in H.items():
        if x in (1, 11):
            for y in range(1, h + 1): s.set(x, y, z, HIDE)       # pontas fechadas
        else:
            s.set(x, h, z, HIDE)                                  # telhado
            if z in (1, 7): s.set(x, 1, z, STRIPE if x % 3 == 0 else HIDE)
# Porta dupla com vão de 3 de altura para o Ogro passar.
s.set(1, 1, 4, 'minecraft:spruce_door[facing=west,half=lower,hinge=left,open=false]'); s.set(1, 2, 4, 'minecraft:spruce_door[facing=west,half=upper,hinge=left,open=false]'); s.set(1, 1, 3, 'minecraft:spruce_door[facing=west,half=lower,hinge=right,open=false]'); s.set(1, 2, 3, 'minecraft:spruce_door[facing=west,half=upper,hinge=right,open=false]')
s.set(1, 3, 3, 'minecraft:air'); s.set(1, 3, 4, 'minecraft:air')
# Varas de abeto no cume, saindo pelas pontas.
for x in (0, 12): s.set(x, 5, 4, 'minecraft:spruce_fence'); s.set(x, 6, 4, 'minecraft:spruce_fence')
s.set(6, 6, 4, 'minecraft:spruce_fence')
# Arcos de osso (costelas) na frente e no fundo: sobem de lado e se encontram no alto.
for x in (0, 12):
    for z, h in H.items():
        if z == 4: continue
        if z in (3, 5): s.set(x, h, z, BONE)
    s.set(x, 1, 2, BONE); s.set(x, 2, 2, BONE); s.set(x, 3, 2, BONE)
    s.set(x, 1, 6, BONE); s.set(x, 2, 6, BONE); s.set(x, 3, 6, BONE)
    s.set(x, 4, 3, BONE); s.set(x, 4, 5, BONE); s.set(x, 5, 4, 'minecraft:bone_block[axis=z]')
for x in (3, 6, 9):
    s.set(x, 1, 6, 'minecraft:brown_bed[facing=south,part=head]'); s.set(x, 1, 5, 'minecraft:brown_bed[facing=south,part=foot]')
s.set(6, 1, 2, 'minecraft:campfire[facing=north,lit=true]')
s.set(10, 1, 2, 'minecraft:barrel[facing=up]'); s.set(10, 1, 3, 'minecraft:smoker[facing=west,lit=false]'); s.set(2, 1, 2, 'minecraft:chest[facing=south,type=single]')
s.set(4, 3, 4, 'minecraft:lantern[hanging=true]'); s.set(8, 3, 4, 'minecraft:lantern[hanging=true]')
s.save('ogre_tent')

# 8) Totem de ossos: marco da entrada do acampamento
s = S(3, 7, 3)
s.box(0, 0, 0, 2, 0, 2, 'minecraft:coarse_dirt')
s.box(1, 1, 1, 1, 4, 1, BONE)
s.set(0, 4, 1, 'minecraft:bone_block[axis=x]'); s.set(2, 4, 1, 'minecraft:bone_block[axis=x]')
s.set(1, 5, 1, 'minecraft:carved_pumpkin[facing=north]'); s.set(1, 6, 1, 'minecraft:spruce_fence')
s.set(0, 1, 0, 'minecraft:brown_carpet'); s.set(2, 1, 2, 'minecraft:green_carpet')
s.save('goblin_totem')

# ---------------------------------------------------------------------------------------------
# Começo do acampamento (pedido do dono, 2026-12-13): só o que tem em volta — madeira, folhas, pedra,
# terra, barro e argila. Lã e osso ficam para quando a vila crescer e um comerciante vender.

LEAF = 'minecraft:oak_leaves[distance=1,persistent=true,waterlogged=false]'

# 9) Cabana de galhos: armação de troncos, paredes de galhos (cerca) e folhas, telhado de folhas, 2 camas
s = S(7, 6, 7)
s.box(0, 0, 0, 6, 0, 6, 'minecraft:coarse_dirt')
s.box(1, 0, 1, 5, 0, 5, 'minecraft:dirt')
for x, z in [(1, 1), (5, 1), (1, 5), (5, 5)]: s.box(x, 1, z, x, 3, z, 'minecraft:oak_log[axis=y]')
for x in range(2, 5):
    for z in (1, 5): s.set(x, 1, z, 'minecraft:oak_log[axis=x]'); s.set(x, 2, z, LEAF); s.set(x, 3, z, 'minecraft:oak_log[axis=x]')
for z in range(2, 5):
    for x in (1, 5): s.set(x, 1, z, 'minecraft:oak_log[axis=z]'); s.set(x, 2, z, LEAF); s.set(x, 3, z, 'minecraft:oak_log[axis=z]')
s.box(0, 4, 0, 6, 4, 6, LEAF); s.box(1, 5, 1, 5, 5, 5, LEAF)
s.set(3, 1, 1, 'minecraft:oak_door[facing=north,half=lower,hinge=left,open=false]'); s.set(3, 2, 1, 'minecraft:oak_door[facing=north,half=upper,hinge=left,open=false]')
s.set(2, 1, 4, 'minecraft:white_bed[facing=north,part=head]'); s.set(2, 1, 3, 'minecraft:white_bed[facing=north,part=foot]')
s.set(4, 1, 4, 'minecraft:white_bed[facing=north,part=head]'); s.set(4, 1, 3, 'minecraft:white_bed[facing=north,part=foot]')
s.set(3, 3, 3, 'minecraft:lantern[hanging=true]')
s.set(0, 1, 3, 'minecraft:oak_fence'); s.set(6, 1, 3, 'minecraft:oak_fence')
s.save('goblin_branch_hut')

# 10) Cabana de barro: redonda, paredes de barro socado e tijolo de barro, faixa de terracota, telhado de folhas
def mud_hut(name, wall, band, base):
    s = S(9, 7, 9)
    s.box(0, 0, 0, 8, 0, 8, 'minecraft:coarse_dirt')
    s.box(2, 0, 2, 6, 0, 6, base)
    for x in range(1, 8):
        for z in range(1, 8):
            d = max(abs(x - 4), abs(z - 4))
            if d == 3 and not (abs(x - 4) == 3 and abs(z - 4) == 3):
                s.set(x, 1, z, wall); s.set(x, 2, z, band if (x + z) % 2 == 0 else wall); s.set(x, 3, z, wall)
    for x, z in [(2, 2), (6, 2), (2, 6), (6, 6)]: s.box(x, 1, z, x, 3, z, 'minecraft:spruce_log[axis=y]')
    s.set(4, 1, 1, 'minecraft:spruce_door[facing=north,half=lower,hinge=left,open=false]'); s.set(4, 2, 1, 'minecraft:spruce_door[facing=north,half=upper,hinge=left,open=false]')
    s.set(1, 2, 4, 'minecraft:spruce_trapdoor[facing=west,half=bottom,open=true]'); s.set(7, 2, 4, 'minecraft:spruce_trapdoor[facing=east,half=bottom,open=true]')
    for x in range(1, 8):
        for z in range(1, 8):
            if max(abs(x - 4), abs(z - 4)) <= 3: s.set(x, 4, z, 'minecraft:spruce_slab[type=bottom]')
    for x in range(2, 7):
        for z in range(2, 7): s.set(x, 4, z, LEAF)
    s.box(3, 5, 3, 5, 5, 5, LEAF); s.set(4, 6, 4, 'minecraft:spruce_fence')
    s.set(3, 1, 6, 'minecraft:white_bed[facing=east,part=head]'); s.set(2, 1, 6, 'minecraft:white_bed[facing=east,part=foot]')
    s.set(5, 1, 6, 'minecraft:white_bed[facing=west,part=head]'); s.set(6, 1, 6, 'minecraft:white_bed[facing=west,part=foot]')
    s.set(6, 1, 3, 'minecraft:barrel[facing=up]'); s.set(2, 1, 3, 'minecraft:crafting_table'); s.set(4, 3, 4, 'minecraft:lantern[hanging=true]')
    s.save(name)

mud_hut('goblin_mud_hut', 'minecraft:packed_mud', 'minecraft:terracotta', 'minecraft:mud_bricks')
# Variante das terras vermelhas (Badlands): terracota vermelha e laranja, que já nasce colorida no chão de lá.
mud_hut('goblin_badlands_hut', 'minecraft:red_terracotta', 'minecraft:orange_terracotta', 'minecraft:terracotta')

# 11) Toca de pedra dos Ogros: comprida, paredes de pedra bruta, vigas de tronco, telhado de folhas, 3 camas
s = S(11, 7, 9)
s.box(0, 0, 0, 10, 0, 8, 'minecraft:coarse_dirt')
s.box(1, 0, 1, 9, 0, 7, 'minecraft:cobblestone')
s.box(1, 1, 1, 9, 3, 7, 'minecraft:cobblestone', hollow=True)
for x in (1, 5, 9):
    for z in (1, 7): s.box(x, 1, z, x, 3, z, 'minecraft:spruce_log[axis=y]')
s.air(2, 1, 2, 8, 3, 6)
# Porta dupla com vão de 3 de altura para o Ogro passar.
s.air(5, 1, 1, 6, 3, 1)
s.box(4, 1, 1, 4, 3, 1, 'minecraft:spruce_log[axis=y]'); s.box(7, 1, 1, 7, 3, 1, 'minecraft:spruce_log[axis=y]')
s.set(5, 1, 1, 'minecraft:spruce_door[facing=north,half=lower,hinge=left,open=false]'); s.set(5, 2, 1, 'minecraft:spruce_door[facing=north,half=upper,hinge=left,open=false]'); s.set(6, 1, 1, 'minecraft:spruce_door[facing=north,half=lower,hinge=right,open=false]'); s.set(6, 2, 1, 'minecraft:spruce_door[facing=north,half=upper,hinge=right,open=false]')
for x in (2, 8): s.set(x, 2, 1, 'minecraft:spruce_trapdoor[facing=north,half=bottom,open=true]')
for x in range(0, 11): s.set(x, 4, 0, 'minecraft:spruce_log[axis=x]'); s.set(x, 4, 8, 'minecraft:spruce_log[axis=x]')
s.box(0, 4, 1, 10, 4, 7, LEAF); s.box(1, 5, 2, 9, 5, 6, LEAF); s.box(2, 6, 3, 8, 6, 5, LEAF)
for x in (2, 5, 8):
    s.set(x, 1, 6, 'minecraft:white_bed[facing=south,part=head]'); s.set(x, 1, 5, 'minecraft:white_bed[facing=south,part=foot]')
s.set(5, 1, 3, 'minecraft:campfire[facing=north,lit=true]')
s.set(8, 1, 2, 'minecraft:barrel[facing=up]'); s.set(2, 1, 2, 'minecraft:chest[facing=south,type=single]')
s.set(3, 3, 4, 'minecraft:lantern[hanging=true]'); s.set(7, 3, 4, 'minecraft:lantern[hanging=true]')
s.save('ogre_stone_den')

# 12) Toca na caverna: cavada numa encosta de pedra. Porta para fora no meio da frente (z = 0),
#     o resto entra na rocha. Paredes e teto de pedregulho com vigas de tronco, piso de terra batida.
s = S(7, 5, 7)
s.box(0, 0, 0, 6, 0, 6, 'minecraft:coarse_dirt')
s.box(0, 1, 0, 6, 3, 6, 'minecraft:cobblestone', hollow=True)
for x, z in [(1, 6), (5, 6), (0, 3), (6, 3)]: s.set(x, 2, z, 'minecraft:mossy_cobblestone')
s.box(0, 4, 0, 6, 4, 6, 'minecraft:cobblestone')
for x in (2, 4): s.box(x, 4, 0, x, 4, 6, 'minecraft:spruce_log[axis=z]')
s.air(1, 1, 1, 5, 3, 5)
# Frente de madeira: esteios nos cantos, tábuas, porta no meio e duas janelinhas de alçapão.
for x in (0, 6): s.box(x, 1, 0, x, 3, 0, 'minecraft:spruce_log[axis=y]')
for x in (1, 2, 4, 5): s.box(x, 1, 0, x, 3, 0, 'minecraft:spruce_planks')
s.set(3, 3, 0, 'minecraft:spruce_log[axis=x]')
s.set(3, 1, 0, 'minecraft:spruce_door[facing=north,half=lower,hinge=left,open=false]')
s.set(3, 2, 0, 'minecraft:spruce_door[facing=north,half=upper,hinge=left,open=false]')
for x in (1, 5): s.set(x, 2, 0, 'minecraft:spruce_trapdoor[facing=north,half=bottom,open=true]')
# Esteios de dentro segurando o teto.
for x, z in [(1, 3), (5, 3)]: s.box(x, 1, z, x, 3, z, 'minecraft:spruce_fence')
# Duas camas no fundo, barril, baú, mesa e lanterna.
for x in (1, 5):
    s.set(x, 1, 5, 'minecraft:brown_bed[facing=south,part=head]'); s.set(x, 1, 4, 'minecraft:brown_bed[facing=south,part=foot]')
s.set(3, 1, 5, 'minecraft:barrel[facing=up]')
s.set(1, 1, 1, 'minecraft:chest[facing=east,type=single]'); s.set(5, 1, 1, 'minecraft:crafting_table')
s.set(3, 3, 3, 'minecraft:lantern[hanging=true]')
s.save('goblin_cave_home')

# 13) Roça no chão: terra arada com um rego de água no meio e a lavoura plantada. Sem cerca nem tronco em volta
#     (pedido do dono, 2026-12-14). Serve aos Goblins, Ogros e Pillagers, que não têm carvalho na mata deles.
s = S(9, 2, 9)
s.box(0, 0, 0, 8, 0, 8, 'minecraft:farmland[moisture=7]')
s.box(4, 0, 0, 4, 0, 8, 'minecraft:water[level=0]')
for x in range(9):
    if x == 4: continue
    for z in range(9):
        s.set(x, 1, z, 'minecraft:wheat[age=0]')
s.save('ground_farm')
