package dev.aetherfall.lwe.sim.diplomacy;

import dev.aetherfall.lwe.sim.event.DomainEvent;
import dev.aetherfall.lwe.sim.id.Key;

/** Eventos da diplomacia (para a crônica, os boatos e as naves escutarem). Povos = civilizações. */
public final class DiplomacyEvents {
    private DiplomacyEvents() {}

    /** {@code by} passou a ter uma queixa contra {@code against}. */
    public record GrievanceAdded(long tick, Key by, Key against, Motive motive, float weight) implements DomainEvent {}

    /** A relação esfriou: os dois povos agora se olham com desconfiança (tensão). */
    public record TensionRose(long tick, Key a, Key b, float tension) implements DomainEvent {}

    /** A tensão passou: voltaram a ser neutros. */
    public record TensionEased(long tick, Key a, Key b) implements DomainEvent {}

    /** {@code by} declarou guerra a {@code against} por {@code motive}. */
    public record WarDeclared(long tick, Key by, Key against, Motive motive) implements DomainEvent {}

    /** {@code asker}, cansado, pediu trégua e o outro aceitou. */
    public record TruceAgreed(long tick, Key asker, Key other, String why) implements DomainEvent {}

    /** Os emissários começaram a negociar a paz. */
    public record TalksStarted(long tick, Key a, Key b) implements DomainEvent {}

    /** Paz assinada. */
    public record PeaceMade(long tick, Key a, Key b) implements DomainEvent {}

    /** Viraram aliados. */
    public record AllianceMade(long tick, Key a, Key b) implements DomainEvent {}

    /** Uma vila foi conquistada: mudou de dono. {@code stayed} ficaram (com rancor); {@code fled} foram embora a pé. */
    public record Conquered(long tick, java.util.UUID settlement, java.util.Optional<Key> from, Key to, int stayed, int fled)
            implements DomainEvent {}

    /** A aliança acabou (tensão alta entre os dois). */
    public record AllianceBroken(long tick, Key a, Key b) implements DomainEvent {}
}
