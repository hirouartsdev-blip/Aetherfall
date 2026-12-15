"""Read-only source profile, isolated copies; retains the newest of duplicate library IDs."""
from pathlib import Path
import json,re,shutil
root=Path(__file__).resolve().parents[1]
audit=json.loads((root/'audit/inventory.json').read_text(encoding='utf-8'))
profile=Path(audit['profile'])
chosen={}
for row in audit['inventory']:
    for mod in row['mods']:
        key=mod['modId'];version=tuple(map(int,re.findall(r'\d+',mod['version'] or row['jar'])))
        if key not in chosen or version>chosen[key][0]:chosen[key]=(version,row['jar'])
copied=[];excluded=[];server_excluded=[];visual_excluded=[]
destination=root/'full-mods';destination.mkdir(exist_ok=True)
server_destination=root/'server-mods';server_destination.mkdir(exist_ok=True)
visual_destination=root/'visual-mods';visual_destination.mkdir(exist_ok=True)
for row in audit['inventory']:
    if any(chosen[m['modId']][1]!=row['jar'] for m in row['mods']):excluded.append(row['jar']);continue
    shutil.copy2(profile/'mods'/row['jar'],destination/row['jar']);copied.append(row['jar'])
    # Verified by a dedicated-server boot: Punchy initializes client Screen classes unconditionally.
    if any(m['modId']=='punchy' for m in row['mods']):server_excluded.append(row['jar'])
    else:shutil.copy2(profile/'mods'/row['jar'],server_destination/row['jar'])
    # Sodium's service/nested-jar discovery differs in this Gradle harness. Keep the visual
    # test on the vanilla renderer; the original launcher/profile remains unchanged.
    if any(m['modId'] in {'sodium','iris','irisveil','reeses_sodium_options','sodiumdynamiclights','colorwheel','colorwheel_patcher','immersivelanterns','voicechat'} for m in row['mods']):visual_excluded.append(row['jar'])
    else:shutil.copy2(profile/'mods'/row['jar'],visual_destination/row['jar'])
(root/'audit/full-profile-copy.json').write_text(json.dumps({'copied':copied,'excluded_duplicate_libraries':excluded,'dedicated_server_only_exclusions':server_excluded,'visual_environment_exclusions':visual_excluded,'source_unchanged':True},indent=2),encoding='utf-8')
print('Copied',len(copied),'jars into the isolated full-mods folder. Duplicates excluded only in test copy:',excluded)
