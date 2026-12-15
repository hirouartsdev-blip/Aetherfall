"""Handmade, sparse voxel accessories and alternate cloth headwear.

These shapes are built as wearable GeckoLib geometry, not item stickers.
Only their surface materials are borrowed from Minecraft's existing textures.
Accessory UVs span a whole external image: 0..96 on the native 96x96 model.
Material keys form the shared renderer contract; the renderer selects textures
and tint palettes using elementAccessory.<material>.<unique> bone names.
All sizes are Minecraft model pixels (16 pixels = one block).
"""

from __future__ import annotations

MATERIALS = frozenset({"wool", "leather", "leaves", "petals", "netherwart",
                      "netherrack", "obsidian", "gold", "bone", "crystal",
                      "clock", "glass", "feather", "soul", "squid", "scroll", "dark", "violet", "moss", "frost"})
SUMMARY = {
    "arcane": "scroll tube, hanging crystal, embroidered cuffs",
    "earth": "crooked earth hat with climbing ivy, moss mantle, utility pouch",
    "fire": "satchel, nether wart sprigs, tiny netherrack keepsake",
    "gravity": "starry short cape, crescent, star pendant",
    "holy": "ivory pointed wizard hat, golden halo and star, long ivory panels",
    "ice": "tall faceted ice hat, angular crown shards, frosty clasp",
    "lightning": "navy crooked wizard hat, lightning crest, gold mantle and brooch",
    "nature": "long layered green robe, flowering vines and garlands, herb pouch",
    "necromancy": "witch hat skull, bone chain, midnight pouch",
    "summoning": "bat ornament, leather belt, summoning scroll pouch",
    "time": "clock medallion, clock hat clasp, actual hourglass pouch",
    "void": "black violet wizard hat, orbit ring, dark long panels, eclipse amulet",
    "water": "squid with six tentacles, sailor collar, shell and bottle",
    "wind": "white wizard hat with huge feather fans, ankle-length cloak and scarf",
}


def tile_uv(faces=None):
    return {side: {"uv": [0, 0], "uv_size": [96, 96]}
            for side in (faces or ("north", "south", "east", "west", "up", "down"))}


def box(origin, size, rotation=None, pivot=None, faces=None):
    result = {"origin": list(origin), "size": list(size), "uv": tile_uv(faces)}
    if rotation:
        result.update(rotation=list(rotation), pivot=list(pivot or origin))
    return result


def ornament(geo, material, label, cubes, parent="armorBody"):
    assert material in MATERIALS, material
    geo["bones"].append({"name": f"elementAccessory.{material}.{label}",
                         "parent": parent, "pivot": [0, 24, 0], "cubes": cubes})


def cloth(geo, label, cubes, cube_factory, parent="armorHead", trim=False):
    # Native opaque cloth/leather patch, so this part uses the garment dye mask.
    prefix = "armor" if trim else "dye"
    geo["bones"].append({"name": f"{prefix}Elemental{label}", "parent": parent,
                         "pivot": [0, 24, 0], "cubes": [cube_factory(*shape[:2],
                            rotation=shape[2] if len(shape) > 2 else None,
                            pivot=shape[3] if len(shape) > 3 else None, trim=trim)
                            for shape in cubes]})


def clear_wizard_hat(geo):
    for bone in geo["bones"]:
        if bone["name"] in {"dyeHat1", "dyeHat2", "dyeHat3", "belt", "dyeHatFold"}:
            bone["cubes"] = []
            bone.pop("rotation", None)


