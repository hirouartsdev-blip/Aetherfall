"""Read-only, reproducible inventory. Never opens world databases or modifies the source profile."""
from pathlib import Path
from zipfile import ZipFile
from collections import Counter, defaultdict
import csv, hashlib, io, json, re, shutil, struct, tomllib
import json5

def parse_json(blob):
    try:return json.loads(blob)
    except (ValueError,UnicodeError):return json5.loads(blob.decode('utf-8-sig'))

ROOT = Path(__file__).resolve().parents[1]
PROFILE = Path(r'C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0')
OUT = ROOT / 'audit'
OUT.mkdir(exist_ok=True)

def save(name, value):
    (OUT / (name + '.json')).write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')

def constants(data):
    """Class constant pool strings, with no execution or decompiler assumptions."""
    if data[:4] != b'\xca\xfe\xba\xbe': return []
    count = struct.unpack_from('>H', data, 8)[0]; pos = 10; i = 1; result = []
    sizes = {3:4, 4:4, 5:8, 6:8, 7:2, 8:2, 9:4, 10:4, 11:4, 12:4, 15:3, 16:2, 17:4, 18:4, 19:2, 20:2}
    while i < count:
        tag = data[pos]; pos += 1
        if tag == 1:
            length = struct.unpack_from('>H', data, pos)[0]; pos += 2
            result.append(data[pos:pos+length].decode('utf-8', errors='replace')); pos += length
        else:
            pos += sizes[tag]
            if tag in (5, 6): i += 1
        i += 1
    return result

inventory = []; resources = []; item_info = {}; code = []; problems = []; manifests = []

def scan(blob, label, depth=0):
    with ZipFile(io.BytesIO(blob)) as z:
        names = z.namelist(); mods = []
        for path in ('META-INF/neoforge.mods.toml', 'META-INF/mods.toml', 'fabric.mod.json'):
            if path not in names: continue
            try:
                text = z.read(path).decode('utf-8-sig')
                doc = json.loads(text) if path.endswith('.json') else tomllib.loads(text)
                mods = doc.get('mods', []) if 'mods.toml' in path else [{'modId':doc.get('id'), 'version':doc.get('version')}]
                manifests.append({'jar':label, 'path':path, 'data':doc})
                break
            except Exception as ex: problems.append({'jar':label, 'path':path, 'error':str(ex)})
        counts = Counter()
        for path in names:
            if path.endswith('.jar') and depth < 3:
                scan(z.read(path), label + '!/' + path, depth+1)
            if path.endswith('.class'):
                counts['classes'] += 1
                try:
                    strs = constants(z.read(path))
                    hits = [s for s in strs if re.search(r'(?i)(loot|reward|bount|merchantoffer|trades|archaeology|pity|luck|gem|affix|mimic|spawnAtLocation|addItem|giveItem|addFreshEntity)', s)]
                    if hits: code.append({'jar':label, 'class':path, 'signals':hits, 'strings':strs})
                except Exception as ex: problems.append({'jar':label, 'path':path, 'error':str(ex)})
            if re.fullmatch(r'assets/[^/]+/lang/(en_us|pt_br)\.json', path):
                try:
                    lang = parse_json(z.read(path))
                    for key, value in lang.items():
                        match = re.fullmatch(r'item\.([^.]+)\.([^.]+)', key)
                        if match:
                            rid = ':'.join(match.groups())
                            item_info.setdefault(rid, {'jar':label, 'names':{}, 'descriptions':{}})['names'][path.split('/')[-1][:-5]] = value
                    for key, value in lang.items():
                        for prefix in ('item.', 'tooltip.', 'ability.', 'relics.'):
                            if key.startswith(prefix):
                                parts = key.split('.')
                                if len(parts) >= 3:
                                    rid = parts[1] + ':' + parts[2]
                                    if rid in item_info and key != 'item.' + '.'.join(parts[1:3]):
                                        item_info[rid]['descriptions'][key] = value
                except Exception as ex: problems.append({'jar':label, 'path':path, 'error':str(ex)})
            if path.startswith('data/') and path.endswith('.json'):
                try:
                    data = parse_json(z.read(path))
                    parts = path.split('/'); kind = parts[2]; rid = parts[1] + ':' + '/'.join(parts[3:])[:-5]
                    counts[kind] += 1
                    resources.append({'jar':label, 'path':path, 'kind':kind, 'id':rid, 'data':data})
                except Exception as ex: problems.append({'jar':label, 'path':path, 'error':str(ex)})
        inventory.append({'jar':label, 'sha256':hashlib.sha256(blob).hexdigest(), 'bytes':len(blob), 'mods':mods, 'counts':dict(counts), 'nested':depth>0})

