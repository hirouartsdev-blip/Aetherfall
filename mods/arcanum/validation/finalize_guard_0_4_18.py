from pathlib import Path
import hashlib
import json
import shutil

project = Path(__file__).resolve().parents[1]
delivery = project / 'delivery/candidate-0.4.18-guard-two-hands'
qa = project / 'runs/guard-visual-profile-0.4.14'
profile = Path(r'C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0')
jar_name = 'arcanum-1.21.1-0.4.18.jar'

def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

source = project / 'build/libs' / jar_name
expected = sha(source)
for location in [profile / 'mods', qa / 'mods', delivery]:
    assert sha(location / jar_name) == expected, location
assert not any('guard-visual-probe' in p.name or 'guard_visual_probe' in p.name
               for p in (profile / 'mods').glob('*.jar'))
report = json.loads((qa / 'saves/Arcanum-Guarda-Teste-0.4.14/armed-guard-visual-probe.json').read_text(encoding='utf-8'))
movement = json.loads((qa / 'guard-visual-results/guard-movement-runtime.json').read_text(encoding='utf-8'))
assert report['confirmedCount'] == 3 and len(report['impacts']) == 3
assert all(h['blockConfirmed'] and h['clangConfirmed'] and h['mechanicsConfirmed']
           and h['healthBefore'] == h['healthAfter'] for h in report['impacts'])
assert movement['status'] == 'PASS' and movement['stateRestoredInSameCallback']
assert movement['heldForward'] == .2 and movement['releasedForward'] == 1.
log = (qa / 'logs/latest.log').read_text(encoding='utf-8', errors='replace')
assert 'ARCANUM_GUARD_VISUAL_CAPTURE PASS baselineImages=1 guardViews=3 validBlockImages=3 confirmedBlocks=3' in log

proof = delivery / 'visual-validation'
proof.mkdir(exist_ok=True)
names = ['guard-fp-baseline.png', 'guard-first-person.png', 'guard-third-person-front.png',
         'guard-third-person-back.png', 'guard-block-1.png', 'guard-block-2.png', 'guard-block-3.png']
for name in names:
    capture = qa / 'guard-visual-results' / name
    assert capture.stat().st_mtime > source.stat().st_mtime, 'Stale capture: ' + name
    shutil.copy2(capture, proof / name)
shutil.copy2(qa / 'guard-visual-results/guard-movement-runtime.json', proof)
shutil.copy2(qa / 'saves/Arcanum-Guarda-Teste-0.4.14/armed-guard-visual-probe.json', proof)
(proof / 'runtime-evidence.log').write_text('\n'.join(line for line in log.splitlines()
    if 'ARCANUM_GUARD_' in line) + '\n', encoding='utf-8')
status_path = delivery / 'STATUS.json'
status = json.loads(status_path.read_text(encoding='utf-8'))
status.update({
    'visualTestPassed': True,
    'testedJarSha256': expected,
    'isolatedFullPackJarCount': len(list((qa / 'mods').glob('*.jar'))),
    'qaOnlyAddonInstalledToProduction': False,
    'qaExcludedMod': 'Essential, offline fixture identity only',
    'testWeapon': 'minecraft:diamond_sword',
    'confirmedBlocks': 3,
    'validMetallicSoundEvents': 3,
    'soundEventEmissionVerified': True,
    'clientAudioRecordedOrHeard': False,
    'receivedClientBlockSerials': [1, 2, 3],
    'recoilCaptured': True,
    'bladeEdgeOrientationVerified': True,
    'approvedPosePreserved': True,
    'cameraAndFovRestored': True,
    'shadersEnabledInQa': False,
    'productionOptionsAndConfigsPreserved': True,
    'movementLiveEventVerified': True,
    'guardMovementMultiplier': .2,
    'sprintingWhileGuarding': False,
    'movementRestoredOnRelease': True,
    'physicalWalkingDistanceMeasured': False,
    'guardActivationFixture': report['guardActivationFixture'],
    'attackMethods': list(dict.fromkeys(h['attackMethod'] for h in report['impacts'])),
    'releaseNotes': ['Metallic clang with alternating pitch on confirmed blocks',
                     'Urgent block snapshots bypass periodic sync delay',
                     'Longer visible recoil, alternating wrist response',
                     'Guard handles physical melee before LOWEST auxiliary damage handlers',
                     'Shield-like 20 percent walking input, sprint disabled, immediate release restore'],
})
status_path.write_text(json.dumps(status, ensure_ascii=False, indent=2), encoding='utf-8')
(delivery / 'LEIA-ME.txt').write_text(
    'Arcanum 0.4.18 - guarda armada\n\n'
    'Instalado em Aetherfall 2.0. Abra novamente o perfil para carregar.\n'
    'Guarda: segure o botao direito com uma espada e a habilidade desbloqueada.\n'
    'Golpes fisicos frontais bloqueados produzem som metalico e reacao dos bracos.\n'
    'Durante a guarda: caminhada em 20%, sem corrida; solte para voltar ao normal.\n'
    'A postura e as definicoes da arvore de habilidades foram preservadas.\n\n'
    'Teste isolado com o modpack: 3 ataques nativos de jogador bloqueados sem perder vida,\n'
    '3 eventos de som, 3 reacoes recebidas e capturadas no cliente.\n'
    'Movimento validado no evento real de entrada; distancia fisica nao medida.\n'
    'A ativacao da guarda foi uma fixture de teste; os atacantes nao foram inseridos no mundo.\n'
    'Nao houve gravacao ou escuta do audio. Shaders desativados apenas no perfil de teste.\n'
    'O addon de teste nao acompanha nem foi instalado no perfil real.\n\n'
    'Backup: ' + status['backup'] + '\n'
    'SHA-256: ' + expected + '\n', encoding='utf-8')
print(json.dumps({'installed': True, 'version': status['version'], 'sha256': expected,
                  'visualPassed': True, 'movementPassed': True, 'confirmedBlocks': 3,
                  'proof': str(proof)}, ensure_ascii=False))
