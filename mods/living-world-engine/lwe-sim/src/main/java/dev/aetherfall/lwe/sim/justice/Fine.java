package dev.aetherfall.lwe.sim.justice;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.persist.Codecs;

import java.util.UUID;

/**
 * Multa que um povoado cobra de um jogador que fez mal à sua gente. Valor em esmeraldas; o jogador
 * pode pagar em esmeraldas ou em outras coisas de valor (pechinchar).
 */
public final class Fine {
    public enum State {
        /** Cobrada, esperando resposta. */
        DEMANDED,
        /** O jogador prometeu ir buscar o dinheiro (tem prazo). */
        PROMISED,
        /** Paga: a vila perdoou. */
        PAID,
        /** Recusada (ou a promessa venceu): fora da lei nesta vila. */
        REFUSED;

        public static final Codec<State> CODEC = Codecs.enumCodec(State.class);

        public boolean open() {
            return this != PAID;
        }
    }

    public static final Codec<Fine> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codecs.UUID_CODEC.fieldOf("id").forGetter(Fine::id),
            Codec.INT.fieldOf("number").forGetter(Fine::number),
            Codecs.UUID_CODEC.fieldOf("settlement").forGetter(Fine::settlement),
            Codecs.UUID_CODEC.fieldOf("player").forGetter(Fine::player),
            Codec.STRING.optionalFieldOf("player_name", "").forGetter(Fine::playerName),
            Codec.INT.fieldOf("amount").forGetter(Fine::amount),
            Codec.FLOAT.optionalFieldOf("paid", 0f).forGetter(Fine::paid),
            Codec.STRING.optionalFieldOf("reason", "").forGetter(Fine::reason),
            Codec.LONG.fieldOf("created").forGetter(Fine::created),
            Codec.LONG.optionalFieldOf("due", 0L).forGetter(Fine::due),
            State.CODEC.fieldOf("state").forGetter(Fine::state),
            Codec.BOOL.optionalFieldOf("haggled", false).forGetter(Fine::haggled),
            Codec.LONG.optionalFieldOf("closed", 0L).forGetter(Fine::closed)
    ).apply(i, (id, number, settlement, player, name, amount, paid, reason, created, due, state, haggled, closed) -> {
        Fine f = new Fine(id, number, settlement, player, name, amount, reason, created);
        f.paid = paid;
        f.due = due;
        f.state = state;
        f.haggled = haggled;
        f.closed = closed;
        return f;
    }));

    private final UUID id;
    private final int number;
    private final UUID settlement;
    private final UUID player;
    private final String playerName;
    private int amount;
    private float paid;
    private final String reason;
    private final long created;
    private long due;
    private State state = State.DEMANDED;
    private boolean haggled;
    private long closed;

    public Fine(UUID id, int number, UUID settlement, UUID player, String playerName, int amount, String reason, long created) {
        this.id = id;
        this.number = number;
        this.settlement = settlement;
        this.player = player;
        this.playerName = playerName;
        this.amount = Math.max(1, amount);
        this.reason = reason;
        this.created = created;
    }

    public UUID id() { return id; }
    public int number() { return number; }
    public UUID settlement() { return settlement; }
    public UUID player() { return player; }
    public String playerName() { return playerName; }
    /** Valor total, em esmeraldas. */
    public int amount() { return amount; }
    /** Quanto já foi pago (em valor de esmeraldas; pode ter fração quando pago em bens). */
    public float paid() { return paid; }
    /** Quanto falta, arredondado para cima. */
    public int remaining() { return Math.max(0, (int) Math.ceil(amount - paid - 1e-4)); }
    public String reason() { return reason; }
    public long created() { return created; }
    public long due() { return due; }
    public State state() { return state; }
    public boolean haggled() { return haggled; }
    public long closed() { return closed; }

    void addPaid(float v) { paid += v; }
    void setState(State s) { state = s; }
    void setDue(long t) { due = t; }
    void setClosed(long t) { closed = t; }
    void haggle(int newAmount) {
        haggled = true;
        amount = Math.max(1, newAmount);
    }
}
