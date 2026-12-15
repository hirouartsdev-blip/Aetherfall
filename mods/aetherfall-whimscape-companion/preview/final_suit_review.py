"""Hash-pinned review of twelve full suits; output previews only."""
from pathlib import Path
import hashlib
import json
import numpy as np
from PIL import Image, ImageDraw, ImageFont
from armor_catalog import CAT, load, render, render_named, protection, components
from pixel_first4_review import REVIEWED as FIRST4
from pixel_next3_review import REVIEWED as NEXT3

ROOT = Path(__file__).resolve().parent.parent
FIXED = {
    'pyromancer': ('Piromante', 'pyromancer-final.png', '85af70fd4abce1226832eb0e668402f0bd2e93b607a10746808c975447458389'),
    'cryomancer': ('Criomante', 'cryomancer-ivory-review.png', '29cd6fa773c094809f610f7e1e5457358d55e802d1c5354e9c934e9c5197fb71'),
    'electromancer': ('Eletromante', 'armor-pixel/electromancer-final.png', FIRST4['electromancer'][0]),
    'archevoker': ('Arqui-invocador', 'armor-pixel/archevoker-final.png', FIRST4['archevoker'][0]),
    'priest': ('Sacerdote', 'armor-pixel/priest-final.png', FIRST4['priest'][0]),
    'shadowwalker': ('Andarilho das Sombras', 'armor-pixel/shadowwalker-final.png', FIRST4['shadowwalker'][0]),
    'cultist': ('Cultista', 'armor-pixel/cultist-final.png', NEXT3['cultist']['sha256']),
    'plagued': ('Traje da Peste', 'armor-pixel/plagued-final.png', NEXT3['plagued']['sha256']),
    'wandering_magician': ('Mago Viajante', 'armor-pixel/wandering_magician-final.png', NEXT3['wandering_magician']['sha256']),
    'pumpkin': ('Mago da Abóbora', 'armor-pixel/pumpkin-final.png', '161822b8bf61a63dfb431b8fb837d12ec3ad16e3fa111b17e2bb031719d6fe79'),
    'wizard': ('Mago', 'armor-pixel/wizard-final.png', 'f46181720b368c8b77e2ecf6d40eb4872f365e5019e1ce4ef5f55327bea26755'),
    'netherite': ('Mago de Netherita', 'armor-pixel/netherite-v3-final.png', '88276ff82f68e527177408d9bbeb52c9ee72448fd47dcff5b81d1015c6299e7d'),
}
LAST3 = {
    'pumpkin': 'Deep wine-purple cloth, warm ochre trim and orange pumpkin use hard stepped clusters. Hat and torn garment silhouette are native geometry. No obvious seam discontinuity observed after source RGB fallback in four views.',
    'wizard': 'Large neutral cloth planes and angular dark clusters simplify the original mottled robe. Default blue comes from native dye multiply. Neutral, default and green offline previews confirm the modeled dye separation; no rounded realistic drapery observed.',
    'netherite': 'Version3 restores dark black-purple metal with broad hard-edged highlights. Red cloth and hat in default preview are native dye color, not red metal paint. Some native hat trim pixels remain from source fallback; no obvious misplaced patch or rounded realistic drapery observed.',
}
BG = (24, 32, 32)
TITLE = ImageFont.truetype('C:/Windows/Fonts/segoeuib.ttf', 29)
FONT = ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf', 21)
SMALL = ImageFont.truetype('C:/Windows/Fonts/segoeui.ttf', 18)


def retrieve(name, dye=None):
    label, relative, expected = FIXED[name]
    path = ROOT / 'generated' / relative
    actual = hashlib.sha256(path.read_bytes()).hexdigest()
    if actual != expected:
        raise ValueError(f'{name}: hash changed after manual review')
    spec, geo, source, faces, gb, tb = load(name, dye)
    candidate = Image.open(path).convert('RGBA')
    if candidate.size != source.size:
        raise ValueError(f'{name}: wrong native dimensions')
    return label, path, actual, spec, geo, source, faces, candidate, gb, tb


