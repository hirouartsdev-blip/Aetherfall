package dev.aetherfall.lwe.world;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.life.ItemCatalogs;
import dev.aetherfall.lwe.sim.economy.GatherDef;
import dev.aetherfall.lwe.sim.economy.Survey;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Levanta o que existe em volta de cada assentamento: árvores, areia, argila, frutas silvestres e
 * animais. Só olha chunks que já estão carregados ({@code getChunkNow}); nunca carrega nada.
 *
 * <p>Cada levantamento amostra 16 colunas por chunk, do topo do terreno até 12 blocos abaixo (onde
 * ficam árvores e o solo), e é feito em pedaços dentro do orçamento de tempo do tick. Um
 * assentamento é levantado de novo no máximo uma vez por dia de jogo.
 *
 * <p>Recursos com alcance ({@link GatherDef#reach()}, madeira) também são procurados fora do
 * assentamento, até esse alcance, com amostra mais leve (4 colunas por chunk). Isso fica separado
 * no levantamento porque rende menos (caminhada).
 */
public final class RegionSurveyor {
    static final long EVERY = 24_000L;
    static final int MAX_CHUNKS = 49;
    static final int COLUMNS = 16;
    static final int DEPTH = 12;
    static final int FAR_COLUMNS = 4;
    static final int MAX_FAR_CHUNKS = 440;

    private final MinecraftServer server;
    private final WorldSim sim;
    private List<Matcher> matchers = List.of();

    private record Matcher(Key id, Predicate<BlockState> test, int reach) {}
    private record Spot(ChunkPos pos, boolean far, int distance) {}

    /** Levantamento em andamento. */
    private static final class Job {
        final UUID settlement;
        final ServerLevel level;
        final Deque<Spot> chunks;
        final Map<Key, Integer> counts = new HashMap<>();
        final Map<Key, Integer> far = new HashMap<>();
        int sampled;

        Job(UUID settlement, ServerLevel level, Deque<Spot> chunks) {
            this.settlement = settlement;
            this.level = level;
            this.chunks = chunks;
        }
    }

    private Job job;
    private int cursor;

    public RegionSurveyor(MinecraftServer server, WorldSim sim, BudgetScheduler scheduler) {
        this.server = server;
        this.sim = sim;
        scheduler.register("livingworld:survey", 200, 17, this::slice);
    }

    /** Compila os blocos e tags de cada coletável (chamado quando os dados são recarregados). */
    public void setGatherables(List<GatherDef> defs) {
        List<Matcher> out = new ArrayList<>();
        for (GatherDef g : defs) {
            List<Predicate<BlockState>> parts = new ArrayList<>();
            for (String b : g.blocks()) {
                if (b.startsWith("#")) {
                    TagKey<Block> tag = TagKey.create(Registries.BLOCK, ResourceLocation.parse(b.substring(1)));
                    parts.add(st -> st.is(tag));
                } else {
                    ResourceLocation id = ResourceLocation.parse(b);
                    if (!BuiltInRegistries.BLOCK.containsKey(id)) continue;
                    Block block = BuiltInRegistries.BLOCK.get(id);
                    parts.add(st -> st.is(block));
                }
            }
            if (!parts.isEmpty()) out.add(new Matcher(g.id(), st -> parts.stream().anyMatch(p -> p.test(st)), g.reach()));
        }
        matchers = List.copyOf(out);
        job = null;
    }

    /** Pede um levantamento já (comando de administração ou assentamento novo). */
    public void requestNow(Settlement s) {
        Survey old = s.survey();
        s.setSurvey(new Survey(Long.MIN_VALUE / 2, old.resources(), old.animals(), old.chunks(), old.far()));
    }

    private boolean slice(long tick, Budget budget) {
        if (job == null && !start(tick)) return true;
        Job j = job;
        while (!j.chunks.isEmpty()) {
            if (!budget.hasTime()) return false;
            Spot spot = j.chunks.poll();
            LevelChunk chunk = j.level.getChunkSource().getChunkNow(spot.pos().x, spot.pos().z);
            if (chunk == null) continue; // não carregado: fica fora, sem carregar
            sample(chunk, spot, j);
        }
        finish(j, tick);
        job = null;
        return true;
    }

    /** Escolhe o próximo assentamento com levantamento vencido e o centro carregado. */
    private boolean start(long tick) {
        List<Settlement> all = new ArrayList<>(sim.communities().settlements());
        for (int n = 0; n < all.size(); n++) {
            Settlement s = all.get((cursor + n) % all.size());
            if (s.survey().done() && tick - s.survey().at() < EVERY) continue;
            ServerLevel level = server.getLevel(DimensionKeys.levelKey(s.center().dimension()));
            if (level == null) continue;
            BlockPos c = DimensionKeys.blockPos(s.center());
            if (level.getChunkSource().getChunkNow(c.getX() >> 4, c.getZ() >> 4) == null) continue;
            cursor = (cursor + n + 1) % all.size();
            int r = Math.max(1, s.radius() >> 4);
            int reach = matchers.stream().mapToInt(Matcher::reach).max().orElse(0);
            int rFar = Math.max(r, (reach + 15) >> 4);
            ChunkPos center = new ChunkPos(c);
            List<Spot> near = new ArrayList<>(), far = new ArrayList<>();
            for (int dx = -rFar; dx <= rFar; dx++) for (int dz = -rFar; dz <= rFar; dz++) {
                ChunkPos p = new ChunkPos(center.x + dx, center.z + dz);
                int blocks = (int) Math.round(Math.sqrt(dx * dx + dz * dz) * 16);
                if (Math.abs(dx) <= r && Math.abs(dz) <= r) near.add(new Spot(p, false, blocks));
                else if (blocks <= reach) far.add(new Spot(p, true, blocks));
            }
            near.sort(Comparator.comparingInt(Spot::distance));
            far.sort(Comparator.comparingInt(Spot::distance));
            Deque<Spot> queue = new ArrayDeque<>(near.subList(0, Math.min(MAX_CHUNKS, near.size())));
            queue.addAll(far.subList(0, Math.min(MAX_FAR_CHUNKS, far.size())));
            job = new Job(s.id(), level, queue);
            return true;
        }
        return false;
    }

    private void sample(LevelChunk chunk, Spot spot, Job j) {
        List<Matcher> use = spot.far() ? matchers.stream().filter(m -> m.reach() >= spot.distance()).toList() : matchers;
        if (use.isEmpty()) return;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int baseX = chunk.getPos().getMinBlockX(), baseZ = chunk.getPos().getMinBlockZ();
        Map<Key, Integer> here = new HashMap<>();
        int columns = spot.far() ? FAR_COLUMNS : COLUMNS;
        for (int i = 0; i < columns; i++) {
            // grade fixa de colunas, sempre as mesmas (resultado estável entre levantamentos):
            // 4×4 perto, 2×2 longe
            int x, z;
            if (spot.far()) { x = (i & 1) * 8 + 4; z = (i >> 1) * 8 + 4; }
            else { x = (i & 3) * 4 + 1; z = (i >> 2) * 4 + 1; }
            int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            for (int y = top; y > top - DEPTH && y >= chunk.getMinBuildHeight(); y--) {
                BlockState st = chunk.getBlockState(pos.set(baseX + x, y, baseZ + z));
                if (st.isAir()) continue;
                for (Matcher m : use) if (m.test().test(st)) here.merge(m.id(), 1, Integer::sum);
            }
        }
        // N colunas de 256: cada bloco achado vale 256/N no chunk inteiro
        Map<Key, Integer> into = spot.far() ? j.far : j.counts;
        here.forEach((k, v) -> into.merge(k, v * (256 / columns), Integer::sum));
        j.sampled++;
    }

    private void finish(Job j, long tick) {
        Settlement s = sim.communities().settlement(j.settlement).orElse(null);
        if (s == null) return;
        Map<Key, Integer> animals = new HashMap<>();
        BlockPos c = DimensionKeys.blockPos(s.center());
        AABB area = new AABB(c).inflate(s.radius(), 32, s.radius());
        // Só criaturas já carregadas; animais dentro de cercados de jogadores (com nome) não contam.
        for (Animal a : j.level.getEntitiesOfClass(Animal.class, area, a -> !a.hasCustomName() && !a.isLeashed())) {
            animals.merge(ItemCatalogs.key(EntityType.getKey(a.getType())), 1, Integer::sum);
        }
        s.setSurvey(new Survey(tick, j.counts, animals, j.sampled, j.far));
        dev.aetherfall.lwe.core.LweServer.get().ifPresent(dev.aetherfall.lwe.core.LweServer::markDirty);
        LivingWorld.LOG.debug("Levantamento de {}: {} chunks, recursos {}, longe {}, animais {}", s.name(), j.sampled, j.counts, j.far, animals);
    }
}
