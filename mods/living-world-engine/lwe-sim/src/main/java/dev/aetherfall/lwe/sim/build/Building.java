package dev.aetherfall.lwe.sim.build;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persist.Codecs;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Uma construção de um assentamento: planejada, em obra ou pronta.
 *
 * <p>O progresso é contado em passos (blocos colocados). A obra só avança na proporção dos materiais
 * que já chegaram ao canteiro. O lado do jogo coloca os blocos de verdade até {@link #done()} quando os
 * chunks do lote estão carregados; a altura ({@link #y()}) só é definida nessa hora, olhando o terreno.
 */
public final class Building {
    public enum Stage {
        /** Lote reservado, juntando materiais. */
        PLANNED,
        /** Obra em andamento. */
        BUILDING,
        /** Pronta: a função vale. */
        DONE;

        public static final Codec<Stage> CODEC = Codecs.enumCodec(Stage.class);
    }

    /** Altura ainda não definida (ninguém olhou o terreno do lote). */
    public static final int UNSITED = Integer.MIN_VALUE;

    public static final Codec<Building> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codecs.UUID_CODEC.fieldOf("id").forGetter(Building::id),
            Key.CODEC.fieldOf("plan").forGetter(Building::plan),
            Codec.INT.fieldOf("x").forGetter(Building::x),
            Codec.INT.optionalFieldOf("y", UNSITED).forGetter(Building::y),
            Codec.INT.fieldOf("z").forGetter(Building::z),
            Codec.intRange(0, 3).optionalFieldOf("rotation", 0).forGetter(Building::rotation),
            Codec.INT.fieldOf("size_x").forGetter(Building::sizeX),
            Codec.INT.fieldOf("size_z").forGetter(Building::sizeZ),
            Codec.INT.fieldOf("steps").forGetter(Building::steps),
            Codec.INT.optionalFieldOf("done", 0).forGetter(Building::done),
            Codec.unboundedMap(Key.CODEC, Codec.INT).fieldOf("needed").forGetter(b -> b.needed),
            Codec.unboundedMap(Key.CODEC, Codec.INT).optionalFieldOf("delivered", Map.of()).forGetter(b -> b.delivered),
            Stage.CODEC.optionalFieldOf("stage", Stage.PLANNED).forGetter(Building::stage),
            Codec.LONG.optionalFieldOf("started_at", 0L).forGetter(Building::startedAt),
            World.MAP_CODEC.forGetter(b -> new World(b.placed, b.blocked, b.wood, b.parked, b.progressSig, b.progressSince))
    ).apply(i, (id, plan, x, y, z, rot, sx, sz, steps, done, needed, delivered, stage, started, w) ->
            new Building(id, plan, x, y, z, rot, sx, sz, steps, done, needed, delivered, stage, started, w.placed(), w.blocked(), w.wood())
                    .parked(w.parked()).progress(w.progressSig(), w.progressSince())));

    /** Campos do lado do mundo (no save ficam soltos, junto dos outros: o formato antigo continua valendo). */
    private record World(int placed, String blocked, Optional<Key> wood, boolean parked, long progressSig, long progressSince) {
        static final com.mojang.serialization.MapCodec<World> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.INT.optionalFieldOf("placed", 0).forGetter(World::placed),
                Codec.STRING.optionalFieldOf("blocked", "").forGetter(World::blocked),
                Key.CODEC.optionalFieldOf("wood").forGetter(World::wood),
                Codec.BOOL.optionalFieldOf("parked", false).forGetter(World::parked),
                Codec.LONG.optionalFieldOf("progress_sig", NO_PROGRESS).forGetter(World::progressSig),
                Codec.LONG.optionalFieldOf("progress_since", 0L).forGetter(World::progressSince)
        ).apply(i, World::new));
    }

    private final UUID id;
    private final Key plan;
    private final int steps;
    private int x, z, rotation, sizeX, sizeZ;
    private int y;
    private int done;
    /** Quantos blocos já estão de verdade no mundo (sempre ≤ {@link #done}). */
    private int placed;
    /** Por que a obra física está parada ("" = não está). */
    private String blocked;
    private Map<Key, Integer> needed;
    private final Map<Key, Integer> delivered;
    private Stage stage;
    private final long startedAt;
    /** Madeira usada no lugar do carvalho da planta (vazio: a da planta). */
    private Optional<Key> wood;

    public Building(UUID id, Key plan, int x, int y, int z, int rotation, int sizeX, int sizeZ, int steps, int done,
                    Map<Key, Integer> needed, Map<Key, Integer> delivered, Stage stage, long startedAt) {
        this(id, plan, x, y, z, rotation, sizeX, sizeZ, steps, done, needed, delivered, stage, startedAt, 0, "");
    }

    public Building(UUID id, Key plan, int x, int y, int z, int rotation, int sizeX, int sizeZ, int steps, int done,
                    Map<Key, Integer> needed, Map<Key, Integer> delivered, Stage stage, long startedAt, int placed, String blocked) {
        this(id, plan, x, y, z, rotation, sizeX, sizeZ, steps, done, needed, delivered, stage, startedAt, placed, blocked, Optional.empty());
    }

    public Building(UUID id, Key plan, int x, int y, int z, int rotation, int sizeX, int sizeZ, int steps, int done,
                    Map<Key, Integer> needed, Map<Key, Integer> delivered, Stage stage, long startedAt, int placed, String blocked,
                    Optional<Key> wood) {
        this.wood = wood;
        this.id = id;
        this.plan = plan;
        this.x = x;
        this.y = y;
        this.z = z;
        this.rotation = rotation;
        this.sizeX = sizeX;
        this.sizeZ = sizeZ;
        this.steps = steps;
        this.done = done;
        this.needed = Map.copyOf(needed);
        this.delivered = new HashMap<>(delivered);
        this.stage = stage;
        this.startedAt = startedAt;
        this.placed = Math.max(0, Math.min(placed, done));
        this.blocked = blocked;
    }

    public static Building planned(UUID id, BuildingPlan p, int x, int z, int rotation, long now) {
        boolean turned = (rotation & 1) == 1;
        return new Building(id, p.id(), x, UNSITED, z, rotation, turned ? p.sizeZ() : p.sizeX(), turned ? p.sizeX() : p.sizeZ(),
                p.steps(), 0, p.materials(), Map.of(), Stage.PLANNED, now);
    }

    /** Planejada com outra madeira: {@code p} já vem com os materiais trocados ({@link Blueprints#withWood}). */
    public static Building planned(UUID id, BuildingPlan p, int x, int z, int rotation, long now, Optional<Key> wood) {
        boolean turned = (rotation & 1) == 1;
        return new Building(id, p.id(), x, UNSITED, z, rotation, turned ? p.sizeZ() : p.sizeX(), turned ? p.sizeX() : p.sizeZ(),
                p.steps(), 0, p.materials(), Map.of(), Stage.PLANNED, now, 0, "", wood);
    }

    public UUID id() { return id; }
    public Key plan() { return plan; }
    /** Canto do lote (menor x e z, já com a rotação aplicada ao tamanho). */
    public int x() { return x; }
    public int y() { return y; }
    public int z() { return z; }
    public int rotation() { return rotation; }
    public int sizeX() { return sizeX; }
    public int sizeZ() { return sizeZ; }
    public int steps() { return steps; }
    public int done() { return done; }
    public Stage stage() { return stage; }

    // Obra já usável que ficou parada esperando material raro: vai para o fim da fila e a vila toca a próxima.
    private boolean parked;
    public boolean parked() { return parked; }
    public Building parked(boolean v) { parked = v; return this; }
    public long startedAt() { return startedAt; }

    /** Sem registro de progresso ainda (save antigo ou obra nova): a contagem de dias parados começa agora. */
    public static final long NO_PROGRESS = Long.MIN_VALUE;
    // Último "retrato" do progresso (passos + entregas) e desde quando ele não muda. Vai no save: sem isso, um
    // servidor que reinicia todo dia nunca deixava a obra parada somar os dias para trocar de madeira (item 1.4).
    private long progressSig = NO_PROGRESS;
    private long progressSince;
    public long progressSig() { return progressSig; }
    public long progressSince() { return progressSince; }
    public Building progress(long sig, long since) { progressSig = sig; progressSince = since; return this; }
    /** Esquece a contagem (a obra trocou de madeira ou de lote): recomeça do zero na próxima olhada. */
    public void resetProgress() { progressSig = NO_PROGRESS; progressSince = 0; }
    public Optional<Key> wood() { return wood; }
    public boolean sited() { return y != UNSITED; }
    public Map<Key, Integer> needed() { return needed; }
    public Map<Key, Integer> delivered() { return java.util.Collections.unmodifiableMap(delivered); }

    public int placed() { return placed; }
    public String blocked() { return blocked; }

    public void site(int y) { this.y = y; }

    /** Blocos que a obra já fez (no papel) e ainda não estão no mundo. */
    public int toPlace() { return Math.max(0, done - placed); }

    /** O lado do jogo pôs mais {@code n} blocos no mundo. */
    public void markPlaced(int n) {
        placed = Math.min(done, placed + n);
        blocked = "";
    }

    /** Comando de administrador: a obra termina no papel sem gastar material (fica registrado no log do servidor). */
    public void adminComplete() {
        needed.forEach((k, n) -> delivered.put(k, n));
        done = steps;
        stage = Stage.DONE;
    }

    /**
     * A madeira da obra acabou: o que ainda falta entregar passa para a madeira {@code newWood} (vazio: carvalho);
     * o que já chegou e já está no mundo fica como está. {@code map}: material de agora → material novo.
     */
    public void rewood(Optional<Key> newWood, Map<Key, Key> map) {
        Map<Key, Integer> n = new HashMap<>();
        needed.forEach((k, v) -> {
            int got = Math.min(v, delivered.getOrDefault(k, 0));
            if (got > 0) n.merge(k, got, Integer::sum);
            if (v - got > 0) n.merge(map.getOrDefault(k, k), v - got, Integer::sum);
        });
        needed = Map.copyOf(n);
        wood = newWood;
    }

    public void block(String why) { blocked = why == null ? "" : why; }

    /**
     * Muda o lote de lugar (o terreno do lote original não serviu). Só antes de qualquer bloco ir ao mundo.
     */
    public boolean moveTo(int ox, int oz, int newRotation, int planSizeX, int planSizeZ) {
        if (placed > 0) return false;
        boolean turned = (newRotation & 1) == 1;
        x = ox;
        z = oz;
        rotation = newRotation;
        sizeX = turned ? planSizeZ : planSizeX;
        sizeZ = turned ? planSizeX : planSizeZ;
        y = UNSITED;
        blocked = "";
        return true;
    }

    /** Quanto ainda falta entregar de cada material. */
    public Map<Key, Integer> remaining() {
        Map<Key, Integer> out = new HashMap<>();
        needed.forEach((k, n) -> {
            int left = n - delivered.getOrDefault(k, 0);
            if (left > 0) out.put(k, left);
        });
        return out;
    }

    /** Fração dos materiais (em itens) que já chegou ao canteiro. */
    public float deliveredFraction() {
        long need = 0, got = 0;
        for (var e : needed.entrySet()) {
            need += e.getValue();
            got += Math.min(e.getValue(), delivered.getOrDefault(e.getKey(), 0));
        }
        return need == 0 ? 1f : got / (float) need;
    }

    /** Até onde a obra pode ir com o material que chegou. */
    public int allowedSteps() {
        return Math.min(steps, (int) Math.floor(steps * deliveredFraction() + 1e-6));
    }

    void deliver(Key item, int amount) {
        delivered.merge(item, amount, Integer::sum);
        if (stage == Stage.PLANNED) stage = Stage.BUILDING;
    }

    /** Avança até {@code steps} passos; devolve quantos andou. */
    int advance(int maxSteps) {
        int target = Math.min(allowedSteps(), done + maxSteps);
        int moved = Math.max(0, target - done);
        done += moved;
        if (done >= steps) stage = Stage.DONE;
        return moved;
    }

    /** Ocupa a área (com a folga de caminho) de outro lote? */
    public boolean overlaps(int ox, int oz, int w, int d, int gap) {
        return ox < x + sizeX + gap && x < ox + w + gap && oz < z + sizeZ + gap && z < oz + d + gap;
    }
}
