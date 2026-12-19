package dev.aetherfall.lwe.sim.threat;

import dev.aetherfall.lwe.sim.event.DomainEvent;

import java.util.UUID;

/**
 * Eventos das feras no barramento da simulação ({@code WorldSim.bus()}). A crônica e os boatos podem ouvir estes
 * eventos sem depender do resto do módulo.
 */
public final class BeastEvents {
    private BeastEvents() {}

    /** Um covil novo ficou conhecido (estrutura achada ou fera vista). */
    public record LairFound(long tick, UUID lair, String family) implements DomainEvent {}

    /** Uma fera atacou uma vila (em números ou com corpos). */
    public record Raided(long tick, ThreatBook.Raid raid) implements DomainEvent {}

    /** A fera de um covil morreu (pela vila, por jogador ou por caçada). */
    public record Slain(long tick, UUID lair, String family, UUID bySettlement) implements DomainEvent {}

    /** Uma expedição voltou (ou não) do ninho de dragão. */
    public record ExpeditionReturned(long tick, ThreatBook.Expedition expedition) implements DomainEvent {}

    /** O ovo de dragão da vila chocou: a facção tem um dragão. */
    public record DragonHatched(long tick, UUID settlement, String variant) implements DomainEvent {}

    /** A vila terminou de consertar o que a fera estragou. */
    public record Rebuilt(long tick, UUID settlement, UUID building) implements DomainEvent {}
}