for jar in sorted((PROFILE / 'mods').glob('*.jar')):
    try: scan(jar.read_bytes(), jar.name)
    except Exception as ex: problems.append({'jar':jar.name, 'error':str(ex)})
    print(jar.name, flush=True)

configs=[]; external=[]
for folder in ('config', 'defaultconfigs', 'datapacks', 'moonlight-global-datapacks', 'data', 'dynamic-data-pack-cache', 'moddata'):
    base=PROFILE/folder
    if not base.exists(): continue
    for p in base.rglob('*'):
        if not p.is_file(): continue
        rel=p.relative_to(PROFILE).as_posix()
        if p.suffix.lower() in ('.json','.json5','.toml','.yaml','.yml','.snbt','.mcfunction','.txt','.cfg','.zip'):
            blob=p.read_bytes()
            configs.append({'path':rel,'sha256':hashlib.sha256(blob).hexdigest(),'bytes':len(blob)})
            dest=OUT/'profile-snapshot'/rel;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_bytes(blob)
            if p.suffix.lower()=='.zip':
                try: scan(blob,rel)
                except Exception as ex: problems.append({'path':rel,'error':str(ex)})
            elif p.suffix.lower()=='.json' and ('/loot_table/' in rel or '/loot_modifiers/' in rel or '/loot_tables/' in rel):
                try: external.append({'path':rel,'data':parse_json(blob)})
                except Exception as ex: problems.append({'path':rel,'error':str(ex)})

# Inspect enabled world datapacks/serverconfigs without touching region/entity/SQLite data.
worldpacks=[]
for world in (PROFILE/'saves').iterdir():
    if not world.is_dir(): continue
    for folder in ('datapacks','serverconfig'):
        base=world/folder
        if base.exists():
            for p in base.rglob('*'):
                if p.is_file():
                    blob=p.read_bytes();rel=p.relative_to(PROFILE).as_posix()
                    worldpacks.append({'path':rel,'bytes':len(blob),'sha256':hashlib.sha256(blob).hexdigest()})
                    dest=OUT/'profile-snapshot'/rel;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_bytes(blob)
                    if p.suffix=='.zip':
                        try: scan(blob,rel)
                        except Exception as ex: problems.append({'path':rel,'error':str(ex)})
                    elif p.suffix=='.json' and '/datapacks/' in rel:
                        try: external.append({'path':rel,'data':parse_json(blob)})
                        except Exception as ex: problems.append({'path':rel,'error':str(ex)})

mod_ids=defaultdict(list)
for row in inventory:
    if not row['nested']:
        for m in row['mods']: mod_ids[m.get('modId','?')].append(row['jar'])
duplicates={k:v for k,v in mod_ids.items() if len(v)>1}
save('inventory',inventory);save('manifests',manifests);save('resources',resources);save('items',item_info)
save('reward-code-index',code);save('config-manifest',configs);save('world-datapacks',worldpacks);save('external-data',external);save('problems',problems)
save('summary',{'top_level_jars':sum(not x['nested'] for x in inventory),'nested_jars':sum(x['nested'] for x in inventory),'localized_item_candidates':len(item_info),'resources':dict(Counter(x['kind'] for x in resources)),'reward_related_classes':len(code),'duplicate_mod_ids':duplicates,'problems':len(problems)})
print(json.dumps(json.loads((OUT/'summary.json').read_text(encoding='utf-8')),indent=2))