def audit_one(name):
    label, path, sha, spec, geo, source, faces, candidate, gb, tb = retrieve(name)
    s = np.asarray(source)
    c = np.asarray(candidate)
    visible_s = s[:, :, 3] > 25
    visible_c = c[:, :, 3] > 25
    prot = protection(geo, source, faces)['protectedPixelsXY']
    protected_filled = [[x, y] for x, y in prot if visible_c[y, x]]
    exact = bool(np.array_equal(s[:, :, 3], c[:, :, 3]))
    missing = int(np.count_nonzero(visible_s & ~visible_c))
    added = int(np.count_nonzero(~visible_s & visible_c))
    if name != 'pyromancer' and not exact:
        raise ValueError(f'{name}: source alpha differs')
    if missing or protected_filled:
        raise ValueError(f'{name}: lost visible source pixels or filled head openings')
    result = {
        'family': name, 'label': label, 'candidate': str(path), 'sha256': sha,
        'resource': 'assets/irons_spellbooks/textures/models/armor/' + spec['texture'],
        'modelResource': 'assets/irons_spellbooks/geo/' + spec['model'],
        'sourceTextureSha256': hashlib.sha256(tb).hexdigest(),
        'nativeDimensions': list(candidate.size), 'exactSourceAlpha': exact,
        'missingVisiblePixels': missing, 'addedVisiblePixels': added,
        'filledProtectedHeadPixels': protected_filled,
        'defaultDyeRGB': spec.get('defaultDye'),
        'userArtApprovalPreviouslyRecorded': name in ('pyromancer', 'cryomancer'),
        'independentOfflineVisualReview': 'pass', 'runtimeTest': False,
    }
    if name == 'pyromancer':
        # Check all three extra visible texels against all native UV rectangles.
        extras = [[int(x), int(y)] for y, x in np.argwhere(~visible_s & visible_c)]
        used = []
        for x, y in extras:
            for f in faces:
                uv = np.asarray(f['uv'])
                lo, hi = uv.min(0), uv.max(0)
                if lo[0] <= x + .5 < hi[0] and lo[1] <= y + .5 < hi[1]:
                    used.append([x, y, f['bone'], f['face']])
        if used:
            raise ValueError('Approved Pyromancer extra visible pixels now intersect modeled UV')
        result['alphaQualification'] = 'Approved original candidate retained: three extra visible pixels are outside every modeled UV face; native used source pixels have no losses. Its alpha is not byte-identical to source.'
        result['extraPixelsXY'] = extras
        result['extraPixelsIntersectingUV'] = used
    if name in FIRST4:
        result['visualAssessment'] = FIRST4[name][1]
    elif name in NEXT3:
        result['visualAssessment'] = NEXT3[name]['assessment']
    elif name in LAST3:
        result['visualAssessment'] = LAST3[name]
    else:
        result['visualAssessment'] = 'Previously approved color/art direction retained unchanged.'
    if name == 'wizard':
        result['modelVariants'] = [{'family': 'wizard_hat', 'modelResource': 'assets/irons_spellbooks/geo/wizard_armor_hat.geo.json', 'sameTextureSha256': sha}]
    return result


def compose_group(names, number):
    group_tag = hashlib.sha256(''.join(FIXED[n][2] for n in names).encode()).hexdigest()[:12]
    comparison = Image.new('RGB', (1600, 1260), BG)
    current = Image.new('RGB', (1600, 690), BG)
    d = ImageDraw.Draw(comparison)
    n = ImageDraw.Draw(current)
    heading = f'Aetherfall · armaduras {number}/3'
    d.text((25, 18), heading, font=TITLE, fill='#e7e4cf')
    d.text((25, 61), 'Originais em cima. Novas versões embaixo.', font=SMALL, fill='#b8c6af')
    d.text((25, 132), 'ORIGINAIS', font=SMALL, fill='#b8c6af')
    d.text((25, 677), 'NOVAS VERSÕES', font=SMALL, fill='#d2d9a8')
    n.text((25, 18), heading + ' · novas versões', font=TITLE, fill='#e7e4cf')
    for col, name in enumerate(names):
        label, path, sha, spec, geo, source, faces, candidate, gb, tb = retrieve(name)
        d.text((col * 400 + 20, 97), label, font=FONT, fill='#e7e4cf')
        n.text((col * 400 + 20, 70), label, font=FONT, fill='#e7e4cf')
        old_image = render(faces, source, size=(400, 500))
        new_image = render(faces, candidate, size=(400, 500))
        comparison.paste(old_image, (col * 400, 165))
        comparison.paste(new_image, (col * 400, 710))
        current.paste(new_image, (col * 400, 110))
    note = 'Prévia fora do jogo. Cores de tingimento padrão; capas não incluídas nesta prancha.'
    d.text((25, 1227), note, font=SMALL, fill='#aebea9')
    n.text((25, 646), note, font=SMALL, fill='#aebea9')
    before_path = CAT / f'final-suits-{number}-comparison-{group_tag}.png'
    new_path = CAT / f'final-suits-{number}-new-{group_tag}.png'
    comparison.save(before_path)
    current.save(new_path)
    return {'families': names, 'comparison': str(before_path), 'newOnly': str(new_path)}


