package dev.aetherfall.lwe.sim.war;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persist.Codecs;
import dev.aetherfall.lwe.sim.space.Location;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Uma tropa que saiu de um assentamento para atacar outro. Os membros continuam morando em casa;
 * enquanto a tropa existe, a rotina deles é marchar, lutar e voltar.
 */
public final class Warband {
    public enum Phase {
        /** A caminho do alvo. */
        MARCH,
        /** Lutando no alvo (com corpos, perto de jogadores). */
        BATTLE,
        /** Voltando para casa, com ou sem saque. */
        RETURN;

        public static final Codec<Phase> CODEC = Codecs.enumCodec(Phase.class);
    }

    public static final Codec<Warband> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codecs.UUID_CODEC.fieldOf("id").forGetter(Warband::id),
            Key.CODEC.fieldOf("faction").forGetter(Warband::faction),
            Codecs.UUID_CODEC.fieldOf("home").forGetter(Warband::home),
            Codecs.UUID_CODEC.fieldOf("target").forGetter(Warband::target),
            Codecs.UUID_CODEC.listOf().fieldOf("members").forGetter(b -> List.copyOf(b.members)),
            Phase.CODEC.fieldOf("phase").forGetter(Warband::phase),
            Location.CODEC.fieldOf("pos").forGetter(Warband::position),
            Codec.LONG.fieldOf("since").forGetter(Warband::since),
            Codec.LONG.optionalFieldOf("moved", 0L).forGetter(b -> b.moved),
            Codec.unboundedMap(Key.CODEC, Codec.INT).optionalFieldOf("loot", Map.of()).forGetter(b -> b.loot),
            Codec.FLOAT.fieldOf("start_strength").forGetter(Warband::startStrength),
            Codec.BOOL.optionalFieldOf("won", false).forGetter(Warband::won)
    ).apply(i, (id, faction, home, target, members, phase, pos, since, moved, loot, start, won) -> {
        Warband b = new Warband(id, faction, home, target, members, pos, since, start);
        b.phase = phase;
        b.moved = moved;
        b.loot.putAll(loot);
        b.won = won;
        return b;
    }));

    private final UUID id;
    private final Key faction;
    private final UUID home, target;
    private final List<UUID> members;
    private Phase phase = Phase.MARCH;
    private Location position;
    private long since;
    /** Último tick em que a posição abstrata andou. */
    long moved;
    private final Map<Key, Integer> loot = new TreeMap<>();
    private final float startStrength;
    private boolean won;

    public Warband(UUID id, Key faction, UUID home, UUID target, List<UUID> members, Location position, long since,
                   float startStrength) {
        this.id = id;
        this.faction = faction;
        this.home = home;
        this.target = target;
        this.members = new ArrayList<>(members);
        this.position = position;
        this.since = since;
        this.moved = since;
        this.startStrength = startStrength;
    }

    public UUID id() { return id; }
    public Key faction() { return faction; }
    public UUID home() { return home; }
    public UUID target() { return target; }
    public List<UUID> members() { return java.util.Collections.unmodifiableList(members); }
    public Phase phase() { return phase; }
    public Location position() { return position; }
    public long since() { return since; }
    public long moved() { return moved; }
    public Map<Key, Integer> loot() { return java.util.Collections.unmodifiableMap(loot); }
    public float startStrength() { return startStrength; }
    public boolean won() { return won; }

    public void setPhase(Phase phase, long now) {
        this.phase = phase;
        this.since = now;
    }

    public void setPosition(Location position, long now) {
        this.position = position;
        this.moved = now;
    }

    public void setWon(boolean won) { this.won = won; }

    public void addLoot(Key item, int amount) {
        if (amount > 0) loot.merge(item, amount, Integer::sum);
    }

    public void clearLoot() { loot.clear(); }

    /** Tira da tropa quem morreu. Devolve se ainda sobra alguém. */
    public boolean removeMember(UUID persona) {
        members.remove(persona);
        return !members.isEmpty();
    }
}
