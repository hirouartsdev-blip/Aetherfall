import json,zipfile,subprocess,concurrent.futures,re,pathlib
BASE=pathlib.Path(r'D:\ALTERAÇÕES DE MODS\mine magic')
OUT=BASE/'aetherfall-mana-economy/audit'
PROFILE=pathlib.Path(r'C:\Users\Alan\curseforge\minecraft\Instances\Aetherfall 2.0')
SPELLS=json.loads((BASE/'aetherfall-expeditions/audit/registered_spells.json').read_text('utf-8'))
JAVAP=r'C:\Program Files\Eclipse Adoptium\jdk-21.0.11.10-hotspot\bin\javap.exe'
classes={s['class'] for s in SPELLS}
classes.update(['dev.iss_sable_additions.ISS_Sable_Additions','dev.iss_sable_additions.SpellRegistry','dev.iss_sable_additions.ModSpells'])
lookup={}
for jar in (PROFILE/'mods').glob('*.jar'):
    try:
        with zipfile.ZipFile(jar) as z:
            for entry in z.namelist():
                clazz=entry[:-6].replace('/','.') if entry.endswith('.class') else None
                if clazz in classes or (jar.name.startswith('ISS-Sable') and any(k in entry.lower() for k in ('registr','spell')) and '$' not in entry and clazz): lookup[clazz]=jar
    except zipfile.BadZipFile: pass

def run(t):
    clazz,jar=t
    p=subprocess.run([JAVAP,'-p','-c','-classpath',str(jar),clazz],capture_output=True,text=True,encoding='utf-8',errors='replace')
    path=OUT/'spell-bytecode'/f'{clazz}.txt';path.parent.mkdir(parents=True,exist_ok=True);path.write_text(p.stdout,'utf-8')
    return clazz,{'jar':jar.name,'bytecode':str(path.relative_to(OUT)),'ok':p.returncode==0,'stderr':p.stderr[:300]}
with concurrent.futures.ThreadPoolExecutor(max_workers=6) as pool: result=dict(pool.map(run,lookup.items()))
(OUT/'spell-class-sources.json').write_text(json.dumps(result,indent=2,ensure_ascii=False),'utf-8')
print('classes',len(result),'missing',classes-set(lookup),'failed',sum(not x['ok'] for x in result.values()))
