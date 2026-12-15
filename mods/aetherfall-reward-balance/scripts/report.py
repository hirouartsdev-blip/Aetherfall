"""Build traceable UTF-8 CSV/JSON evidence from installed data and actual runtime IDs."""
from pathlib import Path
from collections import defaultdict,Counter
import json,csv,hashlib
ROOT=Path(__file__).resolve().parents[1]; OUT=ROOT/'reports';OUT.mkdir(exist_ok=True)
def load(path):return json.loads((ROOT/path).read_text(encoding='utf-8'))
def save(name,x):(OUT/name).write_text(json.dumps(x,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
def csvfile(name,rows):
    if not rows:return
    with (OUT/name).open('w',encoding='utf-8-sig',newline='') as f:
        fields=list(dict.fromkeys(k for row in rows for k in row));w=csv.DictWriter(f,fieldnames=fields);w.writeheader();w.writerows(rows)
registry=load('validation/runtime-registry.json'); actual={r['id']:r for r in registry}
localized=load('audit/items.json');resources=load('audit/resources.json'); policy=load('src/main/resources/default-policy.json')
sim=load('validation/loot-simulation.json'); item_stats=sim['itemUnits'];sources=defaultdict(set);effects=defaultdict(list);refs=[];edges=[]
def walk(v,path='$',parents=()):
    if isinstance(v,dict):
        for k,c in v.items():yield from walk(c,path+'.'+k,parents+(v,))
    elif isinstance(v,list):
        for i,c in enumerate(v):yield from walk(c,path+f'[{i}]',parents)
    elif isinstance(v,str):yield v,path,parents
for r in resources:
    origin=f"{r['kind']}|{r['id']}|{r['jar']}"
    for value,path,parents in walk(r['data']):
        if value in actual:
            sources[value].add(origin)
            contexts=[{k:v for k,v in p.items() if k in ('weight','quality','rolls','bonus_rolls','conditions','functions','chance','count','rarity','type')} for p in parents]
            refs.append({'item':value,'kind':r['kind'],'source':r['id'],'jar':r['jar'],'path':path,'context':contexts})
            if r['kind'] in ('affixes','gems','extra_gem_bonuses','irons_jewelry','weapon_attributes'):effects[value].append(origin)
        if parents and isinstance(parents[-1],dict) and parents[-1].get('type') in ('minecraft:loot_table','loot_table') and path.rsplit('.',1)[-1] in ('name','value'):
            edges.append({'parent':r['id'],'child':value,'jar':r['jar'],'path':path})
save('references-items.json',refs);save('nested-tables.json',edges)
tableparents=defaultdict(set)
for e in edges:tableparents[e['child']].add(e['parent'])
rows=[]
for rid,r in sorted(actual.items()):
    local=localized.get(rid,{});tier=r['tier'];p=policy['retention'][tier][0];observed=[]
    for quality in ('PROGRESSION','STRONG','EXCEPTIONAL','COMMON'):
        key=rid+'|'+quality
        if key in item_stats:observed.append(f"{quality}:{item_stats[key][0]}->{item_stats[key][1]}")
    direct=sorted(sources[rid]);parent=set()
    for s in direct:
        sid=s.split('|')[1]; todo=[sid];seen=set()
        while todo:
            child=todo.pop()
            for ptable in tableparents[child]:
                if ptable not in seen:seen.add(ptable);todo.append(ptable)
        parent.update(seen)
    desc=' | '.join(dict.fromkeys(str(x) for x in local.get('descriptions',{}).values()))
    if rid=='artifacts:aqua_dashers':desc='Permite correr sobre a água. '+desc
    if rid=='relics:aqua_walker':desc='Permite caminhar temporariamente sobre a água; habilidades escalam com evolução. '+desc
    protected=rid in ('irons_spellbooks:arcane_essence','irons_spellbooks:cinder_essence')
    rows.append({'id_real':rid,'nome':local.get('names',{}).get('pt_br',local.get('names',{}).get('en_us',r['descriptionId'])),'classe':r['class'],'categoria_padrao':tier,'regra_id':policy['items'].get(rid,''),'efeito_documentado':desc or 'Consultar classe/atributos e dados anexos; efeito especial não inferido apenas pelo nome.','atributos_padrao':json.dumps(r.get('attributes',[]),ensure_ascii=False),'componentes_padrao':json.dumps(r['components'],ensure_ascii=False),'fontes_diretas':' ; '.join(direct),'tabelas_pais':' ; '.join(sorted(parent)),'frequencia_atual':'Condicionada aos pesos, rolls, sorte, mundo e código; ver references-items.json; não é chance absoluta por vila.','observado_unidades_antes_depois':' ; '.join(observed),'mudanca':'PROTEÇÃO ABSOLUTA; nenhuma alteração' if protected else f'Reter {policy["retention"][tier][0]*100:g}% das unidades originais desta categoria fora de expedição; componentes podem elevar categoria. Fabricação preservada.','cobertura':'ID confirmado no registro real; fontes de dados indexadas; código por namespace em code-routes.csv.'})
csvfile('items-completos.csv',rows)
codes=load('audit/reward-code-index.json')
csvfile('code-routes.csv',[{'jar':x['jar'],'classe':x['class'],'sinais':' | '.join(x['signals']),'estado':'Índice de candidatos do bytecode, não prova automática de uma rota de recompensa; classes selecionadas revisadas no relatório.'} for x in codes])
csvfile('mods-completos.csv',[{'jar':x['jar'],'sha256':x['sha256'],'nested':x['nested'],'mods':json.dumps(x['mods'],ensure_ascii=False),'resources':json.dumps(x['counts'])} for x in load('audit/inventory.json')])
csvfile('simulacoes-tabelas.csv',sim['rows'])
save('resumo-auditoria.json',load('audit/summary.json'));save('problemas-originais.json',load('audit/problems.json'))
save('politica-aplicada.json',policy);save('nomes-descartados-sem-id-real.json',load('audit/unregistered-name-candidates.json'))
save('evidencia-fontes.json',{'resources':resources,'external':load('audit/external-data.json'),'worldDatapacks':load('audit/world-datapacks.json')})
save('variantes-observadas.json',sim.get('variantSamples',{}))
summary={'registeredItems':len(actual),'explicitRules':len(policy['items']),'directItemReferences':len(refs),'nestedTableEdges':len(edges),'rawSimulationTotals':sim['totals'],'errors':[r for r in sim['rows'] if r.get('error')],'defaultCategories':dict(Counter(r['tier'] for r in registry))}
save('resultado.json',summary);print(json.dumps({k:v for k,v in summary.items() if k!='errors'},indent=2))
