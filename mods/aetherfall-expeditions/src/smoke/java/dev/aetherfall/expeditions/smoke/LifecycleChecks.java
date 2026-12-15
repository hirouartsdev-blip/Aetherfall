package dev.aetherfall.expeditions.smoke;

import dev.aetherfall.expeditions.*;
import java.util.*;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.loot.LootTable;
import net.neoforged.neoforge.common.util.FakePlayer;
import noobanidus.mods.lootr.common.api.*;
import noobanidus.mods.lootr.common.api.data.blockentity.ILootrBlockEntity;

public final class LifecycleChecks {
    public static final UUID P1=UUID.fromString("223987ac-bce5-4726-a38a-aaf100000001"),P2=UUID.fromString("223987ac-bce5-4726-a38a-aaf100000002");
    public ServerPlayer one,two;
    public long deadline;
    private final ExpeditionSmoke test;
    public LifecycleChecks(ExpeditionSmoke t){test=t;}
    @SuppressWarnings("unchecked")
    public ServerPlayer player(ServerLevel level,UUID id,String name){
        var profile=new GameProfile(id,name);var p=new ServerPlayer(level.getServer(),level,profile,ClientInformation.createDefault());p.connection=new TestConnection(p);
        p.setPos(0,-60,8);level.addNewPlayer(p);
        try{
            var field=net.minecraft.server.players.PlayerList.class.getDeclaredField("players");field.setAccessible(true);((List<ServerPlayer>)field.get(level.getServer().getPlayerList())).add(p);
            var byId=net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID");byId.setAccessible(true);((Map<UUID,ServerPlayer>)byId.get(level.getServer().getPlayerList())).put(id,p);
        }catch(Exception x){throw new RuntimeException(x);}return p;
    }
    public void disconnect(ServerPlayer player){player.getServer().getPlayerList().remove(player);}
    public void enter(MinecraftServer s,ExpeditionData.Instance i){
        var service=ExpeditionService.get(s);var level=s.getLevel(ExpeditionService.VOID);one=player(s.overworld(),P1,"ExpeditionTestOne");two=player(s.overworld(),P2,"ExpeditionTestTwo");
        long count=0;for(var l:s.getAllLevels())for(var e:l.getAllEntities())if(e instanceof PortalEntity p && i.id.equals(p.instance))count++;
        test.check(count==3,"Exactly three linked portal entities exist");
        try{service.create(i.structure,1,i.origin);throw new AssertionError("Second global instance accepted");}catch(IllegalStateException expected){test.check(true,"Default global limit rejects second expedition");}
        var outside=(PortalEntity)s.overworld().getEntity(i.portals.get(0));
        // Resolve by role rather than depending on entity load order.
        outside=null;for(var e:s.overworld().getAllEntities())if(e instanceof PortalEntity p&&p.role()==0&&i.id.equals(p.instance))outside=p;
        test.check(outside!=null,"One Overworld entry portal");
        test.check(service.use(one,outside)&&one.level()==level,"First player enters the real dungeon");
        test.check(service.use(two,outside)&&two.level()==level,"Second player enters the same instance");deadline=i.expires;
        var before=one.position();one.connection.teleport(i.centerX()+4096,73,i.centerZ(),0,0);test.check(one.position().equals(before),"Raw connection teleports cannot cross instance boundaries");
        one.connection.teleport(i.entry.getX(),0,0,0,0,java.util.Set.of(net.minecraft.world.entity.RelativeMovement.X,net.minecraft.world.entity.RelativeMovement.Y,net.minecraft.world.entity.RelativeMovement.Z));
        test.check(one.position().equals(before),"Relative-coordinate teleports cannot bypass instance boundaries");
        var escaped=one.changeDimension(new net.minecraft.world.level.portal.DimensionTransition(s.overworld(),net.minecraft.world.phys.Vec3.atBottomCenterOf(i.origin),net.minecraft.world.phys.Vec3.ZERO,0,0,net.minecraft.world.level.portal.DimensionTransition.DO_NOTHING));
        test.check(escaped==null&&one.level()==level,"Unlinked dimension travel is blocked inside the expedition");
        var entrance=portal(level,i,1);test.check(!service.use(one,entrance),"Immediate portal loop is blocked");
        var rare=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("artifacts:aqua_dashers")));
        test.check(RareLoot.isRare(rare),"Water-walking artifact classified as rare");
        for(String id:List.of("irons_spellbooks:arcane_essence","irons_spellbooks:cinder_essence")){
            var stack=new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)),32);var list=new ArrayList<ItemStack>(List.of(stack));RareLoot.filter(level,i.entry,list);test.check(stack.getCount()==32,"Preserved essence: "+id);
        }
        ILootrBlockEntity chest=null;int chestCount=0;
        for(var cp:NativeAdapter.chunks(i))for(var be:level.getChunk(cp.x,cp.z).getBlockEntities().values())if(be instanceof ILootrBlockEntity info){chestCount++;if(chest==null)chest=info;}
        test.check(chestCount>0,"Native dungeon chests converted into Lootr personal chests ("+chestCount+")");
        var table=ResourceKey.create(Registries.LOOT_TABLE,ResourceLocation.parse("aetherfall_expeditions_smoke:rare_test"));chest.setLootTableInternal(table,1337);
        var filler=noobanidus.mods.lootr.common.api.data.DefaultLootFiller.getInstance();var a=LootrAPI.getInventory(chest,one,filler);var b=LootrAPI.getInventory(chest,two,filler);
        test.check(a!=null&&b!=null&&a!=b,"Lootr creates distinct personal inventories for two players");
        int total=0;for(var container:List.of(a,b))for(int n=0;n<container.getContainerSize();n++)if(RareLoot.isRare(container.getItem(n)))total+=container.getItem(n).getCount();
        test.check(total<=5&&i.rareSpent<=5,"Lootr final rewards share the five-unit cap: "+total);
        // Direct reservations exercise stack-unit accounting and rollback resistance independently of chance.
        int remaining=RareLoot.reserve(level,i,64);test.check(i.rareSpent==5&&remaining<=5,"A stack cannot exceed the global cap");
        RareLoot.clearCache();i.rareSpent=0;test.check(RareLoot.reserve(level,i,64)==0&&i.rareSpent==5,"Durable ledger prevents rollback after cache loss");
        var original=LootrAPI.getInventory(chest,one,filler);test.check(original==a,"Reopening Lootr returns the existing personal inventory");
        test.check(i.expires==deadline,"Player changes and loot generation do not reset the deadline");
        var zombie=new net.minecraft.world.entity.monster.Zombie(level);zombie.setPos(i.entry.getX(),i.entry.getY(),i.entry.getZ());
        var weapon=new ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD);
        weapon.set(dev.shadowsoffire.apotheosis.Apoth.Components.RARITY,dev.shadowsoffire.apotheosis.loot.RarityRegistry.INSTANCE.holder(ResourceLocation.parse("apotheosis:mythic")));
        var telepathy=dev.shadowsoffire.apotheosis.affix.AffixRegistry.INSTANCE.holder(ResourceLocation.parse("apotheosis:generic/telepathic"));
        dev.shadowsoffire.apotheosis.affix.AffixHelper.setAffixes(weapon,dev.shadowsoffire.apotheosis.affix.ItemAffixes.EMPTY.toBuilder().put(telepathy,1).build());
        one.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,weapon);
        test.check(dev.shadowsoffire.apotheosis.affix.AffixHelper.streamAffixes(weapon).anyMatch(dev.shadowsoffire.apotheosis.affix.AffixInstance::enablesTelepathy),"Test weapon has a real Apotheosis telepathic affix");
        java.util.function.Consumer<net.neoforged.neoforge.event.entity.living.LivingDropsEvent> append=e->{if(e.getEntity()==zombie)e.getDrops().add(new net.minecraft.world.entity.item.ItemEntity(level,zombie.getX(),zombie.getY(),zombie.getZ(),new ItemStack(rare.getItem(),64)));};
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,append);
        var drops=new ArrayList<net.minecraft.world.entity.item.ItemEntity>();
        drops.add(new net.minecraft.world.entity.item.ItemEntity(level,zombie.getX(),zombie.getY(),zombie.getZ(),new ItemStack(rare.getItem(),64)));
        drops.add(new net.minecraft.world.entity.item.ItemEntity(level,zombie.getX(),zombie.getY(),zombie.getZ(),new ItemStack(net.minecraft.world.item.Items.EMERALD,2)));
        net.neoforged.neoforge.common.CommonHooks.onLivingDrops(zombie,level.damageSources().playerAttack(one),drops,true);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(append);
        test.check(drops.stream().noneMatch(d->RareLoot.isRare(d.getItem())),"Hard-coded rare drops appended by the last event listener still obey the cap");
        test.check(one.getInventory().countItem(rare.getItem())==0&&drops.stream().filter(d->d.getItem().is(net.minecraft.world.item.Items.EMERALD)&&d.position().distanceToSqr(one.position())<1).mapToInt(d->d.getItem().getCount()).sum()==2,"Telepathic drops reach the killer with basic loot preserved and no rare bypass");
        var outsideRare=new ItemStack(rare.getItem(),64);RareLoot.filter(s.overworld(),i.origin,new ArrayList<>(List.of(outsideRare)));test.check(outsideRare.getCount()==64,"Expedition policy does not change normal-world rewards");
        var concurrent=new ExpeditionData.Instance();concurrent.structure=i.structure;concurrent.difficulty=4;concurrent.state=ExpeditionData.State.OPEN;concurrent.expires=System.currentTimeMillis()+60000;
        var jobs=new ArrayList<java.util.concurrent.CompletableFuture<Integer>>();for(int n=0;n<16;n++)jobs.add(java.util.concurrent.CompletableFuture.supplyAsync(()->RareLoot.reserve(level,concurrent,64)));
        int granted=jobs.stream().mapToInt(java.util.concurrent.CompletableFuture::join).sum();test.check(granted==5&&concurrent.rareSpent==5,"Sixteen concurrent reservations cannot overrun five units");
        var scroll=new ItemStack(io.redspace.ironsspellbooks.registries.ItemRegistry.SCROLL.get());var spell=io.redspace.ironsspellbooks.api.registry.SpellRegistry.getEnabledSpells().stream().max(java.util.Comparator.comparingInt(spl->spl.getRarity(spl.getMaxLevel()).ordinal())).orElseThrow();
        io.redspace.ironsspellbooks.api.spells.ISpellContainer.createScrollContainer(spell,spell.getMaxLevel(),scroll);
        var stored=io.redspace.ironsspellbooks.api.spells.ISpellContainer.get(scroll).getAllSpells()[0];
        test.check(stored.getLevel()==spell.getMaxLevel()&&RareLoot.quality(scroll)==Math.max(scroll.getRarity().ordinal(),spell.getRarity(stored.getLevel()).ordinal()),"Scroll components respect the pack's configured spell level and rarity: "+spell.getSpellResource()+" level="+stored.getLevel()+" quality="+RareLoot.quality(scroll));
        test.check(!RareLoot.qualityAllowed(weapon,1)&&RareLoot.qualityAllowed(weapon,4),"Real mythic Apotheosis gear requires higher difficulty");
        var nested=new ItemStack(net.minecraft.world.item.Items.SHULKER_BOX);var slots=NonNullList.withSize(27,ItemStack.EMPTY);slots.set(7,new ItemStack(rare.getItem(),64));slots.set(25,new ItemStack(net.minecraft.world.item.Items.APPLE,3));
        nested.set(net.minecraft.core.component.DataComponents.CONTAINER,net.minecraft.world.item.component.ItemContainerContents.fromItems(slots));
        if(net.neoforged.fml.ModList.get().isLoaded("aetherfall_rewards")){
            // Reward Balance deliberately owns accounting when installed. Its engine returns a
            // filtered copy, while its compatibility mixin disables this mod's legacy filter.
            try{var facade=Class.forName("dev.aetherfall.rewards.AetherfallRewards");var engine=facade.getMethod("engine",MinecraftServer.class).invoke(null,s);
                nested=(ItemStack)engine.getClass().getMethod("process",ItemStack.class,ServerLevel.class,net.minecraft.world.phys.Vec3.class,boolean.class).invoke(engine,nested,level,i.entry.getCenter(),true);
            }catch(ReflectiveOperationException failure){throw new AssertionError("Reward accounting integration failed",failure);}
        }else RareLoot.filter(level,i.entry,new ArrayList<>(List.of(nested)));
        var result=NonNullList.withSize(27,ItemStack.EMPTY);nested.get(net.minecraft.core.component.DataComponents.CONTAINER).copyInto(result);
        test.check(result.get(7).isEmpty()&&result.get(25).getCount()==3,"Nested rewards cannot bypass the unit cap; basic content keeps its slot");
        // Walk away from each gateway; the service rearms only after leaving its vicinity.
        one.setPos(i.entry.getX()+8,i.entry.getY(),i.entry.getZ()+8);two.setPos(i.entry.getX()+8,i.entry.getY(),i.entry.getZ()+8);
        ExpeditionData.get(s).setDirty();s.overworld().getDataStorage().save();
    }
    public static PortalEntity portal(ServerLevel level,ExpeditionData.Instance i,int role){for(var e:level.getAllEntities())if(e instanceof PortalEntity p&&i.id.equals(p.instance)&&p.role()==role)return p;throw new AssertionError("Missing role "+role);}
}
