package dev.aetherfall.lwe.sim.goblin;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.persist.Codecs;
import dev.aetherfall.lwe.sim.space.Location;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Pistas de onde um jogador mora (plano do dono, doc 25): cama usada, tempo parado no mesmo lugar, portas, bancadas e
 * baús abertos. Cada pista vira um ponto num "canto" do mapa; o canto com pistas fortes e de tipos diferentes é a casa.
 *
 * <p>Nunca lê o que tem dentro do baú: só que o jogador abriu um baú ali. As pistas chegam pelos eventos do jogador (não
 * existe varredura do mundo). Pistas antigas perdem força aos poucos (casa nova vence a velha).
 */
public final class HomeClues {
    /** Tipos de pista e o peso de cada uma. */
    public enum Kind {
        BED(6f, 18f), CHEST(2f, 10f), STATION(1.5f, 9f), DOOR(1f, 6f), LINGER(0.5f, 8f);

        /** Quanto vale uma pista deste tipo. */
        public final float weight;
        /** Teto deste tipo num canto: abrir a porta mil vezes não faz de um lugar uma casa. */
        public final float cap;

        Kind(float weight, float cap) {
            this.weight = weight;
            this.cap = cap;
        }

        public static final Codec<Kind> CODEC = Codecs.enumCodec(Kind.class);
    }

    /** Distância (no plano) para duas pistas serem do mesmo canto. */
    public static final double MERGE = 12;
    /** Diferença de altura máxima no mesmo canto (casa em cima, mina embaixo: cantos diferentes). */
    public static final double MERGE_Y = 10;
    /** Cantos guardados por jogador (os mais fracos saem). */
    public static final int MAX_SPOTS = 6;
    /** Em quantos dias uma pista perde metade da força. */
    public static final double HALF_LIFE_DAYS = 15;
    /** Pontos para ser casa. */
    public static final float HOME_SCORE = 12f;
    /** Tipos diferentes de pista para ser casa. */
    public static final int HOME_KINDS = 2;

    /** Um canto do mapa com pistas. {@code anchor} é a cama, se houver; senão o meio das pistas. */
    public static final class Spot {
        Location anchor;
        boolean anchoredOnBed;
        final Map<Kind, Float> score = new EnumMap<>(Kind.class);
        long updated;

        static final Codec<Spot> CODEC = RecordCodecBuilder.create(i -> i.group(
                Location.CODEC.fieldOf("anchor").forGetter(s -> s.anchor),
                Codec.BOOL.optionalFieldOf("bed_anchor", false).forGetter(s -> s.anchoredOnBed),
                Codec.unboundedMap(Kind.CODEC, Codec.FLOAT).optionalFieldOf("score", Map.of()).forGetter(s -> Map.copyOf(s.score)),
                Codec.LONG.optionalFieldOf("updated", 0L).forGetter(s -> s.updated)
        ).apply(i, (a, b, sc, u) -> {
            Spot s = new Spot(a, u);
            s.anchoredOnBed = b;
            s.score.putAll(sc);
            return s;
        }));

        Spot(Location anchor, long now) {
            this.anchor = anchor;
            this.updated = now;
        }

        public Location anchor() { return anchor; }
        public boolean bed() { return anchoredOnBed; }
        public long updated() { return updated; }

        public float total() {
            float t = 0;
            for (float v : score.values()) t += v;
            return t;
        }

        public int kinds() {
            int n = 0;
            for (float v : score.values()) if (v >= 0.5f) n++;
            return n;
        }

        public float of(Kind k) { return score.getOrDefault(k, 0f); }

        /** Pistas fortes e de tipos diferentes: é a casa. */
        public boolean confident() {
            return total() >= HOME_SCORE && kinds() >= HOME_KINDS;
        }

        /** De 0 a 1: quão certo é que aqui é a casa. */
        public float confidence() {
            float byScore = Math.min(1f, total() / HOME_SCORE);
            float byKinds = Math.min(1f, kinds() / (float) HOME_KINDS);
            return byScore * byKinds;
        }

        void decay(long now) {
            if (now <= updated) return;
            double days = (now - updated) / 24000.0;
            float f = (float) Math.pow(0.5, days / HALF_LIFE_DAYS);
            score.replaceAll((k, v) -> v * f);
            updated = now;
        }

        boolean near(Location l) {
            return anchor.dimension().equals(l.dimension()) && anchor.horizontalDistance(l) <= MERGE
                    && Math.abs(anchor.y() - l.y()) <= MERGE_Y;
        }
    }

    public static final Codec<HomeClues> CODEC = Spot.CODEC.listOf().xmap(l -> {
        HomeClues h = new HomeClues();
        h.spots.addAll(l);
        return h;
    }, h -> List.copyOf(h.spots));

    private final List<Spot> spots = new ArrayList<>();

    /** Junta uma pista. */
    public void add(Location where, Kind kind, long now) {
        Spot spot = null;
        for (Spot s : spots) if (s.near(where) && (spot == null || s.total() > spot.total())) spot = s;
        if (spot == null) {
            spot = new Spot(where, now);
            spots.add(spot);
        }
        spot.decay(now);
        spot.score.merge(kind, kind.weight, (a, b) -> Math.min(kind.cap, a + b));
        spot.updated = now;
        if (kind == Kind.BED) {
            // A cama é o melhor ponto da casa: o canto passa a ser medido a partir dela.
            spot.anchor = where;
            spot.anchoredOnBed = true;
        } else if (!spot.anchoredOnBed) {
            // Sem cama, o ponto anda um pouco na direção das pistas novas.
            Location a = spot.anchor;
            spot.anchor = new Location(a.dimension(), a.x() * 0.8 + where.x() * 0.2, a.y() * 0.8 + where.y() * 0.2,
                    a.z() * 0.8 + where.z() * 0.2);
        }
        if (spots.size() > MAX_SPOTS) {
            for (Spot s : spots) s.decay(now);
            spots.sort(Comparator.comparingDouble(Spot::total).reversed());
            spots.subList(MAX_SPOTS, spots.size()).clear();
        }
    }

    /** O canto com mais pistas (casa ou não). */
    public Optional<Spot> best(long now) {
        Spot best = null;
        for (Spot s : spots) {
            s.decay(now);
            if (best == null || s.total() > best.total()) best = s;
        }
        return Optional.ofNullable(best);
    }

    /** A casa, se as pistas já bastam. */
    public Optional<Spot> home(long now) {
        return best(now).filter(Spot::confident);
    }

    public List<Spot> spots() { return List.copyOf(spots); }

    public void clear() { spots.clear(); }
}
