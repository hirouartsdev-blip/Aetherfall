package dev.aetherfall.lwe.sim.world;

import dev.aetherfall.lwe.sim.event.DomainEvent;
import dev.aetherfall.lwe.sim.memory.Subject;

import java.util.UUID;

/** Eventos de domínio publicados pelo {@link WorldSim}. */
public final class SimEvents {
    private SimEvents() {}

    public record PersonaCreated(long tick, UUID persona) implements DomainEvent {}

    public record PersonaDied(long tick, UUID persona) implements DomainEvent {}

    /** Morreu de fome (publicado antes de {@link PersonaDied}). */
    public record Starved(long tick, UUID persona) implements DomainEvent {}
    /** Um assentamento reservou lote para uma nova construção. */
    public record BuildingPlanned(long tick, UUID settlement, UUID building, dev.aetherfall.lwe.sim.id.Key plan) implements DomainEvent {}

    public record MemoryChanged(long tick, UUID persona, Subject about) implements DomainEvent {}

    public record RumorLearned(long tick, UUID persona, UUID rumor, int hops) implements DomainEvent {}

    public record CourierArrived(long tick, UUID courier, UUID settlement, int delivered) implements DomainEvent {}

    public record CourierLost(long tick, UUID courier) implements DomainEvent {}

    public record Forgave(long tick, UUID persona, Subject subject, float amount) implements DomainEvent {}
}
