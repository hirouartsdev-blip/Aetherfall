package dev.aetherfall.lwe.block;

import dev.aetherfall.lwe.LivingWorld;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Blocos e itens próprios do mod. */
public final class LweBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(LivingWorld.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(LivingWorld.MOD_ID);

    public static final DeferredBlock<CannonBlock> CANNON = BLOCKS.register("cannon",
            () -> new CannonBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.5f, 6f)
                    .sound(SoundType.METAL).noOcclusion().requiresCorrectToolForDrops()));
    public static final DeferredItem<BlockItem> CANNON_ITEM = ITEMS.registerSimpleBlockItem(CANNON);
    /** Munição do canhão (bala de ferro). */
    public static final DeferredItem<Item> CANNONBALL = ITEMS.registerSimpleItem("cannonball", new Item.Properties().stacksTo(16));

    private LweBlocks() {}

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
    }
}
