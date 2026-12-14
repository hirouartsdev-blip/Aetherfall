import json,pathlib,csv,re
BASE=pathlib.Path(__file__).resolve().parents[1]; audit=BASE/'audit'
static={x['id']:x for x in json.loads((audit/'spell-static-details.json').read_text('utf-8-sig'))}
runtime=json.loads((audit/'runtime-spells-baseline.json').read_text('utf-8-sig'))
props={}
for line in (audit/'spell-proposals-individual.txt').read_text('utf-8-sig').splitlines():
 if not line or line.startswith('#'):continue
 id,values,rationale=line.split('|',2);props[id]={'cost':[int(v) for v in values.split(',')],'rationale':rationale}
fix={
'irons_spellbooks:blessing_of_life':([5,5,8,10,12],'Cura sagrada direcionada em conjuração LONG, sem a abrangência do círculo de cura; preço reduzido para suporte pontual.'),
'somakespells:fire_blast':([3,3,5,5,8,8,10,10,12,15],'Disparo de fogo direto com custo nativo inicial 10; proposta de ataque simples, sem o grande raio e duração do vórtice.'),
'irons_spellbooks:spectral_hammer':([5,5,8,10,12],'Ferramenta de mineração em volume a até 16 blocos; substitui trabalho com ferramentas, sem ser golpe de combate.'),
'irons_spellbooks:ice_tomb':([10,12,15,18,20,22,25,28],'Protege e aprisiona o próprio usuário em gelo enquanto cura; preço considera sobrevivência e imobilidade própria.'),
'irons_spellbooks:snowball':([5,5,8,10,12],'Bola de neve cria efeito de área com raio e duração próprios; custa mais que um projétil básico de dano.'),
'irons_spellbooks:gluttony':([5,5,8,10,12],'Converte alimento em mana durante um efeito temporário. Desabilitada por política até definição adicional para bônus por comer; custo proposto só para revisão.'),
'irons_spellbooks:devour':([10,12,15,18,20],'Mordida causa dano e aumenta vida máxima ao matar; o ganho persistente justifica custo acima de corte simples.'),
'irons_spellbooks:heartstop':([20,25,30,35,40],'Efeito de sangue defensivo/ofensivo com duração; custo inclui a vantagem mantida após a conjuração.'),
'irons_spellbooks:heat_surge':([10,12,15,18,20],'Surto em área aplica rend durante uma duração, aumentando dano posterior; controle do preço pela área e intensidade.'),
'irons_spellbooks:fortify':([10,12,15,18,20],'Concede absorção em área, podendo proteger vários aliados; custo acima de um escudo individual.'),
'irons_spellbooks:spider_aspect':([10,12,15,18,20],'Efeito duradouro aumenta dano contra alvos envenenados; cobra a janela ofensiva e sinergia de veneno.'),
'somakespells:ritual_flame':([3],'Ritual utilitário exige alvo e receita válidos; não é tempestade ofensiva. Preço pequeno sobre consumo nativo de ingredientes preservado.'),
'somakespells:thunder_cloud':([3,3,4,4,5],'Nuvem canalizada causa dano repetido. Cada pulso de dez ticks paga a manutenção, sem taxa separada de abertura.'),
'somakespells:comforting_lullaby':([2,2,3,3,4],'Canção canalizada cura em área e aplica efeito durante a manutenção; paga por pulso, sem cobrança inicial adicional.'),
'somakespells:sea_serpent_jet':([10,12,15,18,20],'Jato da serpente é conjuração LONG de 20 ticks com dano dirigido; taxa única, não cobrança contínua.'),
'chronomancy:temporal_stasis_beam':([20,22,25,28,30],'Feixe de estase é INSTANT no addon instalado; custo único pelo controle, sem supor canalização pelo nome.'),
'ironsable:maelstrom':([10,12,15,18,20],'Maelstrom é INSTANT no addon instalado; aplica atração a entidades e estruturas, com custo único.'),
'ironsable:kinetic_barrier':([3,3,4,4,5],'Barreira cinética é CONTINUOUS: envolve estrutura e repele outras enquanto mantida; preço por pulso.'),
'iss_sable_additions:arcane_burner':([10,12,15,18,20],'Queimador é INSTANT e grava força/duração; custo único por impulso persistente, sem falsa taxa de canalização.'),
'iss_sable_additions:gyroscopic_balance':([5,5,8,10,12],'Estabilização INSTANT da orientação da embarcação tem utilidade de navegação, sem dano ou grande área ofensiva.')
}
for k,(cost,rationale) in fix.items():props[k]={'cost':cost,'rationale':rationale}
assert set(props)=={x['id'] for x in runtime},('missing',set(x['id'] for x in runtime)-set(props),'extra',set(props)-set(x['id'] for x in runtime))
sources=json.loads((audit/'spell-class-sources.json').read_text('utf-8-sig'))
effects_path=audit/'runtime-spell-effects.json'
effects={x['id']:x for x in json.loads(effects_path.read_text('utf-8-sig'))} if effects_path.exists() else {}
out=[];overrides={};csvrows=[]
for x in sorted(runtime,key=lambda x:x['id']):
 id=x['id']; p=props[id]; old=static.get(id,{}); levels=x['costByLevel']; costs=p['cost']; arr=[costs[min(l['level']-1,len(costs)-1)] for l in levels]
 overrides[id]=arr; continuous=x['castType']=='CONTINUOUS';ward=id=='arcane_ward:mana_transfer'
 row={'id':id,'spellClass':x['class'],'isEnabledInOriginalProfile':x['isEnabled'],'configuredMaxLevel':x['configuredMaxLevel'],'originalDefaultMaxLevel':x['originalDefaultMaxLevel'],'castType':x['castType'],'current':{'baseManaCost':old.get('baseManaCost'),'manaCostPerLevel':old.get('manaCostPerLevel'),'costByLevel':levels,'sourceKind':'runtime-baseline-confirmed-installed-dependencies','source':'audit/runtime-spells-baseline.json','formulaNotes':'Custo por chamada nativa, antes de ajustes por livro do Arcanum e de eventos de atributos/equipamentos.'},'proposed':{'costByLevel':[{'level':l['level'],'cost':v} for l,v in zip(levels,arr)],'initialManaCost':0 if continuous else arr[0],'channelCostPerPulse':arr[0] if continuous else None,'channelIntervalTicks':10 if continuous else None,'channelManaPerSecondAt20TPS':arr[0]*2 if continuous else None,'extraRecastCost':0,'disabledByPolicy':id=='irons_spellbooks:gluttony'},'rationale':p['rationale'],'effectEvidence':old.get('effectKeys',[]),'effectGetters':old.get('effectGetters',[]),'bytecodeSource':sources.get(x['class'],{}),'arcanumTuning':'Preserva cotação do snapshot existente; defaults 1x. Ajustes de área/duração/força podem aumentar ou diminuir a nova base no mesmo fluxo nativo.','notes':[]}
 if id in effects:row['runtimeEffectMetrics']=effects[id]
 if continuous:row['notes'].append('Não há tarifa extra de início: primeiro pulso custa como os seguintes. Taxa nominal em 20 TPS; a 10 TPS ocorrem metade dos pulsos e dos efeitos por segundo real. Regeneração permanece em tempo real.')
 if not x['isEnabled']:row['notes'].append('Registrada, mas desabilitada nas configurações nativas; consta para cobertura completa. O novo mod preserva esse estado e não a reativa.')
 if ward:row['notes'].append('Taxa de conjuração zero. A doação desconta até 20 mana por pulso e transfere exatamente o valor aceito pelo altar. O consumo e a capacidade existentes da barreira são preservados.')
 if x['configuredMaxLevel']<x['originalDefaultMaxLevel']:row['notes'].append(f'O perfil limita esta magia ao nível {x["configuredMaxLevel"]}; os demais níveis originais ficam registrados para revisão. Níveis acima do último explicitado mantêm o último custo listado.')
 if id=='irons_spellbooks:gluttony':row['notes'].append('Conversão alimentação→mana bloqueada por padrão, por ausência de definição adicional. Não concede os cinco pontos nem os desconta quando o lançamento é cancelado.')
 out.append(row)
 for l,v in zip(levels,arr):csvrows.append({'id':id,'nivel':l['level'],'ativo_perfil':x['isEnabled'],'nivel_max_config':x['configuredMaxLevel'],'tipo':x['castType'],'custo_atual':l['cost'],'custo_proposto':v,'inicial':0 if continuous else v,'por_pulso':v if continuous else '','intervalo_ticks':10 if continuous else '','por_segundo_20tps':2*v if continuous else '','duracao_cast_ticks_atual':l['castTime'],'desabilitada_politica':id=='irons_spellbooks:gluttony','justificativa':p['rationale'],'fonte_atual':'audit/runtime-spells-baseline.json','classe':x['class']})
