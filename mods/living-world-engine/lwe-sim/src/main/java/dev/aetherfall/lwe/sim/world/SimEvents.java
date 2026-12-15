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

    /** Um assentamento mandou uma tropa atacar outro. */
    public record RaidLaunched(long tick, UUID band, UUID home, UUID target, int members) implements DomainEvent {}

    /** Duas civilizações entraram em guerra. */
    public record WarDeclared(long tick, dev.aetherfall.lwe.sim.id.Key a, dev.aetherfall.lwe.sim.id.Key b) implements DomainEvent {}

    /** Começou uma batalha com corpos no mundo (perto de jogadores). */
    public record BattleStarted(long tick, UUID band, UUID target, boolean physical) implements DomainEvent {}

    /** Uma batalha terminou. {@code loot} = itens levados pelos atacantes. */
    public record BattleFought(long tick, UUID band, UUID home, UUID target, boolean attackersWon, int attackersDead,
                               int defendersDead, boolean physical, int loot) implements DomainEvent {}

    /** A tropa deixou de existir (voltou para casa ou morreu toda). */
    public record RaidEnded(long tick, UUID band, UUID home, UUID target, String why) implements DomainEvent {}

    /** Um grupo saiu para minerar. */
    public record ExpeditionLeft(long tick, UUID expedition, UUID home, int workers, int escorts) implements DomainEvent {}

    /** Monstros atacaram um grupo na mina; {@code held}: o grupo ficou com o campo. */
    public record ExpeditionAmbushed(long tick, UUID expedition, UUID home, boolean held) implements DomainEvent {}

    /** O grupo de mineração terminou (voltou para casa ou ninguém sobrou). */
    public record ExpeditionEnded(long tick, UUID expedition, UUID home, String why) implements DomainEvent {}

    /** O assentamento subiu ou caiu de nível. */
    public record SettlementTierChanged(long tick, UUID settlement, dev.aetherfall.lwe.sim.settlement.SettlementTier from,
                                        dev.aetherfall.lwe.sim.settlement.SettlementTier to) implements DomainEvent {}

    /** Chegou um morador novo. */
    public record ResidentArrived(long tick, UUID settlement, UUID persona) implements DomainEvent {}

    /** Um animal selvagem foi levado na guia para o cercado. */
    public record AnimalCaptured(long tick, UUID settlement, dev.aetherfall.lwe.sim.id.Key animal) implements DomainEvent {}
    /** Um comerciante de outra vila passou, vendeu e levou sobras como pagamento. */
    public record TraderVisited(long tick, UUID settlement, UUID from, java.util.Map<dev.aetherfall.lwe.sim.id.Key, Integer> bought,
                                java.util.Map<dev.aetherfall.lwe.sim.id.Key, Integer> paid) implements DomainEvent {}

    /** Um morador foi enterrado no cemitério da vila. */
    public record Funeral(long tick, UUID settlement, UUID persona, String name) implements DomainEvent {}

    /** Dois moradores passaram a viver juntos (há festa no dia seguinte). */
    public record Married(long tick, UUID settlement, UUID a, UUID b) implements DomainEvent {}

    /** Nasceu uma criança na vila. */
    public record Born(long tick, UUID settlement, UUID child, UUID parentA, UUID parentB) implements DomainEvent {}

    /** A criança cresceu e ganhou profissão. */
    public record GrewUp(long tick, UUID settlement, UUID persona, dev.aetherfall.lwe.sim.id.Key profession) implements DomainEvent {}

    /** Alguém saiu de mudança (fome ou refúgio) de uma vila para outra. */
    public record Migrated(long tick, UUID from, UUID to, UUID persona, String why) implements DomainEvent {}

    /** Um mercador de outra vila saiu para a feira (chega antes das 15h e fica até as 21h). */
    public record FairMerchant(long tick, UUID settlement, UUID from, UUID caravan) implements DomainEvent {}
}
