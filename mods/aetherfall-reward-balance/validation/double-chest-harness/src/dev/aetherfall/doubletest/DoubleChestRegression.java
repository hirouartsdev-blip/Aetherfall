package dev.aetherfall.doubletest;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import dev.aetherfall.rewards.AetherfallRewards;
import dev.aetherfall.rewards.FillAccounting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.storage.loot.LootTable;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import noobanidus.mods.lootr.common.api.LootrAPI;
import noobanidus.mods.lootr.common.api.data.ILootrInfoProvider;
import noobanidus.mods.lootr.common.api.data.inventory.ILootrInventory;
import noobanidus.mods.lootr.common.block.entity.BlockEntityTicker;
import noobanidus.mods.lootr.common.chunk.LoadedChunks;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Disposable validation add-on. The tested production JAR is never rebuilt or edited. */
@Mod("aetherfall_double_regression")
public final class DoubleChestRegression {
    private static final Logger LOG=LogUtils.getLogger();
    private static final ResourceKey<LootTable> MIXED=ResourceKey.create(Registries.LOOT_TABLE,ResourceLocation.parse("reward_validation:mixed"));
    private static final Path OUTPUT=Path.of("../validation/double-chest-regression.json");
    private static int checks;
    private static int suppressedPackets;
    private static final Map<String,Object> RESULTS=new LinkedHashMap<>();

