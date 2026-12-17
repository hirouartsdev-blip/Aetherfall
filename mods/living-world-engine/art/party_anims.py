"""Poses de música e cultura (itens 13.4 e 13.5): tocar (tambor/instrumento), dançar, bater palma, rir e pescar com
lança, para os corpos GeckoLib (Goblin e Ogro usam estas; os corpos de jogador usam as poses do VillagerPlayerModel e,
com o Immersive Melodies, a animação de tocar do próprio mod).

Feitas aqui, do zero (nenhum asset externo). Acrescenta "play", "dance", "clap", "laugh" e "spear" aos arquivos de
animação que já existem, sem mexer nas outras poses. O Ogro dança mais pesado (pisões, quadril descendo).

Uso (de mods/living-world-engine): python3 art/party_anims.py
Rode de novo depois de goblin.py, ogre.py ou champion.py (eles reescrevem o arquivo de animação) e de leisure_anims.py.
"""
import json
import math

RES = "lwe-neoforge/src/main/resources/assets/livingworld"
BODIES = ["villager", "villager_guard", "villager_champion", "pillager", "goblin", "ogre"]


def cyc(fn, length, samples=12, digits=2):
    out = {}
    for i in range(samples + 1):
        t = length * i / samples
        out[str(round(t, 3)) if i else "0.0"] = {"post": [round(v, digits) for v in fn(t)], "lerp_mode": "catmullrom"}
    return out


def S(t, length, phase=0.0):
    return math.sin(2 * math.pi * t / length + phase)


def bones_of(name):
    geo = json.load(open(f"{RES}/geo/entity/{name}.geo.json"))["minecraft:geometry"][0]
    return {b["name"] for b in geo["bones"]}


def only(anim, have):
    """Tira os ossos que o corpo não tem (cada modelo tem os seus)."""
    return {k: v for k, v in anim.items() if k in have}


for name in BODIES:
    path = f"{RES}/animations/entity/{name}.animation.json"
    raw = open(path).read()
    data = json.loads(raw)
    second = raw.split("\n", 2)[1] if "\n" in raw else ""
    indent = len(second) - len(second.lstrip(" ")) or None
    anims = data["animations"]
    have = bones_of(name)
    heavy = name == "ogre"

    # Tocar: as duas mãos batendo alternadas na frente (tambor), cabeça marcando o ritmo. Laço de 0,8 s.
    T = 0.8
    anims["play"] = {"loop": True, "animation_length": T, "bones": only({
        "arm_l": {"rotation": cyc(lambda t: [-38 + 10 * S(t, T), -12, 0], T)},
        "arm_r": {"rotation": cyc(lambda t: [-38 - 10 * S(t, T), 12, 0], T)},
        "forearm_l": {"rotation": cyc(lambda t: [-45 + 28 * S(t, T), 0, 0], T)},
        "forearm_r": {"rotation": cyc(lambda t: [-45 - 28 * S(t, T), 0, 0], T)},
        "head": {"rotation": cyc(lambda t: [6 + 5 * S(2 * t, T), 0, 0], T)},
        "torso": {"rotation": cyc(lambda t: [4 + 2 * S(2 * t, T), 0, 0], T)},
    }, have)}

    # Dança: pisão de um lado e do outro, braços para cima balançando. O Ogro é mais lento e mais pesado.
    T = 1.6 if heavy else 1.0
    drop = 2.5 if heavy else 1.2
    anims["dance"] = {"loop": True, "animation_length": T, "bones": only({
        "hips": {"position": cyc(lambda t: [0, -drop * abs(S(t, T)), 0], T)},
        "leg_l": {"rotation": cyc(lambda t: [-30 * max(0.0, S(t, T)), 0, -4], T)},
        "leg_r": {"rotation": cyc(lambda t: [-30 * max(0.0, -S(t, T)), 0, 4], T)},
        "torso": {"rotation": cyc(lambda t: [0, 12 * S(t, T, math.pi / 2), 6 * S(t, T)], T)},
        "arm_l": {"rotation": cyc(lambda t: [-20, 0, 70 + 25 * S(t, T)], T)},
        "arm_r": {"rotation": cyc(lambda t: [-20, 0, -70 + 25 * S(t, T)], T)},
        "forearm_l": {"rotation": cyc(lambda t: [-40 - 20 * S(t, T), 0, 0], T)},
        "forearm_r": {"rotation": cyc(lambda t: [-40 + 20 * S(t, T), 0, 0], T)},
        "head": {"rotation": cyc(lambda t: [0, 0, 10 * S(t, T)], T)},
    }, have)}

    # Palmas (e canto grave do banquete): mãos se encontrando na frente do peito, cabeça acompanhando.
    T = 0.7
    anims["clap"] = {"loop": True, "animation_length": T, "bones": only({
        "arm_l": {"rotation": cyc(lambda t: [-62, -18 - 16 * S(t, T), 0], T)},
        "arm_r": {"rotation": cyc(lambda t: [-62, 18 + 16 * S(t, T), 0], T)},
        "forearm_l": {"rotation": cyc(lambda t: [-30, 0, 0], T, samples=2)},
        "forearm_r": {"rotation": cyc(lambda t: [-30, 0, 0], T, samples=2)},
        "head": {"rotation": cyc(lambda t: [-4 + 3 * S(t, T), 0, 0], T)},
    }, have)}

    # Rindo: cabeça para trás, mão na barriga, tronco sacudindo depressa.
    T = 0.6
    anims["laugh"] = {"loop": True, "animation_length": T, "bones": only({
        "head": {"rotation": cyc(lambda t: [-22 + 5 * S(2 * t, T), 0, 0], T)},
        "torso": {"rotation": cyc(lambda t: [-6 + 3 * S(2 * t, T), 0, 0], T)},
        "arm_r": {"rotation": cyc(lambda t: [-28 + 4 * S(2 * t, T), 30, 0], T)},
        "forearm_r": {"rotation": cyc(lambda t: [-70, 0, 0], T, samples=2)},
        "arm_l": {"rotation": cyc(lambda t: [-8, 0, 12 + 4 * S(2 * t, T)], T)},
    }, have)}

    # Pesca com lança: levanta a lança acima do ombro, espera, e golpeia para baixo na água. Laço de 2 s.
    T = 2.0

    def spear_arm(t):
        if t < 1.2:   # levantando e mirando
            k = min(1.0, t / 0.5)
            return [-20 - 140 * k, 10, 0]
        if t < 1.4:   # golpe
            k = (t - 1.2) / 0.2
            return [-160 + 120 * k, 10, 0]
        return [-40, 10, 0]  # lança na água, puxando de volta

    anims["spear"] = {"loop": True, "animation_length": T, "bones": only({
        "arm_r": {"rotation": cyc(spear_arm, T, samples=20)},
        "forearm_r": {"rotation": cyc(lambda t: [-10, 0, 0], T, samples=2)},
        "arm_l": {"rotation": cyc(lambda t: [-30, -10, 0], T, samples=2)},
        "torso": {"rotation": cyc(lambda t: [14 if 1.2 <= t < 1.6 else 6, 0, 0], T, samples=20)},
        "head": {"rotation": cyc(lambda t: [24, 0, 0], T, samples=2)},
    }, have)}

    with open(path, "w") as fp:
        json.dump(data, fp, indent=indent)
        if raw.endswith("\n"):
            fp.write("\n")
    print(name, "ok:", sorted(k for k in ("play", "dance", "clap", "laugh", "spear") if k in anims))
