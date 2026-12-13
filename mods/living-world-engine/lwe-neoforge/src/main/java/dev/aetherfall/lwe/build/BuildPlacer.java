package dev.aetherfall.lwe.build;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweConfig;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Põe no mundo, bloco por bloco, o que a obra já fez no papel ({@link Building#done()}).
 *
 * <p>Regras:
 * <ul>
 *   <li>Só trabalha quando todos os chunks do lote já estão carregados; nunca carrega nada.</li>
 *   <li>No máximo {@code building.blocksPerSecond} blocos por segundo no servidor inteiro.</li>
 *   <li>Só troca blocos "naturais" (ar, mato, terra, areia, pedra, cascalho, neve). Nunca destrói o que
 *       um jogador construiu: se aparece um bloco assim no caminho, a obra para e diz o motivo.</li>
 *   <li>O lote é conferido antes do primeiro bloco: com árvore (tronco, folha ou galho do Dynamic
 *       Trees), água, lava, obra de jogador ou terreno inclinado demais, a obra muda de lote.</li>
 *   <li>Baús e barris vão vazios (o conteúdo de saque das estruturas vanilla não é copiado).</li>
 *   <li>Com um jogador dentro da área da obra, ela espera ele sair (ninguém fica preso em parede).</li>
 * </ul>
 */
public final class BuildPlacer {
    /** Diferença máxima de altura do terreno dentro do lote. */
    static final int MAX_SLOPE = 4;
    private static final TagKey<Block> DT_BRANCHES =
            TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("dynamictrees", "branches"));
    private static final TagKey<Block> DT_LEAVES =
            TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("dynamictrees", "leaves"));
    private static final TagKey<Block> DT_ROOTY_SOIL =
            TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("dynamictrees", "rooty_soil"));

    private final MinecraftServer server;
    private final WorldSim sim;
    private int cursor;
    /** Obras com o terreno já preparado (não precisa ir para o save: o plano é refeito a partir do mundo). */
    private final java.util.Set<java.util.UUID> terrainReady = new java.util.HashSet<>();

    public BuildPlacer(MinecraftServer server, WorldSim sim, BudgetScheduler scheduler) {
        this.server = server;
        this.sim = sim;
        scheduler.register("livingworld:build", 20, 7, this::pass);
    }

    private boolean pass(long tick, Budget budget) {
        if (!LweConfig.BUILDING_ENABLED.get()) return true;
        int quota = LweConfig.BLOCKS_PER_SECOND.get();
        List<Settlement> all = new ArrayList<>(sim.communities().settlements());
        for (int n = 0; n < all.size() && quota > 0; n++) {
            if (!budget.hasTime()) return false;
            Settlement s = all.get((cursor + n) % all.size());
            for (Building b : s.buildings()) {
                if (quota <= 0 || !budget.hasTime()) break;
                if (b.toPlace() <= 0) continue;
                quota -= work(s, b, quota, budget);
            }
        }
        if (!all.isEmpty()) cursor = (cursor + 1) % all.size();
        return true;
    }

    /** Avança uma obra; devolve quantos blocos colocou. */
    int work(Settlement s, Building b, int quota, Budget budget) {
        ServerLevel level = server.getLevel(DimensionKeys.levelKey(s.center().dimension()));
        if (level == null) return 0;
        Optional<Blueprint> bp = LweServer.get().flatMap(x -> x.blueprintBlocks(b.plan()));
        if (bp.isEmpty()) return 0;
        if (!loaded(level, b.x(), b.z(), b.sizeX(), b.sizeZ())) return 0;
        if (!b.sited()) {
            Site site = evaluate(level, bp.get(), b.x(), b.z(), b.rotation());
            if (!site.ok()) {
                boolean moved = sim.relocate(s, b,
                        (ox, oz, w, d, r) -> loaded(level, ox, oz, w, d) && evaluate(level, bp.get(), ox, oz, r).ok(), site.why());
                LivingWorld.LOG.info("Living World: obra {} em {} — lote ruim ({}), {}", b.plan(), s.name(), site.why(),
                        moved ? "mudou para " + b.x() + ", " + b.z() : "parada");
                return 0;
            }
            b.site(site.y());
            terrainReady.remove(b.id());
            LweServer.get().ifPresent(LweServer::markDirty);
        }
        if (playerInside(level, b, bp.get().size())) return 0;
        // Primeiro o terreno: aplainar, encher o vão embaixo do piso e fazer a rampa em volta.
        if (!terrainReady.contains(b.id())) {
            int done = Terrain.apply(level, Terrain.plan(level, bp.get(), b, Math.max(4, quota / 2)));
            if (done > 0) return done;
            terrainReady.add(b.id());
        }
        int placedNow = place(level, b, bp.get(), quota, budget);
        if (placedNow > 0) LweServer.get().ifPresent(LweServer::markDirty);
        return placedNow;
    }

    /** Põe até {@code quota} blocos que a obra já fez no papel. O lote precisa estar definido ({@link Building#sited()}). */
    static int place(ServerLevel level, Building b, Blueprint bp, int quota, Budget budget) {
        Placement pl = new Placement(bp.size(), b);
        int placedNow = 0;
        List<Blueprint.Block> blocks = bp.blocks();
        while (placedNow < quota && b.toPlace() > 0 && budget.hasTime()) {
            Blueprint.Block blk = blocks.get(b.placed());
            BlockPos at = pl.world(blk.pos());
            BlockState want = blk.state().rotate(pl.rotation);
            BlockState here = level.getBlockState(at);
            if (!here.is(want.getBlock())) {
                if (!natural(here)) {
                    b.block("bloco " + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(here.getBlock())
                            + " em " + at.toShortString() + " no caminho (não é natural; a obra não destrói construções)");
                    return placedNow;
                }
                level.setBlock(at, want, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
            b.markPlaced(1);
            placedNow++;
        }
        return placedNow;
    }

    // ------------------------------------------------------------------ posição e rotação

    /** Converte a posição da estrutura para o mundo, com a rotação e o canto do lote. */
    static final class Placement {
        final Rotation rotation;
        final int baseX, baseY, baseZ, minX, minZ;

        Placement(Vec3i size, Building b) {
            this(size, b.x(), b.y(), b.z(), b.rotation());
        }

        Placement(Vec3i size, int x, int y, int z, int rot) {
            rotation = Rotation.values()[rot & 3];
            BlockPos a = StructureTemplate.transform(BlockPos.ZERO, Mirror.NONE, rotation, BlockPos.ZERO);
            BlockPos c = StructureTemplate.transform(new BlockPos(size.getX() - 1, 0, size.getZ() - 1), Mirror.NONE, rotation, BlockPos.ZERO);
            minX = Math.min(a.getX(), c.getX());
            minZ = Math.min(a.getZ(), c.getZ());
            baseX = x;
            baseY = y;
            baseZ = z;
        }

        BlockPos world(BlockPos local) {
            BlockPos r = StructureTemplate.transform(local, Mirror.NONE, rotation, BlockPos.ZERO);
            return new BlockPos(baseX + r.getX() - minX, baseY + r.getY(), baseZ + r.getZ() - minZ);
        }
    }

    // ------------------------------------------------------------------ terreno

    record Site(boolean ok, int y, String why) {
        static Site bad(String why) { return new Site(false, Building.UNSITED, why); }
    }

    /**
     * Confere o lote: altura do piso (a camada de baixo da estrutura fica no nível do chão, como nas
     * vilas do jogo), inclinação, e se tudo o que a estrutura ocupa é natural, sem árvores nem água.
     */
    static Site evaluate(ServerLevel level, Blueprint bp, int ox, int oz, int rot) {
        Vec3i size = bp.size();
        boolean turned = (rot & 1) == 1;
        int w = turned ? size.getZ() : size.getX(), d = turned ? size.getX() : size.getZ();
        int[] heights = new int[w * d];
        int i = 0;
        for (int dx = 0; dx < w; dx++) for (int dz = 0; dz < d; dz++) {
            LevelChunk c = level.getChunkSource().getChunkNow((ox + dx) >> 4, (oz + dz) >> 4);
            if (c == null) return Site.bad("chunk não carregado");
            heights[i++] = surface(c, ox + dx, oz + dz);
        }
        int[] sorted = heights.clone();
        Arrays.sort(sorted);
        if (sorted[sorted.length - 1] - sorted[0] > MAX_SLOPE) return Site.bad("terreno inclinado demais");
        int ground = sorted[sorted.length / 2]; // primeiro bloco livre acima do chão (mediana)
        int y0 = ground - 1;
        for (int dx = 0; dx < w; dx++) for (int dz = 0; dz < d; dz++) {
            LevelChunk c = level.getChunkSource().getChunkNow((ox + dx) >> 4, (oz + dz) >> 4);
            if (!grounded(c, ox + dx, oz + dz, y0)) return Site.bad("buraco ou caverna embaixo do lote");
        }
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -1; dx <= w; dx++) for (int dz = -1; dz <= d; dz++) {
            boolean margin = dx < 0 || dz < 0 || dx == w || dz == d;
            LevelChunk c = level.getChunkSource().getChunkNow((ox + dx) >> 4, (oz + dz) >> 4);
            if (c == null) return Site.bad("chunk não carregado");
            for (int y = y0 - 1; y < y0 + size.getY() + (margin ? 0 : 3); y++) {
                BlockState st = c.getBlockState(p.set(ox + dx, y, oz + dz));
                if (tree(st)) return Site.bad("árvore no lote (" + name(st) + ")");
                if (margin) continue;
                if (!st.getFluidState().isEmpty()) return Site.bad("água ou lava no lote");
                // embaixo do piso a obra não troca nada (só completa vão com terra) e acima do telhado só
                // se olha copa de árvore: nesses dois lugares basta não ser árvore nem água
                if (y >= y0 && y < y0 + size.getY() && !natural(st)) return Site.bad("construção no lote (" + name(st) + " em " + p.toShortString() + ")");
            }
        }
        return new Site(true, y0, "");
    }

    /**
     * Primeiro bloco livre acima do chão de verdade: parte do mapa de altura do jogo e desce por ar,
     * mato, neve fina e barreiras (o mapa de altura para em qualquer bloco que impeça passagem).
     */
    static int surface(LevelChunk c, int x, int z) {
        int top = c.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, top - 1, z);
        int floor = Math.max(c.getMinBuildHeight(), top - 64);
        while (p.getY() > floor) {
            BlockState st = c.getBlockState(p);
            if (!(st.isAir() || st.is(Blocks.BARRIER) || (st.canBeReplaced() && st.getFluidState().isEmpty()))) break;
            p.move(0, -1, 0);
        }
        return p.getY() + 1;
    }

    /** Há chão firme a até {@link Terrain#MAX_FILL} blocos embaixo do piso nesta coluna. */
    static boolean grounded(LevelChunk c, int x, int z, int y0) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = y0; y >= y0 - Terrain.MAX_FILL; y--) if (!Terrain.open(c.getBlockState(p.set(x, y, z)))) return true;
        return false;
    }

    /** Prepara todo o terreno de uma vez (testes e comando de administrador); no jogo é aos poucos, em {@link #work}. */
    static void prepare(ServerLevel level, Blueprint bp, Building b) {
        for (int pass = 0; pass < 8; pass++) {
            if (Terrain.apply(level, Terrain.plan(level, bp, b, Integer.MAX_VALUE)) == 0) return;
        }
    }

    static String name(BlockState st) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).toString();
    }

    /** Ar, mato, terra, areia, pedra, cascalho, argila, neve: o que a obra pode trocar sem apagar trabalho de ninguém. */
    public static boolean natural(BlockState st) {
        if (st.isAir()) return true;
        if (!st.getFluidState().isEmpty()) return false;
        if (tree(st)) return false;
        if (st.canBeReplaced()) return true; // grama baixa, flores, neve fina
        return st.is(BlockTags.DIRT) || st.is(BlockTags.SAND) || st.is(BlockTags.BASE_STONE_OVERWORLD)
                || st.is(Blocks.GRAVEL) || st.is(Blocks.CLAY) || st.is(Blocks.SNOW_BLOCK) || st.is(BlockTags.TERRACOTTA)
                || st.is(BlockTags.SMALL_FLOWERS) || st.is(Blocks.SWEET_BERRY_BUSH) || st.is(Blocks.SUGAR_CANE)
                || st.is(BlockTags.CORAL_PLANTS) || st.is(Blocks.MOSS_BLOCK) || st.is(Blocks.MOSS_CARPET);
    }

    /** Tronco, folha, ou partes de árvore do Dynamic Trees: a obra nunca derruba árvore. */
    static boolean tree(BlockState st) {
        return st.is(BlockTags.LOGS) || st.is(BlockTags.LEAVES) || st.is(DT_BRANCHES) || st.is(DT_LEAVES) || st.is(DT_ROOTY_SOIL);
    }

    static boolean loaded(ServerLevel level, int ox, int oz, int w, int d) {
        for (int cx = (ox - 1) >> 4; cx <= (ox + w) >> 4; cx++)
            for (int cz = (oz - 1) >> 4; cz <= (oz + d) >> 4; cz++)
                if (level.getChunkSource().getChunkNow(cx, cz) == null) return false;
        return true;
    }

    private static boolean playerInside(ServerLevel level, Building b, Vec3i size) {
        AABB box = new AABB(b.x(), b.y(), b.z(), b.x() + b.sizeX(), b.y() + size.getY() + 1, b.z() + b.sizeZ());
        return !level.getEntitiesOfClass(Player.class, box, p -> !p.isSpectator()).isEmpty();
    }
}
