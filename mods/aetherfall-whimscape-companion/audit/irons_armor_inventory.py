"""Read-only wearable resource inventory from installed Iron's 3.16.3 JAR."""
from pathlib import Path
from PIL import Image
import io, json, re, zipfile, hashlib, collections

ROOT=Path(__file__).resolve().parent.parent
OUT=ROOT/'audit'
REF=ROOT/'references/irons-armor'
PROFILE=Path(r'C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0')
JAR=PROFILE/'mods/irons_spellbooks-1.21.1-3.16.3.jar'
z=zipfile.ZipFile(JAR)
names=set(z.namelist())
SUITS=['pyromancer','cryomancer','electromancer','archevoker','priest','shadowwalker',
       'cultist','plagued','wandering_magician','pumpkin','netherite_mage','wizard']
CLASSES={'pyromancer':'PyromancerArmorModel','cryomancer':'CryomancerArmorModel',
         'electromancer':'ElectromancerArmorModel','archevoker':'ArchevokerArmorModel',
         'priest':'PriestArmorModel','shadowwalker':'ShadowwalkerArmorModel','cultist':'CultistArmorModel',
         'plagued':'PlaguedArmorModel','wandering_magician':'WanderingMagicianModel',
         'pumpkin':'PumpkinArmorModel','netherite_mage':'NetheriteMageArmorModel',
         'paladin_chestplate':'PaladinArmorModel','speed_boots':'BootsOfSpeedArmorModel',
         'infernal_sorcerer_chestplate':'InfernalSorcererArmorModel',
         'tarnished_helmet':'TarnishedCrownModel','gold_crown':'GoldCrownModel'}
ACCESSORIES={'paladin_chestplate':'CHEST','speed_boots':'FEET','infernal_sorcerer_chestplate':'CHEST',
             'tarnished_helmet':'HEAD','gold_crown':'HEAD'}

def save(name,data):
    (OUT/name).write_text(json.dumps(data,ensure_ascii=False,indent=2),encoding='utf-8')

def metadata(path):
    raw=z.read(path); im=Image.open(io.BytesIO(raw)).convert('RGBA')
    alpha=collections.Counter(im.getchannel('A').getdata())
    return {'resource':path,'dimensions':list(im.size),'sha256':hashlib.sha256(raw).hexdigest(),
            'alpha_histogram':dict(alpha),'bytes':len(raw)}

icon_assets={}
def item_model(item):
    path='assets/irons_spellbooks/models/item/'+item+'.json'
    visited={}
    def visit(p):
        if p in visited or p not in names:return
        data=json.loads(z.read(p));visited[p]=data
        parent=data.get('parent','')
        if parent.startswith('irons_spellbooks:'):
            visit('assets/irons_spellbooks/models/'+parent.split(':',1)[1]+'.json')
        for override in data.get('overrides',[]):
            op=override.get('model','')
            if op.startswith('irons_spellbooks:'):visit('assets/irons_spellbooks/models/'+op.split(':',1)[1]+'.json')
    visit(path)
    textures=[]
    for mp,data in visited.items():
        for layer,r in data.get('textures',{}).items():
            if not r.startswith('irons_spellbooks:'):continue
            tp='assets/irons_spellbooks/textures/'+r.split(':',1)[1]+'.png'
            if tp not in names:continue
            textures.append({'model':mp,'layer':layer,'resource':tp})
            icon_assets[tp]=metadata(tp)
            dest=REF/'icons'/Path(tp).name;dest.parent.mkdir(exist_ok=True);dest.write_bytes(z.read(tp))
        dest=REF/'item-models'/Path(mp).name;dest.parent.mkdir(exist_ok=True);dest.write_bytes(z.read(mp))
    return {'item_id':'irons_spellbooks:'+item,'root_model':path,'models':list(visited),'textures':textures}

active=[]
for line in (PROFILE/'options.txt').read_text(encoding='utf-8').splitlines():
    if line.startswith('resourcePacks:'):active=json.loads(line.split(':',1)[1])
installed=[];custom_paths={}
for f in (PROFILE/'resourcepacks').glob('Aetherfall-Whimscape-Companion*.zip'):
    with zipfile.ZipFile(f) as p:
        assets=[n for n in p.namelist() if n.startswith('assets/irons_spellbooks/')]
        installed.append({'file':str(f),'sha256':hashlib.sha256(f.read_bytes()).hexdigest(),
                          'active':'file/'+f.name in active,'irons_assets':assets})
        custom_paths.update({n:f.name for n in assets})

