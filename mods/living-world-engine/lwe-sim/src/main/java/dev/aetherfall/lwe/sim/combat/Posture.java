package dev.aetherfall.lwe.sim.combat;

/**
 * Quem defende e quem ataca (pedido do dono): numa batalha há o lado que segura o lugar e o lado que vem. Se os
 * Pillagers atacam uma vila, os Villagers formam e esperam, de escudo erguido; os Pillagers é que avançam em formação.
 * Ao contrário também. Se é um encontro (uma patrulha topa com outra, longe de casa), os dois avançam.
 *
 * <p>Goblin e Ogro não usam isto (não fazem formação: enxame e investida).
 */
public enum Posture {
    /** Segura o lugar: forma e não anda; só luta quando o inimigo chega. */
    DEFEND,
    /** Vem para cima, em formação. */
    ATTACK,
    /** Encontro no caminho: os dois lados avançam. */
    MEET;

    /**
     * A postura pelo lugar: em casa (e o inimigo não está na casa dele) defende; na terra do inimigo (e não na sua)
     * ataca; senão (longe de tudo, ou as duas terras se encostam) é encontro. Contra menos de
     * {@link Tactics#MIN_SQUAD} inimigos (um bicho sozinho, um bandido) não há cerco: o grupo vai lá e resolve.
     */
    public static Posture of(boolean onOwnGround, boolean onEnemyGround, int enemies) {
        if (enemies < Tactics.MIN_SQUAD) return MEET;
        if (onOwnGround && !onEnemyGround) return DEFEND;
        if (onEnemyGround && !onOwnGround) return ATTACK;
        return MEET;
    }

    /**
     * Quem defende sai para cima quando o ataque quebrou: só sobraram atiradores (eles não vêm, só atiram), ou o
     * inimigo já perdeu metade do que tinha ({@code enemyPeak}, atirador conta meio) e o grupo está com o dobro dele.
     * Com muita gente desde o começo, a vila não sai correndo: espera o ataque vir e quebrar.
     */
    public static boolean sally(int allies, int enemyMelee, int enemyRanged, double enemyPeak) {
        if (enemyMelee + enemyRanged == 0) return false;
        if (enemyMelee == 0) return true;
        double weight = enemyMelee + enemyRanged * 0.5;
        return weight * 2 <= enemyPeak && allies >= 2 * weight;
    }

    /** Peso do inimigo para {@link #sally}: atirador conta meio. */
    public static double weight(int enemyMelee, int enemyRanged) {
        return enemyMelee + enemyRanged * 0.5;
    }

    /**
     * Quem defende espera o inimigo vir; quando o de corpo a corpo chega a este tanto da linha, vai para cima dele
     * (não fica preso no lugar).
     */
    public static final double CHARGE_AT = 12;

    /** Quem defende só cerca um inimigo sozinho se ele já chegou perto (até este tanto da linha). */
    public static final double DEFEND_REACH = 8;
}
