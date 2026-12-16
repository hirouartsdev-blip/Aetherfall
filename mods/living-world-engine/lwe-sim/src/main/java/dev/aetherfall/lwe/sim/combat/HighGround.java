package dev.aetherfall.lwe.sim.combat;

/**
 * Vantagem de altura (pedido do dono): quem atira de cima de um muro, torre ou morro alcança mais longe; quem está
 * embaixo alcança menos para cima. Vale para arqueiro, besteiro, vigia e mago. O ganho é proporcional à diferença de
 * altura, com limite; diferença pequena (um degrau, até {@link #MIN_STEP}) não conta.
 */
public final class HighGround {
    /** Diferença mínima (blocos) para contar como "no alto" ou "embaixo". */
    public static final double MIN_STEP = 1.5;

    /**
     * @param bonusPerBlock   ganho de alcance por bloco acima do alvo (0,04 = 4%)
     * @param maxBonus        ganho máximo (0,5 = +50%)
     * @param penaltyPerBlock perda por bloco abaixo do alvo
     * @param maxPenalty      perda máxima (0,3 = -30%)
     */
    public record Settings(double bonusPerBlock, double maxBonus, double penaltyPerBlock, double maxPenalty) {
        public static final Settings DEFAULT = new Settings(0.04, 0.5, 0.03, 0.3);
        public static final Settings OFF = new Settings(0, 0, 0, 0);

        /** O maior alcance possível com esta regra (para procurar alvos). */
        public double maxFactor() {
            return 1 + Math.max(0, maxBonus);
        }
    }

    private HighGround() {}

    /**
     * Multiplicador do alcance.
     *
     * @param dy altura do atirador menos a altura do alvo (pés com pés), em blocos
     */
    public static double factor(double dy, Settings s) {
        if (dy >= MIN_STEP) return 1 + Math.min(Math.max(0, s.maxBonus()), dy * Math.max(0, s.bonusPerBlock()));
        if (dy <= -MIN_STEP) return 1 - Math.min(Math.min(0.9, Math.max(0, s.maxPenalty())), -dy * Math.max(0, s.penaltyPerBlock()));
        return 1;
    }

    /** Alcance com a altura: {@code base} vezes o {@link #factor}. */
    public static double range(double base, double dy, Settings s) {
        return base * factor(dy, s);
    }

    /** Está no alto o bastante em relação ao alvo para contar como vantagem. */
    public static boolean above(double dy) {
        return dy >= MIN_STEP;
    }
}
