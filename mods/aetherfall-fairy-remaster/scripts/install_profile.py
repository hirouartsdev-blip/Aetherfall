"""Install only the fairy addon into the named closed Aetherfall profile."""
from pathlib import Path
import datetime, hashlib, json, re, shutil, subprocess, zipfile
from read_process_directory import process_directory

ROOT = Path(__file__).resolve().parents[1]
PROFILE = Path(r'C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0')
NAME = 'aetherfall-fairy-remaster-1.21.1-0.1.1.jar'
OLD_NAME = 'aetherfall-fairy-remaster-1.21.1-0.1.0.jar'
SOURCE = ROOT/'build/libs'/NAME
EXPECTED = '0b945a8d7ea68f4052f710137f56e6967d8f5c581c736f3644dab91c8e8c61cd'
OLD_EXPECTED = 'e88994f4a586b642f39d6dda0eca67662cb27be19989cace5f96a24c0345fcc1'
IAF_EXPECTED = 'bec2a833246a051425ce9c00ceec913a9ac5f342557ed7266cf698a1e73981a0'


def sha(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream,'sha256').hexdigest()


def targets_profile(directory, command):
    target=PROFILE.resolve()
    if directory==target or directory.is_relative_to(target):return True
    match=re.search(r'--gameDir(?:=|\s+)(?:"([^"]+)"|(\S+))',command,re.I)
    if match:
        raw=Path(match.group(1) or match.group(2))
        game=(raw if raw.is_absolute() else directory/raw).resolve()
        return game==target or game.is_relative_to(target)
    return False


def process_guard():
    query = "Get-CimInstance Win32_Process | Where-Object { $_.Name -in @('java.exe','javaw.exe') } | Select-Object ProcessId,Name,CommandLine | ConvertTo-Json -Compress"
    result = subprocess.run(['powershell.exe','-NoProfile','-Command',query],capture_output=True,text=True,check=True)
    rows = json.loads(result.stdout) if result.stdout.strip() else []
    if isinstance(rows,dict): rows=[rows]
    audit=[]
    for row in rows:
        directory=Path(process_directory(row['ProcessId'])).resolve()
        command=row.get('CommandLine') or ''
        if targets_profile(directory,command):
            raise RuntimeError('Aetherfall target profile is running; no changes made.')
        # A concrete other profile or the isolated build is identified, not guessed from a masked command line.
        build_tool=any(main in command for main in ('org.gradle.wrapper.GradleWrapperMain','org.gradle.launcher.daemon.bootstrap.GradleDaemon','worker.org.gradle.process.internal.worker.GradleWorkerMain'))
        identified = (build_tool or (directory/'minecraftinstance.json').is_file() or directory.is_relative_to(ROOT)
                      or ((directory/'options.txt').is_file() and (directory/'mods').is_dir()
                          and (directory/'logs').is_dir()))
        if not identified:
            raise RuntimeError(f'Unidentified Java process {row["ProcessId"]}; no changes made.')
        audit.append({'pid':row['ProcessId'],'directory':str(directory),'classification':'other_profile_or_isolated_build'})
    return audit


def protected_hashes():
    paths=[]
    for folder in ('mods','resourcepacks','shaderpacks','config','defaultconfigs'):
        base=PROFILE/folder
        if base.exists(): paths.extend(p for p in base.rglob('*') if p.is_file() and p.name not in {NAME,OLD_NAME})
    paths.extend(p for p in (PROFILE/'options.txt',PROFILE/'minecraftinstance.json') if p.is_file())
    return {str(p.relative_to(PROFILE)):sha(p) for p in sorted(paths)}


