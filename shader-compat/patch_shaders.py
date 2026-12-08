"""Gera cópias das shaders com as nuvens do Cloud's Cloudy Clouds (código próprio: aetherfall_clouds.glsl).

Uso: python patch_shaders.py <pasta shaderpacks> [<pasta saída>]
Para cada BSL/Complementary achado cria "<nome> + Aetherfall Nuvens.zip" (o original não é tocado) e o .txt de
opções com as nuvens da própria shader desligadas (para não ficarem duas camadas de nuvem).
"""
import os
import re
import sys
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
SUFFIX = " + Aetherfall Nuvens"

# perfil por família: defines do nosso glsl e a opção que desliga as nuvens da shader
PROFILES = {
    # buffer: o colortex que o final.fsh da shader lê (a sombra das nuvens escurece ele antes do final)
    "bsl": {"defines": ["AF_SQRT_OUT", "AF_GAIN 0.55"], "option": ("CLOUDS", "0"), "buffer": 1},
    "complementary": {"defines": ["AF_GAMMA_OUT", "AF_GAIN 1.0"], "option": ("CLOUD_STYLE_DEFINE", "0"), "buffer": 3},
}

TEXTURES = """
# Aetherfall: texturas do Cloud's Cloudy Clouds (aetherfall_clouds.glsl). Ler elas faz o mod passar as nuvens para a shader.
customTexture.overcastData0=overcast:dynamic/cloud_data0
customTexture.overcastData1=overcast:dynamic/cloud_data1
customTexture.overcastDist=overcast:dynamic/cloud_dist
customTexture.overcastParams=overcast:dynamic/params
customTexture.overcastMap=overcast:dynamic/cloud_map
customTexture.overcastVolMist=overcast:dynamic/cloud_vol_mist
"""


def family(name):
    low = name.lower()
    if low.startswith("bsl"):
        return "bsl"
    if low.startswith("complementary"):
        return "complementary"
    return None


def patch(src, dst, fam):
    prof = PROFILES[fam]
    glsl = open(os.path.join(HERE, "aetherfall_clouds.glsl"), encoding="utf-8").read()
    shadow = open(os.path.join(HERE, "aetherfall_shadow.glsl"), encoding="utf-8").read()
    buf = prof["buffer"]
    svsh = "#version 130\n#define AF_VSH\n#include \"/aetherfall_shadow.glsl\"\n"
    sfsh = f"#version 130\n#define AF_FSH\n#define AF_SRC colortex{buf}\n/* DRAWBUFFERS:{buf} */\n#include \"/aetherfall_shadow.glsl\"\n"
    defs = "".join(f"#define {d}\n" for d in prof["defines"])
    vsh = "#version 130\n#define AF_VSH\n#include \"/aetherfall_clouds.glsl\"\n"
    fsh = f"#version 130\n#define AF_FSH\n{defs}#include \"/aetherfall_clouds.glsl\"\n"
    with zipfile.ZipFile(src) as zin, zipfile.ZipFile(dst, "w", zipfile.ZIP_DEFLATED) as zout:
        names = zin.namelist()
        root = next(n[: -len("shaders/shaders.properties")] for n in names if n.endswith("shaders/shaders.properties"))
        for n in names:
            data = zin.read(n)
            rel = n[len(root):]
            if rel == "shaders/world0/gbuffers_clouds.vsh":
                data = vsh.encode()
            elif rel == "shaders/world0/gbuffers_clouds.fsh":
                data = fsh.encode()
            elif rel in ("shaders/lib/settings.glsl", "shaders/lib/common.glsl"):
                # padrão da própria shader já sem as nuvens dela (funciona mesmo sem o .txt de opções)
                key, val = prof["option"]
                text = data.decode("utf-8", errors="surrogateescape")
                text = re.sub(r"(?m)^(\s*#define\s+" + key + r"\s+)-?\d+", lambda m: m.group(1) + val, text, count=1)
                data = text.encode("utf-8", errors="surrogateescape")
            elif rel == "shaders/shaders.properties":
                text = data.decode("utf-8", errors="surrogateescape")
                # o mod só passa as nuvens se o jogo não estiver com as nuvens desligadas pela shader
                text = re.sub(r"(?m)^(\s*)clouds\s*=\s*off\s*$", r"\1# clouds=off (Aetherfall: desligado para o mod de nuvens)", text)
                text += TEXTURES
                data = text.encode("utf-8", errors="surrogateescape")
            zout.writestr(zin.getinfo(n), data)
        zout.writestr(root + "shaders/aetherfall_clouds.glsl", glsl.encode("utf-8"))
        zout.writestr(root + "shaders/aetherfall_shadow.glsl", shadow.encode("utf-8"))
        # etapa extra depois de todas as da shader (elas vão até composite7)
        zout.writestr(root + "shaders/world0/composite90.vsh", svsh.encode())
        zout.writestr(root + "shaders/world0/composite90.fsh", sfsh.encode())


def options(src_txt, dst_txt, fam):
    key, val = PROFILES[fam]["option"]
    lines = []
    if os.path.exists(src_txt):
        lines = [l for l in open(src_txt, encoding="utf-8").read().splitlines() if not l.startswith(key + "=")]
    lines.append(f"{key}={val}")
    open(dst_txt, "w", encoding="utf-8").write("\n".join(lines) + "\n")


def main():
    src_dir = sys.argv[1]
    out_dir = sys.argv[2] if len(sys.argv) > 2 else src_dir
    for name in sorted(os.listdir(src_dir)):
        if not name.endswith(".zip") or SUFFIX in name:
            continue
        fam = family(name)
        if not fam:
            continue
        base = name[:-4]
        dst = os.path.join(out_dir, base + SUFFIX + ".zip")
        patch(os.path.join(src_dir, name), dst, fam)
        options(os.path.join(src_dir, name + ".txt"), dst + ".txt", fam)
        print("ok:", os.path.basename(dst))


if __name__ == "__main__":
    main()
