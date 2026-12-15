package dev.aetherfall.rewards;
import static dev.aetherfall.rewards.RuntimeValidation.*;
import static dev.aetherfall.rewards.LootrAcceptance.*;
import com.google.gson.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.*;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.item.trading.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.*;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import java.util.*;
import java.util.function.Consumer;
public final class RouteAcceptance {
    static ItemStack item(String id,int count){return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)),count);}
    static UUID region(BudgetJournal ledger,int x)throws Exception{UUID id=UUID.randomUUID();ledger.register(new BudgetJournal.Region(id,"minecraft:overworld",x,0,0,x+31,200,31,5));return id;}
    static RewardPolicy probability(RewardPolicy policy,double chance){var json=policy.json();for(var e:json.getAsJsonObject("retention").entrySet())if(!e.getKey().equals("COMMON"))for(int i=0;i<6;i++)e.getValue().getAsJsonArray().set(i,new JsonPrimitive(chance));return new RewardPolicy(json);}
    static void run(MinecraftServer server)throws Exception{
        var level=server.overworld();var policy=AetherfallRewards.engine(server).policy();int start=checks;
        try(var ledger=new BudgetJournal(OUT.resolve("routes-"+UUID.randomUUID()+".journal"))){
            var zero=new RewardEngine(probability(policy,0),ledger,new Random(22));var all=new RewardEngine(probability(policy,1),ledger,new Random(23));
            var health=new ItemStack(Items.DIAMOND_CHESTPLATE);health.set(DataComponents.ATTRIBUTE_MODIFIERS,ItemAttributeModifiers.builder().add(Attributes.MAX_HEALTH,new AttributeModifier(ResourceLocation.parse("reward_validation:health"),20,AttributeModifier.Operation.ADD_VALUE),EquipmentSlotGroup.CHEST).build());
            check(policy.classify(health,level).tier()==RewardPolicy.Tier.EXCEPTIONAL,"Armor granting ten extra hearts is exceptional");
            var enchanted=new ItemStack(Items.IRON_CHESTPLATE);var mutable=new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);mutable.set(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.PROTECTION),4);enchanted.set(DataComponents.ENCHANTMENTS,mutable.toImmutable());
            check(policy.classify(enchanted,level).tier()!=RewardPolicy.Tier.COMMON,"Enchanted armor is restricted by components");
            check(zero.process(enchanted,level,Vec3.ZERO,true).isEmpty(),"New enchanted armor can be rejected without changing enchanting mechanics");
            for(var id:RewardPolicy.PROTECTED){var essence=item(id,64);essence.set(DataComponents.ATTRIBUTE_MODIFIERS,health.get(DataComponents.ATTRIBUTE_MODIFIERS));check(zero.process(essence,level,Vec3.ZERO,true)==essence&&essence.getCount()==64,"Essence hard exclusion precedes arbitrary powerful components");}
            var bundle=new ItemStack(Items.BUNDLE);bundle.set(DataComponents.BUNDLE_CONTENTS,new BundleContents(List.of(item("artifacts:aqua_dashers",1),item("irons_spellbooks:arcane_essence",12),item("minecraft:bread",9))));
            var filtered=zero.process(bundle,level,Vec3.ZERO,true);check(count(List.of(filtered),"artifacts:aqua_dashers")==0&&count(List.of(filtered),"irons_spellbooks:arcane_essence")==12&&count(List.of(filtered),"minecraft:bread")==9,"Nested bundle cannot smuggle rare gear and preserves essence/food");
            UUID mixed=region(ledger,2000);var origin=new Vec3(2001,100,1);
            check(all.process(item("artifacts:aqua_dashers",5),level,origin,true).getCount()==2,"Exceptional subcap");
            check(all.process(item("wind_spellbooks:wind_staff",6),level,origin,true).getCount()==3,"Five strong including two exceptional");
            check(all.process(item("irons_spellbooks:scroll",8),level,origin,true).getCount()==5&&ledger.used(mixed)==10,"Five lesser units complete mixed cap of ten");
            UUID reserved=region(ledger,2100);check(all.process(item("irons_spellbooks:scroll",9),level,new Vec3(2101,100,1),true).getCount()==5&&ledger.used(reserved)==5,"Lesser loot leaves capacity for difficult rewards");
            var player=player(server,UUID.randomUUID(),"RewardRouteTest");player.getInventory().clearContent();
            var trader=EntityType.WANDERING_TRADER.create(level);trader.setPos(3001,100,1);UUID tradeId=region(ledger,3000);
            AetherfallRewards.withTestEngine(server,all,()->{
                var offer=new MerchantOffer(new ItemCost(Items.EMERALD,1),item("wind_spellbooks:wind_staff",1),10,0,0);
                check(MerchantStock.prepare(offer,trader)&&ledger.used(tradeId)==0,"Merchant stock/preview never reserves expedition units");
                var offers=trader.getOffers();offers.clear();offers.add(offer);trader.setTradingPlayer(player);
                var slots=new MerchantContainer(trader);slots.setItem(0,new ItemStack(Items.EMERALD,10));check(ledger.used(tradeId)==0&&!slots.getItem(2).isEmpty(),"Actual merchant preview does not spend");
                var slot=new MerchantResultSlot(player,trader,slots,2,0,0);var purchase=slot.remove(1);check(!purchase.isEmpty()&&ledger.used(tradeId)==1,"Normal click spends one unit");slot.onTake(player,purchase);
                offer.resetUses();check(offer.isOutOfStock(),"Admitted rare offer cannot restock indefinitely");
                var second=new MerchantOffer(new ItemCost(Items.EMERALD,1),item("wind_spellbooks:wind_staff",1),10,0,0);check(MerchantStock.prepare(second,trader),"Second offer admitted");offers.clear();offers.add(second);
                var menu=new MerchantMenu(87,player.getInventory(),trader);menu.getSlot(0).set(new ItemStack(Items.EMERALD,10));var moved=menu.quickMoveStack(player,2);
                check(!moved.isEmpty()&&ledger.used(tradeId)==2,"Shift click spends exactly one unit");
            });
            var zombie=EntityType.ZOMBIE.create(level);zombie.setPos(6001,100,1);List<ItemEntity> drops=new ArrayList<>();
            Consumer<LivingDropsEvent> late=event->{if(event.getEntity()==zombie){event.getDrops().add(new ItemEntity(level,6001,100,1,item("artifacts:aqua_dashers",1)));event.getDrops().add(new ItemEntity(level,6001,100,1,item("irons_spellbooks:cinder_essence",7)));}};
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,late);
            try{AetherfallRewards.withTestEngine(server,zero,()->{check(!CommonHooks.onLivingDrops(zombie,level.damageSources().playerAttack(player),drops,true),"Actual death hook not canceled");check(drops.stream().noneMatch(d->policy.classify(d.getItem(),level).tier()!=RewardPolicy.Tier.COMMON),"Drops added by a late LOWEST listener cannot bypass final filter");check(drops.stream().mapToInt(d->count(List.of(d.getItem()),"irons_spellbooks:cinder_essence")).sum()==7,"Direct code-added cinder drops preserved");});}finally{NeoForge.EVENT_BUS.unregister(late);}
            var owned=new ItemEntity(level,6001,100,1,item("artifacts:aqua_dashers",1));var pickup=Mob.class.getDeclaredMethod("pickUpItem",ItemEntity.class);pickup.setAccessible(true);
            AetherfallRewards.withTestEngine(server,zero,()->{try{pickup.invoke(zombie,owned);}catch(Exception ex){throw new RuntimeException(ex);}});
            var carried=zombie.getMainHandItem();check(!carried.isEmpty()&&RewardEngine.marked(carried)&&!zero.process(carried,level,zombie.position(),true).isEmpty(),"Previously owned item picked up by a mob is preserved");
            contract(server,player,all,zero,ledger);
        }write("routes",Map.of("status","PASS","checks",checks-start,"coverage",List.of("large health bonus","enchantments","protected essences","nested bundle","10/5/2 quality caps","reserve for stronger rewards","merchant preview, click, shift-click, restocking","late code drops","owned ground pickup","Bountiful item rewards")));
    }
    @SuppressWarnings({"unchecked","rawtypes"}) static void contract(MinecraftServer server,net.minecraft.server.level.ServerPlayer player,RewardEngine all,RewardEngine zero,BudgetJournal ledger)throws Exception{
        var entryClass=Class.forName("io.ejekta.bountiful.components.BountyDataEntry");var rarityClass=Class.forName("io.ejekta.bountiful.bounty.BountyRarity");var rarity=Enum.valueOf((Class)rarityClass,"COMMON");
        var ctor=entryClass.getConstructor(String.class,String.class,rarityClass,String.class,int.class,String.class,JsonObject.class);
        var type=Class.forName("io.ejekta.bountiful.bounty.types.builtin.BountyTypeItem");var instance=type.getConstructor().newInstance();var give=type.getMethod("giveReward",entryClass,Player.class);
        Object rare=ctor.newInstance("test","artifacts:aqua_dashers",rarity,"item",3,"",null);Object essence=ctor.newInstance("test_essence","irons_spellbooks:arcane_essence",rarity,"item",12,"",null);
        player.setPos(4001,100,1);UUID id=region(ledger,4000);player.getInventory().clearContent();
        AetherfallRewards.withTestEngine(server,zero,()->{try{give.invoke(instance,rare,player);give.invoke(instance,essence,player);}catch(Exception ex){throw new RuntimeException(ex);}});
        check(count(snapshot(player.getInventory()),"artifacts:aqua_dashers")==0&&count(snapshot(player.getInventory()),"irons_spellbooks:arcane_essence")==12,"Actual Bountiful code reward hook preserves materials and filters equipment");
        AetherfallRewards.withTestEngine(server,all,()->{try{give.invoke(instance,rare,player);}catch(Exception ex){throw new RuntimeException(ex);}});
        check(count(snapshot(player.getInventory()),"artifacts:aqua_dashers")==2&&ledger.used(id)==2,"Bountiful shares exceptional expedition subcap");
    }
}
