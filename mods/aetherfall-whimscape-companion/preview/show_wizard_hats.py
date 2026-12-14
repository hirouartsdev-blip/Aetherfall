"""Render installed artwork on native models without changing pack or atlases."""
from pathlib import Path
from io import BytesIO
import hashlib
import json
import zipfile

from PIL import Image, ImageDraw, ImageFont
from armor_catalog import load, TEX
from build_preview import render, JAR

ROOT = Path(__file__).resolve().parent
PACK = Path(r'C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0\resourcepacks\Aetherfall-Whimscape-Companion-0.2.0-mc1.21.1.zip')
OUT = ROOT / 'catalog' / 'wizard-white-hat-and-wandering.png'


def wizard_with_hat(dye):
    _, geo, _, faces, _, _ = load('wizard', dye=dye)
    _, _, _, hat_faces, _, _ = load('wizard_hat', dye=dye)
    parents = {bone['name']: bone.get('parent') for bone in geo['bones']}

    def is_head(name):
        while name:
            if name == 'armorHead':
                return True
            name = parents.get(name)
        return False

    body = [face for face in faces if not is_head(face['bone'])]
    assert body and hat_faces and len(body) < len(faces)
    return body + hat_faces


def main():
    white = (255, 255, 255)
    blue = (184, 229, 243)
    with zipfile.ZipFile(PACK) as archive:
        source = {name: archive.read(TEX + name + '.png')
                  for name in ('wizard', 'wandering_magician')}
    textures = {name: Image.open(BytesIO(data)).convert('RGBA')
                for name, data in source.items()}
    samples = [
        ('Mago · branco', 'Com capuz', load('wizard', dye=white)[3], 'wizard'),
        ('Mago · branco', 'Com chapéu', wizard_with_hat(white), 'wizard'),
        ('Mago · azul claro', 'Exemplo de tingimento', wizard_with_hat(blue), 'wizard'),
        ('Mago Viajante / Errante', 'Capuz próprio · sem variante de chapéu',
         load('wandering_magician')[3], 'wandering_magician'),
    ]
    board = Image.new('RGB', (1920, 870), '#182020')
    draw = ImageDraw.Draw(board)
    font = ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf', 25)
    small = ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf', 19)
    title = ImageFont.truetype('C:/Windows/Fonts/segoeuib.ttf', 29)
    draw.text((26, 20), 'Chapéu, capuz e cor do Mago', font=title, fill='#e7e4cf')
    draw.text((26, 64), 'Texturas da versão 0.2.0 instalada · modelos originais do Iron’s', font=small, fill='#bcc8b8')
    for index, (label, subtitle, faces, texture_name) in enumerate(samples):
        x = index * 480
        draw.text((x + 20, 115), label, font=font, fill='#e7e4cf')
        draw.text((x + 20, 155), subtitle, font=small, fill='#bcc8b8')
        shot = render(faces, textures[texture_name], size=(480, 650), zoom=1)
        board.paste(shot, (x, 180))
    draw.text((26, 836), 'Prévia fora do jogo. A cabeça cinza é o manequim; não representa uma skin de jogador.', font=small, fill='#bcc8b8')
    board.save(OUT)
    report = {
        'pack': str(PACK), 'packSha256': hashlib.sha256(PACK.read_bytes()).hexdigest(),
        'jar': str(JAR), 'jarSha256': hashlib.sha256(JAR.read_bytes()).hexdigest(),
        'textureSha256': {name: hashlib.sha256(data).hexdigest() for name, data in source.items()},
        'whitePreviewTint': white, 'bluePreviewTint': blue,
        'hatComposition': 'Wizard body with armorHead descendants removed; native wizard_hat armorHead descendants added.',
        'runtimeTest': False, 'profileModified': False, 'output': str(OUT),
    }
    OUT.with_suffix('.json').write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding='utf-8')
    print(json.dumps(report, ensure_ascii=False))


if __name__ == '__main__':
    main()
