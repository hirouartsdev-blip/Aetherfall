package dev.aetherfall.lwe.sim.guard;

/**
 * Equipamento de quem luta, que evolui com a vila e com cada um (pedido do dono, 2026-12-13: "eles podem evoluir
 * também, conforme a vila se desenvolve. E cada villager vai se desenvolvendo individualmente também").
 *
 * <p><b>Patente</b> (de cada um): sobe com a experiência de luta da Persona ({@code veterancy}: inimigos derrotados).
 * <b>Teto da vila</b>: o nível do assentamento limita o melhor material que a vila consegue dar. O material de cada
 * lutador é o menor dos dois: um recruta numa Cidade ainda usa malha; um veterano numa Aldeia espera a vila crescer.
 * Profissões de elite (Campeão) sobem uma patente.
 */
public final class GearTier {
    /** Materiais em ordem; os nomes são os do Minecraft (couro, malha, ferro, diamante, netherite). */
    public enum Material { LEATHER, CHAINMAIL, IRON, DIAMOND, NETHERITE }

    /** Patentes, da mais baixa à mais alta. */
    public enum Rank {
        RECRUIT("Recruta", 0), SOLDIER("Soldado", 3), VETERAN("Veterano", 10), ELITE("Elite", 25);

        public final String label;
        /** Experiência mínima para a patente. */
        public final int veterancy;

        Rank(String label, int veterancy) {
            this.label = label;
            this.veterancy = veterancy;
        }
    }

    private GearTier() {}

    public static Rank rank(int veterancy, boolean elite) {
        Rank r = Rank.RECRUIT;
        for (Rank x : Rank.values()) if (veterancy >= x.veterancy) r = x;
        if (elite && r.ordinal() < Rank.ELITE.ordinal()) r = Rank.values()[r.ordinal() + 1];
        return r;
    }

    /** Melhor material que a vila dá, pelo nível (0 = acampamento ... 4 = capital). */
    public static Material villageCap(int settlementTier) {
        int i = Math.max(0, Math.min(Material.values().length - 1, settlementTier));
        return Material.values()[i];
    }

    /** Material que a patente pede: recruta malha, soldado ferro, veterano diamante, elite netherite. */
    public static Material wanted(Rank rank) {
        return Material.values()[Math.min(Material.values().length - 1, rank.ordinal() + 1)];
    }

    /** O material de cada um: o menor entre o que a patente pede e o que a vila consegue dar. */
    public static Material of(int veterancy, boolean elite, int settlementTier) {
        Material want = wanted(rank(veterancy, elite)), cap = villageCap(settlementTier);
        return want.ordinal() <= cap.ordinal() ? want : cap;
    }
}
