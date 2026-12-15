from pathlib import Path
import json
ROOT=Path(__file__).resolve().parents[1]
PACK=ROOT/'test-instance/reward-validation/datapacks/reward-tests'
def write(path,data):
    out=PACK/path;out.parent.mkdir(parents=True,exist_ok=True);out.write_text(json.dumps(data,indent=2)+'\n',encoding='utf-8')
def pool(item,count):return {'rolls':1,'entries':[{'type':'minecraft:item','name':item,'functions':[{'function':'minecraft:set_count','count':count}]}]}
write(Path('pack.mcmeta'),{'pack':{'pack_format':48,'description':'Disposable reward validation; never install in production'}})
write(Path('data/reward_validation/loot_table/inner.json'),{'type':'minecraft:chest','pools':[pool('artifacts:aqua_dashers',3),pool('relics:aqua_walker',3),pool('irons_spellbooks:scroll',8),pool('wind_spellbooks:wind_staff',6)]})
write(Path('data/reward_validation/loot_table/mixed.json'),{'type':'minecraft:chest','pools':[pool('irons_spellbooks:arcane_essence',12),pool('irons_spellbooks:cinder_essence',7),pool('minecraft:bread',9),{'rolls':1,'entries':[{'type':'minecraft:loot_table','value':'reward_validation:inner'}]}]})
write(Path('data/reward_validation/loot_table/injected.json'),{'type':'minecraft:chest','pools':[pool('artifacts:aqua_dashers',1)]})
write(Path('data/lootintegrations/loot/reward_validation.json'),{'loot_table':'reward_validation:injected','integrated_loot_tables':{'reward_validation:mixed':1}})
write(Path('data/aquamirae/loot_table/stashes/pirate_pouch.json'),{'type':'minecraft:gift','pools':[pool('irons_spellbooks:arcane_essence',12),pool('irons_spellbooks:cinder_essence',7),pool('irons_spellbooks:scroll',8),pool('wind_spellbooks:wind_staff',6),pool('artifacts:aqua_dashers',4)]})
print(PACK)
write(Path('data/born_in_chaos_v1/tags/item/rareloot.json'),{'replace':True,'values':['artifacts:aqua_dashers']})
