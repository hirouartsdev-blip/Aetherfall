"""Assemble the explicitly reviewed armor-only selection. Does not install."""
from pathlib import Path
import hashlib, json
from PIL import Image

ROOT=Path(__file__).resolve().parent
def digest(path): return hashlib.sha256(path.read_bytes()).hexdigest()

def main():
    baseline=json.loads((ROOT/'approved-assets-0.2.0.json').read_text('utf-8'))
    # Preserve the exact two previously user-approved assets, never historical WIPs.
    baseline['assets']=baseline['assets'][:2]
    full=['electromancer','archevoker','priest','shadowwalker','cultist','plagued','wandering_magician','pumpkin','wizard','netherite']
    extras=['paladin_chestplate','boots_of_speed','infernal_sorcerer','tarnished','gold_crown']
    selections=[(n,'generated/armor-pixel/'+n+('-v3-final.png' if n=='netherite' else '-final.png')) for n in full]
    selections += [(n,'generated/accessories-pixel/'+n+'-final.png') for n in extras]
    selections += [(n,'generated/capes-pixel/'+n+'-final.png') for n in ['pyromancer_cape','electromancer_cape']]
    for name,relative in selections:
        source=ROOT/relative
        original=ROOT/'references/irons-armor'/f'{name}.png'
        assert source.exists() and original.exists(), name
        with Image.open(source) as image: size=list(image.size)
        baseline['assets'].append({
            'id':name,'archive_path':f'assets/irons_spellbooks/textures/models/armor/{name}.png',
            'source':relative,'sha256':digest(source),'size':size,'approved':True,
            'approval_note':'Production-reviewed by root and peer against approved Pyromancer and installed Whimscape references, within user-requested redraw. Not a separate user aesthetic sign-off.',
            'user_visual_approval':False,
            'validation':{'kind':'exact_alpha','original':str(original.relative_to(ROOT)).replace('\\','/'),
                          'original_sha256':digest(original),'protected_rects':[]}
        })
    assert len(baseline['assets'])==19
    baseline['description']="Aetherfall Companion 0.2.0 | Iron's: 12 trajes, 5 pecas avulsas e 2 capas. Pixel art inspirado em Whimscape."
    baseline['coverage_note']='Visual vestido dos 12 conjuntos registrados de Iron\'s Spells3.16.3, incluindo variante Wizard Hat; 5 pecas avulsas e2capas.19atlas. Icones de inventario, dragões e armaduras de outros mods ainda originais.'
    baseline['review_basis']='Latest flat pixel redraw after explicit user rejection of realistic cloth shading. Earlier armor-batch images and first red Netherite candidate excluded.'
    baseline['runtime_tested']=False
    (ROOT/'reviewed-assets-0.2.0.json').write_text(json.dumps(baseline,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print(json.dumps({'manifest':'reviewed-assets-0.2.0.json','textures':len(baseline['assets'])}))

if __name__=='__main__': main()
