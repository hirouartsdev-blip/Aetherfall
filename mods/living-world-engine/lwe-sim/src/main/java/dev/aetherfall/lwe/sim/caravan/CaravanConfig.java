package dev.aetherfall.lwe.sim.caravan;

/**
 * Regras das caravanas terrestres (item 3.2). Valores padrão para um servidor pequeno.
 *
 * @param enabled        liga ou desliga as caravanas
 * @param range          distância máxima (blocos) entre as duas vilas
 * @param everyDays      dias entre duas caravanas da mesma vila
 * @param minValue       valor mínimo (pontos) da carga para valer a viagem
 * @param maxItems       itens que uma carroça leva no máximo
 * @param speedPerHour   blocos andados por hora de jogo quando ninguém está vendo (carroça é mais lenta que tropa)
 * @param escorts        guardas de escolta, no máximo (a vila sempre deixa a guarnição em casa)
 * @param riskPerHour    chance de emboscada por hora de estrada, de dia, sem inimigos por perto
 * @param nightRisk      multiplicador da chance de noite (monstros)
 * @param hostileRisk    chance extra por hora para cada vila hostil a menos de {@link #hostileReach} blocos
 * @param hostileReach   até onde uma vila hostil manda gente para a estrada
 * @param maxCaravans    caravanas e patrulhas na estrada ao mesmo tempo no mundo inteiro
 * @param patrolReach    a vila só manda patrulha se a emboscada foi a menos disto (blocos) de casa
 */
public record CaravanConfig(boolean enabled, int range, int everyDays, float minValue, int maxItems, int speedPerHour,
                            int escorts, float riskPerHour, float nightRisk, float hostileRisk, int hostileReach,
                            int maxCaravans, int patrolReach) {
    public static final CaravanConfig DEFAULT = new CaravanConfig(true, 900, 2, 6f, 256, 90, 2, 0.006f, 3f, 0.02f, 320, 8, 500);
}