def replace_headwear(geo, school, cube_factory):
    """Keep native animation bones while replacing the wizard cone entirely."""
    if school not in {"holy", "void", "wind", "earth", "lightning", "ice"}:
        return
    clear_wizard_hat(geo)
    if school == "holy":
        shapes = [([-4.8, 30.2, -4.8], [9.6, 1.3, 9.6])]
        # Front and rear stepped peaks are a cleric's mitre, not a conical hat.
        for z in (-4.9, 4.2):
            for y, width in ((31.5, 8), (34.5, 6), (35.5, 4), (36.5, 2)):
                shapes.append(([-width / 2, y, z], [width, 3 if y == 31.5 else 1, 0.7]))
        shapes += [([-2.8, 25.5, 4.7], [1.4, 7, 0.5]), ([1.4, 25.5, 4.7], [1.4, 7, 0.5])]
        cloth(geo, "ClericMitre", shapes, cube_factory)
        ornament(geo, "gold", "MitreCross", [box([-0.3, 32, -5.15], [0.6, 3.8, 0.2]),
                 box([-1.5, 34.2, -5.2], [3, 0.6, 0.2])], "armorHead")
    elif school == "void":
        shapes = [([-5, 24, 3.8], [10, 9.2, 1.1]),
                  ([-5, 24, -4.8], [1.2, 9.2, 8.6]),
                  ([3.8, 24, -4.8], [1.2, 9.2, 8.6]),
                  ([-5, 32, -4.8], [10, 1.2, 9.7]),
                  ([-5, 31.1, -5.2], [10, 1.1, 0.5]),
                  ([-5, 25, -5.2], [1.6, 6.1, 0.5]),
                  ([3.4, 25, -5.2], [1.6, 6.1, 0.5])]
        cloth(geo, "VoidHoodVeil", shapes, cube_factory)
        ornament(geo, "obsidian", "HoodClasp", [box([-0.75, 31.2, -5.8], [1.5, 1.2, 0.4])], "armorHead")
    elif school == "wind":
        shapes = [([-4.8, 29, -4.8], [9.6, 1.3, 0.8]),
                  ([-4.8, 29, 4], [9.6, 1.3, 0.8]),
                  ([-4.8, 29, -4], [0.8, 1.3, 8]),
                  ([4, 29, -4], [0.8, 1.3, 8]),
                  ([3.3, 23.5, 4.7], [1.4, 6, 0.4], [-8, 0, -12], [4, 29.5, 4.7])]
        cloth(geo, "WindHeadband", shapes, cube_factory)
        ornament(geo, "feather", "HeadbandFeather", [box([-5.8, 29.5, -2], [3, 6, 0], [0, 0, -18], [-4.8, 29.5, -2], ("north", "south")),
                 box([-4.9, 29.5, -3], [0, 6, 3], [0, 0, -18], [-4.8, 29.5, -2], ("east", "west"))], "armorHead")
    elif school == "earth":
        cloth(geo, "EarthLowHat", [([-7, 30.5, -7], [14, 0.4, 14]),
              ([-5, 30.7, -5], [10, 2, 10]), ([-4, 32.7, -4], [8, 1.3, 8])], cube_factory)
        ornament(geo, "leather", "LowHatBand", [box([-5.2, 30.8, -5.2], [10.4, 1, 0.4]),
                 box([-5.2, 30.8, 4.8], [10.4, 1, 0.4]), box([-5.2, 30.8, -4.8], [0.4, 1, 9.6]),
                 box([4.8, 30.8, -4.8], [0.4, 1, 9.6])], "armorHead")
    elif school == "lightning":
        cloth(geo, "SweptCap", [([-4.6, 30.2, -4.6], [9.2, 2.3, 9.2]),
              ([-3.8, 32.5, -3.3], [7.6, 1.4, 7.6]),
              ([-4.2, 30.8, -6.3], [8.4, 0.4, 2.5], [-8, 0, 0], [0, 30.8, -4])], cube_factory)
        for side in (-1, 1):
            shapes = [box([side * 4.8 - (3 if side < 0 else 0), 30.8 + i * 0.8, -0.3 + i],
                          [3, 1.3, 0.35], [0, side * -35, side * 12], [side * 4.8, 31.5, 0]) for i in range(3)]
            ornament(geo, "feather", f"SweptWing{side}", shapes, "armorHead")
    elif school == "ice":
        cloth(geo, "FrostCap", [([-4.5, 30.3, -4.5], [9, 2, 9]),
              ([-3.5, 32.3, -3.5], [7, 1, 7])], cube_factory)
        shapes = [box([-4.8, 30.6, -4.8], [9.6, 1, 0.4]), box([-4.8, 30.6, 4.4], [9.6, 1, 0.4]),
                  box([-4.8, 30.6, -4.4], [0.4, 1, 8.8]), box([4.4, 30.6, -4.4], [0.4, 1, 8.8]),
                  box([-3.5, 31.2, -5.1], [1, 3, 1], [0, 0, -15], [-3, 31.2, -4.6]),
                  box([-0.5, 31.2, -5.1], [1, 4.2, 1]),
                  box([2.5, 31.2, -5.1], [1, 3, 1], [0, 0, 15], [3, 31.2, -4.6])]
        ornament(geo, "crystal", "FrostCirclet", shapes, "armorHead")


def pouch(geo, label, x=4.7, y=10.5, width=2.8, height=3.5):
    ornament(geo, "leather", label, [box([x, y, -1.6], [width, height, 2.7]),
              box([x - 0.15, y + height - 0.5, -1.85], [width + 0.3, 0.9, 3]),
              box([x + width / 2 - 0.25, y + height - 1.4, -2.05], [0.5, 1.5, 0.35])])


def pendant(geo, material, label, shapes):
    ornament(geo, "gold", label + "Chain", [box([-0.2, 21.2, -3.25], [0.4, 2.5, 0.3])])
    ornament(geo, material, label, shapes)


