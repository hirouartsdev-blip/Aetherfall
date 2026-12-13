package dev.aetherfall.lwe.build;

import dev.aetherfall.lwe.life.ItemCatalogs;
import dev.aetherfall.lwe.sim.build.BuildingDef;
import dev.aetherfall.lwe.sim.build.BuildingPlan;
import dev.aetherfall.lwe.sim.id.Key;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Transforma os blocos de uma estrutura em lista de materiais, estações, camas e armazenamento. */
public final class BlueprintAnalyzer {
    private BlueprintAnalyzer() {}

    /** Blocos que são estações de trabalho (o id do bloco é a estação). */
    public static final Set<Key> STATION_BLOCKS = Set.of(
            mc("crafting_table"), mc("furnace"), mc("smoker"), mc("blast_furnace"), mc("campfire"), mc("stonecutter"),
            mc("anvil"), mc("smithing_table"), mc("loom"), mc("cartography_table"), mc("fletching_table"),
            mc("brewing_stand"), mc("grindstone"), mc("composter"), mc("lectern"),
            new Key("farmersdelight", "cooking_pot"), new Key("farmersdelight", "cutting_board"));

    /** Blocos que não se carregam como item: viram o item de que são feitos. */
    static final Map<Block, Item> SUBSTITUTES = Map.of(
            Blocks.GRASS_BLOCK, Items.DIRT, Blocks.DIRT_PATH, Items.DIRT, Blocks.FARMLAND, Items.DIRT,
            Blocks.MYCELIUM, Items.DIRT, Blocks.PODZOL, Items.DIRT);

    static Key mc(String path) { return new Key("minecraft", path); }

    public static BuildingPlan analyze(BuildingDef def, Blueprint bp) {
        Map<Key, Integer> materials = new HashMap<>();
        Set<Key> stations = new HashSet<>();
        int beds = 0, storage = 0, steps = 0, livable = 0;
        for (Blueprint.Block b : bp.blocks()) {
            BlockState st = b.state();
            steps++;
            if (BlueprintReader.group(st) < 2) livable = steps; // os enfeites vêm depois (ordem da obra)
            Key blockId = ItemCatalogs.key(BuiltInRegistries.BLOCK.getKey(st.getBlock()));
            if (STATION_BLOCKS.contains(blockId)) stations.add(blockId);
            if (st.getBlock() instanceof ChestBlock || st.getBlock() instanceof BarrelBlock) storage += 27;
            if (st.hasProperty(BlockStateProperties.BED_PART)) {
                if (st.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD) continue;
                beds++;
            }
            itemFor(st).ifPresent(item -> materials.merge(item, amountFor(st), Integer::sum));
        }
        return new BuildingPlan(def, bp.size().getX(), bp.size().getY(), bp.size().getZ(), steps, materials, stations,
                beds, storage, Set.of(), livable);
    }

    /** O item que se gasta para pôr este bloco (vazio = o bloco vem de graça, como água, ou é a outra metade). */
    public static Optional<Key> itemFor(BlockState st) {
        Block block = st.getBlock();
        if (block instanceof LiquidBlock) return Optional.empty();            // água e lava: a obra não cobra
        // Plantação da planta (trigo, cenoura, batata, beterraba): a obra só prepara o canteiro; a muda sai da
        // própria lavoura da vila, que já desconta a semente quando planta (ver Farm). Sem isso a obra travava
        // esperando 38 sementes de trigo numa vila que planta cenoura.
        if (block instanceof net.minecraft.world.level.block.CropBlock) return Optional.empty();
        if (st.hasProperty(BlockStateProperties.BED_PART) && st.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD)
            return Optional.empty();
        if (st.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                && st.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) return Optional.empty();
        Item item = SUBSTITUTES.getOrDefault(block, block.asItem());
        if (item == Items.AIR) return Optional.of(new Key("block", BuiltInRegistries.BLOCK.getKey(block).toString().replace(':', '/')));
        return Optional.of(ItemCatalogs.key(BuiltInRegistries.ITEM.getKey(item)));
    }

    static int amountFor(BlockState st) {
        if (st.getBlock() instanceof SlabBlock && st.getValue(SlabBlock.TYPE) == SlabType.DOUBLE) return 2;
        return 1;
    }
}
