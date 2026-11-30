import json, struct, sys, zipfile, hashlib
zpath, manin, out = sys.argv[1:4]
ZIPID = "1IPDEjzwf9MHGbNPb-COjmExVx7v8cm4_"
man = json.load(open(manin))
z = zipfile.ZipFile(zpath); f = open(zpath, "rb")
idx = {}
for i in z.infolist():
    f.seek(i.header_offset); h = f.read(30)
    n, e = struct.unpack("<HH", h[26:30])
    idx[i.filename] = (i.header_offset + 30 + n + e, i.compress_size, i.compress_type, i.file_size)
def loc(name, sha1):
    off, cs, ct, fs = idx[name]
    assert ct in (0, 8), name
    import zlib
    f.seek(off); d = f.read(cs)
    if ct == 8: d = zlib.decompress(d, -15)
    assert hashlib.sha1(d).hexdigest() == sha1, name
    return {"o": off, "c": cs, "m": ct}
for m in man["mods"]:
    if "modrinth" in m["url"]: continue
    m["zipOffset"] = loc("Nova pasta/mods/" + m["file"], m["sha1"]); del m["url"]
import zlib
man["files"] = []
for name in sorted(idx):
    if name.endswith("/") or name.endswith(".bak"): continue
    rel = name[len("Nova pasta/"):]
    if rel.split("/")[0] not in ("config", "resourcepacks", "shaderpacks"): continue
    off, cs, ct, fs = idx[name]
    f.seek(off); d = f.read(cs)
    if ct == 8: d = zlib.decompress(d, -15)
    man["files"].append({"path": rel, "sha1": hashlib.sha1(d).hexdigest(), "size": fs, "zipOffset": {"o": off, "c": cs, "m": ct}})
man["zip"] = "https://drive.usercontent.google.com/download?id=%s&export=download&confirm=t" % ZIPID
man["server"] = "enx-cirion-76.enx.host:10097"
json.dump(man, open(out, "w"), separators=(",", ":"))
print("ok", len(man["mods"]), len(man["files"]))
