package dev.aetherfall.lwe.sim.combat;

/**
 * Jeito de lutar de cada povo (pedido do dono, 2026-12-14): "villagers e pillagers fazendo formações em grupos pra
 * lutar [...] goblins e ogros não, porque eles são mais desajeitados".
 *
 * <ul>
 *   <li>{@link #DISCIPLINED} (Villager, Humano): defensivo e disciplinado. Parede de escudos, roda quando cercado,
 *       recuo em ordem. Só cerca um inimigo sozinho quando está em bem mais gente.</li>
 *   <li>{@link #AGGRESSIVE} (Pillager): agressivo. Cunha para cercar, flanqueia, besteiros em linha. Recua mais tarde.</li>
 *   <li>{@link #SWARM} (Goblin): bando sem formação. Ataca em enxame o mesmo alvo e foge quando o bando perde gente.</li>
 *   <li>{@link #BRUTE} (Ogro): sozinho, investida e golpe em área; ignora a formação dos outros.</li>
 * </ul>
 */
public enum CombatStyle {
    DISCIPLINED, AGGRESSIVE, SWARM, BRUTE;

    /** Faz formação (só Villager e Pillager). */
    public boolean formations() {
        return this == DISCIPLINED || this == AGGRESSIVE;
    }

    /** Pelo nome da espécie ({@code villager}, {@code illager}, {@code goblin}, {@code ogre}...). */
    public static CombatStyle ofSpecies(String path) {
        return switch (path) {
            case "illager", "pillager" -> AGGRESSIVE;
            case "goblin" -> SWARM;
            case "ogre" -> BRUTE;
            default -> DISCIPLINED;
        };
    }
}
