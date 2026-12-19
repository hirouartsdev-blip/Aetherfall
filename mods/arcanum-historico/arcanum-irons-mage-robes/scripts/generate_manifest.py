"""Write a SHA-256 manifest for the deliverable source patch and built jars."""
import hashlib
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
EXCLUDED_DIRS = {".gradle-home", ".gradle", "inspection"}

def deliverables():
    for path in sorted(ROOT.rglob("*")):
        if not path.is_file() or path.name in {"manifest.json", "SHA256SUMS.txt"}:
            continue
        relative = path.relative_to(ROOT)
        if any(part in EXCLUDED_DIRS for part in relative.parts):
            continue
        if relative.parts[0] == "build" and not (len(relative.parts) == 3 and relative.parts[1] == "libs"):
            continue
        yield path, relative.as_posix()

entries = []
for path, relative in deliverables():
    content = path.read_bytes()
    entries.append({
        "path": relative,
        "size_bytes": len(content),
        "sha256": hashlib.sha256(content).hexdigest(),
    })

manifest = {
    "module": "arcanum-irons-mage-robes",
    "minecraft": "1.21.1",
    "neoforge": "21.1.257",
    "irons_spellbooks_compile_only": "3.16.3",
    "namespace": "arcanum",
    "bootstrap": "none; integrate MageRobesModule.register(IEventBus) into existing host only after approval",
    "self_hash_note": "manifest.json is omitted from its own files array; its hash is recorded in SHA256SUMS.txt",
    "files": entries,
}
(ROOT / "manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

sum_lines = []
for path in sorted(ROOT.rglob("*")):
    if not path.is_file() or path.name == "SHA256SUMS.txt":
        continue
    relative = path.relative_to(ROOT)
    if any(part in EXCLUDED_DIRS for part in relative.parts):
        continue
    if relative.parts[0] == "build" and not (len(relative.parts) == 3 and relative.parts[1] == "libs"):
        continue
    sum_lines.append(f"{hashlib.sha256(path.read_bytes()).hexdigest()}  {relative.as_posix()}")
(ROOT / "SHA256SUMS.txt").write_text("\n".join(sum_lines) + "\n", encoding="utf-8")
print(f"Wrote manifest for {len(entries)} deliverable files and SHA256SUMS.txt")
