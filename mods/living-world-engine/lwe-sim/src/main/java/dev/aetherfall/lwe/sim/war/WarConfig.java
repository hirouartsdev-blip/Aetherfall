package dev.aetherfall.lwe.sim.war;

/**
 * Regras da guerra em terra. Os valores padrão valem para um servidor pequeno (até 10 jogadores).
 *
 * @param enabled          liga ou desliga a guerra entre assentamentos
 * @param scoutRange       até onde (em blocos) um assentamento conhece os vizinhos para atacar
 * @param minFighters      tropa mínima de um ataque
 * @param garrisonShare    parte dos lutadores que sempre fica defendendo a casa
 * @param attackRatio      vantagem mínima estimada (força da tropa ÷ defesa) para atacar
 * @param retreatRatio     a tropa recua quando sobra menos que esta parte da força com que saiu
 * @param minReserveDays   dias de comida que precisam sobrar em casa para mandar uma tropa
 * @param marchPerHour     blocos andados por hora de jogo quando ninguém está vendo
 * @param raidCooldownDays dias de descanso de um assentamento depois de um ataque
 * @param maxBands         tropas em marcha ao mesmo tempo no mundo inteiro
 * @param battleTimeoutTicks duração máxima de uma batalha com corpos, antes de a tropa desistir
 * @param carryPerFighter  itens que cada sobrevivente consegue levar de saque
 */
public record WarConfig(boolean enabled, int scoutRange, int minFighters, float garrisonShare, float attackRatio,
                        float retreatRatio, float minReserveDays, int marchPerHour, int raidCooldownDays,
                        int maxBands, long battleTimeoutTicks, int carryPerFighter) {
    public static final WarConfig DEFAULT = new WarConfig(true, 640, 3, 0.34f, 1.5f, 0.45f, 2f, 120, 3, 6, 6000, 16);
}
