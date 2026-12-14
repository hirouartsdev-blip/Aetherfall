"""Add the verified fairy addon to the closed Epic Fight profile only."""
from pathlib import Path
import datetime, json, shutil, zipfile
import install_profile as base

PROFILE = Path(r'C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0 - Epic Fight (beta)')
REFERENCE = base.PROFILE


def main():
    profile=json.loads((PROFILE/'minecraftinstance.json').read_text(encoding='utf-8-sig'))
    assert profile['name']=='Aetherfall 2.0 - Epic Fight (beta)'
    assert profile['gameVersion']=='1.21.1'
    assert profile['baseModLoader']['name']=='neoforge-21.1.259'
    assert base.sha(base.SOURCE)==base.EXPECTED
    dependencies={}
    for name in ('IceAndFireCE-neoforge-2.0-beta.16-hiro-opt.1.jar','uranus-2.4-1.21.1-neoforge.jar',
                 'jupiter-2.3.4-1.21.1-neoforge.jar','architectury-13.0.11-neoforge.jar'):
        actual=base.sha(PROFILE/'mods'/name)
        assert actual==base.sha(REFERENCE/'mods'/name), f'Dependency differs: {name}'
        dependencies[name]=actual
    with zipfile.ZipFile(base.SOURCE) as archive:assert archive.testzip() is None
    target=PROFILE/'mods'/base.NAME
    if target.exists():
        assert base.sha(target)==base.EXPECTED
        print(json.dumps({'status':'already_installed','profile':str(PROFILE),'file':str(target),'sha256':base.EXPECTED}))
        return
    assert not list((PROFILE/'mods').glob('aetherfall-fairy-remaster*.jar')), 'Unexpected existing fairy addon.'
    base.PROFILE=PROFILE
    processes=base.process_guard()
    before=base.protected_hashes()
    stamp=datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%d-%H%M%SZ')
    backup=PROFILE/'backups'/('codex-fairy-remaster-epic-fight-'+stamp)
    backup.mkdir(parents=True,exist_ok=False)
    (backup/'protected-before.json').write_text(json.dumps(before,indent=2),encoding='utf-8')
    processes=base.process_guard()
    assert target.resolve().parent==(PROFILE/'mods').resolve()
    shutil.copy2(base.SOURCE,target)
    assert base.sha(target)==base.EXPECTED
    assert base.protected_hashes()==before, 'A protected file changed concurrently; inspect before proceeding.'
    receipt={'installedAtUtc':datetime.datetime.now(datetime.timezone.utc).isoformat(),
             'profile':str(PROFILE),'version':'0.1.1','installedFile':str(target),'sha256':base.EXPECTED,
             'replacedFiles':[],'backupDirectory':str(backup),'dependenciesMatchTestedProfile':dependencies,
             'protectedFilesVerifiedUnchanged':len(before),'otherJavaProcesses':processes,
             'validation':{'artifactTests':8,'isolatedClientStartup':'PASS','epicFightProfileWorldTest':False},
             'rollback':'With this profile closed, remove only this addon if its SHA256 still matches the receipt.'}
    data=json.dumps(receipt,ensure_ascii=False,indent=2)
    (backup/'receipt.json').write_text(data,encoding='utf-8')
    (backup/'REVERTER.txt').write_text('Com o perfil Epic Fight fechado, remover apenas:\n'+str(target)+'\nSHA256: '+base.EXPECTED+'\nNenhum arquivo anterior foi substituido.\n',encoding='utf-8')
    (base.ROOT/'dist/installation-receipt-epic-fight-0.1.1.json').write_text(data,encoding='utf-8')
    print(data)


if __name__=='__main__':main()
