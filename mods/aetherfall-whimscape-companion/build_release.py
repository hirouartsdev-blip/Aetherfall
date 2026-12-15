from pathlib import Path
import hashlib, json, zipfile
from PIL import Image

ROOT = Path(__file__).resolve().parent
OUT = ROOT / 'dist'
OUT.mkdir(exist_ok=True)
candidate = ROOT / 'generated/pyromancer-final.png'
audit = json.loads((ROOT / 'preview/pyromancer-final.candidate-audit.json').read_text())
assert Image.open(candidate).size == (96,96)
assert audit['missingPixels'] == 0
assert all(not row['usedBy'] for row in audit['addedPixels'])
pack_name = 'Aetherfall-Whimscape-Companion-0.1.0-mc1.21.1.zip'
mcmeta = {'pack':{'pack_format':34,'description':'Aetherfall Companion 0.1.0 | Etapa 1: traje de Piromante do Iron\u2019s. Redesenho para combinar com Whimscape. Cobertura parcial.'}}
credits = '''Aetherfall Whimscape Companion 0.1.0\nUso pessoal no perfil Aetherfall 2.0, Minecraft 1.21.1.\nConteudo: um atlas de armadura de Piromante do Iron's Spells, redesenhado com image_gen integrado.\nO atlas cobre o visual vestido do conjunto de armadura, exceto capa e icones de inventario.\nLayout e modelo pertencem ao mod original Iron's Spells 'n Spellbooks; nenhum modelo foi alterado.\nWhimscape de Kavast e uma referencia visual, mantida como pacote separado. Este complemento nao e oficial.\nA arte partiu do atlas instalado do Iron's e nao recebe aqui uma nova licenca de redistribuicao.\nGeracao final: generated/prompts.json, pyromancer_v2. Exportacao: 96x96, nearest-neighbor.\nAprovado apenas em revisao offline de UV e quatro vistas. Minecraft e BSL ainda nao testados.\n'''
with zipfile.ZipFile(OUT / pack_name,'w',zipfile.ZIP_DEFLATED) as z:
    z.writestr('pack.mcmeta',json.dumps(mcmeta,ensure_ascii=False,indent=2))
    z.writestr('CREDITS.txt',credits)
    z.write(candidate,'assets/irons_spellbooks/textures/models/armor/pyromancer.png')
with zipfile.ZipFile(OUT / pack_name) as z:
    assert z.testzip() is None
    assert set(z.namelist()) == {'pack.mcmeta','CREDITS.txt','assets/irons_spellbooks/textures/models/armor/pyromancer.png'}
result={'pack':pack_name,'sha256':hashlib.sha256((OUT/pack_name).read_bytes()).hexdigest(),'custom_texture_count':1,'runtime_tested':False,'source_texture_sha256':hashlib.sha256(candidate.read_bytes()).hexdigest(),'included':['irons_spellbooks:textures/models/armor/pyromancer.png'],'excluded':['Cryomancer trials: failed UV/alpha checks','Fire dragon trials: incomplete state-family and UV validation','Pyromancer v1: failed UV check'],'status':'offline-validated local test release'}
(OUT/'release.json').write_text(json.dumps(result,ensure_ascii=False,indent=2),encoding='utf-8')
print(json.dumps(result,ensure_ascii=True))
