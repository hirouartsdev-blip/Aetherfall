"""Expand the existing trees, retaining learned IDs and original bonuses."""
import copy
import hashlib
import json
import math
import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / 'src/main/resources'
DATA = RES / 'data/arcanum_visual_bridge'
OUT = ROOT / 'delivery/candidate-0.4.8-skill-trees'
BACKUP = OUT / 'before'
OUT.mkdir(parents=True, exist_ok=True)
if BACKUP.exists():
    raise SystemExit('Expansion already prepared: preserve the existing backup.')
for rel in ['data/arcanum_visual_bridge', 'assets/arcanum_visual_bridge/lang']:
    shutil.copytree(RES / rel, BACKUP / rel)
shutil.copy2(ROOT / 'gradle.properties', BACKUP / 'gradle.properties')

langs = {lang: json.loads((RES / f'assets/arcanum_visual_bridge/lang/{lang}.json').read_text(encoding='utf-8-sig'))
         for lang in ['pt_br', 'en_us']}
NAMESPACE = 'arcanum_visual_bridge:'
M = 'minecraft:generic.'
I = 'irons_spellbooks:'

def spec(pt, en, attr, amount, icon, operation=0):
    if icon == 'item/clock':
        icon = 'item/clock_00'
    return (pt, en, attr, amount, 'minecraft:textures/' + icon + '.png', operation)

COMMON = [
    spec('Poder mágico', 'Spell power', I+'spell_power', .005, 'item/fire_charge'),
    spec('Reserva de mana', 'Mana reserves', I+'max_mana', 2, 'item/lapis_lazuli'),
    spec('Recuperação de mana', 'Mana recovery', I+'mana_regen', .005, 'item/potion'),
    spec('Conjuração ágil', 'Swift casting', I+'cast_time_reduction', .005, 'item/enchanted_book'),
    spec('Reconjuração', 'Spell recovery', I+'cooldown_reduction', .005, 'item/clock'),
    spec('Proteção mágica', 'Magic protection', I+'spell_resist', .005, 'item/iron_chestplate')]
SPECIAL = {
    'arcanum_core': [spec('Vitalidade', 'Vitality', M+'max_health', .25, 'item/apple'),
        spec('Armadura', 'Armor', M+'armor', .1, 'item/iron_chestplate'),
        spec('Tenacidade', 'Toughness', M+'armor_toughness', .05, 'item/diamond_chestplate'),
        spec('Resistência mágica', 'Magic resistance', I+'spell_resist', .005, 'item/enchanted_book'),
        spec('Vigor', 'Vigor', M+'max_health', .25, 'item/golden_apple'),
        spec('Estabilidade', 'Stability', M+'knockback_resistance', .0025, 'item/iron_boots')],
    'arcanum_agility': [spec('Passo leve', 'Light steps', M+'movement_speed', .005, 'item/feather', 1),
        spec('Movimento ao conjurar', 'Casting mobility', I+'casting_movespeed', .01, 'item/leather_boots'),
        spec('Reflexos', 'Reflexes', M+'attack_speed', .01, 'item/iron_sword'),
        COMMON[3], COMMON[4], spec('Fôlego', 'Endurance', M+'max_health', .25, 'item/apple')],
    'arcanum_weapons': [spec('Golpe preciso', 'Precise strikes', M+'attack_damage', .1, 'item/iron_sword'),
        spec('Ritmo de combate', 'Combat rhythm', M+'attack_speed', .01, 'item/iron_axe'),
        spec('Postura defensiva', 'Defensive stance', M+'armor', .1, 'item/iron_chestplate'),
        spec('Mobilidade', 'Mobility', M+'movement_speed', .0025, 'item/feather', 1),
        spec('Vigor de combate', 'Combat vigor', M+'max_health', .25, 'item/apple'),
        spec('Estabilidade', 'Stability', M+'knockback_resistance', .0025, 'item/iron_boots')],
    'arcanum_wind_control': [COMMON[0], COMMON[1], COMMON[2], COMMON[3], COMMON[4],
        spec('Movimento ao conjurar', 'Casting mobility', I+'casting_movespeed', .01, 'item/feather')]
}
SCHOOLS = {'fire':'fire','ice':'ice','nature':'nature','holy':'holy','lightning':'lightning',
           'void':'ender','gravity':'ender','earth':'evocation','arcane':'evocation','water':'ice'}

