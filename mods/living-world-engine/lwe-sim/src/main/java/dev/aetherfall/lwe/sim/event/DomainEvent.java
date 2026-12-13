package dev.aetherfall.lwe.sim.event;

/** Marca os eventos de domínio trocados entre os módulos da simulação. */
public interface DomainEvent {
    /** Tick de jogo em que o evento aconteceu. */
    long tick();
}
