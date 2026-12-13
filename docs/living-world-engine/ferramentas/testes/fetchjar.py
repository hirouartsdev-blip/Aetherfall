import json, sys, zlib, hashlib, urllib.request, os
man = json.load(open('/home/user/Aetherfall/launcher-go/manifest.json'))
outdir = sys.argv[1]
for pat in sys.argv[2:]:
    for m in man['mods']:
        if pat.lower() in m['file'].lower():
            dest = os.path.join(outdir, m['file'])
            if os.path.exists(dest): print('have', m['file']); continue
            url = m.get('url')
            if url:
                data = urllib.request.urlopen(url).read()
            else:
                z = m['zipOffset']
                req = urllib.request.Request(man['zip'], headers={'Range': f"bytes={z['o']}-{z['o']+z['c']-1}"})
                raw = urllib.request.urlopen(req).read()
                data = raw if z['m']==0 else zlib.decompress(raw, -15)
            ok = hashlib.sha1(data).hexdigest()==m['sha1']
            open(dest,'wb').write(data)
            print(m['file'], len(data), 'sha1 ok' if ok else 'SHA MISMATCH', 'modrinth' if url else 'drive')