# Each sector has a five-node spine, two side paths and a bridge to its neighbor.
SLOTS = []
for branch in range(6):
    theta = math.radians(-90 + branch*60)
    for rank, radius, delta, tier in [(1,48,0,'lesser'),(2,94,0,'lesser'),(3,140,0,'notable'),
            (4,186,0,'lesser'),(5,232,0,'keystone'),(6,108,-16,'lesser'),
            (7,166,-16,'notable'),(8,108,16,'lesser'),(9,166,16,'notable'),(10,166,30,'notable')]:
        angle = theta + math.radians(delta)
        SLOTS.append((branch, rank, radius*math.cos(angle), radius*math.sin(angle), tier))

reports = []
for tree_file in sorted((DATA / 'skill_trees').glob('*.json')):
    tree = json.loads(tree_file.read_text(encoding='utf-8-sig'))
    originals = {sid: json.loads((DATA/'skills'/f'{sid.split(":")[1]}.json').read_text(encoding='utf-8-sig')) for sid in tree['skillIds']}
    roots = [s for s in originals.values() if s.get('isStartingPoint')]
    assert len(roots) == 1, tree_file.name
    root = copy.deepcopy(roots[0]); root_id = root['id']
    name = tree_file.stem
    specs = copy.deepcopy(SPECIAL.get(name, COMMON))
    if name.startswith('arcanum_element_'):
        element = name.removeprefix('arcanum_element_')
        if element in SCHOOLS:
            school = SCHOOLS[element]
            specs[0] = spec('Poder da escola', 'School power', I+school+'_spell_power', .005, 'item/fire_charge')
            specs[5] = spec('Proteção da escola', 'School protection', I+school+'_magic_resist', .005, 'item/iron_chestplate')
        elif element in ('summoning','necromancy'):
            specs[0] = spec('Poder das invocações', 'Summon power', I+'summon_damage', .005, 'item/bone' if element=='necromancy' else 'item/egg')
        elif element == 'time':
            specs[0] = spec('Domínio temporal', 'Temporal mastery', I+'cooldown_reduction', .005, 'item/clock')
        pt,en,attribute,amount,icon,operation = specs[0]
        specs[0] = (pt,en,attribute,amount,root['iconTexture'],operation)
    # Scatter legacy nodes among sectors instead of confining old progress to one arm.
    legacy = [s for sid,s in originals.items() if sid != root_id]
    assignment_order = sorted(range(60), key=lambda i:(SLOTS[i][1],SLOTS[i][0]))
    assigned = {assignment_order[i]: s for i,s in enumerate(legacy)}
    nodes = {root_id:root}; ids = {}
    for index,(branch,rank,x,y,tier) in enumerate(SLOTS):
        old = assigned.get(index)
        sid = old['id'] if old else NAMESPACE+f'exp_{name}_{branch+1}_{rank}'
        ids[(branch,rank)] = sid
        if old:
            node = copy.deepcopy(old)
        else:
            pt,en,attribute,amount,icon,operation = specs[branch]
            multiplier = 4 if tier=='keystone' else 2 if tier=='notable' else 1
            node = {'id':sid,'bonuses':[{'type':'skilltree:attribute','id':sid,
                    'attribute':attribute,'amount':round(amount*multiplier,6),'operation':operation}],
                    'requirements':copy.deepcopy(root.get('requirements',[])),
                    'tags':['arcanum_expanded_tree'], 'iconTexture':icon,
                    'titleColor':root.get('titleColor','DABCF1'),
                    'isStartingPoint':False,'isAlwaysStartingPoint':False,
                    'borderTexture':'skilltree:textures/tooltip/lesser.png'}
            translation_key = 'skill.' + sid.replace(':', '.') + '.name'
            langs['pt_br'][translation_key] = ('Maestria: ' if tier=='keystone' else '')+pt+f' {rank}'
            langs['en_us'][translation_key] = ('Mastery: ' if tier=='keystone' else '')+en+f' {rank}'
        node['positionX'],node['positionY'] = round(x,2),round(y,2)
        node['backgroundTexture'] = 'skilltree:textures/icons/background/'+tier+'.png'
        node['buttonSize'] = 32 if tier=='keystone' else 20 if tier=='notable' else 16
        node['directConnections']=[];node['longConnections']=[];node['oneWayConnections']=[]
        nodes[sid]=node
    root.update(positionX=0,positionY=0,buttonSize=32,directConnections=[],longConnections=[],oneWayConnections=[])
    for node in nodes.values():
        if node.get('iconTexture') == 'minecraft:textures/item/clock.png':
            node['iconTexture'] = 'minecraft:textures/item/clock_00.png'
    def connect(a,b):
        if b not in nodes[a]['directConnections']: nodes[a]['directConnections'].append(b)
    for branch in range(6):
        chain = [root_id]+[ids[(branch,r)] for r in range(1,6)]
        for a,b in zip(chain,chain[1:]): connect(a,b)
        connect(ids[(branch,2)],ids[(branch,6)]);connect(ids[(branch,6)],ids[(branch,7)])
        connect(ids[(branch,2)],ids[(branch,8)]);connect(ids[(branch,8)],ids[(branch,9)])
        connect(ids[(branch,9)],ids[(branch,10)]);connect(ids[(branch,10)],ids[((branch+1)%6,7)])
    assert len(nodes)==61
    # Compatibility and geometry are verified before writing any tree.
    for sid,s in originals.items():
        assert nodes[sid]['bonuses']==s['bonuses'] and nodes[sid].get('requirements',[])==s.get('requirements',[])
    graph={sid:set() for sid in nodes}
    for sid,node in nodes.items():
        for dest in node['directConnections']: assert dest in nodes;graph[sid].add(dest);graph[dest].add(sid)
    seen={root_id};todo=[root_id]
    while todo:
        for nxt in graph[todo.pop()]-seen:seen.add(nxt);todo.append(nxt)
    assert len(seen)==61
    for i,a in enumerate(nodes.values()):
        for b in list(nodes.values())[i+1:]:
            distance=math.hypot(a['positionX']-b['positionX'],a['positionY']-b['positionY'])
            assert distance>(a['buttonSize']+b['buttonSize'])/2+2,(a['id'],b['id'])
    for sid,node in nodes.items():
        (DATA/'skills'/f'{sid.split(":")[1]}.json').write_text(json.dumps(node,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    tree['skillIds']=list(nodes)
    tree_file.write_text(json.dumps(tree,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    reports.append({'tree':tree['id'],'before':len(originals),'after':len(nodes),
                    'added':len(nodes)-len(originals),'oldIdsAndBonusesPreserved':True,
                    'graphConnected':True,'nodeOverlaps':False})
for lang,content in langs.items():
    (RES/f'assets/arcanum_visual_bridge/lang/{lang}.json').write_text(json.dumps(content,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
properties=ROOT/'gradle.properties';text=properties.read_text();text=text.replace('mod_version=0.4.7','mod_version=0.4.8');properties.write_text(text)
(OUT/'tree-expansion-report.json').write_text(json.dumps(reports,ensure_ascii=False,indent=2)+'\n')
print('PASS: expanded',len(reports),'trees;',sum(r['added'] for r in reports),'new nodes;',sum(r['after'] for r in reports),'total. Original IDs, bonuses and requirements preserved; all graphs connected, no overlapping nodes.')
