"""Package only our mod, sources, documentation and evidence; never third-party jars/worlds."""
from pathlib import Path
import csv, hashlib, json, re, shutil, zipfile

root=Path(__file__).resolve().parents[1]
version=re.search(r"version='1\.21\.1-([^']+)'",(root/'build.gradle').read_text(encoding='utf-8')).group(1)
out=root/'delivery'/version
out.mkdir(parents=True,exist_ok=True)

manifest=[{'file':p.name,'sha256':hashlib.sha256(p.read_bytes()).hexdigest()} for p in sorted((root/'local-mods').glob('*.jar'))]
(root/'scripts/dependencies.json').write_text(json.dumps(manifest,indent=2),encoding='utf-8')
runtime=root/'run-full/runtime-items.json'
if runtime.exists():
    shutil.copy2(runtime,root/'audit/registered_items.json')
    items=json.loads(runtime.read_text(encoding='utf-8'))
    with (root/'audit/registered_items.csv').open('w',encoding='utf-8-sig',newline='') as file:
        fields=['id','class','translationKey','defaultRarity','maxStack','maxDamage','expeditionRareDefault','defaultComponents','inspectionError']
        writer=csv.DictWriter(file,fieldnames=fields);writer.writeheader()
        for row in items:writer.writerow({**row,'defaultComponents':'|'.join(row.get('defaultComponents',[]))})
if (root/'run-full/runtime-spells.json').exists():shutil.copy2(root/'run-full/runtime-spells.json',root/'audit/registered_spells.json')
if (root/'run-full/runtime-structures.json').exists():
    shutil.copy2(root/'run-full/runtime-structures.json',root/'audit/registered_structures.json')
    rows=json.loads((root/'audit/registered_structures.json').read_text(encoding='utf-8'))
    with (root/'audit/registered_structures.csv').open('w',encoding='utf-8-sig',newline='') as file:
        writer=csv.DictWriter(file,fieldnames=['id','class','generatorType','step','adapterValidated']);writer.writeheader();writer.writerows(rows)

for name in ['LEIA-ME.txt','AUDITORIA.txt','TESTES.txt','PROMPT_BALANCEAMENTO.txt']:
    shutil.copy2(root/name,out/name)
shutil.copy2(root/'run-full/config/aetherfall_expeditions-common.toml',out/'aetherfall_expeditions-common.toml')
for p in (root/'build/libs').glob(f'aetherfall-expeditions-1.21.1-{version}*.jar'):shutil.copy2(p,out/p.name)
for p in (root/'run-visual/screenshots').glob('*.png'):shutil.copy2(p,out/p.name)
for name in ['mods.csv','estruturas.csv','registered_items.csv','registered_structures.csv']:
    if (root/'audit'/name).exists():shutil.copy2(root/'audit'/name,out/name)

source=out/f'aetherfall-expeditions-{version}-projeto.zip'
evidence={'full-wda-phase1-build','full-wda-restart-build','full-dungeoncrawl-phase1-build','full-dungeoncrawl-restart-build','visual-build','hotfix-0.1.1-build','hotfix-0.1.1-integration','hotfix-0.1.2-debris','hotfix-0.1.2-selector','hotfix-0.1.2-final-build','release-0.1.3-build'}
for log in (root/'test-results').glob('*.log'):
    if log.stem not in evidence:continue
    lines=log.read_text(encoding='utf-8',errors='replace').splitlines()
    proof=[line for line in lines if '[EXPEDITION_TEST]' in line or '[EXPEDITION_VISUAL]' in line or 'BUILD SUCCESSFUL' in line or 'BUILD FAILED' in line]
    if proof:log.with_suffix('.checks.txt').write_text('\n'.join(proof)+'\n',encoding='utf-8')
with zipfile.ZipFile(source,'w',zipfile.ZIP_DEFLATED) as archive:
    for folder in ['src','gradle','scripts','audit','test-results']:
        for p in sorted((root/folder).rglob('*')):
            if not p.is_file() or '__pycache__' in p.parts:continue
            # Keep concise proof logs; upstream diagnostics and inspected third-party bytecode
            # remain locally available and are not redistributed with our project.
            if folder=='test-results' and not ((p.name.endswith('.checks.txt') and p.name.removesuffix('.checks.txt') in evidence) or 'pass' in p.name.lower()):continue
            archive.write(p,p.relative_to(root))
    for name in ['build.gradle','settings.gradle','gradle.properties','gradlew','gradlew.bat','.gitignore','LEIA-ME.txt','AUDITORIA.txt','TESTES.txt','PROMPT_BALANCEAMENTO.txt']:
        archive.write(root/name,name)
    archive.write(root/'run-full/config/aetherfall_expeditions-common.toml','config/aetherfall_expeditions-common.toml')

hashes={p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(out.iterdir()) if p.is_file() and p.name!='SHA256.json'}
(out/'SHA256.json').write_text(json.dumps(hashes,indent=2,ensure_ascii=False),encoding='utf-8')
print(json.dumps({'delivery':str(out),'files':[{"name":p.name,"bytes":p.stat().st_size} for p in sorted(out.iterdir()) if p.is_file()]},ensure_ascii=False,indent=2))