def add_accessories(geo, school, hat=False):
    parent = "dyeHat1" if hat else "armorBody"
    if hat and school in {"holy", "void", "wind", "earth", "lightning", "ice"}:
        return  # Their replacement headwear already contains its accessories.
    if school == "arcane":
        if hat:
            ornament(geo, "crystal", "ArcaneHatCharm", [box([2.5, 32.5, -5.7], [1, 2, 0.8], [0, 0, 25])], parent)
            ornament(geo, "gold", "ArcaneHatCharmChain", [box([2.75, 34.3, -5.55], [0.3, 1.8, 0.3])], parent)
        else:
            ornament(geo, "leather", "ScrollTube", [box([4.8, 9, -1], [2.2, 7, 2.2])])
            ornament(geo, "scroll", "RolledScrollEnds", [box([5.05, 8.8, -0.75], [1.7, 0.6, 1.7]), box([5.05, 15.6, -0.75], [1.7, 0.6, 1.7])])
            ornament(geo, "gold", "TubeRings", [box([4.65, 10, -1.15], [2.5, 0.5, 2.5]), box([4.65, 14.5, -1.15], [2.5, 0.5, 2.5])])
            pendant(geo, "crystal", "ArcaneCrystal", [box([-0.6, 19, -3.7], [1.2, 2.2, 0.9], [0, 0, 45], [0, 20.1, -3.25])])
            for side in (-1, 1):
                ornament(geo, "gold", f"EmbroideredCuff{side}", [box([side * 6 - 1.5 + i, 12.2, -2.9], [0.6, 0.8, 0.25]) for i in range(3)], "armorLeftArm" if side > 0 else "armorRightArm")
    elif school == "earth":
        pouch(geo, "EarthUtilityPouch")
        ornament(geo, "leaves", "ShawlPin", [box([-3, 21, -3.4], [1.6, 2.2, 0.4], [0, 0, 20])])
    elif school == "fire":
        if hat:
            ornament(geo, "netherwart", "HatWartSprig", [box([2.4, 32.5, -5.6], [2.5, 3, 0], faces=("north", "south")),
                      box([3.7, 32.5, -6.7], [0, 3, 2.5], faces=("east", "west"))], parent)
        else:
            pouch(geo, "FireSatchel", x=-7.8, y=10, width=3.3, height=4)
            ornament(geo, "leather", "SatchelStrap", [box([-1.4, 15.5, -3.15], [0.8, 9, 0.35], [0, 0, -29], [-1, 20, -3.15])])
            ornament(geo, "netherwart", "SatchelWartSprigs", [box([-7.4 + i * 1.3, 13.7, -1.8], [2.2, 3, 0], faces=("north", "south")) for i in range(2)] +
                      [box([-6.3, 13.7, -2.8], [0, 3, 2.2], faces=("east", "west"))])
            ornament(geo, "netherrack", "NetherrackKeepsake", [box([-7.2, 12.2, -3], [1.5, 1.5, 1.5], [0, 15, 12])])
    elif school == "gravity":
        if hat:
            ornament(geo, "gold", "HatCrescent", [box([-2, 35, -4.2], [0.6, 3, 0.4]), box([-1.4, 37.3, -4.2], [1.5, 0.6, 0.4]),
                      box([-1.4, 35, -4.2], [1.5, 0.6, 0.4])], "dyeHat2")
        else:
            pendant(geo, "gold", "StarPendant", [box([-0.4, 19, -3.65], [0.8, 2.4, 0.4]), box([-1.2, 19.8, -3.7], [2.4, 0.8, 0.4])])
            stars = []
            for x, y in ((-2.8, 20.5), (1.8, 19), (-0.4, 16)):
                stars += [box([x, y, 3.45], [0.4, 1.6, 0.25]), box([x - 0.6, y + 0.6, 3.5], [1.6, 0.4, 0.25])]
            ornament(geo, "gold", "CapeStars", stars)
    elif school == "holy":
        pendant(geo, "gold", "ClericCross", [box([-0.3, 18.5, -3.6], [0.6, 3.3, 0.3]), box([-1.3, 20.4, -3.65], [2.6, 0.6, 0.3])])
    elif school == "ice":
        pendant(geo, "crystal", "FrostClasp", [box([-0.6, 19.5, -3.7], [1.2, 2, 0.9], [0, 0, 45], [0, 20.5, -3.3]),
                  box([-1.4, 20.1, -3.5], [2.8, 0.7, 0.5])])
    elif school == "lightning":
        ornament(geo, "gold", "BoltBrooch", [box([1.6, 20.2, -3.7], [0.6, 1.8, 0.3], [0, 0, 25], [1.9, 21, -3.55]),
                  box([1.1, 19.7, -3.75], [1.5, 0.6, 0.3]), box([0.7, 18.4, -3.7], [0.6, 1.8, 0.3], [0, 0, 25], [1, 19.3, -3.55])])
    elif school == "nature":
        if hat:
            leaves = [box([-5 + i * 3, 31.5, -5.55], [2.6, 0.7, 1], [0, 0, (-1 if i % 2 else 1) * 15]) for i in range(4)]
            ornament(geo, "leaves", "HatLeafGarland", leaves, parent)
            flower_shapes = []
            for x, y in ((-3.5, 32.1), (-0.1, 32.5), (3.1, 32.1)):
                flower_shapes += [box([x - 0.75, y, -5.9], [1.5, 0.65, 0.45]), box([x - 0.3, y - 0.4, -5.9], [0.6, 1.5, 0.45])]
            ornament(geo, "petals", "ThreeHatFlowers", flower_shapes, parent)
            ornament(geo, "gold", "FlowerHearts", [box([x - 0.2, y + 0.1, -6.05], [0.4, 0.4, 0.3]) for x, y in ((-3.5, 32.1), (-0.1, 32.5), (3.1, 32.1))], parent)
        else:
            for side in (-1, 1):
                ornament(geo, "leaves", f"LeafShoulderGarland{side}", [box([side * 6 - 1.3, 23.6, -3.4 + i * 1.9], [2.6, 0.7, 2], [0, i * 12, side * 15]) for i in range(3)], "armorLeftArm" if side > 0 else "armorRightArm")
            pouch(geo, "HerbPouch", x=-7.4, y=11, width=2.6, height=3)
            ornament(geo, "leaves", "PouchHerbs", [box([-6.8, 13.5, -1], [0.8, 2.6, 0.8], [0, 0, 15]), box([-5.9, 13.5, -0.6], [0.7, 2.2, 0.7], [0, 0, -15])])
    elif school == "necromancy":
        if hat:
            ornament(geo, "bone", "WitchHatSkull", [box([-1.2, 31.5, -6], [2.4, 2.2, 0.9]), box([-0.8, 30.8, -6], [1.6, 0.8, 0.7])], parent)
            ornament(geo, "obsidian", "SkullSockets", [box([-0.85, 32.5, -6.15], [0.6, 0.6, 0.25]), box([0.25, 32.5, -6.15], [0.6, 0.6, 0.25]),
                      box([-0.45, 31.8, -6.15], [0.9, 0.35, 0.25])], parent)
        else:
            ornament(geo, "bone", "BoneChain", [box([-3.3 + i * 1.6, 13.2 - abs(2 - i) * 0.3, -3.2], [1.3, 0.45, 0.45], [0, 0, (i - 2) * 8]) for i in range(5)])
            pouch(geo, "MidnightPouch", x=4.8, y=10.5, width=2.8, height=3.5)
            ornament(geo, "bone", "PouchBoneClasp", [box([5.7, 12.3, -2.3], [0.6, 1.6, 0.35]), box([5.25, 12.8, -2.3], [1.5, 0.5, 0.35])])
    elif school == "summoning":
        if hat:
            bat = [box([-0.7, 31.6, -6.2], [1.4, 2, 0.9]), box([-0.7, 33.6, -6.1], [0.4, 0.7, 0.6]), box([0.3, 33.6, -6.1], [0.4, 0.7, 0.6]),
                   box([-3, 32.1, -6.1], [2.4, 1.5, 0.4], [0, 0, -20], [-0.6, 32.8, -6.1]), box([0.6, 32.1, -6.1], [2.4, 1.5, 0.4], [0, 0, 20], [0.6, 32.8, -6.1])]
            ornament(geo, "leather", "SummonerBat", bat, parent)
            ornament(geo, "bone", "BatEyes", [box([-0.45, 32.9, -6.4], [0.25, 0.25, 0.25]), box([0.2, 32.9, -6.4], [0.25, 0.25, 0.25])], parent)
        else:
            pouch(geo, "SummoningScrollPouch", x=4.7, y=10, width=3.1, height=4)
            ornament(geo, "scroll", "ThreeSummoningScrolls", [box([5 + i * 0.8, 13.6, -1.1], [0.65, 2.5 - i * 0.3, 0.65]) for i in range(3)])
            ornament(geo, "leather", "SummonerBeltLoops", [box([-3.8 + i * 3.3, 12.6, -3.1], [0.8, 2.8, 0.45]) for i in range(3)])
    elif school == "time":
        if hat:
            ornament(geo, "clock", "HatClockFace", [box([-1.3, 31, -5.7], [2.6, 2.6, 0], faces=("north",))], parent)
        else:
            pendant(geo, "clock", "ClockMedallion", [box([-1.6, 18.5, -3.65], [3.2, 3.2, 0], faces=("north",))])
            ornament(geo, "gold", "HourglassFrame", [box([4.6, 9.5, -1.3], [3, 0.55, 2.2]), box([4.6, 13.5, -1.3], [3, 0.55, 2.2]),
                      box([4.7, 10, -1.2], [0.35, 3.5, 0.35]), box([7.1, 10, -1.2], [0.35, 3.5, 0.35])])
            ornament(geo, "glass", "HourglassBulbs", [box([5.1, 10.1, -0.9], [2, 1.15, 1.5]), box([5.6, 11.25, -0.45], [1, 1.1, 0.6]), box([5.1, 12.35, -0.9], [2, 1.1, 1.5])])
            ornament(geo, "soul", "HourglassSand", [box([5.3, 10.15, -0.95], [1.6, 0.5, 1.5]), box([5.9, 11.15, -0.55], [0.4, 1.3, 0.5])])
    elif school == "void":
        pendant(geo, "obsidian", "EclipseDisc", [box([-1.25, 19, -3.6], [2.5, 2.5, 0.6])])
        ornament(geo, "gold", "EclipseCrescent", [box([-1.45, 19, -3.85], [0.4, 2.5, 0.25]), box([-1.05, 21.1, -3.85], [1.6, 0.4, 0.25]), box([-1.05, 19, -3.85], [1.6, 0.4, 0.25])])
    elif school == "water":
        if hat:
            ornament(geo, "squid", "HatSquid", [box([-1.5, 32.6, -6.1], [3, 2.5, 2])], parent)
            tentacles = [box([-1.6 + i * 0.55, 30.1 - (i % 2) * 0.4, -6 + (i % 2) * 0.6], [0.4, 2.7, 0.5], [0, 0, (i - 2.5) * 7], [-1.4 + i * 0.55, 32.8, -5.6]) for i in range(6)]
            ornament(geo, "squid", "SixSquidTentacles", tentacles, parent)
            ornament(geo, "bone", "SquidEyeWhites", [box([-1.05, 33.6, -6.3], [0.7, 0.7, 0.2]), box([0.35, 33.6, -6.3], [0.7, 0.7, 0.2])], parent)
            ornament(geo, "obsidian", "SquidPupils", [box([-0.85, 33.7, -6.45], [0.35, 0.35, 0.2]), box([0.55, 33.7, -6.45], [0.35, 0.35, 0.2])], parent)
        else:
            ornament(geo, "crystal", "WaistShell", [box([-5.8, 11.5, -3.2], [2.5, 1.8, 0.6]), box([-5.4, 13.3, -3.15], [1.7, 0.5, 0.6]), box([-5.1, 13.8, -3.1], [1.1, 0.45, 0.6])])
            ornament(geo, "glass", "WaterBottle", [box([4.9, 10.3, -1.5], [2.1, 3, 2.1]), box([5.45, 13.3, -1], [1, 1.2, 1.1])])
            ornament(geo, "leather", "BottleStopperLoop", [box([5.3, 14.3, -1.2], [1.3, 0.5, 1.4]), box([4.7, 12.6, -1.8], [2.5, 0.45, 2.6])])
    elif school == "wind":
        ornament(geo, "feather", "ScarfFeatherCharm", [box([-3.3, 18, -3.4], [1.8, 3.5, 0], [0, 0, 15], [-2.4, 21.5, -3.4], ("north", "south"))])
    else:
        raise ValueError(school)


