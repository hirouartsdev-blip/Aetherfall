package dev.aetherfall.lwe.sim.caravan;

import dev.aetherfall.lwe.sim.event.DomainEvent;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.space.Location;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Eventos das caravanas e patrulhas (para a crônica, os boatos e a diplomacia escutarem). */
public final class CaravanEvents {
    private CaravanEvents() {}

    /** Uma caravana saiu com carga ({@code escorts}: guardas de escolta). */
    public record Departed(long tick, UUID caravan, UUID home, UUID dest, int escorts, Map<Key, Integer> cargo) implements DomainEvent {}

    /** A caravana chegou: entregou {@code delivered} e recebeu {@code paid} para levar de volta. */
    public record Arrived(long tick, UUID caravan, UUID home, UUID dest, Map<Key, Integer> delivered, Map<Key, Integer> paid) implements DomainEvent {}

    /**
     * Emboscada na estrada. {@code foe}: "monstros", "bandidos" ou "faction:&lt;id&gt;"; {@code held}: o grupo aguentou.
     * {@code patrol}: era uma patrulha, não uma caravana.
     */
    public record Ambushed(long tick, UUID caravan, UUID home, String foe, Optional<Key> foeFaction, boolean held, int dead,
                           int foesDead, Map<Key, Integer> lost, Location where, boolean patrol) implements DomainEvent {}

    /** A vila mandou guardas até o lugar de uma emboscada. */
    public record PatrolSent(long tick, UUID patrol, UUID home, String foe, int guards, Location where) implements DomainEvent {}

    /** A patrulha chegou ao lugar: venceu (ou não achou ninguém) e recolheu {@code recovered}. */
    public record PatrolDone(long tick, UUID patrol, UUID home, boolean held, Map<Key, Integer> recovered) implements DomainEvent {}

    /** Um emissário saiu levando uma proposta ({@code purpose}: "paz" ou "aliança"). */
    public record EnvoySent(long tick, UUID envoy, UUID home, UUID dest, String purpose, UUID persona) implements DomainEvent {}

    /** O emissário chegou à capital do outro povo e entregou a proposta. */
    public record EnvoyArrived(long tick, UUID envoy, UUID home, UUID dest, String purpose) implements DomainEvent {}

    /** Refugiados de uma vila conquistada partiram para uma vila do próprio povo. */
    public record RefugeesLeft(long tick, UUID group, UUID from, UUID to, int people) implements DomainEvent {}

    /** Os refugiados chegaram e passaram a morar na vila nova. */
    public record RefugeesArrived(long tick, UUID group, UUID settlement, int people) implements DomainEvent {}

    /** O grupo saiu da estrada (voltou ou ninguém sobrou). */
    public record Ended(long tick, UUID caravan, UUID home, boolean patrol, String why) implements DomainEvent {}
}
