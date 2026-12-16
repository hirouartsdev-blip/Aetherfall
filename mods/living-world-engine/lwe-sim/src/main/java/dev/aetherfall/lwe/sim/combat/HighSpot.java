package dev.aetherfall.lwe.sim.combat;

/**
 * Escolha do lugar alto (pedido do dono): no ataque, o atirador ou o mago procura um ponto mais alto que o inimigo
 * (passarela do muro, topo da torre, morro), sobe e atira de lá. Esta classe só dá a nota de cada lugar; quem procura
 * os lugares no mundo é o jogo.
 */
public final class HighSpot {
    /** Altura mínima acima do inimigo (blocos) para valer a pena subir. */
    public static final double MIN_GAIN = 3;
    /** Altura que já basta: mais alto que isso não ganha nota (e a flecha de muito alto erra mais). */
    public static final double ENOUGH_GAIN = 12;
    /** Distância mínima do inimigo de perto até o lugar: mais perto que isso, o lugar está tomado. */
    public static final double SAFE = 5;
    /** Inimigo de perto a menos disto do lugar: o atirador desce (lugar tomado). */
    public static final double TAKEN = 3;

    private HighSpot() {}

    /**
     * Nota do lugar; {@link Double#NEGATIVE_INFINITY} se não serve.
     *
     * @param gain      altura do lugar menos a do alvo
     * @param walk      quanto o atirador anda até lá (blocos)
     * @param enemyDist distância do inimigo de perto mais próximo até o lugar
     * @param preferred lugar de tiro da construção (ameia do muro, topo da torre)
     * @param claimed   outro atirador já ficou com este lugar
     * @param inRange   do lugar, o alvo fica ao alcance (com a vantagem de altura)
     */
    public static double score(double gain, double walk, double enemyDist, boolean preferred, boolean claimed, boolean inRange) {
        if (claimed || !inRange || gain < MIN_GAIN || enemyDist < SAFE) return Double.NEGATIVE_INFINITY;
        return Math.min(gain, ENOUGH_GAIN) - walk * 0.25 + (preferred ? 4 : 0) + Math.min(enemyDist, 16) * 0.1;
    }

    /** O atirador desce do lugar: inimigo de perto chegou nele, ou acabou a munição (ou a mana). */
    public static boolean leave(double enemyMeleeDist, boolean outOfAmmo) {
        return outOfAmmo || enemyMeleeDist < TAKEN;
    }
}