def revise_body(geo, school, cube_factory):
    bones = {bone["name"]: bone for bone in geo["bones"]}
    if school == "nature":
        # A genuinely open-front short vest, with back cloth and no chest slab.
        bones["armorBody"]["cubes"] = bones["armorBody"]["cubes"][:2] + bones["armorBody"]["cubes"][3:]
        bones["dyeBody"]["cubes"] = bones["dyeBody"]["cubes"][1:]
        for name in ("armorLeggingTorsoLayer", "dyeArmorLeggingTorsoLayer",
                     "armorLeftArm", "dyeLeftArm", "armorRightArm", "dyeRightArm"):
            bones[name]["cubes"] = []
        cloth(geo, "OpenNatureVest", [([-4.4, 14, -2.7], [3.6, 10, 0.75]),
              ([0.8, 14, -2.7], [3.6, 10, 0.75]), ([-4.4, 14, 2], [8.8, 10, 0.6])], cube_factory, "armorBody")
    if school == "earth":
        # The shawl uses the secondary dye layer; earth's default is green.
        for name in ("dyeElementalMantleLeft", "dyeElementalMantleRight"):
            bones[name]["name"] = name.replace("dyeElemental", "armorElementalEarthShawl")
        cloth(geo, "EarthShawlBack", [([-4.8, 19, 2.8], [9.6, 4.5, 0.6])], cube_factory, "armorBody")
        geo["bones"][-1]["name"] = "armorElementalEarthShawlBack"
    if school == "gravity":
        back = bones.get("dyeElementalBackMantle")
        if back:
            back["cubes"] = [cube_factory([-5, 15, 2.7], [10, 8, 0.6])]
    if school == "water":
        collar = bones.get("dyeElementalCollar")
        if collar:
            collar["cubes"] = [cube_factory([-4.7, 22, 2.7], [9.4, 2.5, 0.6]),
                                cube_factory([-4.2, 21.7, -3], [2, 2.8, 0.5], rotation=[0, 0, -18], pivot=[-3.2, 24, -3]),
                                cube_factory([2.2, 21.7, -3], [2, 2.8, 0.5], rotation=[0, 0, 18], pivot=[3.2, 24, -3])]
    # Accessories occupy the central chest or band, so remove competing sigils
    # from all themed meshes. The student/native model is unaffected.
    for bone in geo["bones"]:
        if bone["name"].startswith("elementalSigil"):
            bone["cubes"] = []


