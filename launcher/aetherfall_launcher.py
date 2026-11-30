"""Aetherfall Launcher: mantém os mods do jogador iguais aos do servidor e abre o jogo.

Fluxo: lê manifest.json do GitHub -> baixa só o que mudou (conferindo SHA-1) ->
move mods que saíram do pack para uma pasta de backup -> atualiza configs que o
dono do servidor alterou -> abre o launcher do Minecraft.
"""
import hashlib
import json
import os
import shutil
import subprocess
import sys
import threading
import time
import tkinter as tk
import urllib.parse
import urllib.request
import webbrowser
from concurrent.futures import ThreadPoolExecutor, as_completed
from tkinter import filedialog, messagebox, ttk

LAUNCHER_VERSION = 1
REPO = "hirouartsdev-blip/Aetherfall"
BRANCH = "main"
MANIFEST_URL = f"https://raw.githubusercontent.com/{REPO}/{BRANCH}/manifest.json"
RAW_BASE = f"https://raw.githubusercontent.com/{REPO}/{BRANCH}/"
RELEASES_URL = f"https://github.com/{REPO}/releases/latest"
SERVER_ADDRESS = "enx-cirion-76.enx.host:10097"
BACKUP_DIR = "mods_removidos_aetherfall"
UA = {"User-Agent": "aetherfall-launcher/%d" % LAUNCHER_VERSION}

APPDATA = os.environ.get("APPDATA") or os.path.expanduser("~")
CFG_DIR = os.path.join(APPDATA, "AetherfallLauncher")
CFG_FILE = os.path.join(CFG_DIR, "config.json")

LAUNCHER_GUESSES = [
    r"%LOCALAPPDATA%\Programs\CurseForge Windows\CurseForge.exe",
    r"%ProgramFiles%\CurseForge Windows\CurseForge.exe",
    r"C:\XboxGames\Minecraft Launcher\Content\Minecraft.exe",
    r"%ProgramFiles(x86)%\Minecraft Launcher\MinecraftLauncher.exe",
    r"%ProgramFiles%\Minecraft Launcher\MinecraftLauncher.exe",
    r"%LOCALAPPDATA%\Programs\Modrinth App\Modrinth App.exe",
]


def load_cfg():
    try:
        with open(CFG_FILE, encoding="utf-8") as f:
            return json.load(f)
    except Exception:
        return {}


def save_cfg(cfg):
    os.makedirs(CFG_DIR, exist_ok=True)
    with open(CFG_FILE, "w", encoding="utf-8") as f:
        json.dump(cfg, f, indent=2)


def sha1_file(path):
    h = hashlib.sha1()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def http_get(url, timeout=60):
    req = urllib.request.Request(url, headers=UA)
    return urllib.request.urlopen(req, timeout=timeout)


def download(url, dest, sha1, tries=3):
    tmp = dest + ".baixando"
    os.makedirs(os.path.dirname(dest), exist_ok=True)
    last = None
    for _ in range(tries):
        try:
            h = hashlib.sha1()
            with http_get(url, 120) as r, open(tmp, "wb") as f:
                for chunk in iter(lambda: r.read(1 << 16), b""):
                    f.write(chunk)
                    h.update(chunk)
            if h.hexdigest() != sha1:
                raise IOError("arquivo corrompido (hash não confere)")
            os.replace(tmp, dest)
            return
        except Exception as e:  # tenta de novo
            last = e
            time.sleep(2)
    try:
        os.remove(tmp)
    except OSError:
        pass
    raise IOError(f"{os.path.basename(dest)}: {last}")


def raw_url(rel):
    return RAW_BASE + urllib.parse.quote(rel)


def find_game_launcher():
    for p in LAUNCHER_GUESSES:
        p = os.path.expandvars(p)
        if os.path.isfile(p):
            return p
    return ""


