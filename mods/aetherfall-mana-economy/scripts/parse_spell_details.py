import pathlib,json,re
b=pathlib.Path(r'D:\ALTERAÇÕES DE MODS\mine magic\aetherfall-mana-economy\audit')
s=json.loads(pathlib.Path(r'D:\ALTERAÇÕES DE MODS\mine magic\aetherfall-expeditions\audit\registered_spells.json').read_text())
def const(line):
 m=re.search(r'\biconst_(m1|\d)',line)
 if m:return -1 if m[1]=='m1' else int(m[1])
 m=re.search(r'\b(?:bipush|sipush)\s+(-?\d+)',line)
 if m:return int(m[1])
 m=re.search(r'// (?:int|float|double) (-?[\d.]+)',line)
 return float(m[1]) if m else None
r=[]
for x in s:
 p=b/'spell-bytecode'/f'{x["class"]}.txt';t=p.read_text('utf-8') if p.exists() else '';lines=t.splitlines();row={k:v for k,v in x.items() if not k.startswith('configured')}
 for field in ['baseManaCost','manaCostPerLevel','castTime']:
  hits=[i for i,l in enumerate(lines) if f'// Field {field}:I' in l and 'putfield' in l]
  row[field]=const(lines[hits[0]-1]) if len(hits)==1 else None
  if hits and any('goto ' in l for l in lines[max(0,hits[0]-6):hits[0]]):row[field]=None
 castblock=re.search(r'public .*CastType getCastType\(\);(.*?)(?=\n  (?:public|private|protected|static)|\Z)',t,re.S)
 types=re.findall(r'CastType\.(\w+):',castblock[1] if castblock else '')
 row['castType']=types[0] if len(types)==1 else None
 row['getManaCostOverride']='public int getManaCost(int);' in t
 if row['getManaCostOverride']:
  m=re.search(r'static \{\};(.*?)putstatic.*Field MANA_COST_BY_LEVEL:',t,re.S)
  if m:
   arr=[];ls=m[1].splitlines()
   for i,l in enumerate(ls):
    if 'iastore' in l:arr.append(const(ls[i-1]))
   row['currentCostArray']=arr
 row['effectKeys']=list(dict.fromkeys(re.findall(r'// String ((?:ui\.|spell\.)[^\s]+)',t)))
 row['effectGetters']=list(dict.fromkeys(re.findall(r'  (?:public|private|protected) [\w.<>\[\]]+ ((?:get|calculate)\w+)\(',t)))
 r.append(row)
(b/'spell-static-details.json').write_text(json.dumps(r,indent=2),'utf-8')
for row in r: print(row['id'],row['baseManaCost'],row['manaCostPerLevel'],row['castType'],row['castTime'],row.get('currentCostArray',''),','.join(row['effectKeys'])[:130])
