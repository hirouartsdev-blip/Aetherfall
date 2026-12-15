from pathlib import Path
import argparse
import json
import shutil

project = Path(__file__).resolve().parents[1]
source = Path(r'C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0')
target = project / 'runs/guard-visual-profile-0.4.14'
parser = argparse.ArgumentParser()
parser.add_argument('--core-jar', type=Path)
args = parser.parse_args()
candidate = args.core_jar.resolve() if args.core_jar else None
if candidate is not None:
    assert candidate.parent == (project / 'build/libs').resolve() and candidate.is_file()
    assert candidate.name.startswith('arcanum-1.21.1-') and candidate.name.endswith('.jar')
    assert 'sources' not in candidate.name
target.mkdir(parents=True, exist_ok=True)
(target / 'mods').mkdir(exist_ok=True)
excluded = []
current_core_names = {jar.name for jar in (source / 'mods').glob('arcanum-1.21.1-*.jar')}
if candidate is not None:
    current_core_names = {candidate.name}
for stale in (target / 'mods').glob('arcanum-1.21.1-*.jar'):
    if stale.name not in current_core_names:
        archive = target / 'replaced-mods'
        archive.mkdir(exist_ok=True)
        assert not (archive / stale.name).exists()
        shutil.move(str(stale), archive / stale.name)
for jar in (source / 'mods').glob('*.jar'):
    if candidate is not None and jar.name.startswith('arcanum-1.21.1-'):
        continue
    if 'essential' in jar.name.lower() or 'guard-visual-probe' in jar.name:
        excluded.append(jar.name)
        continue
    dest = target / 'mods' / jar.name
    if not dest.exists() or dest.stat().st_size != jar.stat().st_size:
        shutil.copy2(jar, dest)
if candidate is not None:
    shutil.copy2(candidate, target / 'mods' / candidate.name)
for folder in ('config', 'resourcepacks', 'shaderpacks', 'defaultconfigs'):
    if (source / folder).is_dir():
        shutil.copytree(source / folder, target / folder, dirs_exist_ok=True)
options = (source / 'options.txt').read_text(encoding='utf-8')
changes = {'fullscreen': 'false', 'renderDistance': '4', 'simulationDistance': '4', 'maxFps': '60', 'pauseOnLostFocus': 'false'}
options = '\n'.join(key + ':' + changes[key] if ':' in line and (key := line.split(':', 1)[0]) in changes else line
                    for line in options.splitlines()) + '\n'
(target / 'options.txt').write_text(options, encoding='utf-8')
iris = target / 'config/iris.properties'
if iris.exists():
    iris.write_text(iris.read_text(encoding='utf-8').replace('enableShaders=true', 'enableShaders=false'), encoding='utf-8')
world = 'Arcanum-Guarda-Teste-0.4.14'
if not (target / 'saves' / world).exists():
    shutil.copytree(source / 'saves' / world, target / 'saves' / world)
probe = project / 'build/libs/arcanum-guard-visual-probe-0.4.14-test-only.jar'
shutil.copy2(probe, target / 'mods' / probe.name)
real_probe = source / 'mods' / probe.name
assert not real_probe.exists(), 'Temporary test add-on must not be installed in the production profile'

original = project.parent / 'ghibli-meadow/tools/launch_runtime_test.py'
code = original.read_text(encoding='utf-8')
code = code.replace('INSTANCE = Path(r"C:\\Users\\Alan\\curseforge\\minecraft\\Instances\\Aetherfall 2.0")',
                    'INSTANCE = Path(' + repr(str(target)) + ')')
code = code.replace('CACHE = ROOT / "validation" / "runtime-install"', 'CACHE = ROOT / "validation" / "guard-runtime"')
code = code.replace('DEPS = ROOT / "validation" / "runtime-deps"',
                    'DEPS = Path(' + repr(str(project.parent / 'ghibli-meadow/validation/runtime-deps')) + ')')
code = code.replace('not world.startswith("TesteShader")', 'world != "' + world + '"')
code = code.replace('Only TesteShader diagnostic world folders may be launched', 'Only the separate guard diagnostic world may be launched')
code = code.replace('TesteShader-Vidro', world).replace('MeadowShaderQA', 'ArcanumGuardQA').replace('MeadowLocalShaderQA', 'ArcanumLocalGuardQA')
code = code.replace('["-Xms2G", "-Xmx10G"]', '["-Xms1G", "-Xmx6G", "-XX:ActiveProcessorCount=4"]')
code = code.replace('"max_heap": "10G"', '"max_heap": "6G"')
(project / 'validation/launch_guard_visual.py').write_text(code, encoding='utf-8')
print(json.dumps({'testProfile': str(target), 'mods': len(list((target/'mods').glob('*.jar'))), 'excluded': excluded,
                  'productionProbeRemoved': not real_probe.exists(), 'productionConfigChanged': False}))
