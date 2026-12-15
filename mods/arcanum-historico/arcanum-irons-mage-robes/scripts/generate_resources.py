"""Generate the small, mechanical item-model and English/PT-BR localization set."""
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "src/main/resources"
SCHOOLS = {
    "arcane": ("Arcane", "Arcano"),
    "earth": ("Earth", "Terra"),
    "fire": ("Fire", "Fogo"),
    "gravity": ("Gravity", "Gravidade"),
    "holy": ("Holy", "Sagrado"),
    "ice": ("Ice", "Gelo"),
    "lightning": ("Lightning", "Relâmpago"),
    "nature": ("Nature", "Natureza"),
    "necromancy": ("Necromancy", "Necromancia"),
    "summoning": ("Summoning", "Invocação"),
    "time": ("Temporal", "Temporal"),
    "void": ("Void", "Vazio"),
    "water": ("Water", "Água"),
    "wind": ("Wind", "Vento"),
}
PIECES = {
    "hat": ("wizard_helmet_hat", "Wizard Hat", "Chapéu de Mago"),
    "chestplate": ("wizard_chestplate", "Wizard Robe", "Veste de Mago"),
    "leggings": ("wizard_leggings", "Wizard Leggings", "Calças de Mago"),
    "boots": ("wizard_boots", "Wizard Boots", "Botas de Mago"),
}

for piece, (native_name, _, _) in PIECES.items():
    doc = {
        "parent": "minecraft:item/generated",
        "textures": {
            "layer0": f"irons_spellbooks:item/{native_name}",
            "layer1": f"irons_spellbooks:item/{native_name}_overlay",
        },
    }
    (RES / f"assets/arcanum/models/item/mage_robe_{piece}.json").write_text(
        json.dumps(doc, indent=2) + "\n", encoding="utf-8"
    )
    for school in SCHOOLS:
        item_id = f"{school}_robe_{piece}"
        item_doc = {"parent": f"arcanum:item/mage_robe_{piece}"}
        (RES / f"assets/arcanum/models/item/{item_id}.json").write_text(
            json.dumps(item_doc, indent=2) + "\n", encoding="utf-8"
        )
    student_doc = {"parent": f"arcanum:item/mage_robe_{piece}"}
    (RES / f"assets/arcanum/models/item/student_robe_{piece}.json").write_text(
        json.dumps(student_doc, indent=2) + "\n", encoding="utf-8"
    )

for locale, school_idx, piece_idx in (("en_us", 0, 1), ("pt_br", 1, 2)):
    lang = {}
    for school, names in SCHOOLS.items():
        for piece, (_, en_piece, pt_piece) in PIECES.items():
            item_id = f"{school}_robe_{piece}"
            lang[f"item.arcanum.{item_id}"] = f"{names[school_idx]} {en_piece if piece_idx == 1 else pt_piece}"
    for piece, (_, en_piece, pt_piece) in PIECES.items():
        item_id = f"student_robe_{piece}"
        lang[f"item.arcanum.{item_id}"] = f"Student's {en_piece}" if piece_idx == 1 else f"Estudante: {pt_piece}"
    lang["recipe.arcanum.robe_layer_dye"] = "Mage robe: dye one layer"
    lang["recipe.arcanum.wizard_robe_conversion"] = "Convert Iron's wizard armor"
    (RES / f"assets/arcanum/lang/{locale}.json").write_text(
        json.dumps(lang, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
