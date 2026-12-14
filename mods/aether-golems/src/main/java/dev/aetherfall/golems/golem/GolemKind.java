package dev.aetherfall.golems.golem;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * Tipos de golem. Todos usam o mesmo corpo, esqueleto e cérebro; o tipo decide de onde vêm os blocos,
 * como eles são acabados ao encaixar e o que nasce em cima dele.
 */
public enum GolemKind {
    /** Golem de pedra (e do que mais tiver em volta): arranca do terreno o bloco sólido mais perto. */
    STONE(new Vector3f(1.0f, 0.85f, 0.3f)),
    /**
     * Golem da natureza: não arranca nada. Brota do chão como uma árvore crescendo, de madeira criada pela magia
     * (a madeira do bioma), com folhas só no alto da cabeça e dos ombros. É temporário e, ao acabar, vira folhas.
     */
    NATURE(new Vector3f(0.45f, 1.0f, 0.35f));

    public final Vector3f eyeColor;

    GolemKind(Vector3f eyeColor) { this.eyeColor = eyeColor; }

    public static GolemKind byName(String name) {
        try { return valueOf(name); } catch (IllegalArgumentException e) { return STONE; }
    }

    /** Os blocos brotam do chão (criados pela magia) em vez de serem arrancados do terreno. */
    public boolean grows() { return this == NATURE; }

    /** Ao desmontar, os blocos somem (viram folhas e partículas) em vez de voltarem ao mundo. */
    public boolean vanishes() { return this == NATURE; }

    /** O que a magia faz com o bloco assim que ele é arrancado (golem de pedra). */
    public BlockState refine(BlockState s) {
        return BlockFinish.refineSoil(s);
    }

    /** Acabamento quando o bloco encaixa no corpo. */
    public BlockState finish(BlockState s, GolemBlueprint.Part part, BlockPos voxel) {
        if (this == NATURE) return s; // a madeira já nasce no formato certo
        return BlockFinish.finish(s, part, voxel);
    }

    // ------------------------------------------------------------------ golem da natureza

    /** Madeira do bioma onde o golem nasce. */
    public static String woodFor(Holder<Biome> biome) {
        if (biome.is(Biomes.CHERRY_GROVE)) return "cherry";
        if (biome.is(Biomes.MANGROVE_SWAMP)) return "mangrove";
        if (biome.is(Biomes.DARK_FOREST)) return "dark_oak";
        if (biome.is(Biomes.BIRCH_FOREST) || biome.is(Biomes.OLD_GROWTH_BIRCH_FOREST)) return "birch";
        if (biome.is(BiomeTags.IS_JUNGLE)) return "jungle";
        if (biome.is(BiomeTags.IS_SAVANNA)) return "acacia";
        if (biome.is(BiomeTags.IS_TAIGA) || biome.is(Biomes.SNOWY_PLAINS) || biome.is(Biomes.GROVE)
                || biome.is(Biomes.SNOWY_SLOPES) || biome.is(Biomes.WINDSWEPT_FOREST)) return "spruce";
        return "oak";
    }