result={'schemaVersion':1,'baseline':'220 magias registradas; 219 habilitadas após sincronização nativa. Minecraft 1.21.1 / NeoForge 21.1.259 / Iron 3.16.3 / Arcanum 0.4.18','registeredCount':len(out),'enabledInOriginalProfile':sum(x['isEnabledInOriginalProfile'] for x in out),'policy':{'normalRegenerationSeconds':28800,'individualProposals':True,'rarityMultiplierUsed':False,'originalConfiguredLevelLimitsUnchanged':True,'nativeArcanumTuningPreserved':True,'nativeRecastsPreserved':True,'continuousPulseTicks':10,'unknownSpellFallback':'native unchanged, audit warning recommended'},'spells':out}
(audit/'proposed-spell-costs.json').write_text(json.dumps(result,ensure_ascii=False,indent=2),'utf-8')
simple={'schemaVersion':1,'spells':overrides}
(audit/'spell-cost-overrides.json').write_text(json.dumps(simple,ensure_ascii=False,indent=2),'utf-8')
resource=BASE/'src/main/resources/data/aetherfall_mana/spell_costs.json';resource.parent.mkdir(parents=True,exist_ok=True);resource.write_text(json.dumps(simple,ensure_ascii=False,indent=2),'utf-8')
with (audit/'tabela-custos-magias.csv').open('w',encoding='utf-8-sig',newline='') as f:
 w=csv.DictWriter(f,fieldnames=list(csvrows[0]),delimiter=';');w.writeheader();w.writerows(csvrows)
print('spells',len(out),'level_rows',len(csvrows),'continuous',sum(x['castType']=='CONTINUOUS' for x in out),'reduced level1',sum(x['current']['costByLevel'][0]['cost']>x['proposed']['costByLevel'][0]['cost'] for x in out))
