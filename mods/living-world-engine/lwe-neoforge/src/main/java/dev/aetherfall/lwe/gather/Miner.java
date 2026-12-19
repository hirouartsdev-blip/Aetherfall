package dev.aetherfall.lwe.gather;

import dev.aetherfall.lwe.build.BuildPlacer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.economy.GatherDef;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.work.Expedition;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Mineração com corpo: perto de um jogador, os trabalhadores de um grupo de mineração quebram blocos
 * de verdade em volta do lugar escolhido (encosta, paredão, entrada de caverna).
 *
 * <p>Só blocos naturais: rocha do subsolo ({@code #minecraft:base_stone_overworld}) e os minérios
 * dos coletáveis minerados. Um bloco só é escolhido se estiver exposto (com ar ao lado) e se tudo em
 * volta dele também for natural, para nunca furar a parede de uma construção. Nada dentro de um
 * assentamento, e só em chunks já carregados. O bloco some sem soltar item: o que ele dá vai para a
 * carga do grupo, que entrega no estoque da vila na volta.
 */
public final class Miner {
    /** Até onde do ponto de mineração os trabalhadores procuram blocos. */
    static final int AREA = 6;
    static final int BELOW = 4, ABOVE = 3;
    /** Tempo de picareta por bloco (ticks). */
    public static final long MINE_TICKS = 50;

    private record Matcher(Key id, Predicate<BlockState> test, boolean ore) {}

    private static List<Matcher> matchers = List.of();

    private Miner() {}

    /** Compila os coletáveis minerados (chamado quando os dados são recarregados). */
    public static void setGatherables(List<GatherDef> defs) {
        List<Matcher> out = new ArrayList<>();
        for (GatherDef g : defs) {
            if (!g.mined()) continue;
            if (g.blocks().isEmpty()) {
                out.add(new Matcher(g.id(), st -> st.is(BlockTags.BASE_STONE_OVERWORLD), false));
                continue;
            }
            List<Predicate<BlockState>> parts = new ArrayList<>();
            for (String b : g.blocks()) {
                if (b.startsWith("#")) {
                    TagKey<Block> tag = TagKey.create(Registries.BLOCK, ResourceLocation.parse(b.substring(1)));
                    parts.add(st -> st.is(tag));
                } else {
                    ResourceLocation id = ResourceLocation.parse(b);
                    net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(id).ifPresent(block -> parts.add(st -> st.is(block)));
                }
            }
            if (!parts.isEmpty()) out.add(new Matcher(g.id(), st -> parts.stream().anyMatch(p -> p.test(st)), true));
        }
        // Minério primeiro: um minério de pedra conta como minério, não como rocha.
        out.sort((a, b) -> Boolean.compare(b.ore(), a.ore()));
        matchers = List.copyOf(out);
    }

    /** Qual coletável minerado este bloco é (pedra, carvão, ferro...), se for um. */
    public static Optional<Key> kind(BlockState st) {
        for (Matcher m : matchers) if (m.test().test(st)) return Optional.of(m.id());
        return Optional.empty();
    }

    public static boolean isOre(BlockState st) {
        for (Matcher m : matchers) if (m.test().test(st)) return m.ore();
        return false;
    }

    /** Blocos que podem estar em volta de um bloco minerado sem que ele seja parte de uma construção. */
    static boolean naturalAround(BlockState st) {
        return BuildPlacer.natural(st) || kind(st).isPresent() || !st.getFluidState().isEmpty()
                || st.is(BlockTags.LOGS) || st.is(BlockTags.LEAVES);
    }

    /** O melhor bloco para minerar perto de {@code site}: minério primeiro, depois o mais perto. */
    public static Optional<BlockPos> pick(ServerLevel level, WorldSim sim, BlockPos site, BlockPos from) {
        return pick(level, sim, site, from, st -> true);
    }

    /** Como o outro, só com blocos que a ferramenta do grupo consegue tirar ({@code canMine}). */
    public static Optional<BlockPos> pick(ServerLevel level, WorldSim sim, BlockPos site, BlockPos from,
                                          java.util.function.Predicate<BlockState> canMine) {
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -AREA; dx <= AREA; dx++) for (int dz = -AREA; dz <= AREA; dz++) {
            int x = site.getX() + dx, z = site.getZ() + dz;
            if (!level.hasChunk(x >> 4, z >> 4)) continue; // nunca carregar chunk
            if (insideSettlement(sim, level, x, z)) continue;
            for (int dy = -BELOW; dy <= ABOVE; dy++) {
                p.set(x, site.getY() + dy, z);
                BlockState st = level.getBlockState(p);
                Optional<Key> k = kind(st);
                if (k.isEmpty() || !canMine.test(st) || !minable(level, p)) continue;
                double score = p.distSqr(from) - (isOre(st) ? 400 : 0);
                if (score < bestScore) { bestScore = score; best = p.immutable(); }
            }
        }
        return Optional.ofNullable(best);
    }

    /** Exposto (ar ao lado) e só com coisas naturais em volta. */
    static boolean minable(ServerLevel level, BlockPos pos) {
        boolean exposed = false;
        for (Direction d : Direction.values()) {
            BlockPos n = pos.relative(d);
            if (!level.hasChunk(n.getX() >> 4, n.getZ() >> 4)) return false;
            BlockState st = level.getBlockState(n);
            if (!naturalAround(st)) return false;
            if (st.isAir() && d != Direction.DOWN) exposed = true;
        }
        return exposed;
    }

    static boolean insideSettlement(WorldSim sim, ServerLevel level, int x, int z) {
        var dim = DimensionKeys.dimension(level);
        for (Settlement s : sim.communities().settlements()) {
            if (!s.center().dimension().equals(dim)) continue;
            double dx = s.center().x() - x, dz = s.center().z() - z;
            if (dx * dx + dz * dz <= (double) s.radius() * s.radius()) return true;
        }
        return false;
    }

    /** O corpo terminou de cavar {@code pos}: o bloco some e vai para a carga do grupo. */
    public static boolean mineBy(CivilianBody body, WorldSim sim, Expedition e, BlockPos pos) {
        ServerLevel level = (ServerLevel) body.level();
        body.clearMineTarget();
        if (!level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) return false;
        BlockState st = level.getBlockState(pos);
        Optional<Key> k = kind(st);
        if (k.isEmpty() || !minable(level, pos)) return false;
        level.destroyBlock(pos, false, body);
        sim.mining().addHaul(e, k.get(), 1);
        return true;
    }
}
