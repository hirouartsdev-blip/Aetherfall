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
    /**
     * NPCs comem muito menos que o jogador (senão nenhuma sociedade se sustentaria): ficam com fome
     * depois de 108 horas (4,5 dias) e comem uns 2 pães de cada vez, ou seja, cerca de meio pão por dia.
     * Sem comida nenhuma, levam mais 3 dias para a fome ficar total e então 4 dias até morrer.
     * 16 horas acordado cansam; 8 de sono recuperam.
     */
    public static final LifeConfig DEFAULT = of(108, 4);

    /**
     * @param hoursUntilHungry horas desde a última refeição até ficar com fome ({@link Needs#HUNGRY})
     * @param daysToStarve     dias de fome total até morrer
     */
    public static LifeConfig of(int hoursUntilHungry, int daysToStarve) {
        return new LifeConfig(Needs.HUNGRY / Math.max(1, hoursUntilHungry), 1f / 18f, 1f / 7f,
                1f / (24f * Math.max(1, daysToStarve)), 20f, 3);
    }
}