    private static Block block(String path, Block fallback) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.withDefaultNamespace(path)).orElse(fallback);
    }

    /**
     * Bloco que brota para um voxel do corpo: toras correndo ao longo dos membros, casca (madeira) nas mãos e pés,
     * um pouco de musgo, e folhas só no alto da cabeça e das ombreiras.
     */
    public static BlockState growMaterial(String wood, GolemBlueprint.Part part, BlockPos v, RandomSource rnd) {
        Block log = block(wood + "_log", Blocks.OAK_LOG);
        Block bark = block(wood + "_wood", Blocks.OAK_WOOD);
        Block leaves = block(wood + "_leaves", Blocks.OAK_LEAVES);
        boolean top = !part.contains(v.above());
        boolean crownZone = (part == GolemBlueprint.Part.HEAD && v.getY() == 6)
                || (part.name().startsWith("UPPER_ARM") && v.getY() == 5);
        if (crownZone && top) {
            Block l = rnd.nextFloat() < 0.3f ? Blocks.FLOWERING_AZALEA_LEAVES : leaves;
            BlockState s = l.defaultBlockState();
            return s.hasProperty(LeavesBlock.PERSISTENT) ? s.setValue(LeavesBlock.PERSISTENT, true) : s;
        }
        boolean hand = part.name().startsWith("FOREARM") && v.getY() <= -6;
        boolean foot = part.name().startsWith("SHIN") && v.getY() == -10;
        if (hand || foot) {
            // com o Dynamic Trees: mãos e pés com galhos grossos e retorcidos no meio da casca
            if (rnd.nextFloat() < 0.35f) {
                BlockState b = dev.aetherfall.golems.compat.DynamicTreesCompat.branch(wood, 5 + rnd.nextInt(3));
                if (b != null) return b;
            }
            return bark.defaultBlockState();
        }
        if (rnd.nextFloat() < 0.06f) return Blocks.MOSS_BLOCK.defaultBlockState();
        BlockState s = log.defaultBlockState();
        return s.hasProperty(RotatedPillarBlock.AXIS) ? s.setValue(RotatedPillarBlock.AXIS, woodAxis(part, v)) : s;
    }

    private static Direction.Axis woodAxis(GolemBlueprint.Part part, BlockPos v) {
        return switch (part) {
            case TORSO -> v.getY() >= 2 ? Direction.Axis.X : Direction.Axis.Y; // trapézio deitado, peito em pé
            case UPPER_ARM_LEFT, UPPER_ARM_RIGHT -> v.getY() >= 3 ? Direction.Axis.X : Direction.Axis.Y; // ombreira deitada
            case HEAD -> v.getY() == 6 ? Direction.Axis.X : Direction.Axis.Y;
            default -> Direction.Axis.Y;
        };
    }

    /** Ordem em que as partes brotam: de baixo para cima, como uma árvore crescendo. */
    public static int growRank(GolemBlueprint.Part p) {
        return switch (p) {
            case SHIN_LEFT, SHIN_RIGHT -> 0;
            case THIGH_LEFT, THIGH_RIGHT -> 1;
            case TORSO -> 2;
            case UPPER_ARM_LEFT, UPPER_ARM_RIGHT -> 3;
            case FOREARM_LEFT, FOREARM_RIGHT -> 4;
            case HEAD -> 5;
        };
    }

    /**
     * O que nasce em cima de um bloco do topo do corpo (null = nada). Só para o golem da natureza:
     * copa de folhas de azaleia na cabeça e nos ombros, musgo e flores no resto.
     */
    public @Nullable BlockState growth(GolemBlueprint.Part part, BlockPos voxel, BlockState below, String wood, RandomSource rnd) {
        if (this != NATURE) return null;
        boolean crown = part == GolemBlueprint.Part.HEAD || (part.name().startsWith("UPPER_ARM") && voxel.getY() == 5);
        // com o Dynamic Trees: gravetos finos saindo da copa e dos ombros
        if (crown && rnd.nextFloat() < 0.3f) {
            BlockState twig = dev.aetherfall.golems.compat.DynamicTreesCompat.branch(wood, 1 + rnd.nextInt(3));
            if (twig != null) return twig;
        }
        if (crown) {
            return (rnd.nextFloat() < 0.35f ? Blocks.FLOWERING_AZALEA_LEAVES : Blocks.AZALEA_LEAVES)
                    .defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        }
        float r = rnd.nextFloat();
        if (below.is(Blocks.MOSS_BLOCK)) {
            if (r < 0.3f) return Blocks.SHORT_GRASS.defaultBlockState();
            if (r < 0.45f) return Blocks.POPPY.defaultBlockState();
            if (r < 0.6f) return Blocks.DANDELION.defaultBlockState();
            return Blocks.MOSS_CARPET.defaultBlockState();
        }
        if (below.is(BlockTags.LOGS) && r < 0.06f) {
            BlockState twig = dev.aetherfall.golems.compat.DynamicTreesCompat.branch(wood, 1 + rnd.nextInt(2));
            if (twig != null) return twig;
        }
        if (below.is(BlockTags.LOGS) && r < 0.3f) return Blocks.MOSS_CARPET.defaultBlockState();
        return null;
    }
}
