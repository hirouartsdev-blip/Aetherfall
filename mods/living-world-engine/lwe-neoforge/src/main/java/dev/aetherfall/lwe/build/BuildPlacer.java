package dev.aetherfall.lwe.build;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweConfig;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.gather.Trees;
import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Põe no mundo, bloco por bloco, o que a obra já fez no papel.
 *
 * <ul>
 *   <li>Só com os chunks do lote carregados; nunca carrega chunk.</li>
 *   <li>Limite global de {@code [building] blocksPerSecond}, dentro do orçamento da simulação.</li>
 *   <li>Antes do primeiro bloco, o lote é conferido: piso na mediana do chão, inclinação máxima de
 *       {@link #MAX_SLOPE}, sem árvore, sem água/lava, sem nada que não seja natural. Lote ruim: a obra
 *       muda de lote ou fica parada com o motivo.</li>
 *   <li>Só troca blocos naturais; bloco de jogador no caminho para a obra sem destruir nada.</li>
 *   <li>Jogador dentro da área: espera ele sair. Baús vão vazios.</li>
 * </ul>
 */
public final class BuildPlacer {
    public static final int MAX_SLOPE = 4;
    public static final int MAX_FILL = 6;
    static final TagKey<Block> DT_BRANCHES = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("dynamictrees", "branches"));
    static final TagKey<Block> DT_LEAVES = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("dynamictrees", "leaves"));
    static final TagKey<Block> DT_ROOTY = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("dynamictrees", "rooty_soil"));

    private final MinecraftServer server;
    private final WorldSim sim;
    private int cursor;

    public BuildPlacer(MinecraftServer server, WorldSim sim, BudgetScheduler scheduler) {
        this.server = server;
        this.sim = sim;
        scheduler.register("livingworld:build", 20, 7, this::pass);
    }

    /** Bloco que a obra pode trocar (ar, mato, terra, areia, pedra, cascalho, argila, neve). */
    public static boolean natural(BlockState s) {
        return s.isAir() || s.is(BlockTags.REPLACEABLE) || s.is(BlockTags.DIRT) || s.is(BlockTags.SAND)
                || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY) || s.is(Blocks.SNOW)
                || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.FARMLAND) || s.is(Blocks.DIRT_PATH)
                || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SMALL_FLOWERS);
    }

    private boolean pass(long tick, Budget budget) {
        if (!LweConfig.BUILDING_ENABLED.get()) return true;
        int allowance = LweConfig.BLOCKS_PER_SECOND.get();
        List<Settlement> all = new ArrayList<>(sim.communities().settlements());
        for (int n = 0; n < all.size() && allowance > 0; n++) {
            if (!budget.hasTime()) return false;
            Settlement s = all.get((cursor + n) % all.size());
            for (Building b : s.buildings()) {
                if (allowance <= 0) break;
                if (b.placed() >= b.done()) continue;
                allowance -= work(s, b, allowance);
            }
        }
        if (!all.isEmpty()) cursor = (cursor + 1) % all.size();
        return true;
    }

    /** Põe até {@code max} blocos desta obra; devolve quantos pôs. */
    int work(Settlement s, Building b, int max) {
        ServerLevel level = server.getLevel(DimensionKeys.levelKey(s.center().dimension()));
        Blueprint bp = LweServer.get().flatMap(x -> x.blueprintBlocks(b.plan())).orElse(null);
        if (level == null || bp == null) return 0;
        if (!loaded(level, b.x(), b.z(), b.sizeX(), b.sizeZ())) return 0;
        if (!b.sited()) {
            Lot lot = survey(level, b.x(), b.z(), b.sizeX(), b.sizeZ());
            if (!lot.ok()) {
                boolean moved = sim.relocate(s, b, (x, z, w, d, r) -> loaded(level, x, z, w, d) && survey(level, x, z, w, d).ok(), lot.why());
                LweServer.get().ifPresent(LweServer::markDirty);
                if (moved) LivingWorld.LOG.debug("Living World: obra {} de {} mudou de lote ({})", b.plan(), s.name(), lot.why());
                return 0;
            }
            b.site(lot.floor());
            b.block("");
            prepare(level, b, bp);
        }
        AABB area = new AABB(b.x(), b.y() - 1, b.z(), b.x() + b.sizeX(), b.y() + bp.sizeY() + 1, b.z() + b.sizeZ());
        if (!level.getEntitiesOfClass(net.minecraft.world.entity.player.Player.class, area).isEmpty()) {
            b.block("esperando o jogador sair da área da obra");
            return 0;
        }
        int target = Math.min(b.done(), bp.blocks().size());
        int put = 0;
        while (b.placed() < target && put < max) {
            Blueprint.Entry e = bp.blocks().get(b.placed());
            BlockPos at = world(b, bp, e.pos());
            BlockState want = e.state().rotate(level, at, rotation(b));
            BlockState have = level.getBlockState(at);
            if (have != want && !natural(have) && !have.is(want.getBlock())) {
                b.block("bloco que não é natural em " + at.toShortString() + " (" + have.getBlock().getName().getString() + ")");
                return put;
            }
            level.setBlock(at, want, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            b.markPlaced(b.placed() + 1);
            put++;
        }
        if (put > 0) {
            b.block("");
            LweServer.get().ifPresent(LweServer::markDirty);
        }
        if (b.placed() >= bp.blocks().size() && b.done() >= b.steps()) b.markPlaced(b.steps());
        return put;
    }

    /** Limpa o mato de dentro e completa com terra o vão embaixo do piso (até {@link #MAX_FILL} blocos). */
    private void prepare(ServerLevel level, Building b, Blueprint bp) {
        for (BlockPos rel : bp.air()) {
            BlockPos at = world(b, bp, rel);
            BlockState s = level.getBlockState(at);
            if (!s.isAir() && (s.is(BlockTags.REPLACEABLE) || s.is(BlockTags.FLOWERS) || s.is(Blocks.SNOW)))
                level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        for (int dx = 0; dx < b.sizeX(); dx++)
            for (int dz = 0; dz < b.sizeZ(); dz++)
                for (int dy = 1; dy <= MAX_FILL; dy++) {
                    BlockPos at = new BlockPos(b.x() + dx, b.y() - dy, b.z() + dz);
                    BlockState s = level.getBlockState(at);
                    if (!(s.isAir() || s.is(BlockTags.REPLACEABLE) || !s.getFluidState().isEmpty() && s.is(Blocks.WATER))) break;
                    level.setBlock(at, Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
    }

    record Lot(boolean ok, int floor, String why) {
        static Lot bad(String why) { return new Lot(false, 0, why); }
    }

    /** Confere o terreno do lote (canto x/z, tamanho já girado). */
    static Lot survey(ServerLevel level, int x, int z, int w, int d) {
        int[] heights = new int[w * d];
        int i = 0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -1; dx <= w; dx++)
            for (int dz = -1; dz <= d; dz++) {
                boolean border = dx < 0 || dz < 0 || dx == w || dz == d;
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x + dx, z + dz) - 1;
                for (int y = top; y > top - 48; y--) {
                    BlockState s = level.getBlockState(p.set(x + dx, y, z + dz));
                    if (Trees.isWood(s) || s.is(BlockTags.LEAVES) || s.is(DT_LEAVES) || s.is(DT_BRANCHES) || s.is(DT_ROOTY))
                        return Lot.bad("árvore no lote");
                    if (!s.getFluidState().isEmpty() && !border) return Lot.bad("água ou lava no lote");
                    if (s.isAir() || s.is(BlockTags.REPLACEABLE) || s.is(BlockTags.FLOWERS) || s.is(Blocks.SNOW)) continue;
                    if (!natural(s) && !border) return Lot.bad("construção no lote (" + s.getBlock().getName().getString() + ")");
                    if (!border) heights[i++] = y;
                    break;
                }
            }
        if (i == 0) return Lot.bad("sem chão no lote");
        int[] hs = Arrays.copyOf(heights, i);
        Arrays.sort(hs);
        if (hs[hs.length - 1] - hs[0] > MAX_SLOPE) return Lot.bad("terreno inclinado demais no lote");
        return new Lot(true, hs[hs.length / 2], "");
    }

    static boolean loaded(ServerLevel level, int x, int z, int w, int d) {
        for (int cx = x >> 4; cx <= (x + w) >> 4; cx++)
            for (int cz = z >> 4; cz <= (z + d) >> 4; cz++)
                if (level.getChunkSource().getChunkNow(cx, cz) == null) return false;
        return true;
    }

    static Rotation rotation(Building b) {
        return switch (b.rotation()) {
            case 1 -> Rotation.CLOCKWISE_90;
            case 2 -> Rotation.CLOCKWISE_180;
            case 3 -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    /** Posição no mundo de um bloco da planta, com o giro da obra (o lote começa no canto x/z). */
    static BlockPos world(Building b, Blueprint bp, BlockPos rel) {
        int sx = bp.sizeX(), sz = bp.sizeZ();
        int rx, rz;
        switch (b.rotation()) {
            case 1 -> { rx = sz - 1 - rel.getZ(); rz = rel.getX(); }
            case 2 -> { rx = sx - 1 - rel.getX(); rz = sz - 1 - rel.getZ(); }
            case 3 -> { rx = rel.getZ(); rz = sx - 1 - rel.getX(); }
            default -> { rx = rel.getX(); rz = rel.getZ(); }
        }
        return new BlockPos(b.x() + rx, b.y() + rel.getY(), b.z() + rz);
    }
}
