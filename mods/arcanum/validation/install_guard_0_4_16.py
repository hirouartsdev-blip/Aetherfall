from pathlib import Path
import hashlib
import json
import shutil
import zipfile

project = Path(__file__).resolve().parents[1]
profile = Path(r'C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0')
delivery = project / 'delivery/candidate-0.4.16-guard-two-hands'
backup = project.parent / 'arcanum-backups/guard-0.4.16-install'
source = project / 'build/libs/arcanum-1.21.1-0.4.16.jar'
delivery.mkdir(parents=True, exist_ok=True)
backup.mkdir(parents=True, exist_ok=True)

def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

with zipfile.ZipFile(source) as jar:
    assert jar.testzip() is None
    names = set(jar.namelist())
    assert 'dev/arcanum/irons/client/armedguard/ArmedGuardAttackClient.class' in names
    assert not any('guardvisualprobe' in name.lower() or '/editorprobe/' in name
                   or name.endswith('/ArmedGuardRuntimeProbe.class') for name in names)
    assert not any(name.startswith(('punchy/', 'traben/', 'net/spell_engine/', 'net/bettercombat/')) for name in names)
    for name in names:
        if name.endswith('.mixins.json'):
            config = json.loads(jar.read(name))
            package = config.get('package', '').replace('.', '/')
            for entry in config.get('mixins', []) + config.get('client', []) + config.get('server', []):
                assert package + '/' + entry.replace('.', '/') + '.class' in names, (name, entry)
    for old in (profile / 'mods').glob('arcanum-1.21.1-0.4.15.jar'):
        with zipfile.ZipFile(old) as previous:
            for name in previous.namelist():
                if name.startswith(('data/arcanum_visual_bridge/skills/', 'data/arcanum_visual_bridge/skill_trees/')):
                    assert jar.read(name) == previous.read(name), 'Changed existing skill data: ' + name

preserve = ['options.txt', 'config/iris.properties', 'config/punchy/punchy_config.json', 'config/emf_compat.json']
before = {name: sha(profile / name) for name in preserve if (profile / name).is_file()}
for name in before:
    target = backup / name
    target.parent.mkdir(parents=True, exist_ok=True)
    if not target.exists():
        shutil.copy2(profile / name, target)
removed = []
for old in (profile / 'mods').glob('arcanum-1.21.1-*.jar'):
    if old.name == source.name and sha(old) == sha(source):
        continue
    target = backup / old.name
    assert not target.exists(), 'Existing backup must not be overwritten: ' + str(target)
    shutil.move(str(old), target)
    removed.append(old.name)
target = profile / 'mods' / source.name
shutil.copy2(source, target)
assert sha(target) == sha(source)
assert before == {name: sha(profile / name) for name in before}
shutil.copy2(source, delivery / source.name)
shutil.copy2(project / 'build/libs/arcanum-1.21.1-0.4.16-sources.jar', delivery)
shutil.copy2(project / 'runs/armed-guard-0.4.14/armed-guard-runtime-probe.json', delivery)
report = {'version': '0.4.16', 'profile': str(profile), 'sha256': sha(source),
          'installed': True, 'previousJarsBackedUp': removed, 'backup': str(backup),
          'preservedFiles': before, 'visualTestPassed': False,
          'checks': {'guard': 586, 'motion': 1159, 'stance': 3625, 'wrist': 3282, 'firstPersonFrustum': 24600, 'weapons': 83,
                     'tapHold': 18458, 'allayRegression': 32557, 'serverRuntimeBaseline_0_4_14': 106, 'emfCancellation': 8}}
(delivery / 'STATUS.json').write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding='utf-8')
print(json.dumps({'installed': str(target), 'sha256': report['sha256'], 'backup': str(backup)}, ensure_ascii=False))
