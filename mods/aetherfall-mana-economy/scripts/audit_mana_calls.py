import pathlib,zipfile,json,subprocess,concurrent.futures
p=pathlib.Path(r'C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0\mods');o=pathlib.Path(r'D:\ALTERAÇÕES DE MODS\mine magic\aetherfall-mana-economy\audit')
jarstarts=('irons_spellbooks-','somakespells-','chronomancy-','ironsable-','ISS-Sable-','wind_spellbooks-','crystal_chronicles-')
found=[]
for j in p.glob('*.jar'):
 if not j.name.startswith(jarstarts):continue
 with zipfile.ZipFile(j) as z:
  for e in z.namelist():
   if not e.endswith('.class'):continue
   b=z.read(e)
   if b'io/redspace/ironsspellbooks/api/magic/MagicData' in b and any(x in b for x in (b'setMana',b'addMana',b'regen',b'Regen',b'getManaCost')):
    found.append({'jar':j.name,'class':e[:-6].replace('/','.')})
(o/'mana-call-candidates.json').write_text(json.dumps(found,indent=2),'utf-8')
def run(v):
 p1=subprocess.run([r'C:\Program Files\Eclipse Adoptium\jdk-21.0.11.10-hotspot\bin\javap.exe','-p','-c','-classpath',str(p/v['jar']),v['class']],capture_output=True,text=True,encoding='utf-8',errors='replace')
 t=p1.stdout;f=o/'mana-call-bytecode'/f'{v["class"]}.txt';f.parent.mkdir(exist_ok=True);f.write_text(t,'utf-8');return {'class':v['class'],'jar':v['jar'],'calls':[l.strip() for l in t.splitlines() if any(k in l for k in ('.setMana:', '.addMana:', '.getManaCost:', 'getManaRegen','MANA_REGEN'))]}
with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:r=list(pool.map(run,found))
(o/'mana-direct-calls.json').write_text(json.dumps(r,indent=2),'utf-8')
print('candidates',len(found),'setters',sum(bool(x['calls']) for x in r))
for x in r:
 if any('.setMana:' in c or '.addMana:' in c for c in x['calls']):print(x)
