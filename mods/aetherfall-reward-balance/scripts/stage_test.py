from pathlib import Path
import hashlib,json,shutil
ROOT=Path(__file__).resolve().parents[1]
PROFILE=Path(r'C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0')
TEST=ROOT/'test-instance';TEST.mkdir(exist_ok=True)
# Explicitly authorized by the user in this chat. Files stay in the snapshot, outside the active test mods directory.
OLD={'citadel-2.7.1-1.21.1.jar','curios-neoforge-9.1.4+1.21.0.jar'}
# Dedicated-server test: these clients are not part of server reward generation.
CLIENT_PREFIXES=('Essential_', 'iris-', 'irisveil-', 'colorwheel', 'sodium-', 'sodiumdynamiclights-', 'reeses-sodium-', 'entity_model_features-', 'entity_texture_features-', 'emf_compat_', 'punchy', 'skinlayers3d-', 'ImmediatelyFast-', 'do_a_barrel_roll-', 'ShoulderSurfing-', 'entityculling-', 'fallingleaves-', 'particular-', 'fast-ip-ping-', 'aero_cam_sync-', 'combattraces-', 'PickUpNotifier-', 'enhancedbossbars-', 'SimplyTooltips-')
manifest=[]
for source in (PROFILE/'mods').glob('*.jar'):
    status='authorized-old-version' if source.name in OLD else ('client-only-test-exclusion' if source.name.startswith(CLIENT_PREFIXES) else 'active')
    folder=TEST/('mods' if status=='active' else 'preserved-mods')
    folder.mkdir(exist_ok=True);dest=folder/source.name
    if not dest.exists():shutil.copy2(source,dest)
    manifest.append({'file':source.name,'status':status,'sha256':hashlib.sha256(source.read_bytes()).hexdigest()})
for folder in ('config','defaultconfigs','datapacks','moonlight-global-datapacks'):
    if (PROFILE/folder).exists():shutil.copytree(PROFILE/folder,TEST/folder,dirs_exist_ok=True)
(TEST/'config/aetherfall-rewards.json').write_bytes((ROOT/'src/main/resources/default-policy.json').read_bytes())
(TEST/'server.properties').write_text('online-mode=false\nserver-ip=127.0.0.1\nserver-port=25627\nlevel-name=reward-validation\nlevel-type=minecraft:flat\ngenerate-structures=false\nspawn-protection=0\nview-distance=2\nsimulation-distance=2\nmax-tick-time=-1\ninitial-enabled-packs=vanilla,mod_data\n',encoding='utf-8')
(ROOT/'audit/test-copy-manifest.json').write_text(json.dumps(manifest,indent=2)+'\n')
print('Preserved all',len(manifest),'jars; active in dedicated test:',sum(x['status']=='active' for x in manifest))
