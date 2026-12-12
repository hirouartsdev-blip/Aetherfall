package dev.aetherfall.lwe.build;

import dev.aetherfall.lwe.life.ItemCatalogs;
import dev.aetherfall.lwe.sim.build.BuildingDef;
import dev.aetherfall.lwe.sim.build.BuildingPlan;
import dev.aetherfall.lwe.sim.id.Key;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** Transforma a planta em lista de materiais (itens), camas, estações de trabalho e armazenamento. */
public final class BlueprintAnalyzer {
    /** Blocos que viram estação de trabalho na aldeia. */
    static final Set<String> STATIONS = Set.of("crafting_table", "furnace", "smoker", "blast_furnace", "stonecutter",
            "campfire", "smithing_table", "loom", "cartography_table", "fletching_table", "grindstone", "brewing_stand",
            "cauldron", "composter", "lectern", "barrel", "anvil", "cooking_pot");

    private BlueprintAnalyzer() {}

    public static BuildingPlan analyze(BuildingDef def, Blueprint bp) {
        Map<Key, Integer> materials = new LinkedHashMap<>();
        Set<Key> stations = new LinkedHashSet<>();
        int beds = 0, storage = 0;
        for (Blueprint.Entry e : bp.blocks()) {
            BlockState st = e.state();
            Block b = st.getBlock();
            Key blockKey = ItemCatalogs.key(BuiltInRegistries.BLOCK.getKey(b));
            if (STATIONS.contains(blockKey.path()) && !blockKey.path().equals("barrel")) stations.add(blockKey);
            if (b instanceof BedBlock) {
                if (st.getValue(BedBlock.PART) == BedPart.HEAD) continue;
                beds++;
            }
            if (b instanceof DoorBlock && st.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER) continue;
            if (st.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && st.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER)
                continue;
            if (b == Blocks.CHEST || b == Blocks.TRAPPED_CHEST || b == Blocks.BARREL) storage += 27;
            Item item = itemFor(st);
            if (item == Items.AIR) continue;
            int n = b instanceof SlabBlock && st.getValue(SlabBlock.TYPE) == SlabType.DOUBLE ? 2 : 1;
            materials.merge(ItemCatalogs.key(BuiltInRegistries.ITEM.getKey(item)), n, Integer::sum);
        }
        return new BuildingPlan(def, bp.sizeX(), bp.sizeY(), bp.sizeZ(), Math.max(1, bp.blocks().size()), materials,
                stations, beds, storage, Set.of());
    }

    /** Item que se gasta para pôr este bloco (terra arada e caminho são terra; líquidos e fogo não custam nada). */
    static Item itemFor(BlockState st) {
        Block b = st.getBlock();
        if (!st.getFluidState().isEmpty() && b == st.getFluidState().createLegacyBlock().getBlock()) return Items.AIR;
        if (b == Blocks.FARMLAND || b == Blocks.DIRT_PATH || b == Blocks.GRASS_BLOCK) return Items.DIRT;
        if (b == Blocks.FIRE || b == Blocks.SOUL_FIRE || b == Blocks.BARRIER || b == Blocks.LIGHT) return Items.AIR;
        return b.asItem();
    }
}
