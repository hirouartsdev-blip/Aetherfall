package dev.aetherfall.lwe.sim.combat;

/**
 * Incursão em estrutura perigosa perto da vila (pedido do dono, 2026-12-16): ruína, masmorra ou estrutura de mod com
 * gaiola de monstros (spawner). Sem força, a vila tapa as entradas; com soldados e equipamento, entra, quebra os
 * spawners e põe tochas. Só regras, sem Minecraft.
 */
public final class RaidRules {
    /** Tapar as entradas; limpar os spawners; aventura (limpar e pegar o que tem nos baús, descendo os andares). */
    public enum Mode { SEAL, CLEAR, ADVENTURE }

    /** Força necessária por spawner para entrar e limpar. */
    public static final double STRENGTH_PER_SPAWNER = 3;
    /** Até quantos soldados vão numa incursão. */
    public static final int MAX_SQUAD = 6;
    /** Mínimo de soldados para ir (tapar ou limpar). */
    public static final int MIN_SQUAD = 2;
    /** Ticks para quebrar um spawner (como um jogador com picareta de ferro: dureza 5, uns 5 s com a luta em volta). */
    public static final int SPAWNER_BREAK_TICKS = 100;
    /** Ticks para pôr um bloco tapando a entrada (como um jogador). */
    public static final int SEAL_BLOCK_TICKS = 8;

    private RaidRules() {}

    /**
     * Força de um soldado: 1 de base, mais a patente (0 recruta, 1 soldado, 2 veterano, 3 elite) e o material da armadura
     * (0 couro, 1 malha, 2 ferro, 3 diamante, 4 netherite), metade cada.
     */
    public static double soldier(int rank, int armorTier) {
        return 1 + 0.5 * Math.max(0, rank) + 0.5 * Math.max(0, armorTier);
    }

    /** O que fazer: limpar se a força basta para os spawners; senão tapar (se tiver gente para ir). */
    public static Mode decide(double strength, int spawners) {
        return spawners <= 0 || strength >= STRENGTH_PER_SPAWNER * spawners ? Mode.CLEAR : Mode.SEAL;
    }

    /**
     * Longe dos jogadores (em números): chance de a limpeza dar certo. Força igual ao pedido dá 70%; o dobro, 95%.
     */
    public static double clearChance(double strength, int spawners) {
        if (spawners <= 0) return 1;
        double ratio = strength / (STRENGTH_PER_SPAWNER * spawners);
        return Math.max(0.05, Math.min(0.95, 0.7 + (ratio - 1) * 0.25));
    }

    /**
     * "Quando eles veem que a coisa ficou feia, eles voltam" (pedido do dono): o grupo volta para casa com o que já pegou
     * se a vida média caiu abaixo de 40% ou se perdeu metade de quem foi.
     */
    public static boolean retreat(float averageHealth, int alive, int started) {
        return alive <= 0 || averageHealth < 0.4f || started > 1 && alive * 2 <= started;
    }

    /** Tempo máximo tentando chegar num baú ou spawner (ticks): sem caminho, desiste daquele e vai para o próximo. */
    public static final int REACH_TIMEOUT = 600;

    /** Longe dos jogadores: quantos soldados morrem numa limpeza (perdas reais, mais quando a força é pouca). */
    public static int losses(double strength, int spawners, int squad, double roll) {
        if (spawners <= 0 || squad <= 0) return 0;
        double ratio = strength / (STRENGTH_PER_SPAWNER * spawners);
        double expected = squad * Math.max(0, 0.35 - 0.15 * ratio);
        return (int) Math.min(squad, Math.floor(expected + roll));
    }
}