def main():
    profile=json.loads((PROFILE/'minecraftinstance.json').read_text(encoding='utf-8-sig'))
    assert profile['name']=='Aetherfall 2.0' and profile['gameVersion']=='1.21.1'
    assert profile['baseModLoader']['name']=='neoforge-21.1.259'
    assert sha(SOURCE)==EXPECTED
    assert sha(PROFILE/'mods/IceAndFireCE-neoforge-2.0-beta.16-hiro-opt.1.jar')==IAF_EXPECTED
    target=PROFILE/'mods'/NAME
    old=PROFILE/'mods'/OLD_NAME
    assert not target.exists(), 'Already installed; inspect current receipt before changing it.'
    assert list((PROFILE/'mods').glob('aetherfall-fairy-remaster*.jar'))==[old], 'Unexpected fairy addon set.'
    assert sha(old)==OLD_EXPECTED, 'Installed fairy addon differs from the verified 0.1.0 release.'
    assert target.resolve().is_relative_to((PROFILE/'mods').resolve())
    with zipfile.ZipFile(SOURCE) as archive:
        assert archive.testzip() is None
        names=archive.namelist()
        assert not any('clientcheck' in p.lower() for p in names)
        for i in range(5): assert f'assets/iceandfire/textures/entity/pixie/pixie_{i}.png' in names
    startup=json.loads((ROOT/'run-client-check/clientcheck-result.json').read_text())
    assert startup['status']=='PASS'
    processes=process_guard()
    before=protected_hashes()
    stamp=datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%d-%H%M%SZ')
    backup=PROFILE/'backups'/('codex-fairy-remaster-'+stamp)
    backup.mkdir(parents=True,exist_ok=False)
    (backup/'protected-before.json').write_text(json.dumps(before,indent=2),encoding='utf-8')
    shutil.copy2(old,backup/OLD_NAME)
    assert sha(backup/OLD_NAME)==OLD_EXPECTED
    processes=process_guard()
    shutil.copy2(SOURCE,target)
    assert sha(target)==EXPECTED
    assert old.resolve().parent==(PROFILE/'mods').resolve() and sha(old)==OLD_EXPECTED
    old.unlink()
    after=protected_hashes()
    assert after==before, 'A protected file changed concurrently; inspect inventories before further changes.'
    receipt={
        'installedAtUtc':datetime.datetime.now(datetime.timezone.utc).isoformat(),
        'profile':str(PROFILE),'action':'replace_fairy_addon_0.1.0_with_0.1.1','installedFile':str(target),
        'sha256':EXPECTED,'replacedFiles':[{'path':str(old),'sha256':OLD_EXPECTED,'backup':str(backup/OLD_NAME)}], 'backupDirectory':str(backup),
        'protectedFilesVerifiedUnchanged':len(before),'otherJavaProcesses':processes,
        'validation':{'unitTests':8,'isolatedClientStartup':'PASS','nativeVertexAndUvParity':'PASS',
                      'fullProfileWorldTest':False,'shaderVisualTest':False},
        'rollback':'With the target game closed, remove only the installedFile if its hash matches, then restore the backed-up 0.1.0 JAR.'}
    text=json.dumps(receipt,ensure_ascii=False,indent=2)
    (backup/'receipt.json').write_text(text,encoding='utf-8')
    delivery=ROOT/'dist';delivery.mkdir(exist_ok=True)
    shutil.copy2(SOURCE,delivery/NAME)
    previous_receipt=delivery/'installation-receipt.json'
    if previous_receipt.exists():shutil.copy2(previous_receipt,delivery/'installation-receipt-0.1.0.json')
    previous_receipt.write_text(text,encoding='utf-8')
    (delivery/'installation-receipt-0.1.1.json').write_text(text,encoding='utf-8')
    (backup/'REVERTER.txt').write_text('Com o Aetherfall 2.0 fechado, remova apenas este arquivo:\n'+str(target)+'\nSHA256 esperado: '+EXPECTED+'\nDepois copie o JAR 0.1.0 desta pasta de backup para a pasta mods. Para voltar ao visual original do Ice and Fire, remova o complemento sem restaurar a versao anterior.\n',encoding='utf-8')
    print(text)


if __name__=='__main__':main()