def validate_accessories(geo, hat=False):
    count = 0
    for bone in geo["bones"]:
        if bone["name"].startswith("elementAccessory."):
            pieces = bone["name"].split(".")
            assert len(pieces) == 3 and pieces[1] in MATERIALS, bone["name"]
            count += len(bone.get("cubes", []))
    assert count > 0, "Missing themed accessories"
    return count


def ring_shapes(cx, cy, cz, radius, *, thickness=0.25, segments=12, tilt=0):
    """An actual polygonal ornament ring, built from restrained narrow bars."""
    import math
    shapes=[]
    length=2*radius*math.sin(math.pi/segments)+thickness
    for i in range(segments):
        angle=i*360/segments
        r=math.radians(angle)
        x,y=cx+radius*math.sin(r),cy+radius*math.cos(r)
        shapes.append(box([x-length/2,y-thickness/2,cz],[length,thickness,thickness],
                          [tilt,0,-angle],[x,y,cz]))
    return shapes


def gem_shapes(cx,cy,cz,size=1.5):
    # A broad central facet with a tapered upper and lower face, three cubes.
    return [box([cx-size/2,cy-size/2,cz],[size,size,0.6],[0,0,45],[cx,cy,cz]),
            box([cx-0.3,cy+size*0.6,cz+0.1],[0.6,size*0.45,0.4]),
            box([cx-0.3,cy-size*1.05,cz+0.1],[0.6,size*0.45,0.4])]


