import json, hashlib, os, sys, time
repo, modsjson = sys.argv[1], sys.argv[2]
mods = json.load(open(modsjson))
out = []
for m in mods:
    url = m.get("url") or f"https://github.com/hirouartsdev-blip/Aetherfall/releases/download/mods/{m['sha1']}.jar"
    out.append({"file": m["file"], "sha1": m["sha1"], "size": m["size"], "url": url})
files = []
base = os.path.join(repo, "pack")
for d in ["config","resourcepacks","shaderpacks"]:
    for root, _, names in os.walk(os.path.join(base, d)):
        for n in sorted(names):
            p = os.path.join(root, n)
            files.append({"path": os.path.relpath(p, base).replace(os.sep,"/"), "sha1": hashlib.sha1(open(p,"rb").read()).hexdigest()})
man = {"version": time.strftime("%Y.%m.%d-%H%M"), "launcherVersion": 1, "minecraft": "1.21.1", "loader": "neoforge", "mods": out, "files": files}
json.dump(man, open(os.path.join(repo,"manifest.json"),"w"), indent=1, ensure_ascii=False)
print(len(out), "mods", len(files), "files")
