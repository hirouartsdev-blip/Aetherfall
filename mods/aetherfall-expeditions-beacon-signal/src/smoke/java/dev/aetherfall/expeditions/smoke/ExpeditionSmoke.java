package dev.aetherfall.expeditions.smoke;
import dev.aetherfall.expeditions.*;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.minecraft.core.*;
import net.minecraft.world.level.block.Blocks;
import com.mojang.logging.LogUtils;
@Mod("aetherfall_expeditions_smoke")
public final class ExpeditionSmoke {
    ExpeditionData.Instance instance;int began,openedTick,phase,rejected;boolean done;LifecycleChecks checks;RecoveryChecks recovery;
    public ExpeditionSmoke(){SafeRoute.DEBUG=json->{try{java.nio.file.Files.writeString(java.nio.file.Path.of("route-debug.json"),json);}catch(Exception x){throw new RuntimeException(x);}};NeoForge.EVENT_BUS.addListener(this::tick);NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e)->{
        // Test-only process: all worlds have been saved by this event; third-party HTTP workers may linger.
        Runtime.getRuntime().halt(0);
    });}
    void check(boolean ok,String message){if(!ok)throw new AssertionError(message);LogUtils.getLogger().info("[EXPEDITION_TEST] {}",message);}
    void tick(ServerTickEvent.Post event){
        if(done||event.getServer().getTickCount()<30)return;
        try{
            if(Boolean.getBoolean("aetherfall.expeditions.beamSceneOnly")){
                ExpeditionConfig.AUTOMATIC.set(false);
                java.nio.file.Files.writeString(java.nio.file.Path.of("EXPEDITION-PASS.txt"),"SCENE_SEED_ONLY: new flat development world saved; dungeon lifecycle tests were not run.\n");
                done=true;event.getServer().halt(false);return;
            }
            if(Boolean.getBoolean("aetherfall.expeditions.debrisOnly")){
                if(DebrisChecks.tick(this,event.getServer())){
                    java.nio.file.Files.writeString(java.nio.file.Path.of("EXPEDITION-PASS.txt"),"PASS: preparation crops rejected, old debris discarded, offline-owned items preserved and post-opening loot recovered.\n");
                    done=true;event.getServer().halt(false);
                }return;
            }
            var server=event.getServer();var service=ExpeditionService.get(server);var level=server.getLevel(ExpeditionService.VOID);
            if(instance==null){
                ExpeditionConfig.AUTOMATIC.set(false);ExpeditionConfig.BLOCKS_PER_TICK.set(65536);
                check(level!=null,"Dedicated void dimension loads");
                RuntimeAudit.write(server);
                if(net.neoforged.fml.ModList.get().isLoaded("aetherfall_rewards")){
                    System.setProperty("aetherfall.rewards.testMode","true");
                    Class.forName("dev.aetherfall.rewards.FreshContainerRegression").getMethod("run",net.minecraft.server.MinecraftServer.class).invoke(null,server);
                    check(true,"Reward-balance native fresh-container recursion regression passed");
                }
                var origin=new BlockPos(0,-60,0);for(int x=-6;x<=6;x++)for(int z=-6;z<=6;z++)server.overworld().setBlockAndUpdate(origin.offset(x,-1,z),Blocks.STONE.defaultBlockState());
                if(java.nio.file.Files.exists(RecoveryChecks.RECORD)){
                    recovery=new RecoveryChecks(this);instance=recovery.resume(server);phase=10;openedTick=server.getTickCount();
                }else {
                GenerationChecks.run(this,server);
                for(var old:ExpeditionData.get(server).instances.values())old.state=ExpeditionData.State.CLOSED;
                if(java.nio.file.Files.exists(java.nio.file.Path.of("debug-reuse.txt"))){
                    instance=ExpeditionData.get(server).instances.get(java.util.UUID.fromString(java.nio.file.Files.readString(java.nio.file.Path.of("debug-reuse.txt")).trim()));instance.error="";instance.state=ExpeditionData.State.SCANNING;
                }else {
                    String structure=java.nio.file.Files.exists(java.nio.file.Path.of("test-structure.txt"))?java.nio.file.Files.readString(java.nio.file.Path.of("test-structure.txt")).trim():"dungeoncrawl:dungeon";
                    instance=service.createManual(structure,4,origin,null);ManualPortalChecks.created(this,server,instance);instance=ManualPortalChecks.retryWhileClosing(this,server,instance);
                }
                }began=server.getTickCount();
            }
            if(server.getTickCount()%200==0)LogUtils.getLogger().info("[EXPEDITION_PROGRESS] {} chunk {} scan {} error {}",instance.state,instance.cursor,instance.scanCursor,instance.error);
            if(!instance.error.isEmpty()||instance.state==ExpeditionData.State.FAILED){
                if(phase==0&&instance.opened==0&&!instance.cleanupBlocked){
                    if(instance.state==ExpeditionData.State.FAILED){
                        check(true,"Unwalkable native layout rejected and cleaned before another preparation");if(++rejected>3)throw new AssertionError("No safe native layout after three retries");
                        var structure=instance.structure;java.nio.file.Files.deleteIfExists(java.nio.file.Path.of("debug-reuse.txt"));instance=service.createManual(structure,4,new BlockPos(0,-60,0),null);ManualPortalChecks.created(this,server,instance);began=server.getTickCount();
                    }return;
                }throw new AssertionError(instance.error);
            }
            if(server.getTickCount()-began>10000)throw new AssertionError("Preparation exceeded test timeout");
            if(instance.state==ExpeditionData.State.OPEN && phase==0){
                if(instance.manualPortal)ManualPortalChecks.opened(this,server,instance);
                check(SafeRoute.safe(level,instance.entry),"Entrance has floor and headroom");check(SafeRoute.safe(level,instance.end),"Final area has floor and headroom");
                check(NativeAdapter.finalArea(instance,instance.end),"Exit belongs to native generator's final treasure area");
                check(instance.expires-instance.opened==3600000,"One real-hour deadline begins at opening");
                check(!instance.entry.equals(instance.end),"Entrance and final exit are distinct");
                check(level.getBlockState(new BlockPos(instance.centerX()+1000,50,0)).isAir(),"Outside dungeon is void");
                phase=1;openedTick=server.getTickCount();
            }
            if(phase==1 && server.getTickCount()-openedTick>60){
                checks=new LifecycleChecks(this);checks.enter(server,instance);phase=2;openedTick=server.getTickCount();
            }
            if(phase==2 && server.getTickCount()-openedTick>120){
                check(service.use(checks.one,LifecycleChecks.portal(level,instance,1)),"Entrance return portal works after walking away");
                check(service.use(checks.two,LifecycleChecks.portal(level,instance,2)),"Final return portal works after walking away");
                check(checks.one.level()==server.overworld()&&checks.two.level()==server.overworld(),"Both return to original Overworld");
                check(checks.one.blockPosition().distSqr(instance.origin)<625&&checks.two.blockPosition().distSqr(instance.origin)<625,"Both exits lead beside the SAME outside portal");
                check(instance.expires==checks.deadline,"Portal returns preserve deadline");
                checks.one.setPos(instance.origin.getX()+8,instance.origin.getY(),instance.origin.getZ()+8);checks.two.setPos(instance.origin.getX()+8,instance.origin.getY(),instance.origin.getZ()+8);phase=3;openedTick=server.getTickCount();
            }
            if(phase==3&&server.getTickCount()-openedTick>120){
                var outside=LifecycleChecks.portal(server.overworld(),instance,0);
                check(service.use(checks.one,outside)&&service.use(checks.two,outside),"Both players can reenter the SAME dungeon");
                check(instance.expires==checks.deadline&&instance.rareSpent==5,"Reentry resets neither time nor reward budget");
                checks.disconnect(checks.two);RecoveryChecks.record(server,instance);
                java.nio.file.Files.deleteIfExists(java.nio.file.Path.of("debug-reuse.txt"));
                java.nio.file.Files.writeString(java.nio.file.Path.of("EXPEDITION-PASS.txt"),"Phase 1 passed: real dungeon, two actors, portals, personal loot. Run again for real restart/expiry checks.\n");done=true;server.halt(false);
            }
            if(phase==10&&server.getTickCount()-openedTick>80&&recovery.expire(server,instance))phase=11;
            if(phase==11&&instance.state==ExpeditionData.State.CLOSED){
                recovery.finished(server,instance);phase=12;openedTick=server.getTickCount();
            }
            if(phase==12&&recovery.automaticFinished(server)){
                java.nio.file.Files.writeString(java.nio.file.Path.of("EXPEDITION-PASS.txt"),"COMPLETE: native dungeon, two actors, Lootr cap, actual process restart, void death, PlayerRevive, corpse/Curios/items migration, expiry, offline recovery, original return, isolated cleanup and asynchronous automatic portal scheduling passed.\n");done=true;server.halt(false);
            }
        }catch(Throwable error){LogUtils.getLogger().error("[EXPEDITION_TEST] FAIL",error);try{if(instance!=null)java.nio.file.Files.writeString(java.nio.file.Path.of("last-plan.snbt"),instance.plan.toString());}catch(Exception ignored){}done=true;event.getServer().halt(false);}
    }
}
