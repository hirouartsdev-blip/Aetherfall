package dev.aetherfall.lwe.sim.threat;

/**
 * Ajustes dos ataques de feras longe dos jogadores.
 *
 * @param frequency    multiplica a chance de ataque (0 = nunca; 1 = padrão, raro; 2 = o dobro)
 * @param villageRestDays dias mínimos entre dois ataques de fera à mesma vila
 * @param lairRestDays dias mínimos entre dois ataques do mesmo covil
 * @param maxDeadShare no máximo esta fração dos moradores morre num ataque
 */
public record ThreatConfig(double frequency, int villageRestDays, int lairRestDays, double maxDeadShare) {
    public static final ThreatConfig DEFAULT = new ThreatConfig(1.0, 6, 4, 0.34);
}
