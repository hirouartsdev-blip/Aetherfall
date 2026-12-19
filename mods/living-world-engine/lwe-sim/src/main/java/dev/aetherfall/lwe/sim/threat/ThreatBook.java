package dev.aetherfall.lwe.sim.threat;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persist.Codecs;
import dev.aetherfall.lwe.sim.space.Location;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * O que o mundo sabe das feras grandes: covis conhecidos, ataques que aconteceram (o registro mais recente) e os
 * consertos que as vilas ainda estão fazendo. Vai para o save (arquivo próprio, {@code livingworld_beasts.dat}).
 * Todos os campos novos devem ser opcionais no codec, para saves antigos continuarem valendo.
 */
public final class ThreatBook {
    /** Quantos ataques antigos ficam guardados no registro. */
    public static final int RAID_LOG = 64;

    /**
     * Um covil (ou o lugar onde uma fera foi vista). {@code power}: tamanho da fera em relação ao comum da família
     * (dragão: estágio ÷ 3). {@code type}: a criatura (ex.: iceandfire:ice_dragon), se conhecida.
     */
    public static final class Lair {
        public static final Codec<Lair> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codecs.UUID_CODEC.fieldOf("id").forGetter(l -> l.id),
                Codec.STRING.fieldOf("family").forGetter(l -> l.family),
                Key.CODEC.optionalFieldOf("type").forGetter(l -> l.type),
                Key.CODEC.optionalFieldOf("structure").forGetter(l -> l.structure),
                Location.CODEC.fieldOf("where").forGetter(l -> l.where),
                Codec.FLOAT.optionalFieldOf("power", 1f).forGetter(l -> l.power),
                Codec.LONG.optionalFieldOf("found", 0L).forGetter(l -> l.found),
                Codec.LONG.optionalFieldOf("seen", 0L).forGetter(l -> l.seen),
                Codec.LONG.optionalFieldOf("last_raid", -1L).forGetter(l -> l.lastRaid),
                Codec.INT.optionalFieldOf("raids", 0).forGetter(l -> l.raids),
                Codec.BOOL.optionalFieldOf("cleared", false).forGetter(l -> l.cleared),
                Codec.LONG.optionalFieldOf("looted", -1L).forGetter(l -> l.looted)
        ).apply(i, (id, fam, type, st, where, power, found, seen, lastRaid, raids, cleared, looted) -> {
            Lair l = new Lair(id, fam, type, st, where, power, found, seen, lastRaid, raids, cleared);
            l.looted = looted;
            return l;
        }));

        public final UUID id;
        public final String family;
        public Optional<Key> type;
        public final Optional<Key> structure;
        public Location where;
        public float power;
        public final long found;
        public long seen, lastRaid;
        public int raids;
        public boolean cleared;
        /** Quando uma expedição levou o tesouro (-1: nunca). */
        public long looted = -1;

        public Lair(UUID id, String family, Optional<Key> type, Optional<Key> structure, Location where, float power, long found,
                    long seen, long lastRaid, int raids, boolean cleared) {
            this.id = id; this.family = family; this.type = type; this.structure = structure; this.where = where;
            this.power = power; this.found = found; this.seen = seen; this.lastRaid = lastRaid; this.raids = raids; this.cleared = cleared;
        }

        public BeastKind kind() { return BeastKind.of(family).orElse(BeastKind.TROLL); }

        /** Variante do dragão ("fire", "ice", "lightning"), pelo tipo da criatura ou da estrutura. */
        public Optional<String> variant() {
            String s = type.map(Key::path).or(() -> structure.map(Key::path)).orElse("");
            for (String v : new String[]{"fire", "ice", "lightning"}) if (s.startsWith(v + "_") || s.contains("_" + v + "_")) return Optional.of(v);
            return Optional.empty();
        }
    }

    /** Um ataque de fera a uma vila. {@code physical}: aconteceu com corpos, perto de um jogador. */
    public record Raid(long tick, UUID lair, UUID settlement, String settlementName, String family, Optional<Key> type,
                       boolean repelled, boolean slain, int dead, int burned, int livestock, int foodLost, boolean physical) {
        public static final Codec<Raid> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.LONG.fieldOf("tick").forGetter(Raid::tick),
                Codecs.UUID_CODEC.fieldOf("lair").forGetter(Raid::lair),
                Codecs.UUID_CODEC.fieldOf("settlement").forGetter(Raid::settlement),
                Codec.STRING.optionalFieldOf("name", "").forGetter(Raid::settlementName),
                Codec.STRING.fieldOf("family").forGetter(Raid::family),
                Key.CODEC.optionalFieldOf("type").forGetter(Raid::type),
                Codec.BOOL.optionalFieldOf("repelled", false).forGetter(Raid::repelled),
                Codec.BOOL.optionalFieldOf("slain", false).forGetter(Raid::slain),
                Codec.INT.optionalFieldOf("dead", 0).forGetter(Raid::dead),
                Codec.INT.optionalFieldOf("burned", 0).forGetter(Raid::burned),
                Codec.INT.optionalFieldOf("livestock", 0).forGetter(Raid::livestock),
                Codec.INT.optionalFieldOf("food_lost", 0).forGetter(Raid::foodLost),
                Codec.BOOL.optionalFieldOf("physical", false).forGetter(Raid::physical)
        ).apply(i, Raid::new));
    }

    /** Conserto em números de uma construção atingida longe dos jogadores: material que ainda falta pagar. */
    public static final class Repair {
        public static final Codec<Repair> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codecs.UUID_CODEC.fieldOf("settlement").forGetter(r -> r.settlement),
                Codecs.UUID_CODEC.fieldOf("building").forGetter(r -> r.building),
                Codec.unboundedMap(Key.CODEC, Codec.INT).fieldOf("left").forGetter(r -> r.left),
                Codec.LONG.optionalFieldOf("since", 0L).forGetter(r -> r.since)
        ).apply(i, (s, b, left, since) -> new Repair(s, b, new HashMap<>(left), since)));

        public final UUID settlement, building;
        public final Map<Key, Integer> left;
        public final long since;

        public Repair(UUID settlement, UUID building, Map<Key, Integer> left, long since) {
            this.settlement = settlement; this.building = building; this.left = left; this.since = since;
        }

        public int itemsLeft() { int n = 0; for (int v : left.values()) n += v; return n; }
    }

    /**
     * Marca de estrago físico (fogo ou golpe de fera) numa construção da vila, perto de um jogador: os blocos em volta
     * de {@code pos} (BlockPos.asLong) são comparados com a planta e repostos pelos moradores.
     */
    public record Scar(UUID settlement, UUID building, long pos, long tick) {
        public static final Codec<Scar> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codecs.UUID_CODEC.fieldOf("settlement").forGetter(Scar::settlement),
                Codecs.UUID_CODEC.fieldOf("building").forGetter(Scar::building),
                Codec.LONG.fieldOf("pos").forGetter(Scar::pos),
                Codec.LONG.optionalFieldOf("tick", 0L).forGetter(Scar::tick)
        ).apply(i, Scar::new));
    }

    /** Expedição de uma vila ao tesouro de um ninho de dragão. */
    public record Expedition(long tick, UUID settlement, String settlementName, UUID lair, int party, boolean fought,
                             boolean won, int dead, int gold, boolean egg) {
        public static final Codec<Expedition> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.LONG.fieldOf("tick").forGetter(Expedition::tick),
                Codecs.UUID_CODEC.fieldOf("settlement").forGetter(Expedition::settlement),
                Codec.STRING.optionalFieldOf("name", "").forGetter(Expedition::settlementName),
                Codecs.UUID_CODEC.fieldOf("lair").forGetter(Expedition::lair),
                Codec.INT.optionalFieldOf("party", 0).forGetter(Expedition::party),
                Codec.BOOL.optionalFieldOf("fought", false).forGetter(Expedition::fought),
                Codec.BOOL.optionalFieldOf("won", false).forGetter(Expedition::won),
                Codec.INT.optionalFieldOf("dead", 0).forGetter(Expedition::dead),
                Codec.INT.optionalFieldOf("gold", 0).forGetter(Expedition::gold),
                Codec.BOOL.optionalFieldOf("egg", false).forGetter(Expedition::egg)
        ).apply(i, Expedition::new));
    }

    /**
     * O dragão de uma facção (muito raro): começa como ovo trazido de um ninho, choca na vila e cresce. {@code entity}:
     * o dragão de verdade no mundo, quando já existe (perto de jogador).
     */
    public static final class FactionDragon {
        public static final Codec<FactionDragon> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codecs.UUID_CODEC.fieldOf("settlement").forGetter(d -> d.settlement),
                Codec.STRING.fieldOf("variant").forGetter(d -> d.variant),
                Codec.STRING.optionalFieldOf("color", "red").forGetter(d -> d.color),
                Codec.LONG.fieldOf("since").forGetter(d -> d.since),
                Codec.LONG.fieldOf("hatch").forGetter(d -> d.hatch),
                Codecs.UUID_CODEC.optionalFieldOf("entity").forGetter(d -> d.entity),
                Codec.BOOL.optionalFieldOf("dead", false).forGetter(d -> d.dead)
        ).apply(i, (s, v, c, since, hatch, e, dead) -> {
            FactionDragon d = new FactionDragon(s, v, c, since, hatch);
            d.entity = e;
            d.dead = dead;
            return d;
        }));

        public final UUID settlement;
        /** fire, ice ou lightning. */
        public final String variant, color;
        public final long since, hatch;
        public Optional<UUID> entity = Optional.empty();
        public boolean dead;

        public FactionDragon(UUID settlement, String variant, String color, long since, long hatch) {
            this.settlement = settlement; this.variant = variant; this.color = color; this.since = since; this.hatch = hatch;
        }

        public boolean hatched(long now) { return now >= hatch; }

        /** Estágio (1 a 4): um a mais a cada {@link ThreatService#DRAGON_GROWTH_DAYS} dias depois de chocar. */
        public int stage(long now) {
            if (!hatched(now)) return 0;
            long days = (now - hatch) / dev.aetherfall.lwe.sim.time.SimTime.TICKS_PER_DAY;
            return (int) Math.min(4, 1 + days / ThreatService.DRAGON_GROWTH_DAYS);
        }
    }

    public static final Codec<ThreatBook> CODEC = RecordCodecBuilder.create(i -> i.group(
            Lair.CODEC.listOf().optionalFieldOf("lairs", List.of()).forGetter(b -> List.copyOf(b.lairs.values())),
            Raid.CODEC.listOf().optionalFieldOf("raids", List.of()).forGetter(b -> List.copyOf(b.raids)),
            Repair.CODEC.listOf().optionalFieldOf("repairs", List.of()).forGetter(b -> List.copyOf(b.repairs)),
            Scar.CODEC.listOf().optionalFieldOf("scars", List.of()).forGetter(b -> List.copyOf(b.scars)),
            Expedition.CODEC.listOf().optionalFieldOf("expeditions", List.of()).forGetter(b -> List.copyOf(b.expeditions)),
            FactionDragon.CODEC.listOf().optionalFieldOf("dragons", List.of()).forGetter(b -> List.copyOf(b.dragons))
    ).apply(i, (lairs, raids, repairs, scars, exps, dragons) -> {
        ThreatBook b = new ThreatBook();
        lairs.forEach(l -> b.lairs.put(l.id, l));
        b.raids.addAll(raids);
        b.repairs.addAll(repairs);
        b.scars.addAll(scars);
        b.expeditions.addAll(exps);
        b.dragons.addAll(dragons);
        return b;
    }));

    final Map<UUID, Lair> lairs = new LinkedHashMap<>();
    final List<Raid> raids = new ArrayList<>();
    final List<Repair> repairs = new ArrayList<>();
    final List<Scar> scars = new ArrayList<>();
    final List<Expedition> expeditions = new ArrayList<>();
    final List<FactionDragon> dragons = new ArrayList<>();

    public java.util.Collection<Lair> lairs() { return Collections.unmodifiableCollection(lairs.values()); }
    public Optional<Lair> lair(UUID id) { return Optional.ofNullable(lairs.get(id)); }
    public List<Raid> raids() { return Collections.unmodifiableList(raids); }
    public List<Repair> repairs() { return Collections.unmodifiableList(repairs); }
    public List<Scar> scars() { return Collections.unmodifiableList(scars); }
    public List<Expedition> expeditions() { return Collections.unmodifiableList(expeditions); }
    public List<FactionDragon> dragons() { return Collections.unmodifiableList(dragons); }

    /** O dragão vivo (ou ovo) desta vila, se houver. */
    public Optional<FactionDragon> dragonOf(UUID settlement) {
        for (FactionDragon d : dragons) if (!d.dead && d.settlement.equals(settlement)) return Optional.of(d);
        return Optional.empty();
    }

    void logExpedition(Expedition e) {
        expeditions.add(e);
        while (expeditions.size() > RAID_LOG) expeditions.remove(0);
    }

    void log(Raid r) {
        raids.add(r);
        while (raids.size() > RAID_LOG) raids.remove(0);
    }

    /** Último ataque (de qualquer fera) a esta vila. */
    public Optional<Raid> lastRaidOn(UUID settlement) {
        for (int i = raids.size() - 1; i >= 0; i--) if (raids.get(i).settlement().equals(settlement)) return Optional.of(raids.get(i));
        return Optional.empty();
    }

    public void addScar(Scar s) {
        for (Scar o : scars) if (o.building().equals(s.building()) && o.pos() == s.pos()) return;
        scars.add(s);
        while (scars.size() > 512) scars.remove(0);
    }

    public void healScar(Scar s) { scars.remove(s); }

    public void forgetSettlement(UUID settlement) {
        repairs.removeIf(r -> r.settlement.equals(settlement));
        scars.removeIf(s -> s.settlement().equals(settlement));
    }
}
