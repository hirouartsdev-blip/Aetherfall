package dev.aetherfall.expeditions.smoke;
import dev.aetherfall.expeditions.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import com.mojang.authlib.GameProfile;
import de.maxhenkel.corpse.entities.CorpseEntity;
import net.neoforged.neoforge.common.util.FakePlayer;

public final class RecoveryChecks {
    public static final Path RECORD=Path.of("EXPEDITION-RESTART.properties");
    final ExpeditionSmoke test;
    final LifecycleChecks players;
    public ServerPlayer online;
    UUID corpseId,itemId;
    ServerPlayer victim;int voidTicks;boolean reviveSeen;
    final List<CorpseEntity> spawned=new ArrayList<>();
    java.util.function.Consumer<net.neoforged.neoforge.event.entity.EntityJoinLevelEvent> bodyObserver;
    public RecoveryChecks(ExpeditionSmoke t){test=t;players=new LifecycleChecks(t);}
    public static void record(MinecraftServer server,ExpeditionData.Instance i)throws Exception{
        var p=new Properties();p.setProperty("id",i.id.toString());p.setProperty("expires",Long.toString(i.expires));
        ExpeditionData.get(server).setDirty();server.saveEverything(false,true,true);
        try(var out=Files.newOutputStream(RECORD)){p.store(out,"Real process restart contract");}
    }
    public ExpeditionData.Instance resume(MinecraftServer server)throws Exception{
        var props=new Properties();try(var input=Files.newInputStream(RECORD)){props.load(input);}
        var i=ExpeditionData.get(server).instances.get(UUID.fromString(props.getProperty("id")));
        test.check(i!=null&&i.state==ExpeditionData.State.OPEN,"Open expedition survives an actual server process restart");
        test.check(i.expires==Long.parseLong(props.getProperty("expires")),"Restart keeps the original absolute deadline");
        test.check(RareLoot.reserve(server.getLevel(ExpeditionService.VOID),i,64)==0&&i.rareSpent==5,"Rare budget survives an actual process restart");
        online=players.player(server.getLevel(ExpeditionService.VOID),LifecycleChecks.P1,"ExpeditionTestOne");online.setPos(i.entry.getX()+.5,i.entry.getY(),i.entry.getZ()+.5);
        ExpeditionService.get(server).login(online);test.check(online.level().dimension().equals(ExpeditionService.VOID),"Reconnect during an open expedition stays inside");
        return i;
    }
    public boolean expire(MinecraftServer server,ExpeditionData.Instance i){
        var level=server.getLevel(ExpeditionService.VOID);
        if(victim==null){
        level.setBlockAndUpdate(new BlockPos(100,80,100),net.minecraft.world.level.block.Blocks.DIAMOND_BLOCK.defaultBlockState());
        // A real ServerPlayer is used here: FakePlayer deliberately overrides both damage and death.
        var profile=new GameProfile(UUID.fromString("223987ac-bce5-4726-a38a-aaf100000003"),"ExpeditionVoidDeath");
        victim=players.player(level,profile.getId(),profile.getName());
        victim.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_KEEPINVENTORY).set(false,server);
        // The fixture represents a player already exploring, past the spawn grace period.
        try{var grace=ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");grace.setAccessible(true);grace.setInt(victim,0);}catch(Exception x){throw new RuntimeException(x);}
        victim.invulnerableTime=0;victim.hasChangedDimension();
        victim.setPos(i.entry.getX()+.5,level.getMinBuildHeight()-100,i.entry.getZ()+.5);victim.getInventory().setItem(0,new ItemStack(Items.DIAMOND,3));
        var curios=top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(victim).orElseThrow();curios.reset();
        var feet=curios.getStacksHandler("feet").orElseThrow();feet.getStacks().setStackInSlot(0,new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse("artifacts:aqua_dashers"))));
        test.check(curios.isEquipped(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse("artifacts:aqua_dashers"))),"Void-death victim wears a real Curios artifact");
        ExpeditionData.get(server).assignments.put(victim.getUUID(),i.id);
        bodyObserver=e->{if(e.getEntity() instanceof CorpseEntity body)spawned.add(body);};
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,bodyObserver);
        return false;
        }
        var voidDamage=level.damageSources().fellOutOfWorld();
        if(victim.isAlive()){
            if(++voidTicks>2400)throw new AssertionError("Void/PlayerRevive death did not finish after two real minutes; health="+victim.getHealth());
            // Native connection.tick normally invokes doTick; our socketless connection omits
            // it. Restore that part for this actor so actual void checks and PlayerRevive's
            // player-tick bleed-out timer progress normally, without forced death or config edits.
            victim.doTick();
            if(net.neoforged.fml.ModList.get().isLoaded("playerrevive"))try{
                boolean bleeding=(boolean)Class.forName("team.creative.playerrevive.server.PlayerReviveServer").getMethod("isBleeding",net.minecraft.world.entity.player.Player.class).invoke(null,victim);
                if(bleeding&&!reviveSeen){reviveSeen=true;test.check(true,"PlayerRevive receives the void knockout before final death");}
            }catch(Exception x){throw new RuntimeException(x);}
            if(voidTicks%200==0)com.mojang.logging.LogUtils.getLogger().info("[CORPSE_PROBE] tick={} health={} invulnerable={} changing={}",voidTicks,victim.getHealth(),victim.isInvulnerableTo(voidDamage),victim.isChangingDimension());
            if(victim.isAlive())return false;
        }
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(bodyObserver);
        test.check(victim.isDeadOrDying(),"Void damage kills a survival player");
        CorpseEntity corpse=null;for(var entity:level.getAllEntities())if(entity instanceof CorpseEntity c&&c.getDeath()!=null&&c.getDeath().getPlayerUUID().equals(victim.getUUID()))corpse=c;
        if(corpse==null&&!spawned.isEmpty())corpse=spawned.getFirst();
        test.check(corpse!=null,"Corpse creates a body for the void death");
        test.check(corpse.getY()>=level.getMinBuildHeight()+2,"Void corpse is relocated to the real entrance floor");
        corpseId=corpse.getUUID();
        var loose=new ItemEntity(level,i.entry.getX()+.5,i.entry.getY()+1,i.entry.getZ()+.5,new ItemStack(Items.EMERALD,2));loose.setNoGravity(true);loose.setNeverPickUp();level.addFreshEntity(loose);itemId=loose.getUUID();
        // Simulate destruction of the external portal just before the shared deadline expires.
        for(var e:new ArrayList<Entity>(){{server.overworld().getAllEntities().forEach(this::add);}})if(e instanceof PortalEntity p&&i.id.equals(p.instance))e.discard();
        for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++)server.overworld().setBlockAndUpdate(i.origin.offset(x,-1,z),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        i.expires=System.currentTimeMillis()-1;ExpeditionData.get(server).setDirty();
        return true;
    }
    public void finished(MinecraftServer server,ExpeditionData.Instance i)throws Exception{
        test.check(online.level()==server.overworld(),"Online survivor evacuated before cleanup");
        test.check(online.blockPosition().distSqr(i.origin)<625,"Return contingency stays beside the recorded original portal");
        var corpse=server.overworld().getEntity(corpseId);var loose=server.overworld().getEntity(itemId);
        test.check(corpse instanceof CorpseEntity,"Corpse migrated to the Overworld before cleanup");
        int diamonds=((CorpseEntity)corpse).getDeath().getAllItems().stream().filter(s->s.is(Items.DIAMOND)).mapToInt(ItemStack::getCount).sum();
        test.check(diamonds==3,"Corpse inventory survives dimension migration");
        test.check(((CorpseEntity)corpse).getDeath().getAllItems().stream().filter(s->s.is(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse("artifacts:aqua_dashers")))).mapToInt(ItemStack::getCount).sum()==1,"Equipped Curios artifact survives void death and corpse migration without duplication");
        test.check(loose instanceof ItemEntity e&&e.getItem().is(Items.EMERALD)&&e.getItem().getCount()==2,"Loose items migrated with their stack intact");
        var offline=players.player(server.getLevel(ExpeditionService.VOID),LifecycleChecks.P2,"ExpeditionTestTwo");offline.setPos(i.entry.getX(),i.entry.getY(),i.entry.getZ());
        ExpeditionService.get(server).login(offline);test.check(offline.level()==server.overworld(),"Offline visitor reconnecting after expiry returns to the original origin");
        test.check(server.overworld().getBlockState(new BlockPos(5,-61,5)).is(net.minecraft.world.level.block.Blocks.STONE),"Cleanup preserves normal-world sentinel blocks");
        test.check(server.getLevel(ExpeditionService.VOID).getBlockState(new BlockPos(100,80,100)).is(net.minecraft.world.level.block.Blocks.DIAMOND_BLOCK),"Cleanup preserves another region of the expedition dimension");
        test.check(server.getLevel(ExpeditionService.VOID).getBlockState(i.entry.below()).isAir(),"Expired dungeon blocks were actually cleared");
        for(var l:server.getAllLevels())for(var entity:l.getAllEntities())if(entity instanceof PortalEntity p&&i.id.equals(p.instance))throw new AssertionError("Closed gateway still exists");
        test.check(true,"All three expired portals are removed");
        online.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);offline.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        var data=ExpeditionData.get(server);ExpeditionConfig.AUTOMATIC.set(true);data.nextSpawn=System.currentTimeMillis()-1;
        com.mojang.logging.LogUtils.getLogger().info("[AUTO_PROBE] players={} active={} enabled={} structures={}",server.getPlayerList().getPlayers().stream().map(p->p.getGameProfile().getName()+":"+p.level().dimension().location()+":"+p.isSpectator()).toList(),data.instances.values().stream().filter(ExpeditionData.Instance::active).count(),ExpeditionConfig.AUTOMATIC.get(),ExpeditionConfig.STRUCTURES.get());
        var probeX=online.getBlockX()+256;var probeZ=online.getBlockZ();var probe=new BlockPos(probeX,server.overworld().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,probeX,probeZ),probeZ);
        com.mojang.logging.LogUtils.getLogger().info("[AUTO_PROBE] floor={} pos={} safe={} air={}",server.overworld().getBlockState(probe.below()),probe,SafeRoute.safe(server.overworld(),probe),SafeRoute.air(server.overworld(),probe.above(3)));
    }
    public boolean automaticFinished(MinecraftServer server)throws Exception{
        var data=ExpeditionData.get(server);var generated=data.instances.values().stream().filter(ExpeditionData.Instance::active).findFirst().orElse(null);if(generated==null)return false;
        test.check(generated.state==ExpeditionData.State.PREPARING&&SafeRoute.safe(server.overworld(),generated.origin),"Automatic portal scheduling finds a safe original-world floor with Arcane Ward installed");
        long delay=data.nextSpawn-System.currentTimeMillis();test.check(delay>=29*60000L&&delay<=60*60000L,"Automatic attempts retain the configured 30–60 minute interval");
        ExpeditionConfig.AUTOMATIC.set(false);ExpeditionService.get(server).close(generated,"Automatic scheduling test complete");ExpeditionService.get(server).tick();
        test.check(!generated.active(),"A cancelled preparation releases its global expedition slot");
        Files.delete(RECORD);
        return true;
    }
}