class App:
    def __init__(self, root):
        self.root = root
        self.cfg = load_cfg()
        self.busy = False
        root.title("Aetherfall Launcher")
        root.geometry("620x460")
        root.minsize(520, 400)
        root.configure(bg="#12161f")

        st = ttk.Style()
        try:
            st.theme_use("clam")
        except tk.TclError:
            pass
        st.configure("TFrame", background="#12161f")
        st.configure("TLabel", background="#12161f", foreground="#eef1f7", font=("Segoe UI", 10))
        st.configure("Title.TLabel", font=("Segoe UI", 20, "bold"))
        st.configure("Mute.TLabel", foreground="#a9b2c6")
        st.configure("Big.TButton", font=("Segoe UI", 13, "bold"), padding=10,
                     background="#5bbf3a", foreground="#0d1a08")
        st.map("Big.TButton", background=[("disabled", "#3b4a35"), ("active", "#6fd14c")])
        st.configure("TButton", padding=6)
        st.configure("green.Horizontal.TProgressbar", background="#5bbf3a", troughcolor="#222a3c")

        f = ttk.Frame(root, padding=18)
        f.pack(fill="both", expand=True)
        ttk.Label(f, text="Aetherfall", style="Title.TLabel").pack(anchor="w")
        ttk.Label(f, text=f"Servidor: {SERVER_ADDRESS}", style="Mute.TLabel").pack(anchor="w")

        row = ttk.Frame(f)
        row.pack(fill="x", pady=(14, 4))
        self.folder_var = tk.StringVar(value=self.cfg.get("profile", ""))
        ttk.Label(row, text="Pasta do perfil:").pack(side="left")
        ttk.Button(row, text="Escolher…", command=self.pick_folder).pack(side="right")
        self.folder_lbl = ttk.Label(f, textvariable=self.folder_var, style="Mute.TLabel", wraplength=560)
        self.folder_lbl.pack(anchor="w")

        row2 = ttk.Frame(f)
        row2.pack(fill="x", pady=(10, 4))
        self.game_var = tk.StringVar(value=self.cfg.get("game") or find_game_launcher())
        ttk.Label(row2, text="Abrir depois:").pack(side="left")
        ttk.Button(row2, text="Escolher…", command=self.pick_game).pack(side="right")
        ttk.Label(f, textvariable=self.game_var, style="Mute.TLabel", wraplength=560).pack(anchor="w")

        self.play_btn = ttk.Button(f, text="ATUALIZAR E JOGAR", style="Big.TButton", command=self.start)
        self.play_btn.pack(fill="x", pady=(16, 8))
        self.only_btn = ttk.Button(f, text="Só atualizar os mods", command=lambda: self.start(launch=False))
        self.only_btn.pack(fill="x")

        self.bar = ttk.Progressbar(f, style="green.Horizontal.TProgressbar", mode="determinate")
        self.bar.pack(fill="x", pady=(14, 4))
        self.status = tk.StringVar(value="Pronto.")
        ttk.Label(f, textvariable=self.status, style="Mute.TLabel", wraplength=560).pack(anchor="w")

        if not self.folder_var.get():
            root.after(300, self.first_run)

    # ---------- UI helpers ----------
    def ui(self, fn, *a):
        self.root.after(0, fn, *a)

    def set_status(self, text):
        self.ui(self.status.set, text)

    def set_progress(self, done, total):
        def _p():
            self.bar["maximum"] = max(total, 1)
            self.bar["value"] = done
        self.ui(_p)

    def first_run(self):
        messagebox.showinfo(
            "Bem-vindo",
            "Primeiro escolha a PASTA DO PERFIL do Minecraft (1.21.1 + NeoForge).\n\n"
            "No CurseForge: no perfil, clique nos ⋮ › Open Folder e copie esse caminho.\n"
            "No launcher oficial: normalmente é %APPDATA%\\.minecraft",
        )
        self.pick_folder()

    def pick_folder(self):
        start = self.folder_var.get() or os.path.join(APPDATA, ".minecraft")
        d = filedialog.askdirectory(title="Pasta do perfil do Minecraft", initialdir=start)
        if d:
            d = os.path.normpath(d)
            if os.path.basename(d).lower() == "mods":
                d = os.path.dirname(d)
            self.folder_var.set(d)
            self.cfg["profile"] = d
            save_cfg(self.cfg)

    def pick_game(self):
        p = filedialog.askopenfilename(title="Programa que abre o Minecraft (CurseForge ou launcher)",
                                       filetypes=[("Programas", "*.exe"), ("Todos", "*.*")])
        if p:
            self.game_var.set(os.path.normpath(p))
            self.cfg["game"] = self.game_var.get()
            save_cfg(self.cfg)

    def lock(self, on):
        self.busy = on
        state = "disabled" if on else "normal"
        self.play_btn.configure(state=state)
        self.only_btn.configure(state=state)

    # ---------- update ----------
    def start(self, launch=True):
        if self.busy:
            return
        prof = self.folder_var.get()
        if not prof or not os.path.isdir(prof):
            messagebox.showwarning("Pasta do perfil", "Escolha a pasta do perfil primeiro.")
            return
        self.lock(True)
        threading.Thread(target=self.run, args=(prof, launch), daemon=True).start()

    def run(self, prof, launch):
        try:
            changed = self.update(prof)
            self.set_status(f"Tudo certo! {changed} arquivo(s) atualizado(s).")
            if launch:
                self.ui(self.launch_game)
        except Exception as e:
            self.set_status("Erro: " + str(e))
            self.ui(messagebox.showerror, "Erro ao atualizar",
                    f"{e}\n\nConfira sua internet e tente de novo.")
        finally:
            self.ui(self.lock, False)

    def update(self, prof):
        self.set_status("Buscando a lista de mods do servidor…")
        with http_get(MANIFEST_URL + "?t=%d" % time.time(), 30) as r:
            man = json.load(r)

        if man.get("launcherVersion", 0) > LAUNCHER_VERSION:
            if self.ask_main("Nova versão do launcher",
                             "Tem uma versão nova deste programa. Abrir a página para baixar?"):
                webbrowser.open(RELEASES_URL)

        mods_dir = os.path.join(prof, "mods")
        os.makedirs(mods_dir, exist_ok=True)
        state_path = os.path.join(prof, ".aetherfall_state.json")
        try:
            with open(state_path, encoding="utf-8") as f:
                state = json.load(f)
        except Exception:
            state = {}
        applied = state.get("files", {})

        jobs = []  # (url, dest, sha1, rel)
        wanted = set()
        self.set_status("Conferindo seus mods…")
        mods = man.get("mods", [])
        for i, m in enumerate(mods):
            wanted.add(m["file"].lower())
            dest = os.path.join(mods_dir, m["file"])
            if os.path.isfile(dest) and os.path.getsize(dest) == m["size"] and sha1_file(dest) == m["sha1"]:
                continue
            jobs.append((m["url"], dest, m["sha1"], None))
            self.set_progress(i, len(mods))

        # mods que não fazem mais parte do pack vão para o backup
        removed = 0
        for name in os.listdir(mods_dir):
            if name.lower().endswith(".jar") and name.lower() not in wanted:
                bdir = os.path.join(prof, BACKUP_DIR)
                os.makedirs(bdir, exist_ok=True)
                shutil.move(os.path.join(mods_dir, name), os.path.join(bdir, name))
                removed += 1

        # configs, resourcepacks, shaderpacks: só sobrescreve o que o dono mudou
        for x in man.get("files", []):
            rel = x["path"]
            dest = os.path.join(prof, *rel.split("/"))
            if applied.get(rel) == x["sha1"] and os.path.isfile(dest):
                continue
            if os.path.isfile(dest) and sha1_file(dest) == x["sha1"]:
                applied[rel] = x["sha1"]
                continue
            jobs.append((raw_url("pack/" + rel), dest, x["sha1"], rel))

        total = len(jobs)
        done = 0
        self.set_progress(0, total)
        errors = []
        with ThreadPoolExecutor(max_workers=6) as ex:
            futs = {ex.submit(download, u, d, s): (d, s, rel) for u, d, s, rel in jobs}
            for fut in as_completed(futs):
                d, s, rel = futs[fut]
                done += 1
                try:
                    fut.result()
                    if rel:
                        applied[rel] = s
                except Exception as e:
                    errors.append(str(e))
                self.set_progress(done, total)
                self.set_status(f"Baixando {done}/{total}: {os.path.basename(d)}")

        state["files"] = applied
        state["packVersion"] = man.get("version")
        with open(state_path, "w", encoding="utf-8") as f:
            json.dump(state, f, indent=1)
        if errors:
            raise IOError(f"{len(errors)} arquivo(s) falharam, ex.: {errors[0]}")
        if removed:
            self.set_status(f"{removed} mod(s) antigo(s) movidos para {BACKUP_DIR}.")
        return total

    def ask_main(self, title, text):
        ev = threading.Event()
        res = {}

        def _ask():
            res["v"] = messagebox.askyesno(title, text)
            ev.set()
        self.ui(_ask)
        ev.wait()
        return res.get("v")

    def launch_game(self):
        game = self.game_var.get()
        if not game or not os.path.isfile(game):
            messagebox.showinfo("Pronto!", "Mods atualizados!\nAgora abra o Minecraft pelo CurseForge/launcher "
                                "e entre no servidor:\n" + SERVER_ADDRESS)
            return
        try:
            subprocess.Popen([game], cwd=os.path.dirname(game))
            self.status.set("Abrindo o jogo… entre no servidor " + SERVER_ADDRESS)
        except Exception as e:
            messagebox.showerror("Não consegui abrir", str(e))


def main():
    root = tk.Tk()
    App(root)
    root.mainloop()


if __name__ == "__main__":
    main()
