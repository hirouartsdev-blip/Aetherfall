package dev.aetherfall.lwe.sim.settlement;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.persist.Codecs;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Grupo próximo: família, esquadra, tripulação, bando ou caravana (camada 2 de relação). */
public final class Group {
    public enum Kind { FAMILY, SQUAD, CREW, BAND, CARAVAN }

    public static final Codec<Group> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codecs.UUID_CODEC.fieldOf("id").forGetter(Group::id),
            Codecs.enumCodec(Kind.class).fieldOf("kind").forGetter(Group::kind),
            Codecs.UUID_CODEC.listOf().optionalFieldOf("members", List.of()).forGetter(g -> List.copyOf(g.members)),
            Codecs.UUID_CODEC.optionalFieldOf("leader").forGetter(Group::leader)
    ).apply(i, Group::new));

    private final UUID id;
    private final Kind kind;
    private final Set<UUID> members;
    private Optional<UUID> leader;

    public Group(UUID id, Kind kind, List<UUID> members, Optional<UUID> leader) {
        this.id = id;
        this.kind = kind;
        this.members = new LinkedHashSet<>(members);
        this.leader = leader;
    }

    public UUID id() { return id; }
    public Kind kind() { return kind; }
    public Set<UUID> members() { return Collections.unmodifiableSet(members); }
    public Optional<UUID> leader() { return leader; }

    boolean add(UUID persona) { return members.add(persona); }
    boolean remove(UUID persona) {
        if (leader.filter(persona::equals).isPresent()) leader = Optional.empty();
        return members.remove(persona);
    }
    public void setLeader(Optional<UUID> leader) { this.leader = leader; }
}
