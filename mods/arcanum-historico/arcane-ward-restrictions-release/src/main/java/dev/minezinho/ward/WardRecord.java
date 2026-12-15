package dev.minezinho.ward;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;
import java.util.*;

public final class WardRecord {
    private final BlockPos pos;
    private final UUID owner;
    private final String ownerName;
    private final Map<UUID,String> allowed = new LinkedHashMap<>();
    private final Map<UUID,String> managers = new LinkedHashMap<>();
    private boolean enabled=true;
    private WardShape shape;
    private double mana, surfaceArea;
    private long updatedMs;
    public WardRecord(BlockPos pos, UUID owner, String name) {
        this.pos = pos.immutable(); this.owner = owner; ownerName = name;
        shape = WardShape.spherical(Math.min(WardConfig.DEFAULT_RADIUS.get(), WardConfig.MAX_RADIUS.get()));
        surfaceArea = shape.surfaceArea();
        updatedMs = System.currentTimeMillis();
    }
    public BlockPos pos() { return pos; }
    public Vec3 center() { return WardBlocks.crystalPosition(pos); }
    public UUID owner() { return owner; }
    public String ownerName() { return ownerName; }
    public Map<UUID,String> allowedNames() { return Collections.unmodifiableMap(allowed); }
    public Map<UUID,String> managerNames() { return Collections.unmodifiableMap(managers); }
    public boolean canManage(UUID id) { return owner.equals(id) || managers.containsKey(id); }
    public boolean allows(UUID id) { return canManage(id) || allowed.containsKey(id); }
    public int accessCount() { return allowed.size()+managers.size(); }
    public boolean enabled() { return enabled; }
    public void setEnabled(boolean value) { settle(System.currentTimeMillis()); enabled=value; }
    /** Conservative legacy radius. All protection and drawing use shape() instead. */
    public double radius() { return shape.maxRadius(); }
    public WardShape shape() { return shape; }
    public double capacity() { return WardConfig.CAPACITY.get(); }
    public double drainPerSecond() {
        // Shape area is calculated only on creation, load or resize. Active checks
        // on moving entities must not repeatedly evaluate the surface estimate.
        return shape.spherical()
                ? WardEconomy.rate(shape.east(), WardConfig.DEFAULT_RADIUS.get(), WardConfig.REFERENCE_MANA.get(), WardConfig.HOURS.get())
                : WardEconomy.rateSurfaceArea(surfaceArea, WardConfig.DEFAULT_RADIUS.get(), WardConfig.REFERENCE_MANA.get(), WardConfig.HOURS.get());
    }
    public void settle(long now) {
        mana = WardEconomy.remaining(mana, updatedMs, now, enabled ? drainPerSecond() : 0);
        // A backwards clock must not charge the same elapsed period twice later.
        updatedMs = Math.max(updatedMs, now);
    }
    public double mana() { settle(System.currentTimeMillis()); return mana; }
    public boolean active() { return enabled && mana() > 0; }
    public double remainingSeconds() { return mana() / drainPerSecond(); }
    public double addMana(double amount) {
        double accepted = WardEconomy.accepted(mana(), capacity(), amount);
        mana += accepted; return accepted;
    }
    public void radius(double value) { shape(WardShape.spherical(value)); }
    public void shape(WardShape value) {
        Objects.requireNonNull(value, "shape");
        settle(System.currentTimeMillis());
        shape = value;
        surfaceArea = value.surfaceArea();
    }
    public void allow(UUID id, String name) { if (!canManage(id)) allowed.put(id, name); }
    public void grantManager(UUID id,String name) { if(!owner.equals(id)) { allowed.remove(id); managers.put(id,name); } }
    public void demoteManager(UUID id) { String name=managers.remove(id); if(name!=null) allowed.put(id,name); }
    public void revoke(UUID id) { if(!owner.equals(id)) { allowed.remove(id); managers.remove(id); } }
    public CompoundTag save() {
        settle(System.currentTimeMillis()); var n = new CompoundTag();
        n.putLong("pos", pos.asLong()); n.putUUID("owner", owner); n.putString("ownerName", ownerName);
        n.putDouble("radius", radius()); n.putDouble("mana", mana); n.putLong("updatedMs", updatedMs);
        var geometry = new CompoundTag();
        geometry.putDouble("east", shape.east()); geometry.putDouble("west", shape.west());
        geometry.putDouble("up", shape.up()); geometry.putDouble("down", shape.down());
        geometry.putDouble("south", shape.south()); geometry.putDouble("north", shape.north());
        n.put("shape", geometry);
        n.putBoolean("enabled",enabled);
        var list = new ListTag(); allowed.forEach((id,name) -> { var t = new CompoundTag(); t.putUUID("id",id); t.putString("name", name); list.add(t); });
        n.put("allowed", list);
        var adminList=new ListTag(); managers.forEach((id,name)->{ var t=new CompoundTag();t.putUUID("id",id);t.putString("name",name);adminList.add(t); });
        n.put("managers",adminList); return n;
    }
    public static WardRecord load(CompoundTag n) {
        var r = new WardRecord(BlockPos.of(n.getLong("pos")), n.getUUID("owner"), n.getString("ownerName"));
        double radius = n.getDouble("radius"), mana = n.getDouble("mana");
        double fallback = Double.isFinite(radius) && radius >= 1 ? Math.clamp(radius, 1, WardConfig.MAX_RADIUS.get())
                : Math.min(WardConfig.DEFAULT_RADIUS.get(), WardConfig.MAX_RADIUS.get());
        // Old saves have only radius. Keep the sphere, bank, permissions and clock;
        // new saves store the six independent crystal-relative extents.
        var geometry = n.getCompound("shape");
        r.shape = new WardShape(extent(geometry, "east", fallback), extent(geometry, "west", fallback),
                extent(geometry, "up", fallback), extent(geometry, "down", fallback),
                extent(geometry, "south", fallback), extent(geometry, "north", fallback));
        r.surfaceArea = r.shape.surfaceArea();
        r.mana = Double.isFinite(mana) ? Math.clamp(mana, 0, WardConfig.CAPACITY.get()) : 0;
        r.updatedMs = Math.max(0, n.getLong("updatedMs"));
        r.enabled=!n.contains("enabled") || n.getBoolean("enabled");
        var list = n.getList("allowed", Tag.TAG_COMPOUND);
        for (int i=0; i<Math.min(128, list.size()); i++) {
            var t = list.getCompound(i); if (t.hasUUID("id")) r.allow(t.getUUID("id"), t.getString("name"));
        }
        var admins=n.getList("managers",Tag.TAG_COMPOUND);
        for(int i=0;i<Math.min(128,admins.size());i++) {
            var t=admins.getCompound(i);
            if(t.hasUUID("id") && (r.accessCount()<128 || r.allows(t.getUUID("id"))))r.grantManager(t.getUUID("id"),t.getString("name"));
        }
        r.settle(System.currentTimeMillis()); return r;
    }
    private static double extent(CompoundTag shape, String key, double fallback) {
        if (!shape.contains(key, Tag.TAG_ANY_NUMERIC)) return fallback;
        double value = shape.getDouble(key);
        return Double.isFinite(value) ? Math.clamp(value, 1, WardConfig.MAX_RADIUS.get()) : fallback;
    }
}
