package dev.aetherfall.expeditions;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.flat.*;
import net.minecraft.world.level.levelgen.structure.*;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/** Native plans retain their original rooms, spawners, chest tables and template processors. */
public final class NativeAdapter {
    public record Layout(java.util.function.Function<ExpeditionData.Instance,BlockPos> entrance,
                         java.util.function.Function<ExpeditionData.Instance,List<BoundingBox>> finalRooms,
                         java.util.function.Consumer<CompoundTag> normalizeNativePlan) {}
    private static final java.util.concurrent.ConcurrentMap<String,Layout> LAYOUTS=new java.util.concurrent.ConcurrentHashMap<>();
    static {
        registerLayout("dungeoncrawl:dungeon",new Layout(NativeAdapter::builtInEntry,NativeAdapter::builtInFinalRooms,t->{}));
        registerLayout("dungeons_arise:bandit_towers",new Layout(NativeAdapter::builtInEntry,NativeAdapter::builtInFinalRooms,t->{}));
    }
    /** Extension point for mod-specific native generators; register before opening expeditions. */
    public static void registerLayout(String structureId,Layout layout){
        var id=ResourceLocation.tryParse(structureId);if(id==null||id.getNamespace().equals("minecraft"))throw new IllegalArgumentException("Only mod dungeon IDs are accepted");
        Objects.requireNonNull(layout);Objects.requireNonNull(layout.entrance());Objects.requireNonNull(layout.finalRooms());Objects.requireNonNull(layout.normalizeNativePlan());
        if(LAYOUTS.putIfAbsent(structureId,layout)!=null)throw new IllegalArgumentException("Adapter already registered: "+structureId);
    }
    public static final ThreadLocal<Boolean> PLACING=ThreadLocal.withInitial(()->false);
    public record Plan(CompoundTag tag, BoundingBox bounds) {}
    public static boolean supported(String id){return LAYOUTS.containsKey(id);}
    public static String displayName(String id){return switch(id){case "dungeoncrawl:dungeon"->"Masmorra Profunda";case "dungeons_arise:bandit_towers"->"Torres dos Bandidos";default->id.substring(id.indexOf(':')+1).replace('_',' ');};}
    public static FlatLevelSource reference(ServerLevel level){
        var settings=new FlatLevelGeneratorSettings(Optional.of(HolderSet.empty()),level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(net.minecraft.world.level.biome.Biomes.PLAINS),List.of());
        settings.getLayersInfo().add(new FlatLayerInfo(1,Blocks.BEDROCK));settings.getLayersInfo().add(new FlatLayerInfo(159,Blocks.STONE));settings.getLayersInfo().add(new FlatLayerInfo(1,Blocks.GRASS_BLOCK));settings.updateLayers();return new FlatLevelSource(settings);
    }
    public static Plan plan(ServerLevel level,ExpeditionData.Instance i){
        if(!supported(i.structure))throw new IllegalArgumentException("Adaptador nao validado: "+i.structure);
        var structure=level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(ResourceLocation.parse(i.structure));
        if(structure==null)throw new IllegalArgumentException("Estrutura nao instalada: "+i.structure);
        var gen=reference(level);var chunk=new ChunkPos(i.centerX()>>4,i.centerZ()>>4);
        var start=structure.generate(level.registryAccess(),gen,gen.getBiomeSource(),level.getChunkSource().randomState(),level.getStructureManager(),i.id.getMostSignificantBits(),chunk,0,level,b->true);
        if(!start.isValid())throw new IllegalStateException("Gerador recusou a estrutura");
        if(start.getPieces().size()>ExpeditionConfig.MAX_PIECES.get())throw new IllegalStateException("Estrutura excede limite de pecas");
        var tag=start.createTag(StructurePieceSerializationContext.fromLevel(level),chunk);
        // Dungeon Crawl uses a 0..512 entrance sentinel and normally reads the surface during placement.
        // Fix only this instance's serialized entrance, without changing the generator's global settings.
        if(i.structure.equals("dungeoncrawl:dungeon"))for(var child:tag.getList("Children",Tag.TAG_COMPOUND)){
            var p=(CompoundTag)child;if(p.getString("id").equals("dungeoncrawl:entrance")){
                p.putInt("SurfaceHeight",97);var b=p.getIntArray("BB");b[1]=Math.min(p.getInt("y"),97);b[4]=128;p.putIntArray("BB",b);
            }
        }
        LAYOUTS.get(i.structure).normalizeNativePlan().accept(tag);
        var boxes=new ArrayList<BoundingBox>();
        for(var child:tag.getList("Children",Tag.TAG_COMPOUND)){var bb=((CompoundTag)child).getIntArray("BB");boxes.add(new BoundingBox(bb[0],bb[1],bb[2],bb[3],bb[4],bb[5]));}
        var b=BoundingBox.encapsulatingBoxes(boxes).orElseThrow();
        if(b.getXSpan()>ExpeditionConfig.MAX_WIDTH.get() || b.getZSpan()>ExpeditionConfig.MAX_WIDTH.get() || b.minY()<-60 || b.maxY()>300)throw new IllegalStateException("Estrutura fora dos limites seguros: "+b);
        return new Plan(tag,b);
    }
    public static StructureStart restore(ServerLevel level,ExpeditionData.Instance i){return StructureStart.loadStaticStart(StructurePieceSerializationContext.fromLevel(level),i.plan,i.id.getMostSignificantBits());}
    public static List<ChunkPos> chunks(ExpeditionData.Instance i){
        var list=new ArrayList<ChunkPos>();for(int x=(i.bounds.minX()-24)>>4;x<=(i.bounds.maxX()+24)>>4;x++)for(int z=(i.bounds.minZ()-24)>>4;z<=(i.bounds.maxZ()+24)>>4;z++)list.add(new ChunkPos(x,z));return list;
    }
    public static void place(ServerLevel level,ExpeditionData.Instance i,StructureStart start,ChunkPos chunk){
        var access=level.getChunk(chunk.x,chunk.z);
        if(chunk.equals(start.getChunkPos()))level.structureManager().setStartForStructure(SectionPos.of(chunk,0),start.getStructure(),start,access);
        if(start.getBoundingBox().intersects(chunk.getMinBlockX(),chunk.getMinBlockZ(),chunk.getMaxBlockX(),chunk.getMaxBlockZ()))access.addReferenceForStructure(start.getStructure(),start.getChunkPos().toLong());
        PLACING.set(true);
        try {start.placeInChunk(level,level.structureManager(),reference(level),RandomSource.create(i.id.getLeastSignificantBits() ^ chunk.toLong()),new BoundingBox(chunk.getMinBlockX(),-64,chunk.getMinBlockZ(),chunk.getMaxBlockX(),319,chunk.getMaxBlockZ()),chunk);}
        finally {PLACING.remove();}
    }
    public static BlockPos entryTarget(ExpeditionData.Instance i){
        return LAYOUTS.get(i.structure).entrance().apply(i);
    }
    private static BlockPos builtInEntry(ExpeditionData.Instance i){
        if(i.structure.equals("dungeoncrawl:dungeon")){
            BlockPos entrance=new BlockPos(i.centerX(),73,i.centerZ());
            for(var child:i.plan.getList("Children",Tag.TAG_COMPOUND)){var p=(CompoundTag)child;if(p.getString("id").equals("dungeoncrawl:entrance"))entrance=new BlockPos(p.getInt("x")+4,p.getInt("y")-8,p.getInt("z")+4);}
            BlockPos best=null;double distance=Double.MAX_VALUE;
            for(var child:i.plan.getList("Children",Tag.TAG_COMPOUND)){var p=(CompoundTag)child;if(p.getInt("stage")==0&&p.getString("id").equals("dungeoncrawl:node_room")){
                var b=p.getIntArray("BB");var center=new BlockPos((b[0]+b[3])/2,b[1]+1,(b[2]+b[5])/2);double d=center.distSqr(entrance);if(d<distance){distance=d;best=center;}
            }}if(best!=null)return best;throw new IllegalStateException("Primeira sala nativa nao encontrada");
        }
        // Bandit Towers: the generator's first piece is the initial crossing in the tower network.
        var p=i.plan.getList("Children",Tag.TAG_COMPOUND).getCompound(0);var b=p.getIntArray("BB");return new BlockPos((b[0]+b[3])/2,b[1]+1,b[2]+1);
    }
    public static boolean finalArea(ExpeditionData.Instance i,BlockPos pos){
        return finalAreas(i).stream().anyMatch(b->b.isInside(pos));
    }
    public record StairConnection(BoundingBox bounds,int lowerFloor,int upperFloor) {}
    /** The paired authored spiral stair models are native vertical graph edges. Their narrow
     * inner turns cannot always be represented by a block-center walking sample. */
    public static List<StairConnection> stairConnections(ExpeditionData.Instance i){
        var result=new ArrayList<StairConnection>();if(!i.structure.equals("dungeoncrawl:dungeon"))return result;
        var pieces=i.plan.getList("Children",Tag.TAG_COMPOUND);
        for(var raw:pieces){var top=(CompoundTag)raw;if(!top.getString("model").endsWith("/stairs_top"))continue;var a=top.getIntArray("BB");
            for(var other:pieces){var bottom=(CompoundTag)other;if(!bottom.getString("model").endsWith("/stairs_bottom"))continue;var b=bottom.getIntArray("BB");
                if(a[0]==b[0]&&a[2]==b[2]&&a[3]==b[3]&&a[5]==b[5]&&a[1]-b[1]==9)result.add(new StairConnection(new BoundingBox(a[0],b[1],a[2],a[3],a[4],a[5]),b[1]+1,a[1]+1));
            }
        }return result;
    }
    public static List<BoundingBox> finalAreas(ExpeditionData.Instance i){
        return LAYOUTS.get(i.structure).finalRooms().apply(i);
    }
    private static List<BoundingBox> builtInFinalRooms(ExpeditionData.Instance i){
        var result=new ArrayList<BoundingBox>();
        var children=i.plan.getList("Children",Tag.TAG_COMPOUND);
        if(i.structure.equals("dungeoncrawl:dungeon")){
            int deepest=0;for(var t:children)deepest=Math.max(deepest,((CompoundTag)t).getInt("stage"));
            for(var t:children){var p=(CompoundTag)t;if(p.getInt("stage")==deepest && (p.getBoolean("lootRoom") || p.getString("model").contains("loot_room") || p.getString("model").contains("treasure")))result.add(box(p));}
            return result;
        }
        // Native side closets are too low for a return gateway. Use the upper main tower floors.
        int threshold=i.bounds.minY()+(int)(i.bounds.getYSpan()*.6);
        for(var t:children){var p=(CompoundTag)t;var s=p.getCompound("pool_element").getString("location");var b=box(p);if(s.contains("bandit_towers_part_")&&b.maxY()>threshold){result.add(new BoundingBox(b.minX(),Math.max(b.minY(),threshold),b.minZ(),b.maxX(),b.maxY(),b.maxZ()));}}return result;
    }
    private static BoundingBox box(CompoundTag p){var b=p.getIntArray("BB");return new BoundingBox(b[0],b[1]+1,b[2],b[3],Math.max(b[1]+1,b[4]-1),b[5]);}
    private static boolean inside(int[] b,BlockPos p){return b.length==6 && p.getX()>=b[0] && p.getX()<=b[3] && p.getY()>=b[1] && p.getY()<=b[4]+1 && p.getZ()>=b[2] && p.getZ()<=b[5];}
}
