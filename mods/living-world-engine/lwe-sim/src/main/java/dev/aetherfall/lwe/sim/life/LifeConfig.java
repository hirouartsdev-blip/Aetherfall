package dev.aetherfall.lwe.sim.life;

/**
 * Ritmo das necessidades. Tudo por hora de jogo (1.000 ticks).
 *
 * @param hungerPerHour        quanto a fome sobe por hora
 * @param fatiguePerAwakeHour  quanto o cansaço sobe por hora acordado
 * @param restPerSleepHour     quanto o cansaço desce por hora dormindo
 * @param starvationPerHour    vida perdida por hora passando fome total
 * @param nutritionScale       pontos de comida que zeram a fome inteira (pão = 5 pontos)
 * @param maxItemsPerMeal      itens que uma Persona come de uma vez
 */
public record LifeConfig(float hungerPerHour, float fatiguePerAwakeHour, float restPerSleepHour,
                         float starvationPerHour, float nutritionScale, int maxItemsPerMeal) {
    /** Duas a três refeições de pão por dia; 16 horas acordado cansam; 8 de sono recuperam. */
    public static final LifeConfig DEFAULT = new LifeConfig(1f / 40f, 1f / 18f, 1f / 7f, 0.04f, 20f, 3);
}
