package com.iafenvoy.iceandfire.entity.ai;

import com.iafenvoy.iceandfire.entity.DragonBaseEntity;
import com.iafenvoy.iceandfire.entity.DragonEggEntity;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** Persistent identity of one clutch; searches inspect loaded entities, never load chunks. */
public final class HiroNestLifecycle {
    private static final Map<DragonBaseEntity, Memory> MEMORIES = new WeakHashMap<>();
    private static final String EGG_ID = "HiroNestEggId";
    private static final int TRAIL_LIFETIME = 20 * 60;

    private HiroNestLifecycle() {}

    private static Memory memory(DragonBaseEntity dragon) {
        return MEMORIES.computeIfAbsent(dragon, ignored -> new Memory());
    }

    public static void registerNest(DragonBaseEntity mother, DragonBaseEntity father, DragonEggEntity egg, BlockPos center) {
        // Domestic breeding remains a player-owned egg, without the wild nest/theft state machine.
        if (mother.isTamed()) {
            UUID owner = mother.getOwnerUuid();
            egg.setOwnerId(owner != null ? owner : father.getOwnerUuid());
            return;
        }
        mother.setImmersiveNest(center, father, true);
        father.setImmersiveNest(center, mother, false);
        egg.setWildNest(center, mother.getUuid(), father.getUuid());
        for (DragonBaseEntity parent : new DragonBaseEntity[]{mother, father}) {
            Memory data = memory(parent);
            data.egg = egg.getUuid();
            data.hatchling = null;
            data.thief = null;
            data.trail = null;
            data.abandonedTrail = false;
            parent.immersiveEggMissingTicks = 0;
            parent.immersiveNestRageTicks = 0;
            parent.hiroEcologyMode = HiroDragonEcologyManager.MODE_NONE;
            parent.hiroTargetUuid = null;
        }
    }

