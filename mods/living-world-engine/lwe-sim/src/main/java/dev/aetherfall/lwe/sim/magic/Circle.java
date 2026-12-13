package dev.aetherfall.lwe.sim.magic;

/**
 * Grau do mago, pela experiência em magia (arcana). Quanto mais alto, mais magias ele guarda, mais raras elas podem
 * ser e mais forte ele as lança. O teto real também depende do que a vila sabe ({@link MagicService#knowledgeCap}).
 *
 * @param arcana   arcana mínima
 * @param rarity   raridade máxima que este grau consegue lançar (0 comum ... 4 lendária)
 * @param spells   quantas magias o mago guarda
 * @param level    nível com que lança as magias (limitado pelo máximo de cada magia)
 */
public enum Circle {
    APPRENTICE("Aprendiz", 0, 0, 2, 1),
    ADEPT("Iniciado", 15, 1, 4, 2),
    MAGE("Mago", 45, 2, 6, 4),
    MASTER("Mestre", 100, 3, 8, 6),
    ARCHMAGE("Arquimago", 200, 4, 10, 8);

    private final String label;
    private final int arcana, rarity, spells, level;

    Circle(String label, int arcana, int rarity, int spells, int level) {
        this.label = label;
        this.arcana = arcana;
        this.rarity = rarity;
        this.spells = spells;
        this.level = level;
    }

    public String label() { return label; }
    public int arcana() { return arcana; }
    public int rarity() { return rarity; }
    public int spells() { return spells; }
    public int level() { return level; }

    public static Circle of(int arcana) {
        Circle out = APPRENTICE;
        for (Circle c : values()) if (arcana >= c.arcana) out = c;
        return out;
    }
}
