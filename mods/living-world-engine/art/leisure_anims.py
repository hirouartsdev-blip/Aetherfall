"""Poses de lazer da vila (item 2.2): sentar, comer sentado e conversar, para todos os corpos.

Feitas aqui, do zero (nenhum asset externo). Acrescenta "sit", "sit_eat" e "talk" aos arquivos de animação
que já existem, sem mexer nas outras poses. A altura do quadril vem do modelo (pivô das pernas), então o
Goblin baixinho e o Ogro grandão sentam no assento certo.

Uso (de mods/living-world-engine): python3 art/leisure_anims.py
Rode de novo depois de goblin.py, ogre.py ou champion.py: eles reescrevem o arquivo inteiro de animação.
"""
import json
import math
import os

RES = "lwe-neoforge/src/main/resources/assets/livingworld"
BODIES = ["villager", "villager_guard", "villager_champion", "pillager", "goblin", "ogre"]


def cyc(fn, length, samples=8, digits=2):
    out = {}
    for i in range(samples + 1):
        t = length * i / samples
        out[str(round(t, 3)) if i else "0.0"] = {"post": [round(v, digits) for v in fn(t)], "lerp_mode": "catmullrom"}
    return out


def keys(pairs):
    return {(str(t) if t else "0.0"): {"post": v, "lerp_mode": "catmullrom"} for t, v in pairs}


def leg_pivot(name):
    geo = json.load(open(f"{RES}/geo/entity/{name}.geo.json"))["minecraft:geometry"][0]
    return next(b["pivot"][1] for b in geo["bones"] if b["name"] == "leg_l")


def S(t, length):
    return math.sin(2 * math.pi * t / length)


for name in BODIES:
    path = f"{RES}/animations/entity/{name}.animation.json"
    raw = open(path).read()
    data = json.loads(raw)
    # Mesmo recuo do arquivo de origem (cada script grava de um jeito): o diff fica só com as poses novas.
    second = raw.split("\n", 2)[1] if "\n" in raw else ""
    indent = len(second) - len(second.lstrip(" ")) or None
    anims = data["animations"]
    leg = leg_pivot(name)
    drop = -(leg - 2)  # coxa deitada no assento: o lado de baixo da perna (2 px abaixo do pivô) toca o chão
    L = 4.0
    sit = {
        "hips": {"position": cyc(lambda t: [0, drop, 0], L, samples=2)},
        "leg_l": {"rotation": cyc(lambda t: [-86, -9, 0], L, samples=2)},
        "leg_r": {"rotation": cyc(lambda t: [-86, 9, 0], L, samples=2)},
        # Tanga/avental deitado no colo, junto com as coxas.
        "loincloth": {"rotation": cyc(lambda t: [-80, 0, 0], L, samples=2)},
        # Tronco quase reto, respirando devagar.
        "torso": {"rotation": cyc(lambda t: [-3 + 1.2 * S(t, L), 0, 0], L)},
        # Mãos apoiadas nas coxas.
        "arm_l": {"rotation": cyc(lambda t: [-32, -8, 0], L, samples=2)},
        "arm_r": {"rotation": cyc(lambda t: [-32, 8, 0], L, samples=2)},
        "forearm_l": {"rotation": cyc(lambda t: [-28, 0, 0], L, samples=2)},
        "forearm_r": {"rotation": cyc(lambda t: [-28, 0, 0], L, samples=2)},
        # Olha em volta sem pressa.
        "head": {"rotation": cyc(lambda t: [2 + 2 * S(2 * t, L), 14 * S(t, L), 0], L)},
    }
    anims["sit"] = {"loop": True, "animation_length": L, "bones": sit}

    eat = anims["eat"]
    sit_eat = {k: v for k, v in sit.items() if k not in ("arm_r", "forearm_r", "head")}
    for bone in ("arm_r", "forearm_r", "head"):
        if bone in eat["bones"]:
            sit_eat[bone] = eat["bones"][bone]
        else:
            sit_eat[bone] = sit[bone]
    anims["sit_eat"] = {"loop": True, "animation_length": eat["animation_length"], "bones": sit_eat}

    # Conversa: a mão direita gesticula, a cabeça acena, o tronco balança um pouco. Laço de 2,4 s.
    T = 2.4
    anims["talk"] = {"loop": True, "animation_length": T, "bones": {
        "arm_r": {"rotation": keys([(0, [-18, 0, -6]), (0.5, [-46, 14, -12]), (0.9, [-30, -6, -8]),
                                    (1.4, [-50, 10, -14]), (1.9, [-24, 0, -6]), (2.4, [-18, 0, -6])])},
        "forearm_r": {"rotation": keys([(0, [-30, 0, 0]), (0.5, [-62, 0, 0]), (0.9, [-40, 0, 0]),
                                        (1.4, [-66, 0, 0]), (1.9, [-34, 0, 0]), (2.4, [-30, 0, 0])])},
        "arm_l": {"rotation": cyc(lambda t: [-6 - 4 * S(t, T), 0, 3], T)},
        "head": {"rotation": cyc(lambda t: [3 * S(3 * t, T), 5 * S(t, T), 2 * S(t, T)], T, samples=12)},
        "torso": {"rotation": cyc(lambda t: [1.5 * S(t, T), 3 * S(t, T), 0], T)},
    }}
    with open(path, "w") as fp:
        json.dump(data, fp, indent=indent)
        if raw.endswith("\n"):
            fp.write("\n")
    print(name, "quadril desce", drop, "px ao sentar")
