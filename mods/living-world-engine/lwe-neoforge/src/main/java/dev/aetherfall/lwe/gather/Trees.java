package dev.aetherfall.lwe.gather;

import dev.aetherfall.lwe.build.BuildPlacer;
import dev.aetherfall.lwe.compat.DynamicTreesCompat;
import dev.aetherfall.lwe.life.ItemCatalogs;
import dev.aetherfall.lwe.sim.id.Key;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Árvores naturais: como reconhecer, derrubar e replantar.
 *
 * <p>Árvore vanilla: troncos ligados a partir de um tronco plantado em terra, com folhas que o jogo
 * gerou (folha colocada por jogador fica marcada como persistente; qualquer uma dessas recusa a árvore).
 * Árvore do Dynamic Trees: galhos ligados a partir do galho em cima do solo de raiz.
 *
 * <p>Derrubar não solta itens: a madeira já entrou no estoque da aldeia pela coleta. Na hora, a muda da
 * mesma espécie é plantada no lugar (regra do dono do pack: nada de desmatar).
 */
public final class Trees {
    static final TagKey<Block> DT_BRANCHES = tag("dynamictrees", "branches");
    static final TagKey<Block> DT_LEAVES = tag("dynamictrees", "leaves");
    static final TagKey<Block> DT_ROOTY_SOIL = tag("dynamictrees", "rooty_soil");
    static final TagKey<Block> DT_SAPLINGS = tag("dynamictrees", "saplings");
    /** Tamanho máximo de árvore que se derruba (blocos de madeira): maior que isso não é árvore comum. */
    static final int MAX_WOOD = 320;
    /** Raio em volta da base em que um bloco construído (de jogador ou da aldeia) protege a árvore. */
    static final int PROTECT_RADIUS = 5;

    private Trees() {}

