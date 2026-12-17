package dev.aetherfall.lwe.sim.goblin;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.persist.Codecs;
import dev.aetherfall.lwe.sim.space.Location;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Uma festa (ou travessura) dos Goblins na casa de um jogador. Tudo a pé: o batedor vai olhar e volta, o grupo combina
 * na vila, vai até a casa, um fica de porteiro e os outros entram. Vai para o save.
 */
public final class GoblinParty {
    public enum Kind {
        /** Festa dentro da casa. */
        PARTY,
        /** Travessura curta: um ou dois batem na porta, abrem as portas, riem e fogem. */
        PRANK;

        public static final Codec<Kind> CODEC = Codecs.enumCodec(Kind.class);
    }

    public enum Phase {
        /** O batedor anda até perto da casa. */
        SCOUT_OUT,
        /** O batedor olha a casa de longe. */
        SCOUT_WATCH,
        /** O batedor volta para contar. */
        SCOUT_BACK,
        /** O grupo combina na vila (e pega um pouco de comida do estoque). */
        PLAN,
        /** O grupo anda até a casa. */
        MARCH,
        /** Festa: porteiro na porta, os outros lá dentro. */
        PARTY,
        /** Travessura na porta. */
        PRANK,
        /** Todo mundo volta para a vila. */
        LEAVING;

        public static final Codec<Phase> CODEC = Codecs.enumCodec(Phase.class);
    }

    public static final Codec<GoblinParty> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codecs.UUID_CODEC.fieldOf("id").forGetter(p -> p.id),
            Kind.CODEC.fieldOf("kind").forGetter(p -> p.kind),
            Codecs.UUID_CODEC.fieldOf("player").forGetter(p -> p.player),
            Codecs.UUID_CODEC.fieldOf("settlement").forGetter(p -> p.settlement),
            Location.CODEC.fieldOf("house").forGetter(p -> p.house),
            Phase.CODEC.fieldOf("phase").forGetter(p -> p.phase),
            Codec.LONG.fieldOf("phase_since").forGetter(p -> p.phaseSince),
            Codec.LONG.fieldOf("started").forGetter(p -> p.started),
            Codecs.UUID_CODEC.listOf().fieldOf("members").forGetter(p -> List.copyOf(p.members)),
            Codecs.UUID_CODEC.optionalFieldOf("scout").forGetter(p -> p.scout),
            Codecs.UUID_CODEC.optionalFieldOf("doorman").forGetter(p -> p.doorman),
            Codecs.UUID_CODEC.listOf().optionalFieldOf("walking_home", List.of()).forGetter(p -> List.copyOf(p.walkingHome)),
            Codec.INT.optionalFieldOf("food_eaten", 0).forGetter(p -> p.foodEaten),
            Codec.INT.optionalFieldOf("food_limit", 0).forGetter(p -> p.foodLimit),
            Codec.STRING.optionalFieldOf("end_reason", "").forGetter(p -> p.endReason),
            Codec.BOOL.optionalFieldOf("forced", false).forGetter(p -> p.forced)
    ).apply(i, (id, kind, player, settlement, house, phase, since, started, members, scout, doorman, walking, eaten, limit, reason, forced) -> {
        GoblinParty p = new GoblinParty(id, kind, player, settlement, house, started);
        p.phase = phase;
        p.phaseSince = since;
        p.members.addAll(members);
        p.scout = scout;
        p.doorman = doorman;
        p.walkingHome.addAll(walking);
        p.foodEaten = eaten;
        p.foodLimit = limit;
        p.endReason = reason;
        p.forced = forced;
        return p;
    }));

    final UUID id;
    final Kind kind;
    final UUID player;
    final UUID settlement;
    /** A casa (a cama, se as pistas acharam uma). A porta exata quem acha é o lado do jogo, olhando os blocos. */
    final Location house;
    Phase phase;
    long phaseSince;
    final long started;
    final List<UUID> members = new ArrayList<>();
    Optional<UUID> scout = Optional.empty();
    Optional<UUID> doorman = Optional.empty();
    /** Quem saiu da festa antes (porteiro enganado): anda sozinho de volta para a vila. */
    final List<UUID> walkingHome = new ArrayList<>();
    int foodEaten;
    int foodLimit;
    String endReason = "";
    /** Começou por comando (pula o batedor se o admin pediu "agora"). */
    boolean forced;
    /** Porteiro saiu e ninguém assumiu ainda: desde quando (não vai para o save; recomeça a discussão). */
    long doorVacantSince = -1;
    /** Até quando o porteiro fica de lado (deixou o dono entrar). */
    long asideUntil = -1;
    /**
     * Lado de fora da porta, quando o lado do jogo já achou a porta (não vai para o save; é achada de novo). Quem anda
     * em números para aqui, e não na cama: senão o corpo, ao aparecer, nasceria em cima do telhado.
     */
    Location doorstep;

    GoblinParty(UUID id, Kind kind, UUID player, UUID settlement, Location house, long now) {
        this.id = id;
        this.kind = kind;
        this.player = player;
        this.settlement = settlement;
        this.house = house;
        this.started = now;
        this.phaseSince = now;
        this.phase = kind == Kind.PRANK ? Phase.MARCH : Phase.SCOUT_OUT;
    }

    public UUID id() { return id; }
    public Kind kind() { return kind; }
    public UUID player() { return player; }
    public UUID settlement() { return settlement; }
    public Location house() { return house; }
    public Phase phase() { return phase; }
    public long phaseSince() { return phaseSince; }
    public long started() { return started; }
    public List<UUID> members() { return List.copyOf(members); }
    public Optional<UUID> scout() { return scout; }
    public Optional<UUID> doorman() { return doorman; }
    public List<UUID> walkingHome() { return List.copyOf(walkingHome); }
    public int foodEaten() { return foodEaten; }
    public int foodLimit() { return foodLimit; }
    public String endReason() { return endReason; }
    public boolean forced() { return forced; }
    public long doorVacantSince() { return doorVacantSince; }
    public Optional<Location> doorstep() { return Optional.ofNullable(doorstep); }
    /** O lado do jogo achou a porta da casa. */
    public void setDoorstep(Location l) { this.doorstep = l; }

    /** O porteiro está de lado (deixou alguém entrar)? */
    public boolean doormanAside(long now) { return asideUntil > now; }

    /** Faz parte desta festa (inclusive quem está voltando sozinho). */
    public boolean involves(UUID persona) {
        return members.contains(persona) || walkingHome.contains(persona);
    }

    /** Está dentro da casa festejando (não é o porteiro nem o batedor esperando). */
    public boolean reveler(UUID persona) {
        return phase == Phase.PARTY && members.contains(persona) && !doorman.filter(persona::equals).isPresent();
    }

    void setPhase(Phase p, long now) {
        phase = p;
        phaseSince = now;
    }

    /** Pode comer mais um pedaço sem passar do limite da festa? Se sim, conta. */
    public boolean eatOne() {
        if (foodEaten >= foodLimit) return false;
        foodEaten++;
        return true;
    }

    @Override
    public String toString() {
        return kind + " " + phase + " (" + members.size() + " goblins)";
    }
}
