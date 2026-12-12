package dev.aetherfall.lwe.build;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Lê uma estrutura do jogo (gerenciador de estruturas) e monta a planta na ordem da obra. */
public final class BlueprintReader {
    private BlueprintReader() {}

    public static Optional<Blueprint> read(MinecraftServer server, ResourceLocation id) {
        var template = server.getStructureManager().get(id);
        if (template.isEmpty()) return Optional.empty();
        CompoundTag nbt = template.get().save(new CompoundTag());
        ListTag size = nbt.getList("size", Tag.TAG_INT);
        if (size.size() < 3) return Optional.empty();
        ListTag paletteTag = nbt.contains("palette") ? nbt.getList("palette", Tag.TAG_COMPOUND)
                : nbt.getList("palettes", Tag.TAG_LIST).isEmpty() ? new ListTag() : (ListTag) nbt.getList("palettes", Tag.TAG_LIST).get(0);
        List<BlockState> palette = new ArrayList<>();
        for (Tag t : paletteTag) palette.add(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), (CompoundTag) t));
        List<Blueprint.Entry> solid = new ArrayList<>(), attached = new ArrayList<>();
        List<BlockPos> air = new ArrayList<>();
        for (Tag t : nbt.getList("blocks", Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) t;
            int idx = b.getInt("state");
            if (idx < 0 || idx >= palette.size()) continue;
            ListTag p = b.getList("pos", Tag.TAG_INT);
            BlockPos pos = new BlockPos(p.getInt(0), p.getInt(1), p.getInt(2));
            BlockState st = palette.get(idx);
            if (st.is(Blocks.STRUCTURE_VOID)) continue;
            if (st.is(Blocks.JIGSAW)) st = finalState(b);
            if (st.isAir()) { air.add(pos); continue; }
            (needsSupport(st) ? attached : solid).add(new Blueprint.Entry(pos, st));
        }
        Comparator<Blueprint.Entry> order = Comparator.comparingInt((Blueprint.Entry e) -> e.pos().getY())
                .thenComparingInt(e -> e.pos().getX()).thenComparingInt(e -> e.pos().getZ());
        solid.sort(order);
        attached.sort(order);
        List<Blueprint.Entry> all = new ArrayList<>(solid);
        all.addAll(attached);
        return Optional.of(new Blueprint(size.getInt(0), size.getInt(1), size.getInt(2), all, air));
    }

    /** Bloco de encaixe vira o bloco final dele (quase sempre ar ou um caminho). */
    private static BlockState finalState(CompoundTag block) {
        String fin = block.getCompound("nbt").getString("final_state");
        if (fin.isEmpty()) return Blocks.AIR.defaultBlockState();
        try {
            return net.minecraft.commands.arguments.blocks.BlockStateParser
                    .parseForBlock(BuiltInRegistries.BLOCK.asLookup(), fin, false).blockState();
        } catch (Exception e) {
            return Blocks.AIR.defaultBlockState();
        }
    }

    /** Blocos que precisam de outro embaixo ou do lado (vão depois dos inteiros). */
    static boolean needsSupport(BlockState st) {
        var b = st.getBlock();
        return b instanceof net.minecraft.world.level.block.DoorBlock || b instanceof net.minecraft.world.level.block.BedBlock
                || b instanceof net.minecraft.world.level.block.TorchBlock || b instanceof net.minecraft.world.level.block.LanternBlock
                || b instanceof net.minecraft.world.level.block.LadderBlock || b instanceof net.minecraft.world.level.block.CarpetBlock
                || b instanceof net.minecraft.world.level.block.FlowerPotBlock || b instanceof net.minecraft.world.level.block.BushBlock
                || b instanceof net.minecraft.world.level.block.TrapDoorBlock || b instanceof net.minecraft.world.level.block.ButtonBlock
                || b instanceof net.minecraft.world.level.block.PressurePlateBlock || b instanceof net.minecraft.world.level.block.BaseRailBlock
                || b instanceof net.minecraft.world.level.block.LeverBlock || b instanceof net.minecraft.world.level.block.BellBlock
                || !st.getFluidState().isEmpty() || !st.isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO)
                && !(b instanceof net.minecraft.world.level.block.SlabBlock) && !(b instanceof net.minecraft.world.level.block.StairBlock)
                && !(b instanceof net.minecraft.world.level.block.FenceBlock) && !(b instanceof net.minecraft.world.level.block.WallBlock)
                && !(b instanceof net.minecraft.world.level.block.FenceGateBlock) && !(b instanceof net.minecraft.world.level.block.IronBarsBlock)
                && !(b instanceof net.minecraft.world.level.block.ChestBlock) && !(b instanceof net.minecraft.world.level.block.FarmBlock);
    }
}
