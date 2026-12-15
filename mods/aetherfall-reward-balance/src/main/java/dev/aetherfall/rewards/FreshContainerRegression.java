package dev.aetherfall.rewards;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootTable;
import noobanidus.mods.lootr.common.api.LootrAPI;
import noobanidus.mods.lootr.common.api.data.ILootrInfoProvider;
import noobanidus.mods.lootr.common.block.entity.BlockEntityTicker;
import noobanidus.mods.lootr.common.chunk.LoadedChunks;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** Explicit test hook for a running test server; never registered or run during normal play. */
public final class FreshContainerRegression {
    private static final class NativeChest extends SimpleContainer implements RandomizableContainer {
        private final Level level;
        private ResourceKey<LootTable> table=BuiltInLootTables.EMPTY;
        private long seed=82217;
        private int depth,maximumDepth,nativeFills,pendingReads;
        private boolean throwDuringRead;
        private NativeChest other;
        NativeChest(Level level){super(27);this.level=level;}
        public Level getLevel(){return level;}
        public BlockPos getBlockPos(){return BlockPos.ZERO;}
        public ResourceKey<LootTable> getLootTable(){return table;}
        public void setLootTable(ResourceKey<LootTable> value){if(value==null&&table!=null)nativeFills++;table=value;}
        public long getLootTableSeed(){return seed;}
        public void setLootTableSeed(long value){seed=value;}
        @Override public ItemStack getItem(int slot){
            if(table!=null)pendingReads++;
            unpackLootTable(null);
            if(throwDuringRead)throw new IllegalStateException("snapshot fixture failure");
            if(other!=null){var target=other;other=null;target.unpackLootTable(null);}
            return super.getItem(slot);
        }
        @Override public void unpackLootTable(Player player){
            depth++;maximumDepth=Math.max(depth,maximumDepth);
            if(depth>20)throw new AssertionError("Native getItem -> unpackLootTable recursed before filling");
            try{RandomizableContainer.super.unpackLootTable(player);}finally{depth--;}
        }
    }
    public static void run(MinecraftServer server)throws Exception{
        if(!Boolean.getBoolean("aetherfall.rewards.testMode"))throw new IllegalStateException("Regression requires the dedicated test harness");
        int checks=0;var chest=new NativeChest(server.overworld());chest.setItem(2,new ItemStack(Items.APPLE,3));
        chest.unpackLootTable(null);
        check(chest.nativeFills==1&&chest.maximumDepth==2&&chest.pendingReads>=3,"Actual transformed wrapper snapshots pending slots and fills exactly once");checks++;
        check(chest.getLootTable()==null&&chest.getLootTableSeed()==82217,"Native table clearing and original seed preserved");checks++;
        check(chest.getItem(0).isEmpty()&&chest.getItem(2).getCount()==3,"Empty native table and occupied slots preserved");checks++;
        chest.unpackLootTable(null);check(chest.nativeFills==1,"Opening filled chest does not reroll");checks++;
        check(!FillAccounting.inspecting(chest),"Snapshot guard released after success");checks++;
        var failed=new NativeChest(server.overworld());failed.throwDuringRead=true;
        try{FillAccounting.emptySlots(failed);throw new AssertionError("Fixture did not fail");}catch(IllegalStateException expected){checks++;}
        check(!FillAccounting.inspecting(failed)&&failed.nativeFills==0,"Guard released on failure without generating loot");checks++;
        failed.throwDuringRead=false;failed.unpackLootTable(null);check(failed.nativeFills==1,"Read failure cannot permanently suppress native filling");checks++;
        var outer=new NativeChest(server.overworld());var unrelated=new NativeChest(server.overworld());outer.other=unrelated;outer.unpackLootTable(null);
        check(outer.nativeFills==1&&unrelated.nativeFills==1,"Identity guard allows another container to fill in the same thread");checks++;
        var personal=new SimpleContainer(3);personal.setItem(1,new ItemStack(Items.APPLE,2));
        var empty=FillAccounting.emptySlots(personal);check(empty[0]&&!empty[1]&&empty[2],"Personal SimpleContainer retains occupied-slot accounting");checks++;
        var level=server.overworld();var engine=AetherfallRewards.engine(server);
        var rejectMagic=new RewardEngine(RouteAcceptance.probability(engine.policy(),0),engine.ledger(),new Random(41));
        var mixed=new NativeChest(level);mixed.table=LootrAcceptance.MIXED;
        mixed.setItem(26,RouteAcceptance.item("irons_spellbooks:scroll",3));
        AetherfallRewards.withTestEngine(server,rejectMagic,()->mixed.unpackLootTable(null));
        check(mixed.nativeFills==1&&mixed.getLootTable()==null,"True native mixed fill still completes exactly once");checks++;
        check(LootrAcceptance.count(LootrAcceptance.snapshot(mixed),"irons_spellbooks:arcane_essence")==12&&LootrAcceptance.count(LootrAcceptance.snapshot(mixed),"irons_spellbooks:cinder_essence")==7,"Native mixed fill preserves both protected essence stacks");checks++;
        check(mixed.getItem(26).getCount()==3&&LootrAcceptance.count(LootrAcceptance.snapshot(mixed),"artifacts:aqua_dashers")==0,"Native generated magic is filtered while existing magical slot survives");checks++;

        // A real vanilla block is essential: Lootr's cancelling injection ignores SimpleContainer.
        // Ensure the surrounding chunks satisfy Lootr's exact conversion readiness predicate.
        for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++){
            level.setChunkForced(x,z,true);LoadedChunks.onChunkLoad(level,level.getChunk(x,z));
        }
        var position=new BlockPos(0,100,0);level.setBlockAndUpdate(position,Blocks.CHEST.defaultBlockState());
        var pending=(ChestBlockEntity)level.getBlockEntity(position);pending.setLootTable(LootrAcceptance.MIXED,82217);
        check(BlockEntityTicker.isValidEntityFull(pending),"Actual vanilla chest reaches Lootr's cancelling conversion path");checks++;
        int regionsBefore=engine.ledger().regions().size();
        AetherfallRewards.withTestEngine(server,rejectMagic,()->{
            pending.unpackLootTable(null);
            for(int i=0;i<16;i++)check(pending.getItem(0).isEmpty(),"Cancelled unpack returns without generating native contents");
        });checks++;
        check(pending.getLootTable()==LootrAcceptance.MIXED&&pending.getLootTableSeed()==82217,"Cancelled native fill retains original table and seed for Lootr");checks++;
        check(!FillAccounting.inspecting(pending)&&engine.ledger().regions().size()==regionsBefore,"Cancelled path releases snapshot guard and does not create budget regions");checks++;
        BlockEntityTicker.onServerTick(server);BlockEntityTicker.onServerTick(server);
        check(level.getBlockEntity(position) instanceof ILootrInfoProvider,"Lootr conversion still completes after cancellation");checks++;
        var provider=(ILootrInfoProvider)level.getBlockEntity(position);
        check(provider.getInfoLootTable()==LootrAcceptance.MIXED&&provider.getInfoLootSeed()==82217,"Conversion retains table and seed");checks++;
        var alice=LootrAcceptance.player(server,UUID.randomUUID(),"FreshRegressionA");var bob=LootrAcceptance.player(server,UUID.randomUUID(),"FreshRegressionB");
        AetherfallRewards.withTestEngine(server,rejectMagic,()->{
            var a=LootrAPI.getInventory(provider,alice);var b=LootrAPI.getInventory(provider,bob);
            check(a!=null&&b!=null&&a!=b,"Converted chest creates distinct real personal inventories");
            for(var inventory:java.util.List.of(a,b)){
                var items=LootrAcceptance.snapshot(inventory);
                check(LootrAcceptance.count(items,"artifacts:aqua_dashers")==0,"Fresh personal generated magic is still filtered");
                check(LootrAcceptance.count(items,"irons_spellbooks:arcane_essence")==12&&LootrAcceptance.count(items,"irons_spellbooks:cinder_essence")==7,"Fresh personal inventories preserve protected essence quantities");
                check(LootrAcceptance.count(items,"minecraft:bread")==9,"Fresh personal common food quantity survives filtering");
            }
            var before=LootrAcceptance.encoded(a,level);
            check(a==LootrAPI.getInventory(provider,alice)&&before.equals(LootrAcceptance.encoded(a,level)),"Reopening uses identical personal inventory without refiltering");
        });checks+=8;
        RuntimeValidation.checks+=checks+16;
        RuntimeValidation.write("fresh-container-regression",Map.of("status","PASS","checks",checks+16,"coverage",java.util.List.of("transformed native wrapper","snapshot reentry and cleanup","real Lootr cancellation with retained table","conversion after cancellation","native and personal filtering","protected essences","personal inventory identity and reopening")));
        AetherfallRewards.LOG.info("[FRESH_CONTAINER_REGRESSION] PASS {} checks: native fill and snapshot cleanup; real Lootr cancellation, deferred conversion, personal inventories, filtering and protected essences",checks+16);
    }
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
}
