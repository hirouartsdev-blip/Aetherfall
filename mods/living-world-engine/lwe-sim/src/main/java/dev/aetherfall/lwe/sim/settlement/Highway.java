package dev.aetherfall.lwe.sim.settlement;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.persist.Codecs;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Estrada entre duas vilas amigas (item 2.4). A obra anda nos números ({@link #built()} em blocos, dos dois lados ao
 * mesmo tempo); o lado do jogo põe os blocos no mundo só nos trechos que já foram feitos no papel e só com o chão
 * carregado. Trechos de {@link #SEGMENT} blocos: {@link #placed()} já estão no mundo, {@link #skipped()} não têm caminho
 * possível (rio largo, penhasco) e ficam sem estrada.
 */
public final class Highway {
    /** Tamanho de um trecho, em blocos (em linha reta). */
    public static final int SEGMENT = 24;

    public static final Codec<Highway> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codecs.UUID_CODEC.fieldOf("a").forGetter(h -> h.a),
            Codecs.UUID_CODEC.fieldOf("b").forGetter(h -> h.b),
            Codec.INT.fieldOf("length").forGetter(h -> h.length),
            Codec.INT.optionalFieldOf("built", 0).forGetter(h -> h.built),
            Codec.LONG.optionalFieldOf("started", 0L).forGetter(h -> h.started),
            Codec.LONG.optionalFieldOf("finished", -1L).forGetter(h -> h.finished),
            Codec.INT.listOf().optionalFieldOf("placed", List.of()).forGetter(h -> new ArrayList<>(h.placed)),
            Codec.INT.listOf().optionalFieldOf("skipped", List.of()).forGetter(h -> new ArrayList<>(h.skipped))
    ).apply(i, (a, b, len, built, started, finished, placed, skipped) -> {
        Highway h = new Highway(a, b, len, started);
        h.built = built;
        h.finished = finished;
        h.placed.addAll(placed);
        h.skipped.addAll(skipped);
        return h;
    }));

    private final UUID a, b;
    private final int length;
    private final long started;
    private int built;
    private long finished = -1;
    private final Set<Integer> placed = new HashSet<>(), skipped = new HashSet<>();

    public Highway(UUID a, UUID b, int length, long started) {
        this.a = a;
        this.b = b;
        this.length = Math.max(1, length);
        this.started = started;
    }

    public UUID a() { return a; }
    public UUID b() { return b; }
    /** Comprimento em linha reta, de centro a centro. */
    public int length() { return length; }
    public int built() { return built; }
    public long started() { return started; }
    public long finished() { return finished; }
    public boolean done() { return finished >= 0; }
    public Set<Integer> placed() { return placed; }
    public Set<Integer> skipped() { return skipped; }

    public boolean links(UUID x, UUID y) {
        return a.equals(x) && b.equals(y) || a.equals(y) && b.equals(x);
    }

    public boolean touches(UUID x) {
        return a.equals(x) || b.equals(x);
    }

    /** Avança a obra no papel; devolve verdadeiro se terminou agora. */
    public boolean advance(int blocks, long now) {
        if (done() || blocks <= 0) return false;
        built = Math.min(length, built + blocks);
        if (built >= length) {
            finished = now;
            return true;
        }
        return false;
    }

    /** Quantos trechos a estrada tem. */
    public int segments() {
        return Math.max(1, (length + SEGMENT - 1) / SEGMENT);
    }

    /**
     * O trecho {@code i} já foi feito no papel? A obra começa nas duas pontas e se encontra no meio: os trechos ficam
     * prontos na ordem 0, n−1, 1, n−2...
     */
    public boolean ready(int i) {
        if (done()) return true;
        int n = segments(), k = built / SEGMENT;
        int order = Math.min(i, n - 1 - i) * 2 + (i <= n - 1 - i ? 0 : 1);
        return order < k;
    }
}
