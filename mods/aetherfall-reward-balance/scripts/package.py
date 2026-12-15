from pathlib import Path
from zipfile import ZipFile,ZIP_DEFLATED
import json,hashlib,shutil
ROOT=Path(__file__).resolve().parents[1]; OUT=ROOT/'delivery';OUT.mkdir(exist_ok=True)
DEST=OUT/'Aetherfall-Recompensas-0.1.0';DEST.mkdir(exist_ok=True)
def copy(src,dest):
    dest.parent.mkdir(parents=True,exist_ok=True);shutil.copy2(src,dest)
jar=ROOT/'build/libs/aetherfall-reward-balance-1.21.1-0.1.0.jar'
copy(jar,DEST/'mods'/jar.name)
sourcejar=ROOT/'build/libs/aetherfall-reward-balance-1.21.1-0.1.0-sources.jar';copy(sourcejar,DEST/'fonte'/sourcejar.name)
copy(ROOT/'src/main/resources/default-policy.json',DEST/'config/aetherfall-rewards.json')
for folder in ('docs','reports'):
    for p in (ROOT/folder).rglob('*'):
        if p.is_file():copy(p,DEST/p.relative_to(ROOT))
copy(ROOT/'README.md',DEST/'LEIA-ME.md')
copy(ROOT/'LICENSE',DEST/'LICENSE')
for name in ('Instalar.ps1','Reverter.ps1'):copy(ROOT/'scripts'/name,DEST/'scripts'/name)
for name in ('test-copy-manifest.json','baseline-config-manifest.json','baseline-inventory.json'):
    copy(ROOT/'audit'/name,DEST/'reports'/name)
for name in ('last-run','full-run','lootr-phase1','lootr-restart','routes','extra-routes','loot-simulation','expedition-simulation','container-pity-simulation','runtime-registry','loot-table-registry','installation'):
    p=ROOT/'validation'/f'{name}.json';copy(p,DEST/'validation'/p.name)
for name in ('server-validation-final.log','server-validation-routes-final.log','build-final.log'):
    if (ROOT/name).exists():copy(ROOT/name,DEST/'validation'/name)
dependencies=[{'file':p.name,'sha256':hashlib.sha256(p.read_bytes()).hexdigest(),'purpose':'compileOnly API; obtain original from installed profile, not redistributed'} for p in (ROOT/'local-mods').glob('*.jar')]
(ROOT/'DEPENDENCIAS.json').write_text(json.dumps(dependencies,indent=2)+'\n',encoding='utf-8');copy(ROOT/'DEPENDENCIAS.json',DEST/'fonte/DEPENDENCIAS.json')
with ZipFile(DEST/'fonte/codigo-fonte.zip','w',ZIP_DEFLATED,compresslevel=7) as z:
    for folder in ('src','gradle','scripts'):
        for p in (ROOT/folder).rglob('*'):
            if p.is_file() and '__pycache__' not in p.parts:z.write(p,p.relative_to(ROOT))
    for name in ('README.md','LICENSE','build.gradle','settings.gradle','gradle.properties','gradlew','gradlew.bat','DEPENDENCIAS.json'):
        if (ROOT/name).exists():z.write(ROOT/name,name)
files={p.relative_to(DEST).as_posix():hashlib.sha256(p.read_bytes()).hexdigest() for p in DEST.rglob('*') if p.is_file() and p.name!='SHA256.json'}
(DEST/'SHA256.json').write_text(json.dumps(files,indent=2)+'\n',encoding='utf-8')
archive=OUT/'Aetherfall-Recompensas-0.1.0.zip'
with ZipFile(archive,'w',ZIP_DEFLATED,compresslevel=7) as z:
    for p in DEST.rglob('*'):
        if p.is_file():z.write(p,Path(DEST.name)/p.relative_to(DEST))
print(archive,archive.stat().st_size,'bytes')
