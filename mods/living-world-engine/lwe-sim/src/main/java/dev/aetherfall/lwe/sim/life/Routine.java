package dev.aetherfall.lwe.sim.life;

import java.util.UUID;

/**
 * Decide a atividade de uma Persona. É uma função pura: o corpo no mundo e a simulação distante
 * usam a mesma regra, então os dois sempre concordam.
 */
public final class Routine {
    private Routine() {}

    /** Hora do relógio (0 a 23) a partir do dayTime do Minecraft (dayTime 0 = 6h da manhã). */
    public static int hourOf(long dayTime) {
        return (int) ((Math.floorMod(dayTime, 24_000L) / 1000 + 6) % 24);
    }

    /** Cada Persona acorda até uma hora antes ou depois das outras. Fixo para a vida toda. */
    public static int personalShift(UUID persona) {
        return (int) Math.floorMod(persona.getLeastSignificantBits() ^ persona.getMostSignificantBits(), 3L) - 1;
    }

    /**
     * @param foodAvailable se há comida no inventário ou no estoque de casa; sem comida, a fome não
     *                      interrompe a agenda (a Persona continua trabalhando para conseguir comida)
     */
    public static Activity decide(Schedule schedule, Needs needs, int hour, int shift, boolean foodAvailable) {
        Activity planned = schedule.at(hour - shift);
        if (needs.fatigue() >= Needs.EXHAUSTED) return Activity.SLEEP;
        if (planned != Activity.SLEEP && foodAvailable && needs.hunger() >= Needs.HUNGRY) return Activity.EAT;
        return planned;
    }
}
