"""Compose independently reviewed pixel variants without editing source textures."""
from pathlib import Path
import hashlib
import json
import numpy as np
from PIL import Image, ImageDraw, ImageFont
from armor_catalog import CAT, load, render

REVIEWED = {
    'cultist': {
        'label': 'Cultista',
        'sha256': '13e54024dcdae42717856f246fd6445ac0b9191433a6acc87a6aa850bca318de',
        'assessment': 'Brighter burgundy flat cloth, hard stepped hood/back highlights and restrained bone/gold details. Original skull mask remains intentional. No crop or smooth realistic folds observed in four views.'},
    'plagued': {
        'label': 'Traje da Peste',
        'sha256': '4a0cdbbc7fce4e0bcd3bc425be58a845564ff4941dbf34bb326a82898c410bc7',
        'assessment': 'Dark green-black cloth with angular graphite clusters, cream native beak, muted purple legwrap and brown cuffs. Intentionally dark but readable; no rounded cloth gradients observed in four views.'},
    'wandering_magician': {
        'label': 'Mago Viajante',
        'sha256': '2051ffd16739632aa7929c903f2a4e415cacacd77d1694abaee9d3288258c4cd',
        'assessment': 'Periwinkle cloak with broad irregular stepped highlights, mustard trim, olive vest and brown leather. More vibrant than source, with coherent flat material groups. Islands appear aligned in all four views.'},
}


def main():
    project = Path(__file__).resolve().parent.parent
    folder = project / 'generated/armor-pixel'
    board = Image.new('RGB', (1200, 1260), (24, 32, 32))
    d = ImageDraw.Draw(board)
    title = ImageFont.truetype('C:/Windows/Fonts/segoeuib.ttf', 29)
    font = ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf', 21)
    small = ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf', 18)
    d.text((25, 18), 'Aetherfall · mais três armaduras em pixel art', font=title, fill='#e7e4cf')
    d.text((25, 61), 'Originais em cima. Novas versões embaixo.', font=small, fill='#b8c6af')
    d.text((25, 132), 'ORIGINAIS', font=small, fill='#b8c6af')
    d.text((25, 677), 'NOVAS VERSÕES', font=small, fill='#d2d9a8')
    results = []
    for col, (name, review) in enumerate(REVIEWED.items()):
        spec, geo, original, faces, gb, tb = load(name)
        path = folder / (name + '-final.png')
        sha = hashlib.sha256(path.read_bytes()).hexdigest()
        if sha != review['sha256']:
            raise ValueError(f'{name}: candidate changed since manual review')
        candidate = Image.open(path).convert('RGBA')
        if candidate.size != original.size:
            raise ValueError(f'{name}: dimensions mismatch')
        a = np.asarray(candidate)
        o = np.asarray(original)
        if not np.array_equal(a[:, :, 3], o[:, :, 3]):
            raise ValueError(f'{name}: source alpha mismatch')
        d.text((col * 400 + 20, 97), review['label'], font=font, fill='#e7e4cf')
        board.paste(render(faces, original, size=(400, 500)), (col * 400, 165))
        board.paste(render(faces, candidate, size=(400, 500)), (col * 400, 710))
        rgb, count = np.unique(a[:, :, :3][a[:, :, 3] > 25], axis=0, return_counts=True)
        results.append({
            'family': name, 'label': review['label'], 'candidate': str(path),
            'sha256': sha, 'nativeDimensions': list(candidate.size), 'exactSourceAlpha': True,
            'missingVisiblePixels': 0, 'addedVisiblePixels': 0,
            'visibleRGBCount': len(rgb),
            'top14ColorCoverage': float(sum(sorted(count, reverse=True)[:14]) / sum(count)),
            'fourViewReview': str(CAT / 'reviews' / f'{name}.{name}-final-{sha[:12]}.all-views.png'),
            'manualVisualAssessment': review['assessment'], 'userArtApprovalRecorded': False,
        })
    d.text((25, 1227), 'Prévia fora do jogo. Pontilhado entre botas: superfícies nativas sobrepostas na pose estática.', font=small, fill='#aebea9')
    tag = hashlib.sha256(''.join(r['sha256'] for r in results).encode()).hexdigest()[:12]
    target = CAT / f'armor-pixel-next3-comparison-{tag}.png'
    board.save(target)
    report = {
        'comparison': str(target), 'models': results,
        'references': ['generated/pyromancer-final.png', 'references/whim-diamond.png'],
        'visualConclusion': 'Flat color masses and hard stepped shading are consistent with the approved Pyromancer direction, avoiding the rejected rounded realistic cloth treatment.',
        'paletteQualification': 'Visual flat-pixel assessment only. Native generated RGB palettes contain microvariations and are not literal fourteen-color palettes.',
        'runtimeTest': False, 'geometryChanged': False,
        'renderLimitations': 'Static orthographic software preview using installed GEO mapping, default tint, nearest sampling and neutral mannequin. No Minecraft lighting, shaders, equip, animation, glint or in-game result established.',
    }
    target.with_suffix('.json').write_text(json.dumps(report, indent=2), encoding='utf-8')
    print(target)
    print(json.dumps(results, indent=2))


if __name__ == '__main__':
    main()