    private static TagKey<Block> tag(String ns, String path) {
        return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(ns, path));
    }

    public enum Kind { VANILLA, DYNAMIC }

    /**
     * Uma árvore pronta para derrubar.
     *
     * @param base     onde a muda vai ser plantada (o primeiro bloco de madeira, acima do solo)
     * @param log      tronco que ela dá (para abater da dívida de troncos)
     * @param wood     blocos de madeira (troncos ou galhos)
     * @param leaves   folhas da copa
     * @param sapling  muda a plantar em cada posição de {@code plantAt}
     * @param plantAt  posições das mudas (uma; quatro para tronco 2×2)
     */
    public record Tree(Kind kind, BlockPos base, Key log, List<BlockPos> wood, List<BlockPos> leaves,
                       BlockState sapling, List<BlockPos> plantAt) {}

    public static boolean isWood(BlockState st) {
        return st.is(BlockTags.LOGS) || st.is(DT_BRANCHES);
    }

    public static boolean isSapling(BlockState st) {
        return st.is(BlockTags.SAPLINGS) || st.is(DT_SAPLINGS) || st.is(Blocks.MANGROVE_PROPAGULE);
    }

    /** Solo onde árvore nasce (terra, solo de raiz do Dynamic Trees, areia, lama). */
    public static boolean isSoil(BlockState below) {
        return below.is(BlockTags.DIRT) || below.is(DT_ROOTY_SOIL) || below.is(BlockTags.SAND) || below.is(Blocks.MUD);
    }

    /** Desce de um bloco de madeira até a base da árvore (madeira apoiada em solo). */
    public static Optional<BlockPos> baseBelow(ServerLevel level, BlockPos wood) {
        BlockPos.MutableBlockPos p = wood.mutable();
        for (int i = 0; i < 48; i++) {
            BlockState below = level.getBlockState(p.below());
            if (isWood(below)) { p.move(Direction.DOWN); continue; }
            if (isSoil(below)) return Optional.of(p.immutable());
            return Optional.empty();
        }
        return Optional.empty();
    }

    /** Reconhece a árvore com base em {@code base}; vazio se não for árvore natural ou se estiver perto de construção. */
    public static Optional<Tree> at(ServerLevel level, BlockPos base) {
        BlockState st = level.getBlockState(base);
        if (st.is(DT_BRANCHES)) return dynamic(level, base, st);
        if (st.is(BlockTags.LOGS)) return vanilla(level, base, st);
        return Optional.empty();
    }

    private static Optional<Tree> vanilla(ServerLevel level, BlockPos base, BlockState trunk) {
        Set<BlockPos> wood = new HashSet<>();
        Deque<BlockPos> open = new ArrayDeque<>(List.of(base));
        wood.add(base);
        Set<BlockPos> leaves = new HashSet<>();
        boolean natural = false;
        while (!open.isEmpty()) {
            BlockPos p = open.poll();
            for (int dx = -1; dx <= 1; dx++) for (int dy = 0; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dy == 0 && dz == 0) continue;
                BlockPos q = p.offset(dx, dy, dz);
                if (wood.contains(q) || leaves.contains(q)) continue;
                // Conferir ANTES de ler: ler um bloco de chunk descarregado o carrega (e até gera) na hora. Era isso
                // que travava o servidor por segundos na rodada do pack (2026-12-15), quebrando a regra 16.
                if (!loaded(level, q)) return Optional.empty();
                BlockState s = level.getBlockState(q);
                if (s.is(BlockTags.LOGS)) {
                    wood.add(q);
                    if (wood.size() > MAX_WOOD) return Optional.empty();
                    open.add(q);
                } else if (s.is(BlockTags.LEAVES)) {
                    // Folha posta por jogador nunca some sozinha: é obra de alguém, não floresta.
                    if (s.hasProperty(LeavesBlock.PERSISTENT) && s.getValue(LeavesBlock.PERSISTENT)) return Optional.empty();
                    natural = true;
                }
            }
        }
        if (!natural || builtNearby(level, base)) return Optional.empty();
        // Copa: folhas não persistentes a até 4 blocos da madeira (as que sumiriam sozinhas sem tronco).
        for (BlockPos w : wood) {
            for (BlockPos q : BlockPos.betweenClosed(w.offset(-4, -1, -4), w.offset(4, 4, 4))) {
                if (leaves.contains(q) || !loaded(level, q)) continue;
                BlockState s = level.getBlockState(q);
                if (s.is(BlockTags.LEAVES) && s.hasProperty(LeavesBlock.PERSISTENT) && !s.getValue(LeavesBlock.PERSISTENT)
                        && s.hasProperty(LeavesBlock.DISTANCE)) leaves.add(q.immutable());
            }
        }
        net.minecraft.world.item.Item log = trunk.getBlock().asItem();
        Key logKey = ItemCatalogs.key(BuiltInRegistries.ITEM.getKey(log));
        Optional<BlockState> sapling = vanillaSapling(trunk);
        if (sapling.isEmpty()) return Optional.empty(); // sem muda conhecida não se corta (não teria como replantar)
        List<BlockPos> plant = new ArrayList<>(List.of(base));
        // Tronco 2×2 (carvalho-escuro, abeto gigante): quatro mudas, senão não cresce de novo.
        for (int[] o : new int[][] {{1, 0}, {0, 1}, {1, 1}, {-1, 0}, {0, -1}, {-1, -1}, {1, -1}, {-1, 1}}) {
            BlockPos q = base.offset(o[0], 0, o[1]);
            if (wood.contains(q) && !plant.contains(q) && plant.size() < 4) plant.add(q);
        }
        return Optional.of(new Tree(Kind.VANILLA, base, logKey, List.copyOf(wood), List.copyOf(leaves), sapling.get(), plant));
    }

    private static Optional<Tree> dynamic(ServerLevel level, BlockPos base, BlockState branch) {
        if (!level.getBlockState(base.below()).is(DT_ROOTY_SOIL)) return Optional.empty();
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(branch.getBlock());
        Optional<ResourceLocation> log = DynamicTreesCompat.logOf(id);
        Optional<ResourceLocation> sap = DynamicTreesCompat.saplingOf(id);
        if (log.isEmpty() || sap.isEmpty()) return Optional.empty();
        Set<BlockPos> wood = new HashSet<>();
        Deque<BlockPos> open = new ArrayDeque<>(List.of(base));
        wood.add(base);
        int minX = base.getX(), maxX = minX, minY = base.getY(), maxY = minY, minZ = base.getZ(), maxZ = minZ;
        while (!open.isEmpty()) {
            BlockPos p = open.poll();
            for (Direction d : Direction.values()) {
                BlockPos q = p.relative(d);
                if (wood.contains(q) || q.getY() < base.getY()) continue;
                if (!loaded(level, q)) return Optional.empty(); // antes de ler (ver vanilla)
                if (!level.getBlockState(q).is(DT_BRANCHES)) continue;
                wood.add(q);
                if (wood.size() > MAX_WOOD) return Optional.empty();
                open.add(q);
                minX = Math.min(minX, q.getX()); maxX = Math.max(maxX, q.getX());
                minY = Math.min(minY, q.getY()); maxY = Math.max(maxY, q.getY());
                minZ = Math.min(minZ, q.getZ()); maxZ = Math.max(maxZ, q.getZ());
            }
        }
        if (builtNearby(level, base)) return Optional.empty();
        List<BlockPos> leaves = new ArrayList<>();
        for (BlockPos q : BlockPos.betweenClosed(minX - 3, minY, minZ - 3, maxX + 3, maxY + 3, maxZ + 3)) {
            if (!loaded(level, q)) continue;
            if (level.getBlockState(q).is(DT_LEAVES) && near(q, wood, 3)) leaves.add(q.immutable());
        }
        Key logKey = ItemCatalogs.key(log.get());
        BlockState sapling = BuiltInRegistries.BLOCK.get(sap.get()).defaultBlockState();
        return Optional.of(new Tree(Kind.DYNAMIC, base, logKey, List.copyOf(wood), leaves, sapling, List.of(base)));
    }

    /**
     * Derruba (sem soltar itens) e replanta. Devolve quantos blocos de madeira saíram.
     * Usa atualização sem vizinhos, para o Dynamic Trees não "derrubar" a árvore de novo nem soltar itens.
     */
    public static int fellAndReplant(ServerLevel level, Tree t) {
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        for (BlockPos p : t.leaves()) level.setBlock(p, Blocks.AIR.defaultBlockState(), flags);
        for (BlockPos p : t.wood()) level.setBlock(p, Blocks.AIR.defaultBlockState(), flags);
        if (t.kind() == Kind.DYNAMIC) {
            BlockPos soil = t.base().below();
            level.setBlock(soil, plainSoil(level.getBlockState(soil)), flags);
        }
        for (BlockPos p : t.plantAt()) {
            if (t.sapling().canSurvive(level, p)) level.setBlock(p, t.sapling(), Block.UPDATE_ALL);
        }
        return t.wood().size();
    }

    /** Solo de raiz do Dynamic Trees volta a ser o solo comum ({@code rooty_dirt} → terra). */
    static BlockState plainSoil(BlockState rooty) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(rooty.getBlock());
        if (id.getPath().startsWith("rooty_")) {
            ResourceLocation plain = ResourceLocation.withDefaultNamespace(id.getPath().substring("rooty_".length()));
            if (BuiltInRegistries.BLOCK.containsKey(plain)) return BuiltInRegistries.BLOCK.get(plain).defaultBlockState();
        }
        return Blocks.DIRT.defaultBlockState();
    }

    static Optional<BlockState> vanillaSapling(BlockState log) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(log.getBlock());
        String p = id.getPath();
        if (p.startsWith("stripped_")) return Optional.empty();
        String base = p.replaceAll("_(log|wood|stem|hyphae)$", "");
        for (String guess : new String[] {base + "_sapling", base + "_propagule"}) {
            ResourceLocation s = ResourceLocation.fromNamespaceAndPath(id.getNamespace(), guess);
            if (BuiltInRegistries.BLOCK.containsKey(s)) return Optional.of(BuiltInRegistries.BLOCK.get(s).defaultBlockState());
        }
        return Optional.empty();
    }

    /** Bloco construído perto da base: a árvore faz parte de um quintal, jardim ou da própria aldeia. */
    static boolean builtNearby(ServerLevel level, BlockPos base) {
        for (BlockPos q : BlockPos.betweenClosed(base.offset(-PROTECT_RADIUS, -1, -PROTECT_RADIUS), base.offset(PROTECT_RADIUS, 4, PROTECT_RADIUS))) {
            if (!loaded(level, q)) return true;
            BlockState s = level.getBlockState(q);
            if (BuildPlacer.natural(s) || isWood(s) || s.is(BlockTags.LEAVES) || s.is(DT_LEAVES) || s.is(DT_ROOTY_SOIL)
                    || isSapling(s) || !s.getFluidState().isEmpty() || s.is(BlockTags.REPLACEABLE_BY_TREES)
                    || s.is(BlockTags.FLOWERS) || s.is(Blocks.BEE_NEST) || s.is(Blocks.MUD) || s.is(Blocks.MUDDY_MANGROVE_ROOTS)
                    || s.is(Blocks.MANGROVE_ROOTS) || s.is(Blocks.COCOA) || s.is(Blocks.VINE) || s.is(BlockTags.CAVE_VINES)
                    || s.is(Blocks.SNOW) || s.is(Blocks.ICE) || s.is(Blocks.PODZOL) || s.is(Blocks.MOSS_BLOCK)
                    || s.is(Blocks.BARRIER)) continue; // barreira: bloco de administrador, não é obra de ninguém
            return true;
        }
        return false;
    }

    static boolean loaded(ServerLevel level, BlockPos p) {
        return level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) != null;
    }

    private static boolean near(BlockPos q, Set<BlockPos> wood, int r) {
        for (int dx = -r; dx <= r; dx++) for (int dy = -r; dy <= r; dy++) for (int dz = -r; dz <= r; dz++)
            if (wood.contains(q.offset(dx, dy, dz))) return true;
        return false;
    }
}
