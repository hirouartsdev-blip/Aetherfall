package dev.aetherfall.lwe.sim.combat;

import java.util.Arrays;

/**
 * Decisões do grupo em luta, sem Minecraft (testáveis): que formação usar, quem manda, quando o bando Goblin foge e
 * quando o Ogro faz a investida.
 */
public final class Tactics {
    /** Grupo mínimo para formar. */
    public static final int MIN_SQUAD = 3;
    /** Tempo mínimo numa formação antes de trocar (ticks), para não ficar trocando a cada passo. */
    public static final int HOLD_TICKS = 60;

    private Tactics() {}

    /**
     * O que o grupo vê agora.
     *
     * @param allies         lutadores do grupo (inclui o líder)
     * @param healthFraction vida média do grupo (0 a 1)
     * @param threatBearings direção (radianos, do centro do grupo) de cada inimigo por perto
     * @param isolatedTarget há um inimigo sozinho, longe dos outros inimigos (bom para cercar)
     */
    public record Situation(int allies, float healthFraction, double[] threatBearings, boolean isolatedTarget) {
        public int threats() {
            return threatBearings.length;
        }
    }

    /**
     * Cercado: inimigos de lados diferentes. Olha o maior "buraco" sem inimigo em volta do grupo: se nenhum buraco
     * passa de 180°, tem inimigo pelas costas de qualquer jeito que o grupo vire.
     */
    public static boolean surrounded(double[] bearings) {
        if (bearings.length < 2) return false;
        double[] a = bearings.clone();
        for (int i = 0; i < a.length; i++) a[i] = Math.floorMod((long) Math.round(Math.toDegrees(a[i]) * 1000), 360_000) / 1000.0;
        Arrays.sort(a);
        double maxGap = 360 - a[a.length - 1] + a[0];
        for (int i = 1; i < a.length; i++) maxGap = Math.max(maxGap, a[i] - a[i - 1]);
        return maxGap < 180;
    }

    /** Direção média dos inimigos (para onde a parede olha). */
    public static double meanBearing(double[] bearings) {
        double x = 0, z = 0;
        for (double b : bearings) {
            x += Math.cos(b);
            z += Math.sin(b);
        }
        return Math.atan2(z, x);
    }

    /** Formação para o estilo e a situação. Goblin e Ogro nunca formam. */
    public static Formation choose(CombatStyle style, Situation s) {
        if (!style.formations() || s.allies() < MIN_SQUAD || s.threats() == 0) return Formation.NONE;
        boolean disciplined = style == CombatStyle.DISCIPLINED;
        // Recuo em ordem: o grupo está muito ferido ou em muito menos gente. O Pillager aguenta mais antes de recuar.
        float hurt = disciplined ? 0.4f : 0.28f;
        double outnumbered = disciplined ? 2.0 : 2.6;
        if (s.healthFraction() < hurt || s.threats() >= s.allies() * outnumbered) return Formation.RETREAT;
        // Inimigo pelas costas: roda.
        if (surrounded(s.threatBearings())) return Formation.RING;
        // Um inimigo sozinho: cercar ("se agrupar em cima do inimigo"). O Villager só cerca com o dobro de gente; o
        // Pillager cerca sempre que está em mais gente, e prefere a cunha a esperar.
        if (s.isolatedTarget() || s.threats() == 1) {
            if (disciplined ? s.allies() >= 2 * s.threats() : s.allies() > s.threats()) return Formation.WEDGE;
        }
        if (!disciplined && s.allies() >= s.threats() + 2) return Formation.WEDGE;
        return Formation.LINE;
    }

    /**
     * Com histerese: só troca de formação depois de {@link #HOLD_TICKS} na atual, menos para recuar ou formar a roda
     * (perigo de verdade muda na hora).
     */
    public static Formation keep(Formation current, Formation wanted, int ticksInCurrent) {
        if (wanted == current) return current;
        if (wanted == Formation.RETREAT || wanted == Formation.RING || wanted == Formation.NONE) return wanted;
        return ticksInCurrent >= HOLD_TICKS ? wanted : current;
    }

    /** Patente para escolher o líder: o Campeão (elite) primeiro, depois quem tem mais experiência. */
    public static int rankScore(boolean elite, int veterancy) {
        return (elite ? 1000 : 0) + Math.min(999, Math.max(0, veterancy));
    }

    /** Índice do líder (maior patente; empate: o primeiro da lista, que deve vir ordenada pelo id). */
    public static int leader(int[] scores) {
        int best = 0;
        for (int i = 1; i < scores.length; i++) if (scores[i] > scores[best]) best = i;
        return best;
    }

    // ------------------------------------------------------------------ bando Goblin

    /**
     * O bando Goblin perde a coragem: perdeu 40% de quem começou a luta, ou está em menos gente que o inimigo
     * (Goblin só é valente em bando).
     */
    public static boolean swarmBreaks(int peak, int aliveNow, int enemies) {
        if (aliveNow <= 0) return true;
        if (peak > 0 && aliveNow <= peak * 0.6) return true;
        return aliveNow < enemies;
    }

    /** Volta a lutar depois de fugir: o bando junto de novo, em mais gente que o inimigo. */
    public static boolean swarmRallies(int aliveNow, int enemies) {
        return aliveNow >= 3 && aliveNow > enemies;
    }

    /** Ângulo de ataque de cada Goblin no enxame: espalhados em volta do alvo, para atacar por todos os lados. */
    public static double swarmAngle(int index, int count, double fromBearing) {
        return fromBearing + 2 * Math.PI * index / Math.max(1, count);
    }

    // ------------------------------------------------------------------ Ogro

    /** Investida do Ogro: alvo nem colado nem longe demais, e a investida anterior já passou. */
    public static boolean ogreCharges(double distance, long now, long lastCharge) {
        return distance >= 4 && distance <= 12 && now - lastCharge >= 120;
    }

    /** Fração do golpe do Ogro que pega em quem está em volta do alvo. */
    public static final float OGRE_SPLASH = 0.5f;
    /** Raio do golpe em área (blocos). */
    public static final double OGRE_SPLASH_RADIUS = 2.5;
}
