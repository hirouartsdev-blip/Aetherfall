package dev.aetherfall.expeditions.smoke;

import com.mojang.authlib.GameProfile;
import dev.aetherfall.expeditions.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Exercises the manual command's immediate portal and its transition to the ready dungeon. */
public final class ManualPortalChecks {
    private static final Map<UUID,PortalEntity> PENDING=new HashMap<>();
    private ManualPortalChecks(){}

    public static void created(ExpeditionSmoke test,MinecraftServer server,ExpeditionData.Instance i){
        var data=ExpeditionData.get(server);var service=ExpeditionService.get(server);
        test.check(i.manualPortal&&i.showPreparationPortal()&&!i.open(),"Manual command exposes its preparation portal immediately");
        var portals=portals(server,i);test.check(portals.size()==1&&portals.getFirst().role()==0,"Preparation creates exactly one outside portal, with no premature return portals");
        var outside=portals.getFirst();PENDING.put(i.id,outside);
        test.check(outside.level()==server.overworld()&&outside.position().distanceToSqr(Vec3.atBottomCenterOf(i.origin))<0.000001,"Manual portal appears at the recorded command coordinates");
        test.check(outside.getUUID().equals(outsideId(i))&&!outside.ready()&&!outside.preparation().isBlank(),"Preparation portal has stable identity and a visible non-ready status");
        test.check(i.expires==0&&i.opened==0,"Preparation does not consume the dungeon's one-hour exploration deadline");

        int count=data.instances.size(),nextIndex=data.nextIndex;var plan=i.plan.copy();
        var repeated=service.createManual(i.structure,i.difficulty,i.origin,null);
        portals=portals(server,i);
        test.check(repeated==i&&data.instances.size()==count&&data.nextIndex==nextIndex&&i.plan.equals(plan),"Repeating the manual command reuses the same expedition without another plan or region");
        test.check(portals.size()==1&&portals.getFirst()==outside,"Repeating the manual command preserves the same single portal entity");

        // No player is added to the world or player list: the service must reject before teleporting.
        int playerCount=server.getPlayerList().getPlayerCount(),visitorCount=i.visitors.size();
        var probe=new ServerPlayer(server,server.overworld(),new GameProfile(UUID.fromString("223987ac-bce5-4726-a38a-aaf100000099"),"ManualPortalProbe"),ClientInformation.createDefault());
        probe.connection=new TestConnection(probe);probe.setPos(outside.position());var before=probe.position();
        test.check(!service.use(probe,outside)&&probe.level()==server.overworld()&&probe.position().equals(before),"Touching a preparation portal cannot teleport into an unfinished dungeon");
        test.check(!data.assignments.containsKey(probe.getUUID())&&i.visitors.size()==visitorCount&&server.getPlayerList().getPlayerCount()==playerCount,"Rejected preparation entry creates no visitor assignment or extra online actor");

        try{
            var save=ExpeditionData.Instance.class.getDeclaredMethod("save");save.setAccessible(true);
            var load=ExpeditionData.Instance.class.getDeclaredMethod("load",CompoundTag.class);load.setAccessible(true);
            var restored=(ExpeditionData.Instance)load.invoke(null,((CompoundTag)save.invoke(i)).copy());
            test.check(restored.id.equals(i.id)&&restored.origin.equals(i.origin)&&restored.manualPortal&&restored.showPreparationPortal()&&!restored.open(),"Saved preparation retains the portal identity, coordinates, and closed destination");
        }catch(ReflectiveOperationException e){throw new AssertionError("Manual preparation persistence check failed",e);}
    }

    public static void opened(ExpeditionSmoke test,MinecraftServer server,ExpeditionData.Instance i){
        var portals=portals(server,i);test.check(i.open()&&portals.size()==3,"Ready manual dungeon has exactly three linked portals");
        var outside=LifecycleChecks.portal(server.overworld(),i,0);var original=PENDING.remove(i.id);
        test.check(outside.getUUID().equals(outsideId(i))&&(original==null||outside==original),"Opening activates the original outside portal without replacing its identity");
        test.check(outside.ready()&&outside.preparation().isEmpty()&&outside.remaining()>0,"Opened portal replaces preparation text with the live exploration deadline");
        test.check(portals.stream().filter(p->p.role()==0).count()==1&&portals.stream().filter(p->p.role()==1).count()==1&&portals.stream().filter(p->p.role()==2).count()==1,"Ready dungeon has one entrance and both distinct return portal roles");
    }

    public static ExpeditionData.Instance retryWhileClosing(ExpeditionSmoke test,MinecraftServer server,ExpeditionData.Instance i){
        test.check(i.bounds==null&&i.opened==0,"Queued retry starts before any dungeon blocks or destination exist");
        var service=ExpeditionService.get(server);service.close(i,"Teste de repeticao");
        var queued=service.createManual(i.structure,i.difficulty,i.origin,null);
        test.check(queued==i&&i.retryRequested&&i.showPreparationPortal(),"Repeating during closure queues one retry on the existing expedition");
        var pending=portals(server,i);
        test.check(pending.size()==1&&pending.getFirst().role()==0&&!pending.getFirst().ready(),"Queued retry retains one closed outside portal");
        service.tick();
        var active=ExpeditionData.get(server).instances.values().stream().filter(ExpeditionData.Instance::active).toList();
        test.check(i.state==ExpeditionData.State.CLOSED&&active.size()==1,"Unplanned closure finishes before exactly one replacement expedition is created");
        var next=active.getFirst();
        test.check(!next.id.equals(i.id)&&next.manualPortal&&next.showPreparationPortal()&&!next.open()&&next.opened==0&&next.expires==0,"Queued replacement receives a fresh identity and remains closed without consuming its deadline");
        test.check(portals(server,i).isEmpty(),"Finished attempt leaves no stale outside portal");
        PENDING.remove(i.id);created(test,server,next);return next;
    }

    private static UUID outsideId(ExpeditionData.Instance i){return UUID.nameUUIDFromBytes((i.id+"/portal/0").getBytes(StandardCharsets.UTF_8));}
    private static List<PortalEntity> portals(MinecraftServer server,ExpeditionData.Instance i){
        var result=new ArrayList<PortalEntity>();for(var level:server.getAllLevels())for(var entity:level.getAllEntities())if(entity instanceof PortalEntity portal&&!portal.isRemoved()&&i.id.equals(portal.instance))result.add(portal);return result;
    }
}
