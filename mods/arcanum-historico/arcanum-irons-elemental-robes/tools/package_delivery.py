"""Save a reviewable delivery without embedding any external mod jars."""
from pathlib import Path
import hashlib
import json
import re
import shutil
import zipfile

ROOT = Path(__file__).resolve().parents[1]
MOD_VERSION = re.search(r'^mod_version=(.+)$', (ROOT / 'gradle.properties').read_text(), re.MULTILINE).group(1).strip()
VERSION = '1.21.1-' + MOD_VERSION
OUT = ROOT / ('delivery/' + MOD_VERSION)
OUT.mkdir(parents=True, exist_ok=True)
FILES = [ROOT / f'build/libs/arcanum-{VERSION}.jar', ROOT / f'build/libs/arcanum-{VERSION}-sources.jar']
for file in FILES:
    shutil.copy2(file, OUT / file.name)
    with zipfile.ZipFile(file) as jar:
        if any(name.startswith('assets/irons_spellbooks/') or name.endswith('.jar') for name in jar.namelist()):
            raise ValueError('Unexpected bundled upstream resource or dependency')
        if not file.name.endswith('-sources.jar'):
            for geometry in sorted((ROOT / 'src/main/resources/assets/arcanum/geo').glob('*_robe_*.geo.json')):
                entry = geometry.relative_to(ROOT / 'src/main/resources').as_posix()
                if jar.read(entry) != geometry.read_bytes():
                    raise ValueError('Built JAR geometry is stale: ' + entry)
            current_assets = [ROOT / 'src/main/resources/assets/arcanum/robe_accessory_materials.json']
            current_assets.extend((ROOT / 'src/main/resources/assets/arcanum/models/item').glob('*_robe_*.json'))
            current_assets.extend((ROOT / 'src/main/resources/assets/arcanum/textures/item/robes').glob('*.png'))
            current_assets.extend((ROOT / 'src/main/resources/assets/arcanum/textures/models/armor/concept').glob('*.png'))
            for asset in sorted(current_assets):
                entry = asset.relative_to(ROOT / 'src/main/resources').as_posix()
                if jar.read(entry) != asset.read_bytes():
                    raise ValueError('Built JAR robe resource is stale: ' + entry)
source_zip = OUT / 'arcanum-elemental-robes-project.zip'
with zipfile.ZipFile(source_zip, 'w', compression=zipfile.ZIP_DEFLATED) as archive:
    for part in ['src', 'gradle', 'tools', 'scripts', 'docs']:
        for file in sorted((ROOT / part).rglob('*')):
            if file.is_file() and '__pycache__' not in file.parts:
                archive.write(file, file.relative_to(ROOT).as_posix())
    final_preview = ROOT / 'inspection/elemental-robes-v6'
    for file in sorted(final_preview.rglob('*')):
        relative = file.relative_to(final_preview).as_posix().lower()
        if (file.is_file() and file.suffix.lower() != '.zip'
                and not any(word in relative for word in ('candidate', 'alpha-check', 'rejected'))):
            archive.write(file, file.relative_to(ROOT).as_posix())
    concept_evidence = ['nature-ice-wind-concept.png', 'prompt.txt',
                        'cloth-imagegen-source.png', 'details-imagegen-source.png',
                        'cloth-prompt.txt', 'details-prompt.txt', 'atlas-provenance.json']
    for name in concept_evidence:
        file = ROOT / 'inspection/elemental-concepts-v6' / name
        archive.write(file, file.relative_to(ROOT).as_posix())
    for name in ['inspection/elemental-art-manifest.json',
                 'inspection/elemental-robes/resource-verification.json']:
        file = ROOT / name
        if file.is_file():
            archive.write(file, file.relative_to(ROOT).as_posix())
    for name in ['README.md', 'build.gradle', 'settings.gradle', 'gradle.properties', 'gradlew', 'gradlew.bat']:
        archive.write(ROOT / name, name)
checks = json.loads((ROOT / 'inspection/elemental-robes/resource-verification.json').read_text(encoding='utf-8'))
log = (ROOT / 'docs/ELEMENTAL_CONCEPT_ROBES_SERVER_VALIDATION.log').read_text(encoding='utf-8')
passed = re.search(r'ARCANUM_ELEMENTAL_ROBES_PROBE PASS checks=(\d+) recipes=56 schools=14', log)
if not checks['ok'] or passed is None:
    raise ValueError('Required validation evidence missing')
payload = {
    'version': VERSION, 'source_baseline': 'local arcanum-irons-next-integration 0.4.9 and elemental accessories 0.4.11',
    'school_sets': 14, 'elemental_pieces': 56, 'preserved_student_pieces': 4,
    'geometry_files': 28, 'recipes': 56, 'model_revision': 6, 'color_channels': ['cloth', 'trim', 'accessories'],
    'concept_sets': ['nature', 'ice', 'wind'], 'concept_atlas_resolution': [128, 128],
    'garment_texture': 'concept atlases for Nature/Ice/Wind; external Iron Wizard atlas for the other sets',
    'accessory_materials': len(json.loads((ROOT / 'src/main/resources/assets/arcanum/robe_accessory_materials.json').read_text())),
    'inventory_icons': 56,
    'validation': {'build': 'PASS', 'server_behavior_checks': int(passed.group(1)), 'resource_checks': checks['checks'],
                   'model_preview': 'actual geometry/UV software rasterization',
                   'minecraft_client_visual': 'not run'},
    'installed_to_minezinho': False,
    'files': [{'name': file.name, 'bytes': file.stat().st_size,
               'sha256': hashlib.sha256(file.read_bytes()).hexdigest()} for file in [*map(lambda f: OUT/f.name, FILES), source_zip]],
}
(OUT / 'manifest.json').write_text(json.dumps(payload, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
print(json.dumps(payload, ensure_ascii=False))
