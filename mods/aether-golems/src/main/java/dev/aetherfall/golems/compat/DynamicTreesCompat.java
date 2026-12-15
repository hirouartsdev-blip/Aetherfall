package dev.aetherfall.golems.compat;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

/**
 * Complemento opcional para o Dynamic Trees: sem ele instalado, nada aqui faz efeito.
 * Com ele, o golem da natureza ganha galhos de várias grossuras (finos na copa, grossos e retorcidos nas mãos e pés)
 * e o golem consegue arrancar as árvores do Dynamic Trees para usar como clava.
 */
public final class DynamicTreesCompat {

    public static final String MODID = "dynamictrees";
    private static final TagKey<Block> BRANCHES = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(MODID, "branches"));
    private static final TagKey<Block> ROOTY_SOIL = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(MODID, "rooty_soil"));
    private static final TagKey<Block> DT_LEAVES = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(MODID, "leaves"));

    private static Boolean loaded;

    private DynamicTreesCompat() {}

    public static boolean loaded() {
        if (loaded == null) loaded = ModList.get() != null && ModList.get().isLoaded(MODID);
        return loaded;
    }

    public static boolean isBranch(BlockState s) {
        return loaded() && s.is(BRANCHES);
    }

    public static boolean isRootySoil(BlockState s) {
        return loaded() && s.is(ROOTY_SOIL);
    }

    /** Galho do Dynamic Trees da madeira {@code wood} com a grossura pedida (1 = graveto, 8 = bloco inteiro). */
    public static @Nullable BlockState branch(String wood, int radius) {
        if (!loaded()) return null;
        Block b = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath(MODID, wood + "_branch")).orElse(null);
        if (b == null) b = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath(MODID, "oak_branch")).orElse(null);
        if (b == null || b == Blocks.AIR) return null;
        BlockState s = b.defaultBlockState();
        Property<?> p = b.getStateDefinition().getProperty("radius");
        if (p instanceof IntegerProperty ip) {
            int best = ip.getPossibleValues().stream().min((x, y) -> Integer.compare(Math.abs(x - radius), Math.abs(y - radius))).orElse(radius);
            s = s.setValue(ip, best);
        }
        return s;
    }

    /**
     * Fora da árvore viva, as folhas do Dynamic Trees secariam: viram as folhas normais da mesma madeira
     * (que não secam). Outros blocos passam direto.
     */
    public static BlockState stableLeaves(BlockState s) {
        if (!loaded() || !s.is(DT_LEAVES)) return s;
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(s.getBlock());
        Block v = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.withDefaultNamespace(id.getPath())).orElse(Blocks.OAK_LEAVES);
        BlockState out = v.defaultBlockState();
        return out.hasProperty(LeavesBlock.PERSISTENT) ? out.setValue(LeavesBlock.PERSISTENT, true) : out;
    }

    /** O solo com raiz embaixo da árvore volta a ser o solo normal quando a árvore é arrancada. */
    public static BlockState plainSoil(BlockState s) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(s.getBlock());
        String path = id.getPath().startsWith("rooty_") ? id.getPath().substring(6) : "dirt";
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.withDefaultNamespace(path)).orElse(Blocks.DIRT).defaultBlockState();
    }
}
