package dev.aetherfall.lwe.build;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Lê uma estrutura pelo gerenciador de estruturas do próprio jogo (que já aplica datapacks e
 * converte versões antigas) e devolve os blocos na ordem de obra.
 *
 * <p>O {@link StructureTemplate} não expõe a lista de blocos; por isso a estrutura é salva de novo em
 * NBT (já no formato atual) e lida daqui. Blocos de encaixe (jigsaw) viram o bloco final deles, como
 * na geração de vilas; o vazio de estrutura não é tocado.
 */
public final class BlueprintReader {
    private BlueprintReader() {}

    public static Optional<Blueprint> read(MinecraftServer server, ResourceLocation id) {
        Optional<StructureTemplate> t = server.getStructureManager().get(id);
        if (t.isEmpty()) return Optional.empty();
        CompoundTag tag = t.get().save(new CompoundTag());
        HolderLookup.RegistryLookup<Block> blocks = server.registryAccess().lookupOrThrow(Registries.BLOCK);
        return Optional.of(parse(tag, blocks));
    }

    static Blueprint parse(CompoundTag tag, HolderLookup.RegistryLookup<Block> lookup) {
        ListTag sizeTag = tag.getList("size", Tag.TAG_INT);
        Vec3i size = new Vec3i(sizeTag.getInt(0), sizeTag.getInt(1), sizeTag.getInt(2));
        ListTag paletteTag = tag.contains("palettes") ? tag.getList("palettes", Tag.TAG_LIST).getList(0)
                : tag.getList("palette", Tag.TAG_COMPOUND);
        List<BlockState> palette = new ArrayList<>();
        for (int i = 0; i < paletteTag.size(); i++) palette.add(NbtUtils.readBlockState(lookup, paletteTag.getCompound(i)));

        List<Blueprint.Block> solid = new ArrayList<>(), attached = new ArrayList<>();
        List<BlockPos> clear = new ArrayList<>();
        ListTag list = tag.getList("blocks", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag b = list.getCompound(i);
            ListTag p = b.getList("pos", Tag.TAG_INT);
            BlockPos pos = new BlockPos(p.getInt(0), p.getInt(1), p.getInt(2));
            BlockState state = palette.get(b.getInt("state"));
            CompoundTag nbt = b.contains("nbt") ? b.getCompound("nbt") : null;
            if (state.is(Blocks.JIGSAW)) {
                state = finalState(nbt, lookup);
                nbt = null;
            }
            if (state.is(Blocks.STRUCTURE_VOID)) continue;
            // Bloco de estrutura (marcador de dados do autor) nunca vai para o mundo: vira ar.
            if (state.is(Blocks.STRUCTURE_BLOCK)) state = Blocks.AIR.defaultBlockState();
            if (state.isAir()) {
                clear.add(pos);
                continue;
            }
            // Blocos que precisam de apoio entram depois dos blocos inteiros.
            boolean needsSupport = !state.isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO)
                    || !state.getFluidState().isEmpty();
            (needsSupport ? attached : solid).add(new Blueprint.Block(pos, state, nbt));
        }
        Comparator<Blueprint.Block> order = Comparator.<Blueprint.Block>comparingInt(b -> b.pos().getY())
                .thenComparingInt(b -> b.pos().getX()).thenComparingInt(b -> b.pos().getZ());
        solid.sort(order);
        attached.sort(order);
        List<Blueprint.Block> all = new ArrayList<>(solid);
        all.addAll(attached);
        clear.sort(Comparator.<BlockPos>comparingInt(BlockPos::getY).reversed());
        return new Blueprint(size, all, clear);
    }

    /**
     * A estrutura com blocos a mais (definidos no arquivo da construção). Cada um substitui o que houver
     * naquela posição. Estado inválido é ignorado com aviso no log.
     */
    public static Blueprint withExtras(Blueprint bp, List<dev.aetherfall.lwe.sim.build.BuildingDef.ExtraBlock> extras,
                                       HolderLookup.RegistryLookup<Block> lookup) {
        if (extras.isEmpty()) return bp;
        java.util.Map<BlockPos, Blueprint.Block> byPos = new java.util.LinkedHashMap<>();
        for (Blueprint.Block b : bp.blocks()) byPos.put(b.pos(), b);
        List<BlockPos> clear = new ArrayList<>(bp.clear());
        for (var e : extras) {
            BlockPos pos = new BlockPos(e.pos().get(0), e.pos().get(1), e.pos().get(2));
            try {
                BlockState st = BlockStateParser.parseForBlock(lookup, e.state(), false).blockState();
                byPos.put(pos, new Blueprint.Block(pos, st, null));
                clear.remove(pos);
            } catch (CommandSyntaxException ex) {
                dev.aetherfall.lwe.LivingWorld.LOG.warn("Living World: bloco extra inválido {} — {}", e.state(), ex.getMessage());
            }
        }
        List<Blueprint.Block> solid = new ArrayList<>(), attached = new ArrayList<>();
        for (Blueprint.Block b : byPos.values()) {
            boolean needsSupport = !b.state().isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO)
                    || !b.state().getFluidState().isEmpty();
            (needsSupport ? attached : solid).add(b);
        }
        Comparator<Blueprint.Block> order = Comparator.<Blueprint.Block>comparingInt(b -> b.pos().getY())
                .thenComparingInt(b -> b.pos().getX()).thenComparingInt(b -> b.pos().getZ());
        solid.sort(order);
        attached.sort(order);
        List<Blueprint.Block> all = new ArrayList<>(solid);
        all.addAll(attached);
        return new Blueprint(bp.size(), all, clear);
    }

    private static BlockState finalState(CompoundTag nbt, HolderLookup.RegistryLookup<Block> lookup) {
        if (nbt == null || !nbt.contains("final_state")) return Blocks.AIR.defaultBlockState();
        try {
            return BlockStateParser.parseForBlock(lookup, nbt.getString("final_state"), true).blockState();
        } catch (CommandSyntaxException e) {
            return Blocks.AIR.defaultBlockState();
        }
    }
}
