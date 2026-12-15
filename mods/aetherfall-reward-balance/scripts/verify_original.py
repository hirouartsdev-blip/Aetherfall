"""Read-only comparison with the hashes captured before staging any test."""
from pathlib import Path
import json,hashlib
ROOT=Path(__file__).resolve().parents[1]; PROFILE=Path(r'C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0')
def read(p):return json.loads((ROOT/p).read_text(encoding='utf-8'))
changes=[];verified=0
rows=[{'path':'mods/'+r['jar'],'sha256':r['sha256']} for r in read('audit/baseline-inventory.json') if not r['nested'] and '/' not in r['jar']]+read('audit/baseline-config-manifest.json')
for r in rows:
    p=PROFILE/r['path']
    if not p.exists():changes.append({'path':r['path'],'state':'missing'})
    elif hashlib.sha256(p.read_bytes()).hexdigest()!=r['sha256']:changes.append({'path':r['path'],'state':'changed'})
    else:verified+=1
result={'status':'IDENTICAL' if not changes else 'DIFFERENCES_TO_REVIEW','verifiedFiles':verified,'changes':changes,'scope':'Original top-level mod jars and tracked configuration/data files. No world databases were read. Changes by concurrent tasks are reported, never reverted.'}
dest=ROOT/'reports/original-integridade.json';dest.parent.mkdir(exist_ok=True);dest.write_text(json.dumps(result,indent=2)+'\n',encoding='utf-8');print(json.dumps(result))