    public static void tagEggItem(DragonEggEntity egg, ItemStack stack) {
        if (!egg.isWildNestEgg()) return;
        NbtCompound data = new NbtCompound();
        data.putUuid(EGG_ID, egg.getUuid());
        stack.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(data));
    }

    private static boolean matchesEgg(ItemStack stack, UUID egg) {
        if (egg == null || stack.isEmpty()) return false;
        NbtComponent component = stack.get(DataComponentTypes.CUSTOM_DATA);
        if (component == null) return false;
        NbtCompound data = component.copyNbt();
        return data.containsUuid(EGG_ID) && egg.equals(data.getUuid(EGG_ID));
    }

    public static boolean carriesEgg(DragonBaseEntity dragon, PlayerEntity player) {
        UUID egg = memory(dragon).egg;
        if (egg == null) return false;
        for (int i = 0; i < player.getInventory().size(); i++)
            if (matchesEgg(player.getInventory().getStackInSlot(i), egg)) return true;
        return false;
    }

    public static boolean eggPresent(DragonBaseEntity dragon) {
        if (!dragon.hasImmersiveNest() || !(dragon.getWorld() instanceof ServerWorld world) || !world.isChunkLoaded(dragon.immersiveNestPos)) return false;
        Memory data = memory(dragon);
        if (data.hatchling != null) return true; // A successful hatch is never treated as a theft.
        if (data.egg != null) {
            Entity egg = world.getEntity(data.egg);
            return egg instanceof DragonEggEntity && egg.isAlive() && dragon.isInsideImmersiveNestZone(egg, 12);
        }
        // Old saves have no identity: adopt only an egg physically in this nest.
        for (DragonEggEntity egg : world.getEntitiesByClass(DragonEggEntity.class, new Box(dragon.immersiveNestPos).expand(8, 5, 8), Entity::isAlive)) {
            if (egg.getEggType().getType() != dragon.dragonType || egg.getOwnerId() != null) continue;
            data.egg = egg.getUuid();
            egg.setWildNest(dragon.immersiveNestPos, dragon.immersiveNestMother ? dragon.getUuid() : dragon.immersiveMateUuid,
                    dragon.immersiveNestMother ? dragon.immersiveMateUuid : dragon.getUuid());
            return true;
        }
        return false;
    }

    public static void onEggTaken(DragonEggEntity egg, Entity thief, boolean quiet) {
        if (!(egg.getWorld() instanceof ServerWorld world)) return;
        for (UUID id : egg.getWildParents()) {
            if (id == null || !(world.getEntity(id) instanceof DragonBaseEntity parent)) continue;
            Memory data = memory(parent);
            data.egg = egg.getUuid();
            recordTheft(parent, thief, quiet);
        }
    }

    public static void recordTheft(DragonBaseEntity parent, Entity thief, boolean quiet) {
        if (parent.isTamed() || parent.isBaby() || !parent.hasImmersiveNest()) return;
        Memory data = memory(parent);
        data.thief = thief == null ? null : thief.getUuid();
        data.trail = thief == null ? Vec3d.ofCenter(parent.immersiveNestPos) : thief.getPos();
        data.trailTime = parent.getWorld().getTime();
        data.noticeAt = data.trailTime + (quiet && parent.isSleeping() ? 120 : 0);
        data.expiresAt = data.trailTime + TRAIL_LIFETIME;
        data.abandonedTrail = false;
        // Quiet pickup gives a sleeping guard a real head start. An awake parent notices immediately.
        if (data.noticeAt <= data.trailTime) wakeForTrail(parent);
    }

    public static void onHatched(DragonEggEntity egg, DragonBaseEntity child) {
        if (!(egg.getWorld() instanceof ServerWorld world) || !egg.isWildNestEgg()) return;
        Memory childData = memory(child);
        childData.mother = egg.getWildMother();
        childData.father = egg.getWildFather();
        childData.birthNest = egg.getWildNestPos();
        for (UUID id : egg.getWildParents()) {
            if (id == null || !(world.getEntity(id) instanceof DragonBaseEntity parent)) continue;
            Memory data = memory(parent);
            data.hatchling = child.getUuid();
            data.thief = null;
            data.trail = null;
            parent.immersiveEggMissingTicks = 0;
            parent.immersiveNestRageTicks = 0;
            if (parent.getTarget() instanceof PlayerEntity) parent.setTarget(null);
        }
    }

    public static boolean isGuardingParent(DragonBaseEntity dragon) {
        if (!(dragon.getWorld() instanceof ServerWorld world) || !dragon.hasImmersiveNest()) return false;
        Entity mate = dragon.immersiveMateUuid == null ? null : world.getEntity(dragon.immersiveMateUuid);
        if (!(mate instanceof DragonBaseEntity partner) || !partner.isAlive() || partner.isModelDead() || !partner.hasImmersiveNest()
                || !dragon.immersiveNestPos.equals(partner.immersiveNestPos)) return true;
        boolean swap = ((world.getTime() + (dragon.immersiveNestPos.asLong() & 511)) / 1200 & 1) != 0;
        return dragon.immersiveNestMother != swap;
    }

    public static boolean isKnownThief(DragonBaseEntity dragon, Entity entity) {
        Memory data = memory(dragon);
        return !data.abandonedTrail && data.thief != null && data.thief.equals(entity.getUuid())
                && data.trail != null && entity.squaredDistanceTo(data.trail) <= 32 * 32
                && dragon.squaredDistanceTo(entity) <= 160 * 160
                && (!(entity instanceof PlayerEntity player) || carriesEgg(dragon, player))
                && dragon.getWorld().getTime() >= data.noticeAt && dragon.getWorld().getTime() < data.expiresAt;
    }

    public static boolean shouldStayAwake(DragonBaseEntity dragon) {
        Memory data = memory(dragon);
        long now = dragon.getWorld().getTime();
        if (data.trail != null) return now >= data.noticeAt || !dragon.isSleeping();
        return !isGuardingParent(dragon) || dragon.getWorld().isDay() || now / 200 % 4 != 0
                || dragon.getHunger() < 35 || dragon.getCommand() == 2;
    }

    public static void tick(DragonBaseEntity dragon) {
        if (!(dragon.getWorld() instanceof ServerWorld world) || dragon.isTamed() || dragon.isBaby() || dragon.isModelDead() || !dragon.hasImmersiveNest()) return;
        if (dragon.immersiveNestRageTicks > 0) dragon.immersiveNestRageTicks--;
        if (dragon.immersiveNestScanCooldown-- > 0) return;
        dragon.immersiveNestScanCooldown = 20;
        Memory data = memory(dragon);
        long now = world.getTime();
        boolean nestLoaded = world.isChunkLoaded(dragon.immersiveNestPos);
        if (nestLoaded && (eggPresent(dragon) || findHatchling(dragon, data, world))) {
            dragon.immersiveEggMissingTicks = 0;
            if (data.thief == null) parentRest(dragon, data, world);
            return;
        }
        // An active trail still expires/breaks when the original nest leaves simulation distance.
        if (!nestLoaded && data.trail == null) return;
        // An unknown disappearance is not evidence that a random nearby player stole an egg.
        if (data.trail == null) return;
        if (now < data.noticeAt) {
            // Record ordinary footsteps during the sleeping guard's head start too. Sampling only on
            // awakening would mistake six seconds of sprinting for a teleport.
            Entity hidden = data.thief == null ? null : world.getEntity(data.thief);
            if (!data.abandonedTrail && hidden instanceof PlayerEntity player) {
                if (player.getPos().squaredDistanceTo(data.trail) > 32 * 32) {
                    data.abandonedTrail = true;
                    data.expiresAt = Math.min(data.expiresAt, now + 200);
                } else {
                    data.trail = player.getPos();
                    data.trailTime = now;
                    if (!carriesEgg(dragon, player)) {
                        if (followDroppedEgg(world, data)) data.thief = null;
                        else {
                            data.abandonedTrail = true;
                            data.expiresAt = Math.min(data.expiresAt, now + 200);
                        }
                    }
                }
            }
            return;
        }
        if (now >= data.expiresAt) {
            endTrail(dragon, data);
            return;
        }
        wakeForTrail(dragon);
        dragon.immersiveEggMissingTicks = Math.min(TRAIL_LIFETIME, dragon.immersiveEggMissingTicks + 20);
        Entity candidate = data.thief == null ? null : world.getEntity(data.thief);
        if (!data.abandonedTrail && candidate instanceof PlayerEntity player) {
            double moved = player.getPos().squaredDistanceTo(data.trail);
            // More than 32 blocks in one sampling interval is a broken scent trail (teleport/portal).
            // Never reacquire the player at their destination, even when that chunk happens to be loaded.
            if (moved > 32 * 32 || dragon.squaredDistanceTo(player) > 160 * 160) {
                data.abandonedTrail = true;
                data.expiresAt = Math.min(data.expiresAt, now + 200);
                clearThiefTarget(dragon, data);
            } else if (!carriesEgg(dragon, player)) {
                clearThiefTarget(dragon, data);
                data.trail = player.getPos();
                if (followDroppedEgg(world, data)) data.thief = null;
                else {
                    data.abandonedTrail = true;
                    data.expiresAt = Math.min(data.expiresAt, now + 200);
                }
            } else {
                data.trail = player.getPos();
                data.trailTime = now;
                if (!player.isCreative() && !player.isSpectator() && dragon.canSee(player)) dragon.setTarget(player);
            }
        } else if (!data.abandonedTrail) {
            // Dropped eggs leave a local physical trail. This query only visits already loaded entities.
            clearThiefTarget(dragon, data);
            followDroppedEgg(world, data);
        }
        if (world.isChunkLoaded(BlockPos.ofFloored(data.trail)) && dragon.getTarget() == null) {
            dragon.setFlying(true);
            dragon.setHovering(false);
            dragon.flightManager.setFlightTarget(data.trail.add(0, 5, 0));
        }
    }

    private static boolean findHatchling(DragonBaseEntity parent, Memory data, ServerWorld world) {
        if (data.hatchling != null) return true;
        for (DragonBaseEntity child : world.getEntitiesByClass(DragonBaseEntity.class, new Box(parent.immersiveNestPos).expand(32, 16, 32), DragonBaseEntity::isBaby)) {
            Memory childData = memory(child);
            if (parent.getUuid().equals(childData.mother) || parent.getUuid().equals(childData.father)) {
                data.hatchling = child.getUuid();
                return true;
            }
        }
        return false;
    }

    private static void parentRest(DragonBaseEntity dragon, Memory data, ServerWorld world) {
        boolean guard = isGuardingParent(dragon);
        boolean rest = guard && world.isNight() && world.getTime() / 200 % 4 == 0 && dragon.getTarget() == null
                && dragon.getHunger() >= 35 && dragon.isInsideImmersiveNestZone(dragon, 26) && !dragon.isFlying();
        if (rest) {
            dragon.setSleeping(true);
            data.resting = true;
        } else if (data.resting) {
            dragon.setSleeping(false);
            data.resting = false;
        }
    }

    private static void wakeForTrail(DragonBaseEntity dragon) {
        // Enter the identity-specific branch immediately; generic nest rage must not pick a bystander
        // during the interval before the next one-second lifecycle sample.
        dragon.immersiveEggMissingTicks = Math.max(dragon.immersiveEggMissingTicks, 1);
        dragon.immersiveNestRageTicks = Math.max(dragon.immersiveNestRageTicks, 100);
        LivingEntity target = dragon.getTarget();
        Memory data = memory(dragon);
        if (target instanceof PlayerEntity && !target.getUuid().equals(data.thief)) dragon.setTarget(null);
        dragon.setSleeping(false);
        dragon.lookingForRoostAIFlag = false;
    }

    private static void clearThiefTarget(DragonBaseEntity dragon, Memory data) {
        LivingEntity target = dragon.getTarget();
        if (target != null && target.getUuid().equals(data.thief)) dragon.setTarget(null);
    }

    private static boolean followDroppedEgg(ServerWorld world, Memory data) {
        ItemEntity nearest = null;
        double distance = Double.MAX_VALUE;
        for (ItemEntity item : world.getEntitiesByClass(ItemEntity.class, new Box(data.trail, data.trail).expand(32), item -> matchesEgg(item.getStack(), data.egg))) {
            double candidateDistance = item.squaredDistanceTo(data.trail);
            if (candidateDistance < distance) { nearest = item; distance = candidateDistance; }
        }
        if (nearest == null) return false;
        data.trail = nearest.getPos();
        data.trailTime = world.getTime();
        return true;
    }

    private static void endTrail(DragonBaseEntity dragon, Memory data) {
        clearThiefTarget(dragon, data);
        data.thief = null;
        data.trail = null;
        dragon.immersiveEggMissingTicks = 0;
        dragon.immersiveNestRageTicks = 0;
        if (dragon.getWorld().isChunkLoaded(dragon.immersiveNestPos)) dragon.flightManager.setFlightTarget(Vec3d.ofCenter(dragon.immersiveNestPos).add(0, 8, 0));
    }

    public static void write(DragonBaseEntity dragon, NbtCompound tag) {
        Memory data = memory(dragon);
        NbtCompound nest = new NbtCompound();
        putUuid(nest, "Egg", data.egg);
        putUuid(nest, "Hatchling", data.hatchling);
        putUuid(nest, "Thief", data.thief);
        putUuid(nest, "Mother", data.mother);
        putUuid(nest, "Father", data.father);
        if (data.birthNest != null) nest.putLong("BirthNest", data.birthNest.asLong());
        if (data.trail != null) {
            nest.putDouble("TrailX", data.trail.x);
            nest.putDouble("TrailY", data.trail.y);
            nest.putDouble("TrailZ", data.trail.z);
            nest.putLong("TrailTime", data.trailTime);
            nest.putLong("NoticeAt", data.noticeAt);
            nest.putLong("ExpiresAt", data.expiresAt);
            nest.putBoolean("AbandonedTrail", data.abandonedTrail);
        }
        nest.putBoolean("Resting", data.resting);
        tag.put("HiroNestLifecycle", nest);
    }

    public static void read(DragonBaseEntity dragon, NbtCompound tag) {
        NbtCompound nest = tag.getCompound("HiroNestLifecycle");
        Memory data = new Memory();
        data.egg = getUuid(nest, "Egg");
        data.hatchling = getUuid(nest, "Hatchling");
        data.thief = getUuid(nest, "Thief");
        data.mother = getUuid(nest, "Mother");
        data.father = getUuid(nest, "Father");
        if (nest.contains("BirthNest")) data.birthNest = BlockPos.fromLong(nest.getLong("BirthNest"));
        if (nest.contains("TrailX")) {
            data.trail = new Vec3d(nest.getDouble("TrailX"), nest.getDouble("TrailY"), nest.getDouble("TrailZ"));
            data.trailTime = nest.getLong("TrailTime");
            data.noticeAt = nest.getLong("NoticeAt");
            data.expiresAt = nest.getLong("ExpiresAt");
            data.abandonedTrail = nest.getBoolean("AbandonedTrail");
        }
        data.resting = nest.getBoolean("Resting");
        MEMORIES.put(dragon, data);
    }

    private static void putUuid(NbtCompound tag, String key, UUID uuid) { if (uuid != null) tag.putUuid(key, uuid); }
    private static UUID getUuid(NbtCompound tag, String key) { return tag.containsUuid(key) ? tag.getUuid(key) : null; }

    private static final class Memory {
        UUID egg, hatchling, thief, mother, father;
        BlockPos birthNest;
        Vec3d trail;
        long trailTime, noticeAt, expiresAt;
        boolean abandonedTrail, resting;
    }
}
