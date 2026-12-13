package dev.aetherfall.lwe.sim.work;

/**
 * Regras da mineração em grupo.
 *
 * @param enabled        liga ou desliga
 * @param maxWorkers     trabalhadores por grupo (o mínimo é 2)
 * @param workHours      horas de mineração antes de voltar (de dia ou de noite)
 * @param walkPerHour    blocos andados por hora quando ninguém está vendo
 * @param maxDistance    até onde (blocos do centro) vão minerar
 * @param dangerPerHour  chance por hora de topar com monstros dentro da mina (só em números)
 * @param carryPerWorker itens que cada trabalhador traz de volta
 */
public record MiningConfig(boolean enabled, int maxWorkers, float workHours, int walkPerHour, int maxDistance,
                           float dangerPerHour, int carryPerWorker) {
    public static final MiningConfig DEFAULT = new MiningConfig(true, 3, 6f, 150, 160, 0.05f, 64);
}
