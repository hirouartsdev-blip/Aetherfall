package dev.aetherfall.rewards;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
/** Optional adapter for the separately developed Aetherfall Expeditions v1 API shape. No portal or structure logic. */
public final class ExternalExpeditions {
    private static final java.util.Map<MinecraftServer,java.util.Map<UUID,Integer>> LEGACY=new java.util.WeakHashMap<>();
    static void clear(MinecraftServer server){LEGACY.remove(server);}
    private static Object instance(ServerLevel level,Vec3 position)throws Exception{
        return Class.forName("dev.aetherfall.expeditions.ExpeditionService").getMethod("at",MinecraftServer.class,BlockPos.class).invoke(null,level.getServer(),BlockPos.containing(position));
    }
    private static String state(Object instance)throws Exception{return ((Enum<?>)instance.getClass().getField("state").get(instance)).name();}
    static boolean prepare(RewardEngine engine,ServerLevel level,Vec3 position){
        if(!level.dimension().location().toString().equals("aetherfall_expeditions:void")||!net.neoforged.fml.ModList.get().isLoaded("aetherfall_expeditions"))return true;
        if(position==null)return false;
        try{
            Object instance=instance(level,position);
            if(instance==null)return false;
            boolean building=java.util.Set.of("PLACING","POSTPROCESS","SCANNING").contains(state(instance));
            if(!(Boolean)instance.getClass().getMethod("open").invoke(instance)&&!building)return false;
            Class<?> type=instance.getClass();UUID id=(UUID)type.getField("id").get(instance);int difficulty=type.getField("difficulty").getInt(instance);
            BoundingBox bounds=(BoundingBox)type.getField("bounds").get(instance);if(bounds==null)return false;
            int mapped=switch(difficulty){case 1->1;case 2->2;case 3->3;case 4->5;default->throw new IllegalArgumentException("Unsupported expedition difficulty");};
            engine.ledger().register(new BudgetJournal.Region(id,level.dimension().location().toString(),bounds.minX()-24,level.getMinBuildHeight(),bounds.minZ()-24,bounds.maxX()+24,level.getMaxBuildHeight()-1,bounds.maxZ()+24,mapped));
            var legacy=LEGACY.get(level.getServer());
            if(legacy==null){
                legacy=new java.util.HashMap<>();var file=level.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("data/aetherfall-expeditions-rare.ledger");
                if(java.nio.file.Files.exists(file))for(String line:java.nio.file.Files.readAllLines(file,StandardCharsets.UTF_8)){
                    if(line.isBlank())continue;String[] parts=line.split(" ");if(parts.length!=2)throw new IllegalStateException("Invalid legacy reward ledger");
                    int count=Integer.parseInt(parts[1]);if(count<0||count>5)throw new IllegalStateException("Invalid legacy reward total");legacy.merge(UUID.fromString(parts[0]),count,Math::max);
                }LEGACY.put(level.getServer(),legacy);
            }
            int previous=Math.max(type.getField("rareSpent").getInt(instance),legacy.getOrDefault(id,0));
            if(previous<0||previous>5)throw new IllegalStateException("Invalid legacy reward total");
            if(previous>0){
                // Import the previous mod's at-most-five rewards conservatively before exposing any new reward.
                UUID best=UUID.nameUUIDFromBytes((id+":legacy-exceptional").getBytes(StandardCharsets.UTF_8));
                UUID strong=UUID.nameUUIDFromBytes((id+":legacy-strong").getBytes(StandardCharsets.UTF_8));
                engine.ledger().claim(id,best,Math.min(2,previous),2,10,5,2);
                engine.ledger().claim(id,strong,Math.max(0,Math.min(5,previous)-2),1,10,5,2);
            }
            return true;
        }catch(Exception ex){AetherfallRewards.LOG.error("Expedition integration failed closed; no rare reward delivered",ex);return false;}
    }
    /** Only brand-new fixed template contents during construction, never inventories opened after installation. */
    public static void template(RewardEngine engine,ServerLevel level,BlockPos position,net.minecraft.world.Container container){
        if(!level.dimension().location().toString().equals("aetherfall_expeditions:void"))return;
        try{Object i=instance(level,position.getCenter());if(i==null||!state(i).equals("POSTPROCESS"))return;
            UUID previous=DeferredRewards.FORCED.get();UUID id=prepare(engine,level,position.getCenter())?(UUID)i.getClass().getField("id").get(i):new UUID(0,0);DeferredRewards.FORCED.set(id);
            try{for(int slot=0;slot<container.getContainerSize();slot++)container.setItem(slot,engine.process(container.getItem(slot),level,position.getCenter(),true));container.setChanged();}
            finally{DeferredRewards.FORCED.set(previous);}
        }catch(Exception ex){throw new IllegalStateException("Unable to safely prepare new expedition template rewards",ex);}
    }
}
