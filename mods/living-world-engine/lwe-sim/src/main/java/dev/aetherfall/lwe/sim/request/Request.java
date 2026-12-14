package dev.aetherfall.lwe.sim.request;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persist.Codecs;
import dev.aetherfall.lwe.sim.space.Location;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Um pedido de um NPC ao jogador: "traga 32 tábuas para a obra", "dê um jeito nos zumbis que
 * rondam a vila". Nasce de uma necessidade real do povoado.
 */
public final class Request {
    public enum Kind {
        /** Trazer material que falta (obra ou reserva). */
        BRING,
        /** Trazer comida (a vila está com pouca). */
        FOOD,
        /** Matar monstros que rondam o povoado. */
        SLAY,
        /** Escoltar uma caravana (depende das caravanas; ainda não é oferecido). */
        ESCORT,
        /** Resgatar alguém (ainda não é oferecido). */
        RESCUE;

        public static final Codec<Kind> CODEC = Codecs.enumCodec(Kind.class);
    }

    public enum State {
        OPEN, ACCEPTED, DONE, FAILED, EXPIRED;

        public static final Codec<State> CODEC = Codecs.enumCodec(State.class);

        public boolean active() {
            return this == OPEN || this == ACCEPTED;
        }
    }

    public static final Codec<Request> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codecs.UUID_CODEC.fieldOf("id").forGetter(Request::id),
            Codec.INT.fieldOf("number").forGetter(Request::number),
            Codecs.UUID_CODEC.fieldOf("settlement").forGetter(Request::settlement),
            Codecs.UUID_CODEC.fieldOf("giver").forGetter(Request::giver),
            Kind.CODEC.fieldOf("kind").forGetter(Request::kind),
            Key.CODEC.optionalFieldOf("item").forGetter(Request::item),
            Codec.INT.fieldOf("amount").forGetter(Request::amount),
            Codec.INT.optionalFieldOf("progress", 0).forGetter(Request::progress),
            Codec.STRING.optionalFieldOf("what", "").forGetter(Request::what),
            Location.CODEC.optionalFieldOf("where").forGetter(Request::where),
            Codec.STRING.optionalFieldOf("reason", "").forGetter(Request::reason),
            Codec.LONG.fieldOf("created").forGetter(Request::created),
            Codec.LONG.fieldOf("expires").forGetter(Request::expires),
            Codecs.UUID_CODEC.optionalFieldOf("player").forGetter(Request::player),
            State.CODEC.fieldOf("state").forGetter(Request::state),
            Codec.unboundedMap(Key.CODEC, Codec.INT).optionalFieldOf("reward", Map.of()).forGetter(Request::reward)
    ).apply(i, (id, number, settlement, giver, kind, item, amount, progress, what, where, reason, created, expires,
                player, state, reward) -> {
        Request r = new Request(id, number, settlement, giver, kind, item, amount, what, where, reason, created, expires, reward);
        r.progress = progress;
        r.player = player;
        r.state = state;
        return r;
    }));

    private final UUID id;
    private final int number;
    private final UUID settlement;
    private final UUID giver;
    private final Kind kind;
    private final Optional<Key> item;
    private final int amount;
    private int progress;
    private final String what;
    private final Optional<Location> where;
    private final String reason;
    private final long created;
    private long expires;
    private Optional<UUID> player = Optional.empty();
    private State state = State.OPEN;
    private final Map<Key, Integer> reward;

    /**
     * @param item   o item pedido (BRING) ou o tipo de monstro (SLAY); FOOD aceita qualquer comida
     * @param what   nome do que se pede, para mostrar ("tábuas de carvalho", "zumbis")
     * @param reason por que ("para a obra da casa nova")
     */
    public Request(UUID id, int number, UUID settlement, UUID giver, Kind kind, Optional<Key> item, int amount, String what,
                   Optional<Location> where, String reason, long created, long expires, Map<Key, Integer> reward) {
        this.id = id;
        this.number = number;
        this.settlement = settlement;
        this.giver = giver;
        this.kind = kind;
        this.item = item;
        this.amount = Math.max(1, amount);
        this.what = what;
        this.where = where;
        this.reason = reason;
        this.created = created;
        this.expires = expires;
        this.reward = new LinkedHashMap<>(reward);
    }

    public UUID id() { return id; }
    /** Número curto para o jogador ("pedido nº 12"). */
    public int number() { return number; }
    public UUID settlement() { return settlement; }
    public UUID giver() { return giver; }
    public Kind kind() { return kind; }
    public Optional<Key> item() { return item; }
    public int amount() { return amount; }
    public int progress() { return progress; }
    public int remaining() { return Math.max(0, amount - progress); }
    public String what() { return what; }
    public Optional<Location> where() { return where; }
    public String reason() { return reason; }
    public long created() { return created; }
    public long expires() { return expires; }
    public Optional<UUID> player() { return player; }
    public State state() { return state; }
    public Map<Key, Integer> reward() { return java.util.Collections.unmodifiableMap(reward); }

    void accept(UUID player, long expires) {
        this.player = Optional.of(player);
        this.state = State.ACCEPTED;
        this.expires = expires;
    }

    int addProgress(int n) {
        int took = Math.max(0, Math.min(n, remaining()));
        progress += took;
        return took;
    }

    void setState(State s) {
        this.state = s;
    }

    void release() {
        this.player = Optional.empty();
        this.state = State.OPEN;
    }

    @Override
    public String toString() {
        return "Pedido nº" + number + " " + kind + " " + amount + " " + what + " (" + state + ")";
    }
}
