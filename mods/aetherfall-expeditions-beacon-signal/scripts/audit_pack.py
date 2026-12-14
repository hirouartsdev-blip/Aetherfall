"""Read-only inventory of every installed jar, loot injection and dungeon resource."""
from pathlib import Path
from zipfile import ZipFile
from collections import Counter
import json, re, tomllib, hashlib

PROFILE=Path(r'C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0')
OUT=Path(__file__).resolve().parents[1]/'audit'
OUT.mkdir(parents=True,exist_ok=True)
inventory=[]; items={}; tables=[]; modifiers=[]; structures=[]; warnings=[]
for jar in sorted((PROFILE/'mods').glob('*.jar')):
    try:
        with ZipFile(jar) as z:
            names=z.namelist(); mods=[]
            for metadata in ['META-INF/neoforge.mods.toml','META-INF/mods.toml']:
                if metadata in names:
                    try:
                        doc=tomllib.loads(z.read(metadata).decode('utf-8-sig'))
                        mods=[{k:m.get(k) for k in ['modId','displayName','version']} for m in doc.get('mods',[])]
                    except Exception as e: warnings.append([jar.name,metadata,str(e)])
                    break
            if not mods and 'fabric.mod.json' in names:
                doc=json.loads(z.read('fabric.mod.json'));mods=[{'modId':doc.get('id'),'displayName':doc.get('name'),'version':doc.get('version')}]
            row={'jar':jar.name,'bytes':jar.stat().st_size,'mods':mods,'namespaces':sorted({n.split('/')[1] for n in names if n.startswith('data/') and len(n.split('/'))>2}),'loot_tables':0,'loot_modifiers':0,'structures':0,'localized_items':0}
            loc={}
            for lang in ['en_us','pt_br']:
                for n in names:
                    if re.fullmatch(r'assets/[^/]+/lang/'+lang+r'\.json',n):
                        try: loc.update(json.loads(z.read(n)))
                        except Exception: pass
            for k,v in loc.items():
                m=re.fullmatch(r'item\.([^.]+)\.([^.]+)',k)
                if m:
                    item=m.group(1)+':'+m.group(2)
                    items[item]={'name':v,'jar':jar.name};row['localized_items']+=1
            for n in names:
                if not n.endswith('.json') or not n.startswith('data/'): continue
                m=re.fullmatch(r'data/([^/]+)/(loot_table|loot_tables|loot_modifiers|worldgen/structure|worldgen/structure_set|worldgen/configured_feature)/(.+)\.json',n)
                if not m: continue
                try: doc=json.loads(z.read(n))
                except Exception: continue
                namespace,kind,path=m.groups();rid=namespace+':'+path
                record={'jar':jar.name,'id':rid,'path':n,'data':doc}
                if kind in ('loot_table','loot_tables'):
                    row['loot_tables']+=1;tables.append(record)
                elif kind=='loot_modifiers':
                    row['loot_modifiers']+=1;modifiers.append(record)
                elif kind=='worldgen/structure':
                    row['structures']+=1;structures.append(record)
            inventory.append(row)
    except Exception as e: warnings.append([jar.name,str(e)])

ids=Counter(m['modId'] for r in inventory for m in r['mods'] if m['modId'])
report={'profile':str(PROFILE),'jar_count':len(inventory),'inventory':inventory,'duplicate_mod_ids':{k:v for k,v in ids.items() if v>1},'warnings':warnings}
for name,value in [('inventory',report),('items',items),('loot_tables',tables),('loot_modifiers',modifiers),('structures',structures)]:
    (OUT/(name+'.json')).write_text(json.dumps(value,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
by_mod=Counter(t['id'].split(':')[0] for t in tables)
print(json.dumps({'jars':len(inventory),'mods':len(ids),'localized_items':len(items),'loot_tables':len(tables),'loot_modifiers':len(modifiers),'structures':len(structures),'duplicates':report['duplicate_mod_ids'],'loot_by_namespace':by_mod},ensure_ascii=False,indent=2))

interesting=['artifacts','relics','apotheosis','irons_spellbooks','irons_jewelry','irons_artifice','irons_apothic','simplyswords','runic_arsenal','arsenal','cataclysm','iceandfire','aquamirae','bountiful','lootintegrations','oddities','chronomancy','wind_spellbooks','somakespells','crystal_chronicles','mythika']
for namespace in interesting:
    names=[r for r in inventory if namespace in r['namespaces'] or any(m['modId']==namespace for m in r['mods'])]
    item_rows={k:v for k,v in items.items() if k.startswith(namespace+':')}
    print(namespace,'jars',[r['jar'] for r in names],'items',len(item_rows),'tables',by_mod[namespace])

# Full references remain in JSON; show targeted examples without assuming probabilities from weights alone.
for item,doc in items.items():
    if any(s in (item+' '+doc['name']).lower() for s in ['cloud_in_a_bottle','flippers','water_walking','bubble','aquatic','aqua_walk','walking_boots','frost_walker','aquático','aquatic','andar na água','água','lily','fin','lucky_scarf']):
        if item.split(':')[0] in interesting: print('ITEM',item,doc['name'])
