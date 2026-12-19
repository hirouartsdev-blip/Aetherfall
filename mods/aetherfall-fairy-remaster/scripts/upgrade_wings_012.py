"""Targeted upgrade of the fairy addon in the two user-authorized profiles."""
from pathlib import Path
import argparse,datetime,json,shutil,zipfile
import install_profile as base

PROFILES=[Path(r'C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0'),
          Path(r'C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0 - Epic Fight (beta)')]
OLD='aetherfall-fairy-remaster-1.21.1-0.1.1.jar'
NEW='aetherfall-fairy-remaster-1.21.1-0.1.2.jar'
OLD_SHA='0b945a8d7ea68f4052f710137f56e6967d8f5c581c736f3644dab91c8e8c61cd'
IAF_SHA='bec2a833246a051425ce9c00ceec913a9ac5f342557ed7266cf698a1e73981a0'

def inspect(profile):
    base.PROFILE=profile;base.NAME=NEW;base.OLD_NAME=OLD
    meta=json.loads((profile/'minecraftinstance.json').read_text(encoding='utf-8-sig'))
    assert meta['name']==profile.name and meta['gameVersion']=='1.21.1'
    assert meta['baseModLoader']['name']=='neoforge-21.1.259'
    assert base.sha(profile/'mods/IceAndFireCE-neoforge-2.0-beta.16-hiro-opt.1.jar')==IAF_SHA
    existing=list((profile/'mods').glob('aetherfall-fairy-remaster*.jar'))
    assert existing==[profile/'mods'/OLD], f'Unexpected addon set in {profile.name}'
    assert base.sha(existing[0])==OLD_SHA
    return base.process_guard()

def main():
    parser=argparse.ArgumentParser();parser.add_argument('--install',action='store_true');parser.add_argument('--expected')
    args=parser.parse_args()
    if not args.install:
        for p in PROFILES:
            try:print(json.dumps({'profile':p.name,'ready':True,'otherProcesses':inspect(p)},ensure_ascii=False))
            except Exception as error:print(json.dumps({'profile':p.name,'ready':False,'reason':str(error)},ensure_ascii=False))
        return
    source=base.ROOT/'build/libs'/NEW
    assert args.expected and base.sha(source)==args.expected.lower()
    check=json.loads((base.ROOT/'run-client-check/clientcheck-result.json').read_text())
    assert check['status']=='PASS' and check['addonVersion']=='1.21.1-0.1.2'
    assert (base.ROOT/'run-client-check/clientcheck-result.json').stat().st_mtime>=source.stat().st_mtime
    assert json.loads((base.ROOT/'build/preview-parity.json').read_text())['pass']
    with zipfile.ZipFile(source) as archive:
        assert archive.testzip() is None
        assert not any('clientcheck' in n.lower() for n in archive.namelist())
        assert archive.read('assets/aetherfall_fairy_remaster/models/pixie_face_uv.json')==(base.ROOT/'model/pixie-art-uv.json').read_bytes()
    # Verify both targets before making the first change.
    for p in PROFILES:inspect(p)
    receipts=[]
    for p in PROFILES:
        inspect(p);before=base.protected_hashes()
        stamp=datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%d-%H%M%SZ')
        backup=p/'backups'/('codex-fairy-wings-back-0.1.2-'+stamp);backup.mkdir(parents=True,exist_ok=False)
        old=p/'mods'/OLD;target=p/'mods'/NEW
        shutil.copy2(old,backup/OLD);assert base.sha(backup/OLD)==OLD_SHA
        (backup/'protected-before.json').write_text(json.dumps(before,indent=2),encoding='utf-8')
        with zipfile.ZipFile(old) as a,zipfile.ZipFile(source) as b:
            assert all(a.read(n)==b.read(n) for n in a.namelist() if n.endswith('.png'))
        processes=base.process_guard()
        shutil.copy2(source,target);assert base.sha(target)==args.expected.lower()
        assert old.resolve().parent==(p/'mods').resolve() and base.sha(old)==OLD_SHA
        old.unlink()
        assert base.protected_hashes()==before,'Concurrent change in protected files; inspect receipt before proceeding.'
        receipt={'installedAtUtc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'profile':str(p),
                 'version':'0.1.2','installedFile':str(target),'sha256':args.expected.lower(),
                 'replacedFile':str(old),'previousSha256':OLD_SHA,'backupDirectory':str(backup),
                 'protectedFilesVerifiedUnchanged':len(before),'otherProcesses':processes,
                 'artworkPngsPreserved':True,'isolatedClientStartup':'PASS','worldVisualTest':False}
        receipt['validation']={'tests':12,'visibleQuads':118,'nativeAnimationTailChecked':True,
                               'profileWorldVisualTest':False,'shadersTested':False}
        text=json.dumps(receipt,ensure_ascii=False,indent=2)
        (backup/'receipt.json').write_text(text,encoding='utf-8')
        (backup/'REVERTER.txt').write_text('Com este perfil fechado, remova apenas '+NEW+' da pasta mods e restaure o JAR '+OLD+' desta pasta de backup.\n',encoding='utf-8')
        tag='epic-fight' if 'Epic Fight' in p.name else 'aetherfall'
        (base.ROOT/'dist'/('installation-receipt-'+tag+'-0.1.2.json')).write_text(text,encoding='utf-8')
        receipts.append(receipt)
    shutil.copy2(source,base.ROOT/'dist'/NEW)
    print(json.dumps(receipts,ensure_ascii=False,indent=2))

if __name__=='__main__':main()