records=[]
for family in SUITS+list(ACCESSORIES):
    if family=='wizard':
        model='geo/wizard_armor.geo.json';texture='textures/models/armor/wizard.png'
        model_class='GenericArmorModel("wizard")';evidence=['irons-runtime-WizardArmorItem.txt','irons-runtime-GenericArmorModel.txt']
    else:
        model_class=CLASSES[family];evidence=['irons-runtime-'+model_class+'.txt']
        text=(OUT/evidence[0]).read_text(encoding='utf-8')
        strings=re.findall(r'// String (.+)',text)
        model=next(s for s in strings if s.startswith('geo/'))
        texture=next(s for s in strings if s.startswith('textures/'))
    model_path='assets/irons_spellbooks/'+model; texture_path='assets/irons_spellbooks/'+texture
    model_data=json.loads(z.read(model_path))['minecraft:geometry'][0]
    bones=model_data['bones']
    dye_bones=[b['name'] for b in bones if b['name'].startswith('dye')]
    slots=['HEAD','CHEST','LEGS','FEET'] if family in SUITS else [ACCESSORIES[family]]
    items=[family+'_'+part for part in ['helmet','chestplate','leggings','boots']] if family in SUITS else [family]
    if family=='wizard':items.append('wizard_hat')
    stem=Path(texture).stem
    entry={'family':family,'classification':'full_suit' if family in SUITS else 'single_slot_accessory',
           'slots':slots,'runtime_model_class':model_class,'runtime_evidence':evidence,
           'wearable_texture':metadata(texture_path),'geo':{'resource':model_path,
           'logical_atlas':[model_data['description']['texture_width'],model_data['description']['texture_height']],
           'bones':len(bones),'cubes':sum(len(b.get('cubes',[])) for b in bones),'dye_bones':dye_bones},
           'item_models':[item_model(item) for item in items],
           'original_reference':str(REF/(stem+'.png')),'generator_guide':str(REF/(stem+'.guide.png')),
           'original_alpha_mask':str(REF/(stem+'.alpha.png')),
           'in_installed_companion':texture_path in custom_paths,
           'in_installed_companion_file':custom_paths.get(texture_path),
           'separate_textures_required_for_matching_set':[]}
    if family in ['pyromancer','electromancer']:
        cape='assets/irons_spellbooks/textures/models/armor/'+family+'_cape.png'
        entry['cape']={**metadata(cape),'enabled_by':'CHEST item implementing IArmorCapeProvider',
                       'runtime_evidence':'irons-runtime-ArmorCapeLayer.txt','mesh':{'origin':[-5,0,-1],
                       'dimensions':[10,16,1],'uv':[0,0],'layer_size':[64,64],'uv_scale':[1,.5],
                       'effective_atlas':[64,32]}}
        entry['separate_textures_required_for_matching_set'].append(cape)
    if family in ['wizard','netherite_mage']:
        entry['dye']={'renderer':'DyeableArmorRenderer','bone_prefix':'dye',
                      'tint':'ItemColors.getColor(currentStack,0), RGB multiplied with atlas; opaque alpha forced',
                      'default_rgb':'#b8e5f3' if family=='wizard' else '#8c4141',
                      'item_icon_tint_layer':0,'item_icon_overlay_layer':1,
                      'runtime_evidence':['irons-runtime-DyeableArmorRenderer.txt','irons-runtime-ClientSetup.txt']}
    if family=='wizard':
        entry['model_variants']=[{'component':'irons_spellbooks:clothing_variant','value':'hat',
                                 'model':'assets/irons_spellbooks/geo/wizard_armor_hat.geo.json',
                                 'texture':texture_path,'also_registered_item':'irons_spellbooks:wizard_hat'}]
    if family=='priest':entry['special_bones']=[{'bone':'altArmorHood','slot':'HEAD','follow':'head','offset':[0,0,0]}]
    if family=='pumpkin':entry['special_bones']=[{'bone':'armorBodyHeadLayer','slot':'CHEST','follow':'head'}]
    records.append(entry)

summary={'installed_jar':str(JAR),'jar_sha256':hashlib.sha256(JAR.read_bytes()).hexdigest(),
         'full_suit_count':12,'registered_items_in_full_suits':49,'single_slot_accessory_count':5,
         'active_wearable_atlas_count':17,'cape_atlas_count':2,'extracted_armor_png_count':21,
         'unused_or_unproven_armor_pngs':['bone_crown.png','test_layer_1.png'],
         'distinct_icon_png_count':len(icon_assets),'full_suits':SUITS,
         'full_suits_already_in_installed_companion':[r['family'] for r in records if r['classification']=='full_suit' and r['in_installed_companion']],
         'full_suits_not_in_installed_companion':[r['family'] for r in records if r['classification']=='full_suit' and not r['in_installed_companion']],
         'remaining_full_suits_after_pyromancer_and_approved_local_cryomancer':[s for s in SUITS if s not in ['pyromancer','cryomancer']],
         'installed_companion_snapshot':installed,'wearables':records,'icon_assets':list(icon_assets.values()),
         'excluded_models':[{'resource':'geo/battlemage_armor.geo.json','reason':'No installed wearable renderer references this resource; netherite_mage uses netherite_armor instead.'},
                            {'resource':'geo/armor_stand.geo.json','reason':'Entity model, not a wearable armor renderer.'},
                            {'resource':'geo/vanilla_armor.geo.json','reason':'No literal model reference found in installed wearable classes.'}],
         'limits':['Read-only static inventory; no in-game test.',
                   'The gray or neutral dye portions must remain compatible with runtime tint; tint is not a separate wearable PNG.',
                   'Replacing body atlases does not recolor inventory icons, capes, or similar-looking mob/entity skins.',
                   'bone_crown.png and test_layer_1.png have no references in installed class literals and no corresponding registered wearable; excluded from active work.',
                   'Generator guides are exact 12x nearest enlargement, alpha-zero pixels filled magenta; native masks preserve original alpha.']}
save('irons-armor-inventory.json',summary)
print(json.dumps({k:v for k,v in summary.items() if k not in ['wearables','icon_assets','installed_companion_snapshot']},indent=2))
