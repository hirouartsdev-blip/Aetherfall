package dev.aetherfall.expeditions;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;

/** Walk graph samples half-block elevations and crouching headroom, including native slab corridors. */
public final class SafeRoute {
    public static java.util.function.Consumer<String> DEBUG;
    private final Set<Long> floors=new HashSet<>(),seen=new HashSet<>();
    private final ArrayDeque<Long> queue=new ArrayDeque<>();
    private final ServerLevel level;
    private final ExpeditionData.Instance i;
    private final List<BoundingBox> finalAreas;
    private final Map<Long,List<Long>> nativeStairs=new HashMap<>();
    private long cursor;
    private boolean scanned,started;
    private BlockPos entry,end;
    public int visited;
    public SafeRoute(ServerLevel level,ExpeditionData.Instance i){this.level=level;this.i=i;finalAreas=NativeAdapter.finalAreas(i);}
    public static boolean air(ServerLevel l,BlockPos p){var s=l.getBlockState(p);return !hazard(s)&&!(s.getBlock() instanceof BasePressurePlateBlock)&&!(s.getBlock() instanceof TripWireBlock)&&s.getFluidState().isEmpty()&&(s.getCollisionShape(l,p).isEmpty()||(s.getBlock() instanceof DoorBlock&&!s.is(Blocks.IRON_DOOR)));}
    public static boolean safe(ServerLevel l,BlockPos p){
        var floor=p.below();var s=l.getBlockState(floor);
        return !hazard(s)&&s.getFluidState().isEmpty()&&s.isFaceSturdy(l,floor,Direction.UP)&&air(l,p)&&air(l,p.above())&&air(l,p.above(2));
    }
    private static boolean hazard(BlockState s){return s.is(Blocks.FIRE)||s.is(Blocks.SOUL_FIRE)||s.is(Blocks.MAGMA_BLOCK)||s.is(Blocks.CAMPFIRE)||s.is(Blocks.SOUL_CAMPFIRE)||s.is(Blocks.CACTUS)||s.is(Blocks.POWDER_SNOW)||s.is(Blocks.SWEET_BERRY_BUSH)||s.is(Blocks.POINTED_DRIPSTONE);}
    private boolean portalSpace(BlockPos p){return safe(level,p)&&safe(level,p.east())&&safe(level,p.west())&&safe(level,p.north())&&safe(level,p.south());}
    private boolean walkable(BlockPos floor,double elevation){
        double feet=floor.getY()+elevation;
        var body=new AABB(.2,feet,.2,.8,feet+1.5,.8);
        var support=new AABB(.2,feet-.03,.2,.8,feet+.001,.8);
        var state=level.getBlockState(floor);if(hazard(state)||!state.getFluidState().isEmpty())return false;
        boolean supported=false;for(var box:state.getCollisionShape(level,floor).toAabbs())if(box.move(0,floor.getY(),0).intersects(support)){supported=true;break;}
        if(!supported&&!state.is(net.minecraft.tags.BlockTags.CLIMBABLE))return false;
        for(int y=(int)Math.floor(feet);y<Math.ceil(feet+1.5);y++){
            var p=new BlockPos(floor.getX(),y,floor.getZ());var s=level.getBlockState(p);if(!s.getFluidState().isEmpty()||hazard(s))return false;
            // Native Dungeon Crawl prison gates require interaction/mining with ordinary tools.
            // Gate cells participate in the route, but portalSpace still requires completely clear air.
            if(s.getBlock() instanceof DoorBlock || s.getBlock() instanceof FenceGateBlock || s.getBlock() instanceof TrapDoorBlock || s.is(Blocks.IRON_BARS))continue;
            for(var box:s.getCollisionShape(level,p).toAabbs())if(box.move(0,y,0).intersects(body))return false;
        }
        return true;
    }
    private static BlockPos physical(BlockPos node){return new BlockPos(node.getX(),Math.floorDiv(node.getY(),2),node.getZ());}
    private static long node(BlockPos physical){return new BlockPos(physical.getX(),physical.getY()*2,physical.getZ()).asLong();}
    public boolean step(int budget){
        var b=i.bounds;int w=b.getXSpan(),d=b.getZSpan(),minY=Math.max(-60,b.minY()),h=Math.min(303,b.maxY()+4)-minY;long volume=(long)w*d*h;
        if(!scanned){
            for(int n=0;n<budget&&cursor<volume;n++,cursor++){
                int x=(int)(cursor%w)+b.minX(),z=(int)((cursor/w)%d)+b.minZ(),y=(int)(cursor/((long)w*d))+minY;var p=new BlockPos(x,y,z);
                var s=level.getBlockState(p);if(s.isAir())continue;
                if(walkable(p,1))floors.add(new BlockPos(x,2*y+2,z).asLong());
                if(walkable(p,.5))floors.add(new BlockPos(x,2*y+1,z).asLong());
                var shape=s.getCollisionShape(level,p);if(!shape.isEmpty()){double top=shape.max(Direction.Axis.Y);if(top>0&&top<1&&top!=.5&&walkable(p,top))floors.add(new BlockPos(x,2*y+(int)Math.ceil(top*2),z).asLong());}
                if(s.is(net.minecraft.tags.BlockTags.CLIMBABLE)&&air(level,p.above()))floors.add(new BlockPos(x,2*y,z).asLong());
            }
            if(cursor<volume)return false;scanned=true;
        }
        if(!started){
            for(var connection:NativeAdapter.stairConnections(i)){
                int stairBlocks=0;for(var pos:BlockPos.betweenClosed(connection.bounds().minX(),connection.bounds().minY(),connection.bounds().minZ(),connection.bounds().maxX(),connection.bounds().maxY(),connection.bounds().maxZ()))if(level.getBlockState(pos).getBlock() instanceof StairBlock)stairBlocks++;
                if(stairBlocks<8)continue; // Require the actual native staircase, never invent a floor/link.
                var lower=new ArrayList<Long>();var upper=new ArrayList<Long>();
                for(long key:floors){var n=BlockPos.of(key);if(n.getY()%2!=0)continue;var pos=physical(n);if(!connection.bounds().isInside(pos))continue;
                    if(pos.getY()==connection.lowerFloor())lower.add(key);if(pos.getY()==connection.upperFloor())upper.add(key);
                }
                if(DEBUG!=null)com.mojang.logging.LogUtils.getLogger().info("[NATIVE_STAIRS] {} blocks={} lower={} upper={}",connection,stairBlocks,lower.size(),upper.size());
                if(!lower.isEmpty()&&!upper.isEmpty()){for(long key:lower)nativeStairs.computeIfAbsent(key,k->new ArrayList<>()).addAll(upper);for(long key:upper)nativeStairs.computeIfAbsent(key,k->new ArrayList<>()).addAll(lower);}
            }
            var target=NativeAdapter.entryTarget(i);entry=floors.stream().map(BlockPos::of).filter(p->p.getY()%2==0).map(SafeRoute::physical).filter(this::portalSpace).min(Comparator.comparingDouble(p->p.distSqr(target))).orElseThrow(()->new IllegalStateException("Nenhuma entrada segura"));
            queue.add(node(entry));seen.add(node(entry));started=true;
        }
        for(int n=0;n<budget&&!queue.isEmpty();n++){
            var current=BlockPos.of(queue.remove());var p=physical(current);visited++;
            if(current.getY()%2==0&&finalAreas.stream().anyMatch(box->box.isInside(p))&&portalSpace(p)&&p.distSqr(entry)>256&&(end==null||!i.structure.equals("dungeons_arise:bandit_towers")||p.getY()>=end.getY()))end=p;
            for(var dir:Direction.Plane.HORIZONTAL)for(int half=-2;half<=2;half++){
                var next=current.relative(dir).offset(0,half,0);long key=next.asLong();if(floors.contains(key)&&seen.add(key))queue.add(key);
            }
            for(long key:nativeStairs.getOrDefault(current.asLong(),List.of()))if(seen.add(key))queue.add(key);
            // A normal sprint jump can cross one or two missing floor cells. Require real
            // landings at the same elevation and three clear blocks throughout the arc;
            // this recognizes native pit corridors without placing blocks over the void.
            if(current.getY()%2==0&&air(level,p)&&air(level,p.above())&&air(level,p.above(2)))for(var dir:Direction.Plane.HORIZONTAL)for(int distance=2;distance<=3;distance++){
                boolean clear=true;for(int step=1;step<=distance;step++){var mid=p.relative(dir,step);if(!air(level,mid)||!air(level,mid.above())||!air(level,mid.above(2))){clear=false;break;}}
                var next=current.relative(dir,distance);long key=next.asLong();if(clear&&floors.contains(key)&&seen.add(key))queue.add(key);
            }
            if(level.getBlockState(p).is(net.minecraft.tags.BlockTags.CLIMBABLE)||level.getBlockState(p.below()).is(net.minecraft.tags.BlockTags.CLIMBABLE))for(int dy:new int[]{-2,2}){
                var next=current.offset(0,dy,0);if(floors.contains(next.asLong())&&seen.add(next.asLong()))queue.add(next.asLong());
            }
        }
        if(!queue.isEmpty())return false;
        if(end==null){
            if(DEBUG!=null){var cells=new ArrayList<Object>();for(int z=entry.getZ()-35;z<=entry.getZ()+35;z++)for(int x=entry.getX()-35;x<=entry.getX()+35;x++)for(int y=entry.getY()-2;y<=entry.getY()+3;y++){
                var at=new BlockPos(x,y,z);cells.add(List.of(x,y,z,net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(at).getBlock()).toString(),seen.contains(node(at)),floors.contains(node(at))));
            }DEBUG.accept(new com.google.gson.Gson().toJson(Map.of("entry",List.of(entry.getX(),entry.getY(),entry.getZ()),"cells",cells)));}
            var heights=new TreeMap<Integer,Integer>();for(long key:seen)heights.merge(physical(BlockPos.of(key)).getY(),1,Integer::sum);throw new IllegalStateException("Area final sem rota comprovada: entrada "+entry+", visitadas "+visited+", pisos "+floors.size()+", alturas "+heights);
        }
        i.entry=entry;i.end=end;return true;
    }
}
