package dev.minezinho.ward;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.*;
import java.util.*;

public final class WardSavedData extends SavedData {
    public static final Factory<WardSavedData> FACTORY = new Factory<>(WardSavedData::new, WardSavedData::load);
    private final Map<BlockPos,WardRecord> wards = new LinkedHashMap<>();
    private final Map<Long,List<WardRecord>> cells = new HashMap<>();
    private static final int CELL = 64;
    public static WardSavedData get(ServerLevel level) { return level.getDataStorage().computeIfAbsent(FACTORY,"arcane_wards"); }
    public Collection<WardRecord> all() { return Collections.unmodifiableCollection(wards.values()); }
    public Collection<WardRecord> records() { return all(); }
    public WardRecord at(BlockPos pos) {
        for(int i=0;i<WardTotemBlock.HEIGHT;i++) { var r = wards.get(pos.below(i)); if(r != null) return r; }
        return null;
    }
    public void put(WardRecord r) { wards.put(r.pos(),r); rebuild(); setDirty(); }
    public void remove(BlockPos pos) { var r=at(pos); if(r!=null) { wards.remove(r.pos()); rebuild(); setDirty(); } }
    public void rebuild() {
        cells.clear();
        for(var r: wards.values()) {
            var p = r.center(); double radius = r.radius();
            for(int x=cell(p.x-radius);x<=cell(p.x+radius);x++)
                for(int z=cell(p.z-radius);z<=cell(p.z+radius);z++) cells.computeIfAbsent(key(x,z),k->new ArrayList<>()).add(r);
        }
    }
    private static int cell(double v) { return (int)Math.floor(v/CELL); }
    private static long key(int x,int z) { return ((long)x << 32) ^ (z & 0xffffffffL); }
    public Collection<WardRecord> near(Vec3 p) { return cells.getOrDefault(key(cell(p.x),cell(p.z)),List.of()); }
    public Collection<WardRecord> along(Vec3 a,Vec3 b) { return within(new AABB(a,b).inflate(1)); }
    public Collection<WardRecord> within(AABB b) {
        int x0=cell(b.minX),x1=cell(b.maxX),z0=cell(b.minZ),z1=cell(b.maxZ);
        if((long)(x1-x0+1)*(z1-z0+1)>4096) return all();
        if(x0==x1 && z0==z1) return cells.getOrDefault(key(x0,z0),List.of());
        var result=new LinkedHashSet<WardRecord>();
        for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++) result.addAll(cells.getOrDefault(key(x,z),List.of()));
        return result;
    }
    public static WardSavedData load(CompoundTag root,HolderLookup.Provider provider) {
        var d=new WardSavedData(); var entries=root.getList("wards",Tag.TAG_COMPOUND);
        for(int i=0;i<Math.min(entries.size(),4096);i++) {
            var n=entries.getCompound(i); if(n.hasUUID("owner")) { var r=WardRecord.load(n); d.wards.put(r.pos(),r); }
        }
        d.rebuild(); return d;
    }
    @Override public CompoundTag save(CompoundTag root,HolderLookup.Provider provider) {
        var list=new ListTag(); wards.values().forEach(r->list.add(r.save())); root.put("wards",list); root.putInt("schema",2); return root;
    }
}