def feather_fan(geo,label,side,height,parent):
    """One large and one small feather with solid, tapered pixel silhouettes."""
    shapes=[]
    for feather in range(2):
        x=side*(5.3+feather*1.7)
        start_y=34.5-feather
        length=height-feather*3
        pivot=[x,start_y,-0.35]
        rotation=[0,0,-side*(18+feather*14)]
        for step,w in enumerate((1,2.2,3,2.4,1.2)):
            shapes.append(box([x-w/2,start_y+step*length/5,-0.6],
                              [w,length/5+0.08,0.55],rotation,pivot))
        shapes += [box([x-0.18,start_y,-0.78],[0.36,length+1,0.35],rotation,pivot),
                   box([x-0.2,start_y+length,-0.6],[0.4,1.25,0.55],rotation,pivot)]
    ornament(geo,"wool",label,shapes,parent)


def add_reference_ornaments(geo,school,hat=False):
    """Integrated V4 accents chosen from the latest references, without dust."""
    if hat:
        parent="dyeHat1"
        if school in {"nature","earth"}:
            # Each leaf follows its own tapered cone section. A single fixed
            # vine frame would sink inside the wider section when the tip bends.
            widths=(10.8,9.1,7.3,5.6,3.8,2)
            heights=(3.4,3.2,3,2.8,2.5,2)
            y=31.6
            for i,(w,h) in enumerate(zip(widths,heights)):
                node=f"dyeHat{i+1}" if i<3 else f"dyeTailoredCone{i+1}"
                x=(-1 if i%2 else 1)*(w/2-0.7)
                shapes=[box([x-0.75,y+h*0.4,-w/2-0.65],[1.5,0.85,0.5],[0,0,(-1 if i%2 else 1)*25])]
                ornament(geo,"moss" if school=="earth" else "leaves",f"ClimbingHatLeaf{i+1}",shapes,node)
                y+=h-0.1
        elif school=="holy":
            ornament(geo,"gold","HatHalo",ring_shapes(0,37,-4.4,4.8,thickness=0.3,segments=12),"dyeHat2")
            ornament(geo,"gold","HatStar",[box([-0.35,33.7,-6.5],[0.7,4.5,0.4]),box([-2.25,35.6,-6.55],[4.5,0.7,0.4]),
                      box([-0.25,34.2,-6.65],[0.5,3.5,0.3],[0,0,45],[0,36,-6.65])],parent)
        elif school=="gravity":
            ornament(geo,"violet","OrbitHalo",ring_shapes(0,36.7,-4.6,4.8,thickness=0.25,segments=10,tilt=20),"dyeHat2")
        elif school=="void":
            ornament(geo,"violet","VoidOrbit",ring_shapes(0,37,-4.8,4.6,thickness=0.25,segments=10),"dyeHat2")
            ornament(geo,"crystal","VoidHatFocus",gem_shapes(0,34.2,-6.5,1.2),parent)
        elif school=="ice":
            shards=[]
            for i,x in enumerate((-4,-2,0,2,4)):
                h=3.2+(2-abs(i-2))*1.6
                shards.append(box([x-0.4,33,-5.8],[0.8,h,0.8],[0,0,x*3],[x,33,-5.4]))
            ornament(geo,"crystal","FiveCrownShards",shards,parent)
            ornament(geo,"crystal","BrimIcicles",[box([x-0.25,28.7+(abs(x)%2)*0.4,-9.6],[0.5,2.4,0.5]) for x in (-6,-3,0,3,6)],"armorHead")
        elif school=="wind":
            feather_fan(geo,"HugeFeatherFanLeft",-1,10,"dyeHat1")
            feather_fan(geo,"HugeFeatherFanRight",1,12,"dyeHat1")
            ornament(geo,"crystal","WindHatFocus",gem_shapes(0,32.8,-6.6,1.2),parent)
        elif school=="lightning":
            ornament(geo,"gold","HatLightningCrest",[box([-3,36,-5.5],[0.6,5,0.4],[0,0,-25],[-2.7,38.5,-5.5]),
                      box([-3,35.6,-5.55],[3.5,0.7,0.4]),box([0,32.5,-5.6],[0.6,4,0.4],[0,0,-25],[0.3,34.5,-5.6])],"dyeHat2")
            ornament(geo,"crystal","LightningHatFocus",gem_shapes(0,32.8,-6.6,1.3),parent)
        elif school=="water":
            ornament(geo,"crystal","HatWaveBand",[box([-5+i*1.3,33.4+(i%3)*0.55,-6.6],[1.4,0.6,0.45],[0,0,(i%3-1)*18]) for i in range(8)],parent)
        elif school=="arcane":
            ornament(geo,"violet","ArcaneHatCrystal",gem_shapes(0,34,-6.5,1.4),parent)
        return
    # A sparse, clearly sculpted diamond integrates the robe's central pendant.
    # The necklaces in V3 are retained where a clock, cross or eclipse matters.
    if school in {"summoning","water","wind","lightning","nature","earth","fire"}:
        material="gold" if school=="fire" else "moss" if school in {"earth","nature"} else "crystal"
        ornament(geo,material,"IntegratedCollarGem",gem_shapes(0,20.7,-4,1.3))
    if school in {"nature","earth"}:
        for side in (-1,1):
            leaves=[]
            for i in range(4):
                leaves.append(box([side*(3.8+i*0.15)-0.6,5+i*1.8,-3.35],[1.2,0.65,0.4],[0,0,side*28]))
            ornament(geo,"moss" if school=="earth" else "leaves",f"CoatClimbingVine{side}",leaves)
    if school=="wind":
        # Long broad scarf tails cross at the shoulder and sweep behind the coat.
        shapes=[box([-4.5,21,-3.8],[4.8,0.8,0.6],[0,0,-20],[-4.5,22.5,-3.8]),
                box([0,21,-3.8],[4.8,0.8,0.6],[0,0,20],[4.5,22.5,-3.8]),
                box([3.2,6,3.45],[1.8,17,0.4],[-10,0,-13],[4,23,3.45]),
                box([1.5,10,3.55],[1.4,13,0.4],[-12,0,-18],[2.2,23,3.55])]
        ornament(geo,"wool","SweepingScarfTails",shapes)


