import hashlib, json, os, sys, urllib.request
mods = sys.argv[1]; out = sys.argv[2]
files = sorted(f for f in os.listdir(mods) if f.endswith('.jar'))
info = {}
for f in files:
    p = os.path.join(mods, f); d = open(p,'rb').read()
    info[f] = {"file": f, "sha1": hashlib.sha1(d).hexdigest(), "sha512": hashlib.sha512(d).hexdigest(), "size": len(d)}
req = urllib.request.Request("https://api.modrinth.com/v2/version_files", method="POST",
    data=json.dumps({"hashes":[v["sha1"] for v in info.values()],"algorithm":"sha1"}).encode(),
    headers={"Content-Type":"application/json","User-Agent":"aetherfall-launcher/1.0"})
res = json.load(urllib.request.urlopen(req))
for v in info.values():
    ver = res.get(v["sha1"])
    if ver:
        for fl in ver["files"]:
            if fl["hashes"]["sha1"] == v["sha1"]:
                v["url"] = fl["url"]
json.dump(list(info.values()), open(out,"w"), indent=1)
print(sum(1 for v in info.values() if "url" in v), "of", len(info), "on Modrinth")
print(sum(v["size"] for v in info.values() if "url" not in v)//2**20, "MB not on Modrinth")
