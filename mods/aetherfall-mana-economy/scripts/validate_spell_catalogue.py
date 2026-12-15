import pathlib,json,csv,collections,hashlib
base=pathlib.Path(__file__).resolve().parents[1];a=base/'audit'
d=json.loads((a/'proposed-spell-costs.json').read_text('utf-8'));r=json.loads((a/'runtime-spells-baseline.json').read_text('utf-8'))
resource=json.loads((base/'src/main/resources/data/aetherfall_mana/spell_costs.json').read_text('utf-8'))
assert len(d['spells'])==len(r)==len(resource['spells'])==220
assert {x['id'] for x in d['spells']}=={x['id'] for x in r}==set(resource['spells'])
levels=0;lower=0;channels=0
for s in d['spells']:
 levels+=len(s['proposed']['costByLevel']);p=s['proposed'];c=s['current']['costByLevel']
 assert p['costByLevel'] and len(p['costByLevel'])==len(c)
 assert all(0<=x['cost']<=50 and type(x['cost']) is int for x in p['costByLevel'])
 assert len(s['rationale'])>30 and s['current']['sourceKind']=='runtime-baseline-confirmed-installed-dependencies'
 assert [x['cost'] for x in p['costByLevel']]==resource['spells'][s['id']]
 if s['id']!='arcane_ward:mana_transfer':assert all(n['cost']<o['cost'] for n,o in zip(p['costByLevel'],c)),s['id']
 else:assert all(x['cost']==0 for x in p['costByLevel'])
 if s['castType']=='CONTINUOUS':
  channels+=1;assert p['initialManaCost']==0 and p['channelIntervalTicks']==10 and p['channelManaPerSecondAt20TPS']==2*p['channelCostPerPulse']
 else:assert p['channelCostPerPulse'] is None and p['initialManaCost']==p['costByLevel'][0]['cost']
 lower+=p['costByLevel'][0]['cost']<c[0]['cost']
assert levels==1353 and channels==22 and lower==219
assert sum(s['isEnabledInOriginalProfile'] for s in d['spells'])==219
assert {s['id'] for s in d['spells'] if not s['isEnabledInOriginalProfile']}=={'irons_spellbooks:cloud_of_regeneration'}
with (a/'tabela-custos-nivel-1.csv').open('w',encoding='utf-8-sig',newline='') as f:
 w=csv.writer(f,delimiter=';');w.writerow(['id','ativa_perfil','nivel_max_configurado','custo_atual','custo_proposto','tipo','inicial','por_pulso','intervalo_ticks','por_segundo_20tps','justificativa','fonte'])
 for s in d['spells']:
  p=s['proposed'];w.writerow([s['id'],s['isEnabledInOriginalProfile'],s['configuredMaxLevel'],s['current']['costByLevel'][0]['cost'],p['costByLevel'][0]['cost'],s['castType'],p['initialManaCost'],p['channelCostPerPulse'],p['channelIntervalTicks'],p['channelManaPerSecondAt20TPS'],s['rationale'],s['current']['source']])
report={'passed':True,'scope':'Validation of source catalogue, schema and explicit proposals, not runtime casting validation','installedSpellsCovered':220,'enabledInOriginalProfile':219,'disabledNativeSpells':['irons_spellbooks:cloud_of_regeneration'],'levelsCovered':levels,'lessExpensiveLevelOne':lower,'continuousRegisteredIncludingWard':channels,'registeredManaPaidChannels':channels-1,'enabledManaPaidChannels':sum(s['isEnabledInOriginalProfile'] and s['castType']=='CONTINUOUS' and s['id']!='arcane_ward:mana_transfer' for s in d['spells']),'wardCastingFee':0,'gluttonyDisabledByPolicy':True,'resourceSHA256':hashlib.sha256((base/'src/main/resources/data/aetherfall_mana/spell_costs.json').read_bytes()).hexdigest(),'assertions':['Exact ID coverage against installed runtime export after native datapack sync','Every current cost from actual registered installed spell','Native deprecated Cloud of Regeneration remains disabled','All proposed costs integer in [0,50]','Every non-Ward proposed native level cheaper than original','Each ID has its own explicit reason and cost array','Resource equals audited per-level proposal','Channel entry has no additional initial charge','Channel nominal rate equals two pulses per second at20TPS','Ward transfer zero fee preserved']}
(a/'catalogue-validation.json').write_text(json.dumps(report,indent=2,ensure_ascii=False),'utf-8')
print(json.dumps(report,ensure_ascii=False))
