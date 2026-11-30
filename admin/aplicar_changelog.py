"""Coloca as novidades (admin/changelog.json) dentro do manifest que vai para o Drive.

Uso: python admin/aplicar_changelog.py manifest-drive.json admin/changelog.json [saida.json]
(sem saida.json, regrava o próprio manifest)

changelog.json é uma lista, da versão mais nova para a mais antiga:
  [{"version": "2026.12.10-1200", "date": "10 dez 2026",
    "items": [{"type": "add", "text": "..."}, {"type": "fix", "text": "..."}, {"type": "del", "text": "..."}]}]
type: add = novo, fix = corrigido, del = removido.
O campo "changelog" é opcional: o launcher antigo simplesmente o ignora.
"""
import json
import sys

TIPOS = {"add", "fix", "del", ""}


def main():
    if len(sys.argv) < 3:
        sys.exit(__doc__)
    man_path, log_path = sys.argv[1], sys.argv[2]
    out_path = sys.argv[3] if len(sys.argv) > 3 else man_path
    man = json.load(open(man_path, encoding="utf-8"))
    log = json.load(open(log_path, encoding="utf-8"))

    if not isinstance(log, list):
        sys.exit("changelog.json precisa ser uma lista")
    for i, v in enumerate(log):
        if not isinstance(v, dict) or not isinstance(v.get("version"), str) or not isinstance(v.get("items"), list):
            sys.exit(f"entrada {i}: precisa de 'version' (texto) e 'items' (lista)")
        for it in v["items"]:
            if not isinstance(it, dict) or not isinstance(it.get("text"), str) or it.get("type", "") not in TIPOS:
                sys.exit(f"versão {v['version']}: item inválido {it!r} (type: add, fix ou del)")

    if log and log[0]["version"] != man.get("version"):
        print(f"AVISO: a novidade mais nova é {log[0]['version']}, mas o manifest é {man.get('version')}.")
        print("       Os jogadores vão ver a etiqueta 'NOVA' na entrada de cima mesmo assim.")

    man["changelog"] = log
    json.dump(man, open(out_path, "w", encoding="utf-8"), separators=(",", ":"), ensure_ascii=False)
    print("ok:", len(log), "versão(ões) de novidades em", out_path)


if __name__ == "__main__":
    main()
