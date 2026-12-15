package dev.aetherfall.lwe.sim.world;

import dev.aetherfall.lwe.sim.event.DomainEvent;
import dev.aetherfall.lwe.sim.id.Key;

import java.util.Map;
import java.util.UUID;

/**
 * Eventos da economia, das caravanas e da diplomacia (área C). Ficam separados de {@link SimEvents} para as sessões
 * paralelas não mexerem no mesmo arquivo. A crônica e os boatos podem escutar todos pelo {@code EventBus}.
 */
public final class EconomyEvents {
    private EconomyEvents() {}

    /** Um jogador deixou itens no depósito da vila ({@code seen}: alguém viu). */
    public record DepotGift(long tick, UUID settlement, UUID player, Map<Key, Integer> items, boolean seen) implements DomainEvent {}

    /** Um jogador tirou itens do depósito da vila sem ser morador. */
    public record DepotRobbed(long tick, UUID settlement, UUID player, Map<Key, Integer> items, boolean seen) implements DomainEvent {}
}