    public DoubleChestRegression(){
        if(!Boolean.getBoolean("aetherfall.rewards.testMode"))throw new IllegalStateException("Disposable test mode required for double-chest harness");
        NeoForge.EVENT_BUS.addListener(DoubleChestRegression::started);
    }
    private static void started(ServerStartedEvent event){event.getServer().execute(()->run(event.getServer()));}
    private static void run(MinecraftServer server){
        try{
            var level=server.overworld();
            check(AetherfallRewards.engine(server)!=null,"Exact candidate engine initialized");
            check(server.reloadableRegistries().getLootTable(MIXED)!=LootTable.EMPTY,"Mixed protected-essence fixture is loaded");
            RESULTS.put("candidateCodeSource",AetherfallRewards.class.getProtectionDomain().getCodeSource().getLocation().toString());
            RESULTS.put("candidateFillCodeSource",FillAccounting.class.getProtectionDomain().getCodeSource().getLocation().toString());
            for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++){
                level.setChunkForced(x,z,true);LoadedChunks.onChunkLoad(level,level.getChunk(x,z));
            }
            var leftPos=new BlockPos(0,100,0);var rightPos=leftPos.east();
            var leftState=Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING,Direction.NORTH).setValue(ChestBlock.TYPE,ChestType.LEFT);
            var rightState=Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING,Direction.NORTH).setValue(ChestBlock.TYPE,ChestType.RIGHT);
            level.setBlock(leftPos,leftState,2);level.setBlock(rightPos,rightState,2);
            check(level.getBlockState(leftPos).getValue(ChestBlock.TYPE)==ChestType.LEFT&&level.getBlockState(rightPos).getValue(ChestBlock.TYPE)==ChestType.RIGHT,"Real adjacent left/right vanilla chest states retained");
            var left=(ChestBlockEntity)level.getBlockEntity(leftPos);var right=(ChestBlockEntity)level.getBlockEntity(rightPos);
            left.setLootTable(MIXED,82217);right.setLootTable(MIXED,82218);
            check(BlockEntityTicker.isValidEntityFull(left)&&BlockEntityTicker.isValidEntityFull(right),"Both real halves satisfy exact Lootr cancellation predicate");
            var alice=player(server,"DoubleTestAlice");var bob=player(server,"DoubleTestBob");
            for(int opening=0;opening<4;opening++){
                var clicked=opening%2==0?leftPos:rightPos;
                var menuProvider=level.getBlockState(clicked).getMenuProvider(level,clicked);
                check(menuProvider!=null,"Native double menu provider exists from each clicked half");
                check(alice.openMenu(menuProvider).isPresent(),"Simulated server player opens native double chest");
                check(alice.containerMenu instanceof ChestMenu,"Native opening creates a real ChestMenu");
                var inventory=((ChestMenu)alice.containerMenu).getContainer();
                check(inventory instanceof CompoundContainer&&inventory.getContainerSize()==54,"Native double opening combines both real halves into54 slots");
                boolean empty=true;for(int slot=0;slot<inventory.getContainerSize();slot++)empty&=inventory.getItem(slot).isEmpty();
                check(empty,"Every combined slot read returns after cancelled native fill");
                check(left.getLootTable()==MIXED&&right.getLootTable()==MIXED&&left.getLootTableSeed()==82217&&right.getLootTableSeed()==82218,"Both cancelled halves retain their own loot table and seed");
                alice.closeContainer();
            }
            check(!FillAccounting.inspecting(left)&&!FillAccounting.inspecting(right),"Both snapshot guards released after repeated double openings");
            RESULTS.put("nativeDoubleMenu",Map.of("openings",4,"slots",54,"clickedHalves",List.of("left","right"),"pendingTablesAfterOpening",2));
            BlockEntityTicker.onServerTick(server);BlockEntityTicker.onServerTick(server);
            check(level.getBlockEntity(leftPos) instanceof ILootrInfoProvider&&level.getBlockEntity(rightPos) instanceof ILootrInfoProvider,"Both halves complete real Lootr conversion after cancelled opening");
            var aProvider=(ILootrInfoProvider)level.getBlockEntity(leftPos);var bProvider=(ILootrInfoProvider)level.getBlockEntity(rightPos);
            check(aProvider!=bProvider&&!aProvider.getInfoUUID().equals(bProvider.getInfoUUID()),"Converted halves have distinct provider identities");
            check(aProvider.getInfoLootTable()==MIXED&&bProvider.getInfoLootTable()==MIXED&&aProvider.getInfoLootSeed()==82217&&bProvider.getInfoLootSeed()==82218,"Converted halves preserve independent tables and seeds");
            check(level.getBlockState(leftPos).getValue(ChestBlock.TYPE)==ChestType.SINGLE&&level.getBlockState(rightPos).getValue(ChestBlock.TYPE)==ChestType.SINGLE,"Actual Lootr conversion intentionally produces two single chest blocks");
            var aLeft=open(aProvider,alice,level);var aRight=open(bProvider,alice,level);
            var bLeft=open(aProvider,bob,level);var bRight=open(bProvider,bob,level);
            check(aLeft!=aRight&&bLeft!=bRight&&aLeft!=bLeft&&aRight!=bRight,"Per-player and per-half personal inventories remain independent");
            for(var pair:List.of(List.of(aLeft,aRight),List.of(bLeft,bRight))){
                check(count(pair,"irons_spellbooks:arcane_essence")==24,"Both arcane essence stacks survive per player across the pair");
                check(count(pair,"irons_spellbooks:cinder_essence")==14,"Both cinder essence stacks survive per player across the pair");
                check(count(pair,"minecraft:bread")==18,"Both ordinary food stacks survive per player across the pair");
            }
            RESULTS.put("personalInventories",Map.of("players",2,"distinctInventories",4,"slotsPerConvertedHalf",27,"arcanePerPlayerAcrossPair",24,"cinderPerPlayerAcrossPair",14,"breadPerPlayerAcrossPair",18));
            var before=List.of(encoded(aLeft,level),encoded(aRight,level),encoded(bLeft,level),encoded(bRight,level));
            check(open(aProvider,alice,level)==aLeft&&open(bProvider,alice,level)==aRight&&open(aProvider,bob,level)==bLeft&&open(bProvider,bob,level)==bRight,"Reopening returns the exact existing personal inventory for both players and halves");
            var after=List.of(encoded(aLeft,level),encoded(aRight,level),encoded(bLeft,level),encoded(bRight,level));
            check(before.equals(after),"All four personal inventories preserve every stack and component on reopening");
            RESULTS.put("status","PASS");RESULTS.put("checks",checks);RESULTS.put("headlessOutboundPacketsSuppressed",suppressedPackets);
            RESULTS.put("proofBoundary","Headless dedicated test server with simulated ServerPlayers; real transformed native double menu and exact Lootr APIs; no graphical client or production world opened");
            LOG.info("[DOUBLE_CHEST_REGRESSION] PASS {} checks: real54-slot native double opening from both halves, both cancellations, conversion, four personal inventories, protected materials and reopening",checks);
            server.saveEverything(true,true,true);
        }catch(Throwable failure){
            RESULTS.put("status","FAIL");RESULTS.put("checks",checks);RESULTS.put("error",failure.toString());
            LOG.error("[DOUBLE_CHEST_REGRESSION] FAIL",failure);
        }finally{
            try{Files.createDirectories(OUTPUT.getParent());Files.writeString(OUTPUT,new GsonBuilder().setPrettyPrinting().create().toJson(RESULTS));}
            catch(Exception failure){LOG.error("Writing double-chest regression evidence",failure);}
            server.halt(false);
        }
    }
    private static ILootrInventory open(ILootrInfoProvider provider,ServerPlayer player,ServerLevel level){
        player.setPos(provider.getInfoPos().getX()+.5,provider.getInfoPos().getY()+.5,provider.getInfoPos().getZ()+2.5);
        LootrAPI.handleProviderOpen(provider,player);
        check(player.containerMenu instanceof ChestMenu,"Actual Lootr opening creates a ChestMenu for the clicked provider");
        var inventory=LootrAPI.getInventory(provider,player);var menuInventory=((ChestMenu)player.containerMenu).getContainer();
        check(menuInventory==inventory&&inventory.getContainerSize()==27,"Opened Lootr menu uses this player's actual27-slot personal inventory");
        check(count(List.of(inventory),"irons_spellbooks:arcane_essence")==12&&count(List.of(inventory),"irons_spellbooks:cinder_essence")==7,"Each opened half preserves exact protected essence quantities");
        player.closeContainer();return inventory;
    }
    private static ServerPlayer player(MinecraftServer server,String name){
        var profile=new GameProfile(UUID.randomUUID(),name);var player=new ServerPlayer(server,server.overworld(),profile,ClientInformation.createDefault());
        player.connection=new HeadlessListener(server,new Connection(PacketFlow.SERVERBOUND),player,CommonListenerCookie.createInitial(profile,false));
        player.setPos(.5,100.5,2.5);return player;
    }
    /** Run real server/menu logic while intentionally discarding transport to a nonexistent client. */
    private static final class HeadlessListener extends ServerGamePacketListenerImpl {
        HeadlessListener(MinecraftServer server,Connection connection,ServerPlayer player,CommonListenerCookie cookie){super(server,connection,player,cookie);}
        @Override public void send(Packet<?> packet){suppressedPackets++;}
        @Override public void send(Packet<?> packet,PacketSendListener listener){suppressedPackets++;}
    }
    private static int count(List<? extends Container> inventories,String id){
        int result=0;for(var inventory:inventories)for(int slot=0;slot<inventory.getContainerSize();slot++){
            var item=inventory.getItem(slot);if(!item.isEmpty()&&BuiltInRegistries.ITEM.getKey(item.getItem()).toString().equals(id))result+=item.getCount();
        }return result;
    }
    private static String encoded(Container inventory,ServerLevel level){
        var values=new JsonArray();for(int slot=0;slot<inventory.getContainerSize();slot++){
            var item=inventory.getItem(slot);values.add(item.isEmpty()?JsonNull.INSTANCE:ItemStack.CODEC.encodeStart(level.registryAccess().createSerializationContext(JsonOps.INSTANCE),item).getOrThrow());
        }return values.toString();
    }
    private static void check(boolean condition,String label){checks++;if(!condition)throw new AssertionError(label);}
}
