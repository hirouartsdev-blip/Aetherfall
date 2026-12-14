package dev.aetherfall.expeditions;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

public final class ExpeditionData extends SavedData {
    public enum State { PREPARING, PLACING, POSTPROCESS, SCANNING, OPEN, CLOSING, CLEANING, CLOSED, FAILED }
    public static final class Instance {
        public UUID id=UUID.randomUUID();
        public String structure, error="", retryStructure="";
        public State state=State.PREPARING;
        public int difficulty, index, cursor, scanCursor, rareSpent, warnings;
        public long opened, expires;
        public boolean cleanupBlocked, manualPortal, retryRequested;
        public UUID requester;
        public BlockPos origin=BlockPos.ZERO, entry=BlockPos.ZERO, end=BlockPos.ZERO;
        public BoundingBox bounds;
        public CompoundTag plan=new CompoundTag();
        public final Set<UUID> visitors=new HashSet<>();
        public final List<UUID> portals=new ArrayList<>();
        public boolean active(){return state!=State.CLOSED && state!=State.FAILED;}
        public boolean open(){return state==State.OPEN && System.currentTimeMillis()<expires;}
        public boolean preparing(){return state==State.PREPARING||state==State.PLACING||state==State.POSTPROCESS||state==State.SCANNING;}
        public boolean showPreparationPortal(){return manualPortal&&(preparing()||retryRequested&&!cleanupBlocked&&opened==0&&(state==State.CLOSING||state==State.CLEANING));}
        public int centerX(){return (index%4096+1)*4096;}
        public int centerZ(){return (index/4096)*4096;}
        public boolean contains(BlockPos p){return bounds!=null && p.getX()>=bounds.minX()-24 && p.getX()<=bounds.maxX()+24 && p.getZ()>=bounds.minZ()-24 && p.getZ()<=bounds.maxZ()+24;}
        CompoundTag save(){
            var t=new CompoundTag(); t.putUUID("Id",id); t.putString("Structure",structure);t.putString("State",state.name());t.putString("Error",error);
            t.putInt("Difficulty",difficulty);t.putInt("Index",index);t.putInt("Cursor",cursor);t.putInt("ScanCursor",scanCursor);t.putInt("RareSpent",rareSpent);t.putInt("Warnings",warnings);t.putBoolean("CleanupBlocked",cleanupBlocked);
            t.putLong("Opened",opened);t.putLong("Expires",expires);t.putLong("Origin",origin.asLong());t.putLong("Entry",entry.asLong());t.putLong("End",end.asLong());
            t.putBoolean("ManualPortal",manualPortal);t.putBoolean("RetryRequested",retryRequested);if(requester!=null)t.putUUID("Requester",requester);
            t.putString("RetryStructure",retryStructure);
            if(bounds!=null)t.putIntArray("Bounds",new int[]{bounds.minX(),bounds.minY(),bounds.minZ(),bounds.maxX(),bounds.maxY(),bounds.maxZ()});
            t.put("Plan",plan);var v=new ListTag();visitors.forEach(u->v.add(NbtUtils.createUUID(u)));t.put("Visitors",v);var p=new ListTag();portals.forEach(u->p.add(NbtUtils.createUUID(u)));t.put("Portals",p);return t;
        }
        static Instance load(CompoundTag t){
            var i=new Instance();i.id=t.getUUID("Id");i.structure=t.getString("Structure");i.state=State.valueOf(t.getString("State"));i.error=t.getString("Error");i.retryStructure=t.getString("RetryStructure");i.difficulty=t.getInt("Difficulty");i.index=t.getInt("Index");i.cursor=t.getInt("Cursor");i.scanCursor=t.getInt("ScanCursor");i.rareSpent=t.getInt("RareSpent");i.warnings=t.getInt("Warnings");i.opened=t.getLong("Opened");i.expires=t.getLong("Expires");i.origin=BlockPos.of(t.getLong("Origin"));i.entry=BlockPos.of(t.getLong("Entry"));i.end=BlockPos.of(t.getLong("End"));
            if(t.contains("Bounds")){var b=t.getIntArray("Bounds");i.bounds=new BoundingBox(b[0],b[1],b[2],b[3],b[4],b[5]);}i.cleanupBlocked=t.getBoolean("CleanupBlocked");i.manualPortal=t.getBoolean("ManualPortal");i.retryRequested=t.getBoolean("RetryRequested");if(t.hasUUID("Requester"))i.requester=t.getUUID("Requester");i.plan=t.getCompound("Plan");for(var v:t.getList("Visitors",Tag.TAG_INT_ARRAY))i.visitors.add(NbtUtils.loadUUID(v));for(var v:t.getList("Portals",Tag.TAG_INT_ARRAY))i.portals.add(NbtUtils.loadUUID(v));return i;
        }
    }
    public final Map<UUID,Instance> instances=new LinkedHashMap<>();
    public final Map<UUID,UUID> assignments=new HashMap<>();
    public long nextSpawn;
    public int nextIndex;
    public static ExpeditionData get(MinecraftServer server){return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(ExpeditionData::new,ExpeditionData::load,null),ExpeditionMod.ID);}
    static ExpeditionData load(CompoundTag t,HolderLookup.Provider lookup){
        var d=new ExpeditionData();d.nextSpawn=t.getLong("NextSpawn");d.nextIndex=t.getInt("NextIndex");for(var tag:t.getList("Instances",Tag.TAG_COMPOUND)){var i=Instance.load((CompoundTag)tag);d.instances.put(i.id,i);}for(var tag:t.getList("Assignments",Tag.TAG_COMPOUND)){var a=(CompoundTag)tag;d.assignments.put(a.getUUID("Player"),a.getUUID("Instance"));}return d;
    }
    @Override public CompoundTag save(CompoundTag t,HolderLookup.Provider lookup){
        t.putLong("NextSpawn",nextSpawn);t.putInt("NextIndex",nextIndex);var l=new ListTag();instances.values().forEach(i->l.add(i.save()));t.put("Instances",l);var a=new ListTag();assignments.forEach((p,i)->{var n=new CompoundTag();n.putUUID("Player",p);n.putUUID("Instance",i);a.add(n);});t.put("Assignments",a);return t;
    }
}
