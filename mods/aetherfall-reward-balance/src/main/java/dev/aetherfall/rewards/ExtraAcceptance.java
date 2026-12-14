package dev.aetherfall.rewards;
import static dev.aetherfall.rewards.RuntimeValidation.*;
import static dev.aetherfall.rewards.LootrAcceptance.*;
import static dev.aetherfall.rewards.RouteAcceptance.*;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.common.CommonHooks;
import java.lang.reflect.*;
import java.util.*;
import noobanidus.mods.lootr.common.api.data.*;
public final class ExtraAcceptance {
    private static final class NativeChest extends SimpleContainer implements net.minecraft.world.RandomizableContainer {
        final ServerLevel level;final BlockPos pos;net.minecraft.resources.ResourceKey<LootTable> table=MIXED;long seed=82217;
        NativeChest(ServerLevel level,BlockPos pos){super(27);this.level=level;this.pos=pos;}
        public ServerLevel getLevel(){return level;}public BlockPos getBlockPos(){return pos;}
        public net.minecraft.resources.ResourceKey<LootTable> getLootTable(){return table;}
        public void setLootTable(net.minecraft.resources.ResourceKey<LootTable> value){table=value;}
        public long getLootTableSeed(){return seed;}public void setLootTableSeed(long value){seed=value;}
        // Match RandomizableContainerBlockEntity's lazy getItem -> unpackLootTable path.
        @Override public ItemStack getItem(int slot){unpackLootTable(null);return super.getItem(slot);}
    }
    @SuppressWarnings({"unchecked","rawtypes"}) static void run(MinecraftServer server)throws Exception{
        int start=checks;var level=server.overworld();var policy=AetherfallRewards.engine(server).policy();
        try(var ledger=new BudgetJournal(OUT.resolve("extra-"+UUID.randomUUID()+".journal"))){
            var zero=new RewardEngine(probability(policy,0),ledger,new Random(41));var all=new RewardEngine(probability(policy,1),ledger,new Random(42));var player=player(server,UUID.randomUUID(),"RewardExtraTest");
            var horse=EntityType.HORSE.create(level);horse.setTamed(true);horse.setOwnerUUID(player.getUUID());List<ItemEntity> cargo=new ArrayList<>();cargo.add(new ItemEntity(level,0,100,0,item("artifacts:aqua_dashers",1)));
            AetherfallRewards.withTestEngine(server,zero,()->{CommonHooks.onLivingDrops(horse,level.damageSources().playerAttack(player),cargo,true);check(cargo.stream().anyMatch(e->e.getItem().is(item("artifacts:aqua_dashers",1).getItem())),"Existing cargo of a tamed mount is not confiscated");});
            var weaponJson=com.google.gson.JsonParser.parseString("{\"id\":\"minecraft:diamond_sword\",\"count\":1,\"components\":{\"apotheosis:affixes\":{\"apotheosis:generic/telepathic\":1.0},\"apotheosis:rarity\":\"apotheosis:rare\"}}");
            player.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.CODEC.parse(level.registryAccess().createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE),weaponJson).getOrThrow());player.setPos(14001,100,1);
            var victim=EntityType.ZOMBIE.create(level);victim.setPos(14100,100,1);var transferred=new ArrayList<ItemEntity>();var food=new ItemEntity(level,14100,100,1,new ItemStack(Items.BREAD,9));transferred.add(food);
            var teleport=Class.forName("dev.shadowsoffire.apotheosis.affix.effect.TelepathicAffix").getMethod("drops",net.neoforged.neoforge.event.entity.living.LivingDropsEvent.class);
            java.util.function.Consumer<net.neoforged.neoforge.event.entity.living.LivingDropsEvent> late=event->{if(event.getEntity()==victim){var scope=DropAccounting.PENDING.get();int prior=scope==null?-1:scope.size();double before=food.getX();try{teleport.invoke(null,event);}catch(Exception ex){throw new RuntimeException(ex);}check(scope!=null&&scope.size()==prior+1&&food.getX()==before,"Native telepathic relocation deferred: scope="+(scope!=null)+", callbacks="+(scope==null?-1:scope.size())+", prior="+prior+", before="+before+", after="+food.getX());event.getDrops().add(new ItemEntity(level,14100,100,1,item("artifacts:aqua_dashers",1)));}};
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,late);
            try{AetherfallRewards.withTestEngine(server,zero,()->CommonHooks.onLivingDrops(victim,level.damageSources().playerAttack(player),transferred,true));}finally{net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(late);}
            check(transferred.stream().noneMatch(e->e.getItem().is(item("artifacts:aqua_dashers",1).getItem()))&&food.getX()==player.getX()&&food.getItem().getCount()==9,"Late magical drops are rejected before real telepathic relocation; common food remains");
            check(DropAccounting.PENDING.get()==null,"Drop delivery scope restored");
            var reference=NonNullList.withSize(27,ItemStack.EMPTY);reference.set(0,all.process(item("artifacts:aqua_dashers",1),level,Vec3.ZERO,true));reference.set(1,item("irons_spellbooks:arcane_essence",12));
            var provider=(ILootrInfoProvider)Proxy.newProxyInstance(ILootrInfoProvider.class.getClassLoader(),new Class[]{ILootrInfoProvider.class},(object,method,args)->switch(method.getName()){
                case "getInfoLevel"->level;case "getInfoPos"->new BlockPos(0,100,0);case "getInfoVec"->new Vec3(.5,100,.5);case "isInfoReferenceInventory"->true;case "getInfoReferenceInventory"->reference;case "getInfoLootTable"->null;case "toString"->"Disposable reference provider";case "hashCode"->System.identityHashCode(object);case "equals"->object==args[0];default->throw new IllegalStateException("Unexpected reference method "+method.getName());});
            var copy=new SimpleContainer(27);
            AetherfallRewards.withTestEngine(server,zero,()->DefaultLootFiller.getInstance().unpackLootTable(provider,player,copy));
            check(count(snapshot(copy),"artifacts:aqua_dashers")==0&&count(snapshot(copy),"irons_spellbooks:arcane_essence")==12,"Fresh individual reference copies are balanced even if the source has a receipt");
            check(reference.getFirst().getCount()==1&&reference.get(1).getCount()==12,"Original reference inventory remains untouched");
            UUID freshId=region(ledger,9000);
            AetherfallRewards.withTestEngine(server,all,()->{
                var fresh=chest(level,new BlockPos(9001,100,1));var second=player(server,UUID.randomUUID(),"RewardExtraOther");
                var a=noobanidus.mods.lootr.common.api.LootrAPI.getInventory(fresh,player);var b=noobanidus.mods.lootr.common.api.LootrAPI.getInventory(fresh,second);
                check(a!=b&&ledger.used(freshId)==10&&ledger.strongUsed(freshId)<=5&&ledger.exceptionalUsed(freshId)<=2,"Fresh real Lootr inventories share final-fill caps across two identities");
                check(count(snapshot(a),"irons_spellbooks:arcane_essence")==12&&count(snapshot(b),"irons_spellbooks:arcane_essence")==12&&count(snapshot(a),"irons_spellbooks:cinder_essence")==7&&count(snapshot(b),"irons_spellbooks:cinder_essence")==7,"Fresh final-fill Lootr inventories retain both essences per player");
                check(count(snapshot(a),"minecraft:bread")==9&&count(snapshot(b),"minecraft:bread")==9,"Fresh final-fill food quantities unchanged");
                int spent=ledger.used(freshId);noobanidus.mods.lootr.common.api.LootrAPI.getInventory(fresh,player);check(ledger.used(freshId)==spent,"Fresh Lootr reopening has no extra charge");
            });
            var manager=Class.forName("net.sweenus.simplyswords.loot.PityLootManager");var state=player.getClass().getMethod("simplyswords$getPityState").invoke(player);var stateType=state.getClass();
            var setMiss=stateType.getMethod("setUniqueMisses",int.class);var misses=stateType.getMethod("uniqueMisses");stateType.getMethod("setIgnoreRegionRestriction",boolean.class).invoke(state,true);
            var apply=manager.getMethod("applyGeneratedContainerLoot",Container.class,ResourceKey.class,Player.class,BlockPos.class,Level.class);
            var table=ResourceKey.create(Registries.LOOT_TABLE,ResourceLocation.parse("minecraft:chests/simple_dungeon"));
            setMiss.invoke(state,74);var rejected=new SimpleContainer(27);
            AetherfallRewards.withTestEngine(server,zero,()->{try{apply.invoke(null,rejected,table,player,new BlockPos(5001,100,1),level);}catch(Exception ex){throw new RuntimeException(ex);}});
            check(units(snapshot(rejected),policy,level,RewardPolicy.Tier.EXCEPTIONAL)==0&&(int)misses.invoke(state)==0,"Hard pity is vetoed and consumed; it cannot remain guaranteed on every next chest");
            UUID pityId=region(ledger,5000);
            AetherfallRewards.withTestEngine(server,all,()->{for(int i=0;i<3;i++)try{setMiss.invoke(state,74);apply.invoke(null,new SimpleContainer(27),table,player,new BlockPos(5001,100,1),level);}catch(Exception ex){throw new RuntimeException(ex);}});
            check(ledger.exceptionalUsed(pityId)==2&&ledger.used(pityId)==2,"Guaranteed unique weapons share the exceptional cap");
            UUID bagId=region(ledger,7000);var bag=item("aquamirae:pirate_pouch",1);check(DeferredRewards.carrier(bag),"Actual Aquamirae portable reward class");
            AetherfallRewards.withTestEngine(server,all,()->{
                var bound=all.process(bag,level,new Vec3(7001,100,1),true);check(bagId.equals(DeferredRewards.binding(bound))&&ledger.used(bagId)==0,"Creating an unopened bag binds origin without spending");
                BlockPos position=new BlockPos(8001,100,1);level.setBlockAndUpdate(position.below(),Blocks.STONE.defaultBlockState());player.setPos(8001,100,3);player.setItemInHand(InteractionHand.MAIN_HAND,bound.copy());
                var context=new BlockPlaceContext(player,InteractionHand.MAIN_HAND,player.getMainHandItem(),new BlockHitResult(position.below().getCenter(),Direction.UP,position.below(),false));
                check(((BlockItem)bag.getItem()).place(context).consumesAction(),"Actual bag block placement");check(ledger.location("minecraft:overworld",position.asLong()).orElseThrow().equals(bagId)&&ledger.used(bagId)==0,"Placement preserves origin without charging");
                var drops=Block.getDrops(level.getBlockState(position),level,position,null,player,new ItemStack(Items.DIAMOND_PICKAXE));level.setBlockAndUpdate(position,Blocks.AIR.defaultBlockState());
                var recovered=drops.stream().filter(DeferredRewards::carrier).findFirst().orElseThrow();check(bagId.equals(DeferredRewards.binding(recovered))&&ledger.used(bagId)==0,"Breaking the placed bag preserves origin without charging");
                player.getInventory().clearContent();
                for(int i=0;i<2;i++){player.setItemInHand(InteractionHand.MAIN_HAND,recovered.copy());bag.getItem().use(level,player,InteractionHand.MAIN_HAND);}
                check(ledger.used(bagId)==10&&ledger.strongUsed(bagId)<=5&&ledger.exceptionalUsed(bagId)<=2,"Opening bags outside their dungeon retains the original shared budget");
                check(count(snapshot(player.getInventory()),"irons_spellbooks:arcane_essence")==24&&count(snapshot(player.getInventory()),"irons_spellbooks:cinder_essence")==14,"Bag contents preserve both essences after budget exhaustion");
                DeferredRewards.placed(level,position,null);check(ledger.location("minecraft:overworld",position.asLong()).isEmpty()&&ledger.used(bagId)==10,"A new unbound placement clears stale provenance without resetting a budget");
                check(DeferredRewards.FORCED.get()==null,"Portable source scope restored");
            });
            UUID giftId=region(ledger,11000);var gift=item("born_in_chaos_v1:krampuss_bag",1);player.setPos(12001,100,1);
            UUID nativeId=region(ledger,13000);
            AetherfallRewards.withTestEngine(server,all,()->{
                var nativeChest=new NativeChest(level,new BlockPos(13001,100,1));nativeChest.unpackLootTable(player);
                check(nativeChest.getLootTable()==null&&ledger.used(nativeId)==10&&units(snapshot(nativeChest),policy,level,RewardPolicy.Tier.PROGRESSION)==10&&ledger.strongUsed(nativeId)<=5&&ledger.exceptionalUsed(nativeId)<=2,"Actual vanilla default unpack method respects all shared caps");
                check(count(snapshot(nativeChest),"irons_spellbooks:arcane_essence")==12&&count(snapshot(nativeChest),"irons_spellbooks:cinder_essence")==7&&count(snapshot(nativeChest),"minecraft:bread")==9,"Actual vanilla unpack preserves both essences and food");
                String before=encoded(nativeChest,level);int used=ledger.used(nativeId);nativeChest.unpackLootTable(player);check(sameContents(before,encoded(nativeChest,level))&&used==ledger.used(nativeId),"Vanilla cached contents are not rerolled or charged");
            });
            AetherfallRewards.withTestEngine(server,all,()->{
                var merchant=EntityType.WANDERING_TRADER.create(level);merchant.setPos(11001,100,1);
                var offer=new net.minecraft.world.item.trading.MerchantOffer(new net.minecraft.world.item.trading.ItemCost(Items.EMERALD),gift.copy(),1,1,0);
                check(MerchantStock.prepare(offer,merchant)&&giftId.equals(DeferredRewards.binding(offer.getResult()))&&ledger.used(giftId)==0,"Unopened merchant gifts bind origin without spending a unit");
            });
            var useGift=Class.forName("net.mcreator.borninchaosv.procedures.KrampussBagPriShchielchkiePKMProcedure").getMethod("execute",net.minecraft.world.level.LevelAccessor.class,double.class,double.class,double.class,Entity.class,ItemStack.class);
            AetherfallRewards.withTestEngine(server,all,()->{
                var bound=all.process(gift,level,new Vec3(11001,100,1),true);check(giftId.equals(DeferredRewards.binding(bound)),"Seasonal gift retains original dungeon identity");
                try{for(int i=0;i<64;i++)useGift.invoke(null,level,12001d,100d,1d,player,bound.copy());}catch(Exception ex){throw new RuntimeException(ex);}
                check(ledger.exceptionalUsed(giftId)==2&&ledger.used(giftId)<=10,"Actual seasonal gift procedure outside dungeon shares exceptional cap");
            });
            var area=new net.minecraft.world.phys.AABB(11990,90,-10,12010,110,10);level.getEntitiesOfClass(ItemEntity.class,area).forEach(Entity::discard);
        }write("extra-routes",Map.of("status","PASS","checks",checks-start,"fixtures","Synthetic pirate-pouch table and Born in Chaos rareloot tag only in the disposable test datapack; excluded from frequency estimates."));
    }
}