def tapered_prism(x,y,z,height,width=1.2):
    """Three broad steps form a single crystal point, with no fence bars."""
    return [box([x-width/2,y,z],[width,height*0.42,width*0.7]),
            box([x-width*0.34,y+height*0.4,z+width*0.11],[width*0.68,height*0.36,width*0.48]),
            box([x-width*0.16,y+height*0.75,z+width*0.24],[width*0.32,height*0.25,width*0.22])]


def add_native_accessories(geo,school,hat=False):
    """V5: restrained native-texture robes with recognizable vanilla accents.

    These accents deliberately avoid the V4 shell, multistep piping, polygonal
    halos and constructed feather fans. The robe/hat surfaces are Iron's native
    masked geometry; flowers and feathers keep their actual Minecraft pixels.
    """
    if school=="nature":
        if hat:
            flowers=[]
            for x,y,turn in ((-4.2,32.2,-12),(-2.2,31.7,14)):
                bloom=box([x,y,-5.95],[2.35,2.1,0],[0,0,turn],[x+1.175,y+1.05,-5.95],("north","south"))
                # Crop the actual blossom; long green stems read as a picket
                # fence when several full flower sprites sit on a narrow band.
                bloom["uv"]={face:{"uv":[24,0],"uv_size":[48,48]} for face in ("north","south")}
                flowers.append(bloom)
            ornament(geo,"petals","NativeDaisyFlowers",flowers,"dyeHat1")
            ornament(geo,"leaves","HatLeafBunch",[box([-5.2,31.3,-5.8],[1.7,0.55,1]),
                      box([-3.4,31.2,-5.85],[2,0.55,1]),box([-1.7,31.4,-5.8],[1.4,0.5,0.8])],"dyeHat1")
        else:
            for side in (-1,1):
                ornament(geo,"leaves",f"NativeShoulderLeaves{side}",
                          [box([side*6-1.5,23.55,-3.1],[3,0.65,2.3]),
                           box([side*6-1.2,23.95,-2.7],[2.4,0.5,1.8])],
                          "armorLeftArm" if side>0 else "armorRightArm")
            pouch(geo,"NativeHerbPouch",x=-7.2,y=9.5,width=2.5,height=3)
            ornament(geo,"leaves","HerbPouchSprig",[box([-6.3,12.3,-1.8],[0.8,2,0.8])])
    elif school=="ice":
        if hat:
            points=[]
            for x,height in ((-2.8,3.8),(0,5.5),(2.8,3.8)):
                points += [box([x-1,33.65,-5.8],[2,height*0.4,1]),
                           box([x-0.5,33.65+height*0.4,-5.65],[1,height*0.36,0.7]),
                           box([x-0.2,33.65+height*0.75,-5.45],[0.4,height*0.25,0.3])]
            ornament(geo,"frost","ThreeNativeIceProngs",points,"dyeHat1")
        else:
            ornament(geo,"frost","NativeIceClasp",[box([-0.65,19.55,-3.75],[1.3,1.3,0.5],[0,0,45],[0,20.2,-3.5]),
                      box([-0.17,18.9,-3.65],[0.34,0.55,0.35])])
            ornament(geo,"leather","ClaspAttachment",[box([-0.5,21.3,-3.45],[1,0.7,0.4])])
    elif school=="wind":
        if hat:
            # One sprite per feather. Mirror the large left plume so the
            # vanilla diagonal shaft attaches to the hat and points outward.
            main=box([-8.5,31.8,-5.8],[6,9,0],[0,0,8],[-3.2,31.8,-5.8],("north","south"))
            main["uv"]={face:{"uv":[96,0],"uv_size":[-96,96]} for face in ("north","south")}
            feather_shapes=[main,box([2.5,32,-5.8],[4,6,0],[0,0,-8],[2.5,32,-5.8],("north","south"))]
            ornament(geo,"feather","NativeHatFeathers",feather_shapes,"dyeHat1")
        else:
            ornament(geo,"feather","NativeScarfFeather",[box([-3.5,18.4,-3.45],[2,3.5,0],faces=("north","south"))])
            ornament(geo,"leather","NativeWindSatchel",[box([4.7,9.8,-1.7],[2.2,2.5,2.2]),box([4.6,12,-1.9],[2.4,0.55,2.5])])
    else:
        add_accessories(geo,school,hat)
        if hat and school=="earth":
            ornament(geo,"leaves","EarthHatSprig",[box([-3.5,31.5,-5.8],[1.8,0.6,1]),box([-2.4,32.1,-5.9],[1.3,0.5,0.8])],"dyeHat1")
        elif hat and school=="holy":
            ornament(geo,"gold","NativeHolyStar",[box([-0.3,31.3,-5.9],[0.6,2.6,0.3]),box([-1.3,32.3,-5.95],[2.6,0.6,0.3])],"dyeHat1")
        elif hat and school=="lightning":
            ornament(geo,"gold","NativeBoltPin",[box([-0.8,32,-5.9],[0.5,2,0.3],[0,0,20]),box([-0.6,31.7,-5.95],[1.6,0.5,0.3]),box([0.4,30.3,-5.9],[0.5,2,0.3],[0,0,20])],"dyeHat1")
        elif hat and school=="void":
            ornament(geo,"obsidian","NativeVoidHatFocus",[box([-0.7,31.6,-5.9],[1.4,1.8,0.4])],"dyeHat1")
