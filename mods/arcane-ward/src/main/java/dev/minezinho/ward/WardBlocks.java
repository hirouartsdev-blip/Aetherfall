package dev.minezinho.ward;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.*;

public final class WardBlocks {
    private static final DeferredRegister.Blocks BLOCKS=DeferredRegister.createBlocks(WardMod.MOD_ID);
    private static final DeferredRegister.Items ITEMS=DeferredRegister.createItems(WardMod.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES=DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE,WardMod.MOD_ID);
    public static final DeferredBlock<WardTotemBlock> TOTEM=BLOCKS.register("totem",()->new WardTotemBlock(BlockBehaviour.Properties.of().strength(6,1200).sound(SoundType.DEEPSLATE).noOcclusion().lightLevel(s->s.getValue(WardTotemBlock.POWERED)?12:0)));
    public static final DeferredItem<BlockItem> TOTEM_ITEM=ITEMS.register("totem",()->new BlockItem(TOTEM.get(),new Item.Properties().stacksTo(1).rarity(Rarity.RARE)));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<WardTotemBlockEntity>> TOTEM_ENTITY=ENTITIES.register("totem",()->BlockEntityType.Builder.of(WardTotemBlockEntity::new,TOTEM.get()).build(null));
    public static BlockPos resolveBase(Level level,BlockPos p) {
        var state=level.getBlockState(p);
        return state.is(TOTEM.get()) ? p.below(state.getValue(WardTotemBlock.PART)) : p;
    }
    public static Vec3 crystalPosition(BlockPos base) { return Vec3.atBottomCenterOf(base).add(0,1.0,0); }
    public static void register(IEventBus bus) {
        BLOCKS.register(bus); ITEMS.register(bus); ENTITIES.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent e)->{ if(e.getTabKey()==CreativeModeTabs.FUNCTIONAL_BLOCKS) e.accept(TOTEM_ITEM); });
    }
    private WardBlocks() {}
}
