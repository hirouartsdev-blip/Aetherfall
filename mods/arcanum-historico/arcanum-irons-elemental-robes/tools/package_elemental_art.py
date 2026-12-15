"""Crop/resize/place generated art in game assets; retain the original unchanged.

No texture painting: seals come from imagegen. Native garment textures stay in
Iron's mod. This script merges models and translations without deleting host keys.
"""
import json
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'src/main/resources/assets/arcanum'
SOURCE = ROOT / 'inspection/elemental-sigils-imagegen-source.png'
SCHOOLS = {
    'arcane': ('Arcane', 'Arcano'), 'earth': ('Earth', 'Terra'),
    'fire': ('Fire', 'Fogo'), 'gravity': ('Gravity', 'Gravidade'),
    'holy': ('Holy', 'Sagrado'), 'ice': ('Ice', 'Gelo'),
    'lightning': ('Lightning', 'Relâmpago'), 'nature': ('Nature', 'Natureza'),
    'necromancy': ('Necromancy', 'Necromancia'), 'summoning': ('Summoning', 'Invocação'),
    'time': ('Time', 'Tempo'), 'void': ('Void', 'Vazio'),
    'water': ('Water', 'Água'), 'wind': ('Wind', 'Vento'),
}
PIECES = {
    'hat': ('wizard_helmet_hat', (6, 7), 4, 'Wizard Hat', 'Chapéu'),
    'chestplate': ('wizard_chestplate', (6, 5), 5, 'Wizard Robe', 'Veste'),
    'leggings': ('wizard_leggings', (6, 4), 4, 'Wizard Leggings', 'Calças'),
    'boots': ('wizard_boots', (5, 9), 3, 'Wizard Boots', 'Botas'),
}
BONUSES = {
    'arcane': ('+2% spell power per piece', '+2% de poder mágico por peça'),
    'earth': ('+3% Nature spell power per piece', '+3% de poder de Natureza por peça'),
    'fire': ('+3% Fire spell power per piece', '+3% de poder de Fogo por peça'),
    'gravity': ('+3% Ender spell power per piece', '+3% de poder Ender por peça'),
    'holy': ('+3% Holy spell power per piece', '+3% de poder Sagrado por peça'),
    'ice': ('+3% Ice spell power per piece', '+3% de poder de Gelo por peça'),
    'lightning': ('+3% Lightning spell power per piece', '+3% de poder de Relâmpago por peça'),
    'nature': ('+3% Nature spell power per piece', '+3% de poder de Natureza por peça'),
    'necromancy': ('+3% Blood spell power per piece', '+3% de poder de Sangue por peça'),
    'summoning': ('+3% Evocation spell power per piece', '+3% de poder de Evocação por peça'),
    'time': ('+2% cooldown reduction per piece', '+2% de redução de recarga por peça'),
    'void': ('+3% Eldritch spell power per piece', '+3% de poder Eldritch por peça'),
    'water': ('+3% mana regeneration per piece', '+3% de regeneração de mana por peça'),
    'wind': ('+3% Wind spell power per piece', '+3% de poder de Vento por peça'),
}

def write_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')

source = Image.open(SOURCE).convert('RGBA')
manifest = []
for index, (school, names) in enumerate(SCHOOLS.items()):
    column, row = index % 7, index // 7
    box = (round(column * source.width / 7), 0 if row == 0 else 416,
           round((column + 1) * source.width / 7), 416 if row == 0 else source.height)
    cell = source.crop(box)
    bounds = cell.getchannel('A').getbbox()
    if not bounds: raise ValueError(f'Empty generated cell: {school}')
    symbol = cell.crop(bounds)
    scale = 14 / max(symbol.size)
    size = (max(1, round(symbol.width * scale)), max(1, round(symbol.height * scale)))
    symbol = symbol.resize(size, Image.Resampling.NEAREST)
    tile = Image.new('RGBA', (16, 16))
    tile.alpha_composite(symbol, ((16 - size[0]) // 2, (16 - size[1]) // 2))
    tile_path = ASSETS / f'textures/item/elemental_{school}_sigil.png'
    tile_path.parent.mkdir(parents=True, exist_ok=True)
    tile.save(tile_path)
    worn = Image.new('RGBA', (96, 96))
    worn.alpha_composite(tile, (0, 0))
    worn_path = ASSETS / f'textures/models/armor/sigils/{school}.png'
    worn_path.parent.mkdir(parents=True, exist_ok=True)
    worn.save(worn_path)
    for piece, (native, position, seal_size, _, _) in PIECES.items():
        overlay = Image.new('RGBA', (16, 16))
        overlay.alpha_composite(tile.resize((seal_size, seal_size), Image.Resampling.NEAREST), position)
        overlay.save(ASSETS / f'textures/item/elemental_{school}_{piece}_seal.png')
        model_path = ASSETS / f'models/item/{school}_robe_{piece}.json'
        # The actual geometry icons supersede the original reference sprites.
        if not model_path.exists():
            write_json(model_path, {'parent': 'minecraft:item/generated', 'textures': {
                'layer0': f'irons_spellbooks:item/{native}',
                'layer1': f'irons_spellbooks:item/{native}_overlay',
                'layer2': f'arcanum:item/elemental_{school}_{piece}_seal'}})
    manifest.append({'school': school, 'source_box': box, 'symbol_bounds_in_cell': bounds,
                     'icon_size': [16, 16], 'worn_canvas_size': [96, 96]})

for locale, language in [('en_us', 0), ('pt_br', 1)]:
    lang_path = ASSETS / f'lang/{locale}.json'
    lang = json.loads(lang_path.read_text(encoding='utf-8'))
    for school, names in SCHOOLS.items():
        for piece, (_, _, _, en, pt) in PIECES.items():
            title = f'{names[0]} {en}' if language == 0 else f'{pt} de Mago — {names[1]}'
            lang[f'item.arcanum.{school}_robe_{piece}'] = title
        lang[f'tooltip.arcanum.elemental_robe.{school}'] = BONUSES[school][language]
    lang['tooltip.arcanum.elemental_robe.wind_fallback'] = (
        '+3% Evocation spell power (without Wind Spellbooks)' if language == 0 else
        '+3% de poder de Evocação (sem Wind Spellbooks)')
    lang['recipe.arcanum.elemental_robe_attunement'] = (
        'Attune a student robe to an element' if language == 0 else 'Sintonizar veste com um elemento')
    write_json(lang_path, lang)
write_json(ROOT / 'inspection/elemental-art-manifest.json', manifest)
print('Packed 14 sigils and 56 source overlays; existing garment models preserved.')
