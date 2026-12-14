"""Baixa os mods do pack Aetherfall listados em launcher-go/manifest.json.

Uso (na raiz do repositório):  python3 -I docs/living-world-engine/ferramentas/baixar_mods_do_pack.py PASTA [filtro]
Ex.: ... /tmp/mods IceAndFire   -> baixa só os jars cujo nome contém "IceAndFire".
Mods com "url" vêm do Modrinth; os outros saem do zip do pack (campo "zip" do manifesto, Google Drive),
lendo só o pedaço do arquivo pelo "zipOffset". Cada jar é conferido pelo sha1.
"""
import json, sys, zlib, hashlib, urllib.request, os
from concurrent.futures import ThreadPoolExecutor

man = json.load(open('launcher-go/manifest.json'))
out = sys.argv[1]; filt = sys.argv[2].lower() if len(sys.argv) > 2 else ''
os.makedirs(out, exist_ok=True)
def sha(b): return hashlib.sha1(b).hexdigest()
def get(m):
    dest = os.path.join(out, m['file'])
    if os.path.exists(dest) and sha(open(dest, 'rb').read()) == m['sha1']: return 'ja tinha'
    err = ''
    for _ in range(4):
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
mods = [m for m in man['mods'] if filt in m['file'].lower()]
with ThreadPoolExecutor(8) as ex:
    for m, r in zip(mods, ex.map(get, mods)): print(r, m['file'])
