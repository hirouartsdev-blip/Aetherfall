package dev.aetherfall.expeditions.smoke;

import dev.aetherfall.expeditions.*;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Fast collision regression; uses a real player and floor, without generating a dungeon. */
public final class PortalCollisionChecks {
    private PortalCollisionChecks(){}

    public static void run(ExpeditionSmoke test,MinecraftServer server){
        var data=ExpeditionData.get(server);var service=ExpeditionService.get(server);var level=server.getLevel(ExpeditionService.VOID);
        test.check(level!=null&&data.instances.values().stream().noneMatch(ExpeditionData.Instance::active),"Collision fixture starts with no other active expedition");
        var i=new ExpeditionData.Instance();i.structure="dungeoncrawl:dungeon";i.difficulty=1;i.index=data.nextIndex++;
        i.origin=new BlockPos(0,-60,0);i.entry=new BlockPos(i.centerX(),97,i.centerZ());i.end=i.entry.offset(0,0,4);
        i.bounds=new BoundingBox(i.centerX()-6,96,i.centerZ()-6,i.centerX()+6,101,i.centerZ()+6);
        i.opened=System.currentTimeMillis();i.expires=i.opened+3600000;i.state=ExpeditionData.State.OPEN;
        var actors=new LifecycleChecks(test);ServerPlayer actor=null;
        data.instances.put(i.id,i);data.setDirty();
        try{
            for(int x=-6;x<=6;x++)for(int z=-6;z<=6;z++)level.setBlockAndUpdate(i.entry.offset(x,-1,z),Blocks.STONE.defaultBlockState());
            service.ensurePortals(i);
            // Only the existing Overworld entity chunk must be ready. Return portals may load later.
            var outside=LifecycleChecks.portal(server.overworld(),i,0);
            test.check(outside.ready(),"Outside collision fixture portal is ready");
            actor=actors.player(server.overworld(),UUID.fromString("223987ac-bce5-4726-a38a-aaf100000098"),"PortalCollision");
            actor.setPos(outside.position());
            test.check(outside.getBoundingBox().intersects(actor.getBoundingBox()),"Real player intersects the outside portal trigger volume");
            outside.tick();
            test.check(actor.level()==level&&i.contains(actor.blockPosition()),"Portal entity tick detects player contact and teleports into the void destination");
            test.check(i.id.equals(data.assignments.get(actor.getUUID()))&&i.visitors.contains(actor.getUUID()),"Collision entry records the player's linked expedition");
            test.check(SafeRoute.safe(level,actor.blockPosition()),"Collision teleport arrives on the fixture's real safe floor");
        }finally{
            if(actor!=null){
                try{if(actor.level()==level)service.returnPlayer(actor,i);}
                finally{actors.disconnect(actor);data.assignments.remove(actor.getUUID());}
            }
            service.close(i,"Fim do teste de colisao");i.state=ExpeditionData.State.CLOSED;data.instances.remove(i.id);
            for(var other:server.getAllLevels())for(var entity:other.getAllEntities())if(entity instanceof PortalEntity portal&&i.id.equals(portal.instance))portal.discard();
            for(int x=-6;x<=6;x++)for(int z=-6;z<=6;z++)level.setBlockAndUpdate(i.entry.offset(x,-1,z),Blocks.AIR.defaultBlockState());
            data.setDirty();server.overworld().getDataStorage().save();
        }
    }
}
