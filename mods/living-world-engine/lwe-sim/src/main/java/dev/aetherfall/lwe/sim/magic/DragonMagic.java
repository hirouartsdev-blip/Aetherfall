package dev.aetherfall.lwe.sim.magic;

/**
 * Magia contra dragões (9.9): o mago escolhe o elemento contrário ao do dragão e não gasta magia do mesmo elemento
 * (o dragão de fogo não sente fogo). Escolas do Iron's Spells ("irons_spellbooks:fire", ":ice", ":lightning"...).
 */
public final class DragonMagic {
    private DragonMagic() {}

    static String element(String school) {
        int i = school.indexOf(':');
        return i < 0 ? school : school.substring(i + 1);
    }

    /** O dragão (caminho do Ice and Fire: "fire_dragon", "ice_dragon"...) não sente magia desta escola. */
    public static boolean immune(String dragon, String school) {
        String e = element(school);
        return switch (dragon) {
            case "fire_dragon" -> e.equals("fire");
            case "ice_dragon", "black_frost_dragon" -> e.equals("ice");
            case "lightning_dragon" -> e.equals("lightning");
            default -> false;
        };
    }

    /** Escola que pega forte neste dragão (o elemento contrário). */
    public static boolean strongAgainst(String dragon, String school) {
        String e = element(school);
        return switch (dragon) {
            case "fire_dragon" -> e.equals("ice");
            case "ice_dragon", "black_frost_dragon" -> e.equals("fire");
            default -> false;
        };
    }
}
