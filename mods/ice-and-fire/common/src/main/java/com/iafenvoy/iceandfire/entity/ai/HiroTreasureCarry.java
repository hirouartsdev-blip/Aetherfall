package com.iafenvoy.iceandfire.entity.ai;

import com.iafenvoy.iceandfire.entity.DragonBaseEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** Ordinary rendered item entities travel with the dragon, rather than teleporting to a stash. */
public final class HiroTreasureCarry {
    private static final Map<DragonBaseEntity, Carry> CARRIES = new WeakHashMap<>();
    private static final int MAX_ITEMS = 3;
    private HiroTreasureCarry() {}

    public static boolean take(DragonBaseEntity dragon, ItemStack copiedStack, BlockPos destination) {
        if (!(dragon.getWorld() instanceof ServerWorld world) || copiedStack.isEmpty()) return false;
        Carry carry = CARRIES.computeIfAbsent(dragon, ignored -> new Carry());
        if (carry.items.size() >= MAX_ITEMS) return false;
        Vec3d mouth = dragon.getHeadPosition().add(0, -0.5, 0);
        ItemEntity item = new ItemEntity(world, mouth.x, mouth.y, mouth.z, copiedStack);
        item.setPickupDelay(40);
        item.setVelocity(Vec3d.ZERO);
        if (!world.spawnEntity(item)) return false;
        carry.items.add(item.getUuid());
        carry.destination = destination.toImmutable();
        carry.ticks = 0;
        return true;
    }

    public static boolean hasTreasure(DragonBaseEntity dragon) {
        Carry carry = CARRIES.get(dragon);
        return carry != null && !carry.items.isEmpty();
    }

    public static void tick(DragonBaseEntity dragon) {
        Carry carry = CARRIES.get(dragon);
        if (carry == null || !(dragon.getWorld() instanceof ServerWorld world)) return;
        carry.ticks++;
        boolean release = dragon.isModelDead() || !dragon.isAlive() || carry.ticks > 20 * 40
                || carry.destination == null || !world.isChunkLoaded(carry.destination)
                || dragon.squaredDistanceTo(Vec3d.ofCenter(carry.destination)) < 12 * 12;
        if (!release && !carry.items.isEmpty() && dragon.age % 20 == 0) {
            // Flight flags change getHeadPosition immediately, before animation progress advances.
            // Establish this tick's pose state before attaching the actual item entities.
            dragon.setFlying(true);
            dragon.setHovering(false);
            dragon.flightManager.setFlightTarget(Vec3d.ofCenter(carry.destination).add(0, 6, 0));
        }
        Vec3d head = dragon.getHeadPosition().add(0, -0.5, 0);
        for (int i = carry.items.size() - 1; i >= 0; i--) {
            Entity entity = world.getEntity(carry.items.get(i));
            if (!(entity instanceof ItemEntity item)) {
                // Keep UUIDs briefly during load ordering. A missing item is never respawned or duplicated.
                if (carry.ticks > 200) carry.items.remove(i);
                continue;
            }
            if (item.isRemoved()) { carry.items.remove(i); continue; }
            if (release) {
                item.setVelocity(dragon.getVelocity().multiply(0.2));
                item.setToDefaultPickupDelay();
                carry.items.remove(i);
            } else {
                item.setPosition(head.add((i - 1) * 0.65, 0.15 * (i & 1), 0));
                item.setVelocity(Vec3d.ZERO);
                // Gravity stays enabled: a dead/unloaded carrier leaves recoverable falling items.
                item.setPickupDelay(40);
            }
        }
        if (carry.items.isEmpty()) CARRIES.remove(dragon);
    }

    public static void write(DragonBaseEntity dragon, NbtCompound tag) {
        Carry carry = CARRIES.get(dragon);
        if (carry == null || carry.items.isEmpty()) return;
        NbtCompound data = new NbtCompound();
        NbtList items = new NbtList();
        for (UUID uuid : carry.items) {
            NbtCompound entry = new NbtCompound();
            entry.putUuid("Id", uuid);
            items.add(entry);
        }
        data.put("Items", items);
        if (carry.destination != null) data.putLong("Destination", carry.destination.asLong());
        data.putInt("Ticks", carry.ticks);
        tag.put("HiroTreasureCarry", data);
    }

    public static void read(DragonBaseEntity dragon, NbtCompound tag) {
        NbtCompound data = tag.getCompound("HiroTreasureCarry");
        Carry carry = new Carry();
        NbtList items = data.getList("Items", 10);
        for (int i = 0; i < Math.min(MAX_ITEMS, items.size()); i++) {
            NbtCompound entry = items.getCompound(i);
            if (entry.containsUuid("Id")) carry.items.add(entry.getUuid("Id"));
        }
        if (data.contains("Destination")) carry.destination = BlockPos.fromLong(data.getLong("Destination"));
        carry.ticks = Math.max(0, Math.min(20 * 40, data.getInt("Ticks")));
        if (!carry.items.isEmpty()) CARRIES.put(dragon, carry);
    }

    private static final class Carry {
        final List<UUID> items = new ArrayList<>();
        BlockPos destination;
        int ticks;
    }
}
