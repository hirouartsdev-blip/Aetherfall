package dev.aetherfall.lwe.sim.war;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.persist.Codecs;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Tropas em campo e o descanso de cada assentamento depois de um ataque. Vai para o save. */
public final class WarBook {
    private record Rest(UUID settlement, long until) {
        static final Codec<Rest> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codecs.UUID_CODEC.fieldOf("s").forGetter(Rest::settlement),
                Codec.LONG.fieldOf("until").forGetter(Rest::until)
        ).apply(i, Rest::new));
    }

    public static final Codec<WarBook> CODEC = RecordCodecBuilder.create(i -> i.group(
            Warband.CODEC.listOf().optionalFieldOf("bands", List.of()).forGetter(w -> List.copyOf(w.bands.values())),
            Rest.CODEC.listOf().optionalFieldOf("rest", List.of()).forGetter(w -> w.rest.entrySet().stream()
                    .map(e -> new Rest(e.getKey(), e.getValue())).toList())
    ).apply(i, (bands, rest) -> {
        WarBook w = new WarBook();
        bands.forEach(w::add);
        rest.forEach(r -> w.rest.put(r.settlement, r.until));
        return w;
    }));

    private final Map<UUID, Warband> bands = new LinkedHashMap<>();
    private final Map<UUID, UUID> bandOfMember = new HashMap<>();
    private final Map<UUID, Long> rest = new HashMap<>();

    public void add(Warband b) {
        bands.put(b.id(), b);
        for (UUID m : b.members()) bandOfMember.put(m, b.id());
    }

    public void remove(Warband b) {
        bands.remove(b.id());
        for (UUID m : b.members()) bandOfMember.remove(m, b.id());
    }

    public void dropMember(Warband b, UUID persona) {
        b.removeMember(persona);
        bandOfMember.remove(persona, b.id());
    }

    public Collection<Warband> bands() {
        return new ArrayList<>(bands.values());
    }

    public int size() {
        return bands.size();
    }

    public Optional<Warband> band(UUID id) {
        return Optional.ofNullable(bands.get(id));
    }

    public Optional<Warband> bandOf(UUID persona) {
        UUID b = bandOfMember.get(persona);
        return b == null ? Optional.empty() : Optional.ofNullable(bands.get(b));
    }

    public Optional<Warband> bandFrom(UUID home) {
        return bands.values().stream().filter(b -> b.home().equals(home)).findFirst();
    }

    public boolean resting(UUID settlement, long now) {
        Long until = rest.get(settlement);
        return until != null && now < until;
    }

    public void rest(UUID settlement, long until) {
        rest.put(settlement, until);
    }
}
