package dev.aetherfall.lwe.sim.request;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Todos os pedidos (ativos e os recentes já resolvidos). Vai para o save. */
public final class RequestBook {
    public static final Codec<RequestBook> CODEC = RecordCodecBuilder.create(i -> i.group(
            Request.CODEC.listOf().optionalFieldOf("requests", List.of()).forGetter(b -> List.copyOf(b.requests.values())),
            Codec.INT.optionalFieldOf("next", 1).forGetter(b -> b.next)
    ).apply(i, (list, next) -> {
        RequestBook b = new RequestBook();
        for (Request r : list) b.requests.put(r.id(), r);
        b.next = Math.max(next, list.stream().mapToInt(Request::number).max().orElse(0) + 1);
        return b;
    }));

    private final Map<UUID, Request> requests = new LinkedHashMap<>();
    private int next = 1;

    int nextNumber() {
        return next++;
    }

    void add(Request r) {
        requests.put(r.id(), r);
    }

    void remove(UUID id) {
        requests.remove(id);
    }

    public Collection<Request> all() {
        return Collections.unmodifiableCollection(requests.values());
    }

    public Optional<Request> get(UUID id) {
        return Optional.ofNullable(requests.get(id));
    }

    public Optional<Request> byNumber(int number) {
        for (Request r : requests.values()) if (r.number() == number) return Optional.of(r);
        return Optional.empty();
    }

    /** Pedidos ainda em aberto ou aceitos de um povoado. */
    public List<Request> activeIn(UUID settlement) {
        List<Request> out = new ArrayList<>();
        for (Request r : requests.values()) if (r.settlement().equals(settlement) && r.state().active()) out.add(r);
        return out;
    }

    /** Pedidos aceitos por um jogador e ainda não resolvidos. */
    public List<Request> acceptedBy(UUID player) {
        List<Request> out = new ArrayList<>();
        for (Request r : requests.values()) {
            if (r.state() == Request.State.ACCEPTED && r.player().filter(player::equals).isPresent()) out.add(r);
        }
        return out;
    }
}
