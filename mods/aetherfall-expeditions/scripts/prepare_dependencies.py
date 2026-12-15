"""Copy only the exact dependency versions already present in Alan's audited profile."""
from pathlib import Path
import argparse, hashlib, json, shutil

parser=argparse.ArgumentParser()
parser.add_argument('--profile',type=Path,default=Path(r'C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0'))
args=parser.parse_args()
root=Path(__file__).resolve().parents[1]
manifest=json.loads((root/'scripts/dependencies.json').read_text())
verified=[]
for entry in manifest:
    source=args.profile/'mods'/entry['file']
    if not source.is_file():raise SystemExit('Missing original dependency: '+str(source))
    if hashlib.sha256(source.read_bytes()).hexdigest()!=entry['sha256']:raise SystemExit('Different dependency version/content: '+str(source))
    verified.append(source)
(root/'local-mods').mkdir(exist_ok=True)
for source in verified:shutil.copy2(source,root/'local-mods'/source.name)
print('Verified and copied',len(verified),'dependencies. Original profile unchanged.')