def dye_sheet(name):
    options = [('Neutro · sem cor adicional', (255, 255, 255)), ('Cor padrão do mod', None), ('Exemplo · verde', (94, 180, 115))]
    board = Image.new('RGB', (1200, 1260), BG)
    d = ImageDraw.Draw(board)
    d.text((25, 18), FIXED[name][0] + ' · teste de tingimento', font=TITLE, fill='#e7e4cf')
    d.text((25, 61), 'Originais em cima. Novas versões embaixo. Multiplicação apenas nos ossos dye.', font=SMALL, fill='#b8c6af')
    d.text((25, 132), 'ORIGINAIS', font=SMALL, fill='#b8c6af')
    d.text((25, 677), 'NOVAS VERSÕES', font=SMALL, fill='#d2d9a8')
    for col, (label, tint) in enumerate(options):
        _, _, _, _, _, source, faces, candidate, _, _ = retrieve(name, tint)
        d.text((col * 400 + 20, 97), label, font=FONT, fill='#e7e4cf')
        board.paste(render(faces, source, size=(400, 500)), (col * 400, 165))
        board.paste(render(faces, candidate, size=(400, 500)), (col * 400, 710))
    d.text((25, 1227), 'Simulação offline da regra nativa. Não comprova equipar ou tingir dentro do Minecraft.', font=SMALL, fill='#aebea9')
    target = CAT / f'{name}-final-dye-test-{FIXED[name][2][:12]}.png'
    board.save(target)
    return str(target)


def main():
    audits = [audit_one(name) for name in FIXED]
    names = list(FIXED)
    sheets = [compose_group(names[i:i+4], i//4+1) for i in range(0, 12, 4)]
    dyes = {name: dye_sheet(name) for name in ('wizard', 'netherite')}
    hat = render_named('wizard_hat', ROOT / 'generated' / FIXED['wizard'][1])
    tag = hashlib.sha256(''.join(a['sha256'] for a in audits).encode()).hexdigest()[:12]
    report = {
        'fullSuitCount': 12, 'uniqueTextureCount': 12, 'suits': audits,
        'contactSheets': sheets, 'dyeTests': dyes, 'wizardHatReview': hat,
        'styleConclusion': 'New flat-pixel candidates use broad color groups and hard stepped shadows consistent with the approved Pyromancer direction; this is visual judgment rather than a literal fixed-palette claim.',
        'paletteQualification': 'Generated textures retain subtle RGB microvariations. No claim of fourteen exact colors is made.',
        'geometryChanged': False, 'sourceTexturesEditedByThisScript': False,
        'runtimeTest': False,
        'limitations': ['Static software render, not Minecraft.', 'Native default dye applied to dye-prefixed bones only.', 'Animation, glint, shaders, skin choice, actual equip and resource pack priority unverified.', 'Central boot stipple can result from native coplanar inflated cubes in this static renderer.', 'Capes and five accessories are reviewed separately, not included in twelve suit texture count.'],
    }
    target = CAT / f'final-12-suits-review-{tag}.json'
    target.write_text(json.dumps(report, indent=2), encoding='utf-8')
    print(json.dumps({'manifest': str(target), 'sheets': sheets, 'dyeTests': dyes, 'wizardHat': hat}, indent=2))


if __name__ == '__main__':
    main()
