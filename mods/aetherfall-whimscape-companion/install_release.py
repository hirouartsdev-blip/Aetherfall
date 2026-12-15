from pathlib import Path
import argparse, datetime, hashlib, json, re, shutil, subprocess, zipfile

ROOT=Path(__file__).resolve().parent
PROFILE=Path(r'C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0')
parser=argparse.ArgumentParser()
parser.add_argument('--allow-other-java-pid',type=int,action='append',default=[])
args=parser.parse_args()
allowed_other_java=set(args.allow_other_java_pid)
def sha(path): return hashlib.sha256(Path(path).read_bytes()).hexdigest()
def game_closed():
    q="Get-CimInstance Win32_Process | Where-Object { $_.Name -match '^javaw?\\.exe$' } | ForEach-Object { $_.ProcessId }"
    r=subprocess.run(['powershell.exe','-NoProfile','-Command',q],capture_output=True,text=True,check=True)
    running={int(x) for x in r.stdout.split()}
    assert running <= allowed_other_java, 'Unidentified Java process is running; verify target profile is closed.'

manifest=json.loads((ROOT/'third-party/manifest.json').read_text('utf-8-sig'))
release=json.loads((ROOT/'dist/release.json').read_text('utf-8'))
metadata=json.loads((PROFILE/'minecraftinstance.json').read_text('utf-8-sig'))
assert metadata['name']=='Aetherfall 2.0' and metadata['gameVersion']=='1.21.1'
assert metadata['baseModLoader']['forgeVersion']=='21.1.259'
game_closed()
options=PROFILE/'options.txt'
before=options.read_bytes()
pattern=rb'(?m)^resourcePacks:(\[[^\r\n]*\])'
m=re.search(pattern,before); assert m
old_order=json.loads(m.group(1))
assert old_order==manifest['active_pack_order_read_from_options'], 'Resourcepack selection changed; review again.'
sources=[(Path(c['file']['local_path']),c['file']['sha256'],c['slug']) for c in manifest['candidates']]
sources.append((ROOT/'dist'/release['pack'],release['sha256'],'aetherfall-companion'))
for src,digest,slug in sources:
    assert sha(src)==digest
    assert not (PROFILE/'resourcepacks'/src.name).exists(), 'Refuse to overwrite an existing resource pack.'
    with zipfile.ZipFile(src) as z: assert z.testzip() is None
new_order=old_order.copy()
for src,digest,slug in sources:
    entry='file/'+src.name
    if slug=='whimscape-exploration':
        new_order.insert(new_order.index('file/Whimscape_1.20.2-1.21.11_r6.zip'),entry)
    else: new_order.append(entry)
replacement=b'resourcePacks:'+json.dumps(new_order,ensure_ascii=True,separators=(',',':')).encode('ascii')
after=before[:m.start()]+replacement+before[m.end():]
assert re.sub(pattern,b'resourcePacks:[]',before)==re.sub(pattern,b'resourcePacks:[]',after)
protected=list((PROFILE/'mods').glob('*.jar'))+list((PROFILE/'resourcepacks').glob('*.zip'))
protected += [p for p in [PROFILE/'config/iris.properties',PROFILE/'config/DistantHorizons.toml'] if p.exists()]
baseline={str(p):sha(p) for p in protected}
stamp=datetime.datetime.now().strftime('%Y%m%d-%H%M%S')
backup=PROFILE/'backups'/('codex-whimscape-'+stamp)
backup.mkdir(parents=True,exist_ok=False)
(backup/'options.txt.before').write_bytes(before)
game_closed()
assert options.read_bytes()==before,'Options changed during preparation.'
installed=[]
for src,digest,slug in sources:
    dest=PROFILE/'resourcepacks'/src.name
    shutil.copyfile(src,dest)
    assert sha(dest)==digest
    installed.append({'name':src.name,'path':str(dest),'sha256':digest,'kind':slug})
assert options.read_bytes()==before,'Options changed during copy; do not overwrite.'
options.write_bytes(after)
assert options.read_bytes()==after
assert all(sha(Path(p))==h for p,h in baseline.items()),'A preexisting protected file changed.'
receipt={'timestamp':datetime.datetime.now().astimezone().isoformat(),'profile':str(PROFILE),'minecraft':'1.21.1','loader':'NeoForge 21.1.259','backup':str(backup),'installed':installed,'old_order':old_order,'new_order':new_order,'options_before_sha256':hashlib.sha256(before).hexdigest(),'options_after_sha256':sha(options),'only_options_resourcePacks_line_changed':True,'protected_hashes_verified':baseline,'runtime_tested':False,'custom_texture_count':1,'coverage_note':'Phase 1 only. Pyromancer wearable armor atlas; no custom Ice and Fire assets installed.'}
receipt['other_java_processes_explicitly_confirmed_by_user']=sorted(allowed_other_java)
(backup/'receipt.json').write_text(json.dumps(receipt,ensure_ascii=False,indent=2),encoding='utf-8')
(ROOT/'dist/installation-receipt.json').write_text(json.dumps(receipt,ensure_ascii=False,indent=2),encoding='utf-8')
shutil.copyfile(ROOT/'rollback.ps1',backup/'rollback.ps1')
print(json.dumps({'backup':str(backup),'installed':[x['name'] for x in installed],'verified_preexisting_files':len(baseline),'runtime_tested':False},ensure_ascii=True))
