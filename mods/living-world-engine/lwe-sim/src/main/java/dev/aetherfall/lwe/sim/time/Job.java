package dev.aetherfall.lwe.sim.time;

/**
 * Trabalho periódico e fatiável. Cada chamada deve fazer pouco trabalho por vez e parar
 * quando o orçamento acabar, retomando do mesmo ponto na próxima chamada.
 */
@FunctionalInterface
public interface Job {
    /**
     * @return {@code true} se o ciclo atual terminou (o próximo começa depois do intervalo);
     *         {@code false} se ainda há trabalho e ele deve continuar no próximo tick.
     */
    boolean run(long tick, Budget budget);
}
