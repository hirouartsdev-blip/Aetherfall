import json, sys, zlib, hashlib, urllib.request, os, shutil
from concurrent.futures import ThreadPoolExecutor
man = json.load(open('/home/user/Aetherfall/launcher-go/manifest.json'))
out = sys.argv[1]; cache = '/tmp/claude-0/s/906593764380/scratchpad/jars/dl'
def sha(b): return hashlib.sha1(b).hexdigest()
def get(m):
    dest = os.path.join(out, m['file'])
    if os.path.exists(dest) and sha(open(dest,'rb').read()) == m['sha1']: return 'have'
    c = os.path.join(cache, m['file'])
    if os.path.exists(c) and sha(open(c,'rb').read()) == m['sha1']:
        shutil.copy(c, dest); return 'cache'
    for attempt in range(4):
        try:
            if m.get('url'):
                data = urllib.request.urlopen(m['url'], timeout=120).read()
            else:
                z = m['zipOffset']
                req = urllib.request.Request(man['zip'], headers={'Range': f"bytes={z['o']}-{z['o']+z['c']-1}"})
                raw = urllib.request.urlopen(req, timeout=120).read()
                data = raw if z['m'] == 0 else zlib.decompress(raw, -15)
            if sha(data) != m['sha1']: raise ValueError('sha1 diferente')
            open(dest, 'wb').write(data); return 'ok'
        except Exception as e:
            err = str(e)
    return 'FALHOU ' + err
with ThreadPoolExecutor(8) as ex:
    res = list(ex.map(get, man['mods']))
from collections import Counter
print(Counter(r if not r.startswith('FALHOU') else 'falhou' for r in res))
for m, r in zip(man['mods'], res):
    if r.startswith('FALHOU'): print(m['file'], r)
