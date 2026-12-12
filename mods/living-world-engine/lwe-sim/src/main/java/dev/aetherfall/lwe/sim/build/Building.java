package dev.aetherfall.lwe.sim.build;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persist.Codecs;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Uma construção de um assentamento: o lote reservado, o material já entregue e quanto da obra foi
 * feito no papel ({@link #done()}) e no mundo ({@link #placed()}).
 *
 * <p>O lote é guardado pelo canto de menor x/z ({@link #x()}, {@link #z()}) e pelo tamanho já girado.
 * A altura ({@link #y()}) só é decidida pelo lado do jogo, ao conferir o terreno.
 */
public final class Building {
    public enum Stage {
        /** Lote reservado, nada entregue. */
        PLANNED,
        /** Material chegando e obra andando. */
        BUILDING,
        /** Pronta: dá a função dela. */
        DONE
    }

    private static final int UNSITED = Integer.MIN_VALUE;

    public static final Codec<Building> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codecs.UUID_CODEC.fieldOf("id").forGetter(Building::id),
            Key.CODEC.fieldOf("plan").forGetter(Building::plan),
            Codec.INT.fieldOf("x").forGetter(Building::x),
            Codec.INT.fieldOf("z").forGetter(Building::z),
            Codec.INT.optionalFieldOf("rotation", 0).forGetter(Building::rotation),
            Codec.INT.fieldOf("size_x").forGetter(Building::sizeX),
            Codec.INT.fieldOf("size_z").forGetter(Building::sizeZ),
            Codec.INT.fieldOf("steps").forGetter(Building::steps),
            Codec.INT.optionalFieldOf("done", 0).forGetter(Building::done),
            Codec.unboundedMap(Key.CODEC, Codec.INT).fieldOf("need").forGetter(b -> b.need),
            Codec.unboundedMap(Key.CODEC, Codec.INT).optionalFieldOf("delivered", Map.of()).forGetter(b -> b.delivered),
            Codec.INT.optionalFieldOf("y").forGetter(b -> b.sited() ? Optional.of(b.y) : Optional.empty()),
            Codec.INT.optionalFieldOf("placed", 0).forGetter(Building::placed),
            Codec.STRING.optionalFieldOf("blocked", "").forGetter(Building::blocked),
            Codec.LONG.optionalFieldOf("planned", 0L).forGetter(Building::plannedAt)
    ).apply(i, (id, plan, x, z, rot, sx, sz, steps, done, need, delivered, y, placed, blocked, planned) -> {
        Building b = new Building(id, plan, x, z, rot, sx, sz, steps, need, planned);
        b.done = done;
        b.delivered.putAll(delivered);
        b.y = y.orElse(UNSITED);
        b.placed = placed;
        b.blocked = blocked;
        return b;
    }));

    private final UUID id;
    private final Key plan;
    private int x, z, rotation, sizeX, sizeZ;
    private final int steps;
    private int done;
    private final Map<Key, Integer> need;
    private final Map<Key, Integer> delivered = new LinkedHashMap<>();
    private int y = UNSITED;
    private int placed;
    private String blocked = "";
    private final long plannedAt;

    public Building(UUID id, Key plan, int x, int z, int rotation, int sizeX, int sizeZ, int steps,
                    Map<Key, Integer> need, long plannedAt) {
        this.id = id;
        this.plan = plan;
        this.x = x;
        this.z = z;
        this.rotation = rotation & 3;
        this.sizeX = sizeX;
        this.sizeZ = sizeZ;
        this.steps = Math.max(1, steps);
        this.need = new LinkedHashMap<>(need);
        this.plannedAt = plannedAt;
    }

    /** Obra nova a partir do plano, já com o tamanho girado. */
    public static Building of(BuildingPlan p, UUID id, int x, int z, int rotation, long now) {
        boolean turned = (rotation & 1) == 1;
        return new Building(id, p.id(), x, z, rotation, turned ? p.sizeZ() : p.sizeX(), turned ? p.sizeX() : p.sizeZ(),
                p.steps(), p.materials(), now);
    }

    public UUID id() { return id; }
    public Key plan() { return plan; }
    public int x() { return x; }
    public int z() { return z; }
    /** Quartos de volta no sentido horário (0–3). */
    public int rotation() { return rotation; }
    public int sizeX() { return sizeX; }
    public int sizeZ() { return sizeZ; }
    public int steps() { return steps; }
    public int done() { return done; }
    public int placed() { return placed; }
    public String blocked() { return blocked; }
    public long plannedAt() { return plannedAt; }
    public boolean sited() { return y != UNSITED; }
    /** Altura do piso (só vale com {@link #sited()}). */
    public int y() { return y; }

    public Stage stage() {
        if (done >= steps) return Stage.DONE;
        if (done > 0 || !delivered.isEmpty()) return Stage.BUILDING;
        return Stage.PLANNED;
    }

    public Map<Key, Integer> need() { return java.util.Collections.unmodifiableMap(need); }
    public Map<Key, Integer> delivered() { return java.util.Collections.unmodifiableMap(delivered); }

    /** Material que ainda falta entregar. */
    public Map<Key, Integer> remaining() {
        Map<Key, Integer> out = new LinkedHashMap<>();
        for (var e : need.entrySet()) {
            int left = e.getValue() - delivered.getOrDefault(e.getKey(), 0);
            if (left > 0) out.put(e.getKey(), left);
        }
        return out;
    }

    /** Fração do material total já no canteiro. */
    public float deliveredFraction() {
        int total = 0, have = 0;
        for (var e : need.entrySet()) {
            total += e.getValue();
            have += Math.min(e.getValue(), delivered.getOrDefault(e.getKey(), 0));
        }
        return total == 0 ? 1f : have / (float) total;
    }

    void deliver(Key item, int n) {
        if (n <= 0) return;
        delivered.merge(item, n, Integer::sum);
    }

    /** A obra só anda na proporção do material entregue. */
    int advance(int n) {
        if (n <= 0 || done >= steps) return 0;
        float f = deliveredFraction();
        int allowed = f >= 1f ? steps : Math.min(steps - 1, (int) Math.floor(steps * f));
        int moved = Math.max(0, Math.min(n, allowed - done));
        done += moved;
        return moved;
    }

    /** O lado do jogo decidiu a altura do piso. */
    public void site(int floorY) {
        this.y = floorY;
    }

    /** Quantos blocos da obra já estão no mundo. */
    public void markPlaced(int n) {
        this.placed = Math.max(0, Math.min(n, steps));
    }

    /** Obra parada com o motivo (texto vazio: segue normal). */
    public void block(String why) {
        this.blocked = why == null ? "" : why;
    }

    /** Administrador: termina no papel sem gastar material. */
    public void adminComplete() {
        delivered.clear();
        delivered.putAll(need);
        done = steps;
    }

    /** Muda o lote (só antes do primeiro bloco no mundo). */
    void moveTo(int nx, int nz, int nrot, int nsx, int nsz) {
        this.x = nx;
        this.z = nz;
        this.rotation = nrot & 3;
        this.sizeX = nsx;
        this.sizeZ = nsz;
        this.y = UNSITED;
        this.blocked = "";
    }

    /** O retângulo dado (canto e tamanho) encosta neste lote, com {@code margin} blocos de folga? */
    public boolean overlaps(int ox, int oz, int osx, int osz, int margin) {
        return ox < x + sizeX + margin && x < ox + osx + margin && oz < z + sizeZ + margin && z < oz + osz + margin;
    }
}
