"""Publica uma atualização do modpack (rodar no PC do dono do servidor).

Uso:
    python admin/publicar.py "C:\\caminho\\da\\pasta\\do\\perfil"

O que faz:
 1. Copia config/, resourcepacks/ e shaderpacks/ do seu perfil para pack/ deste repositório.
 2. Para cada .jar em mods/: se existe no Modrinth (mesmo hash), usa o link de lá;
    senão, envia o .jar para o Release "mods" do GitHub.
 3. Gera manifest.json e faz commit + push.
Os jogadores recebem tudo na próxima vez que abrirem o Aetherfall Launcher.

Precisa: git configurado com acesso a este repositório e um token do GitHub
(variável GITHUB_TOKEN, ou o `gh` CLI logado).
"""
import hashlib
import json
import os
import shutil
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

REPO = "hirouartsdev-blip/Aetherfall"
ASSET_TAG = "mods"
SYNC_DIRS = ["config", "resourcepacks", "shaderpacks"]
SKIP_SUFFIX = (".bak", ".log", ".tmp")
UA = "aetherfall-publicar/1.0"
HERE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def sha1(path):
    h = hashlib.sha1()
    with open(path, "rb") as f:
        for c in iter(lambda: f.read(1 << 20), b""):
            h.update(c)
    return h.hexdigest()


def token():
    t = os.environ.get("GITHUB_TOKEN") or os.environ.get("GH_TOKEN")
    if t:
        return t
    try:
        return subprocess.check_output(["gh", "auth", "token"], text=True).strip()
    except Exception:
        sys.exit("Sem token do GitHub: defina GITHUB_TOKEN ou rode `gh auth login`.")


def api(method, url, tok=None, data=None, ctype="application/json"):
    headers = {"User-Agent": UA, "Accept": "application/vnd.github+json"}
    if tok:
        headers["Authorization"] = "Bearer " + tok
    if data is not None:
        headers["Content-Type"] = ctype
        if ctype == "application/json":
            data = json.dumps(data).encode()
    req = urllib.request.Request(url, data=data, method=method, headers=headers)
    with urllib.request.urlopen(req, timeout=600) as r:
        body = r.read()
        return json.loads(body) if body else {}


def modrinth_lookup(hashes):
    out = {}
    for i in range(0, len(hashes), 500):
        part = hashes[i:i + 500]
        res = api("POST", "https://api.modrinth.com/v2/version_files", data={"hashes": part, "algorithm": "sha1"})
        for h, ver in res.items():
            for f in ver.get("files", []):
                if f["hashes"].get("sha1") == h:
                    out[h] = f["url"]
    return out


def ensure_release(tok):
    try:
        return api("GET", f"https://api.github.com/repos/{REPO}/releases/tags/{ASSET_TAG}", tok)
    except urllib.error.HTTPError as e:
        if e.code != 404:
            raise
    return api("POST", f"https://api.github.com/repos/{REPO}/releases", tok,
               {"tag_name": ASSET_TAG, "name": "Arquivos dos mods (não baixe manualmente)",
                "body": "Usado pelo Aetherfall Launcher para baixar mods que não estão no Modrinth."})


def mirror(src, dst):
    if os.path.isdir(dst):
        shutil.rmtree(dst)
    if os.path.isdir(src):
        shutil.copytree(src, dst, ignore=shutil.ignore_patterns(*["*" + s for s in SKIP_SUFFIX]))


def main():
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    prof = os.path.abspath(sys.argv[1])
    mods_dir = os.path.join(prof, "mods")
    if not os.path.isdir(mods_dir):
        sys.exit(f"Não achei a pasta mods em {prof}")

    print("1/4 Copiando configs…")
    for d in SYNC_DIRS:
        mirror(os.path.join(prof, d), os.path.join(HERE, "pack", d))

    print("2/4 Lendo mods…")
    mods = []
    for name in sorted(os.listdir(mods_dir)):
        p = os.path.join(mods_dir, name)
        if name.lower().endswith(".jar") and os.path.isfile(p):
            mods.append({"file": name, "sha1": sha1(p), "size": os.path.getsize(p), "_path": p})
    found = modrinth_lookup([m["sha1"] for m in mods])
    print(f"   {len(found)} de {len(mods)} mods vêm do Modrinth")

    print("3/4 Enviando o resto para o GitHub…")
    tok = token()
    rel = ensure_release(tok)
    have = {a["name"] for a in rel.get("assets", [])}
    upload_base = rel["upload_url"].split("{")[0]
    for m in mods:
        if m["sha1"] in found:
            m["url"] = found[m["sha1"]]
            continue
        asset = m["sha1"] + ".jar"
        m["url"] = f"https://github.com/{REPO}/releases/download/{ASSET_TAG}/{asset}"
        if asset in have:
            continue
        print("   enviando", m["file"])
        with open(m["_path"], "rb") as f:
            api("POST", upload_base + "?name=" + urllib.parse.quote(asset), tok, f.read(), "application/java-archive")

    files = []
    for d in SYNC_DIRS:
        base = os.path.join(HERE, "pack", d)
        for root, _, names in os.walk(base):
            for n in sorted(names):
                p = os.path.join(root, n)
                rel_path = os.path.relpath(p, os.path.join(HERE, "pack")).replace(os.sep, "/")
                files.append({"path": rel_path, "sha1": sha1(p)})

    man_path = os.path.join(HERE, "manifest.json")
    old = {}
    if os.path.isfile(man_path):
        with open(man_path, encoding="utf-8") as f:
            old = json.load(f)
    man = {
        "version": time.strftime("%Y.%m.%d-%H%M"),
        "launcherVersion": old.get("launcherVersion", 1),
        "minecraft": "1.21.1",
        "loader": "neoforge",
        "mods": [{k: v for k, v in m.items() if k != "_path"} for m in mods],
        "files": files,
    }
    with open(man_path, "w", encoding="utf-8") as f:
        json.dump(man, f, indent=1, ensure_ascii=False)

    print("4/4 Publicando…")
    subprocess.check_call(["git", "-C", HERE, "add", "-A", "manifest.json", "pack"])
    if subprocess.call(["git", "-C", HERE, "diff", "--cached", "--quiet"]) == 0:
        print("Nada mudou desde a última publicação.")
        return
    subprocess.check_call(["git", "-C", HERE, "commit", "-m", "Atualiza modpack " + man["version"]])
    subprocess.check_call(["git", "-C", HERE, "push"])
    print(f"Pronto! Versão {man['version']} publicada. Os jogadores recebem ao abrir o launcher.")


if __name__ == "__main__":
    main()
