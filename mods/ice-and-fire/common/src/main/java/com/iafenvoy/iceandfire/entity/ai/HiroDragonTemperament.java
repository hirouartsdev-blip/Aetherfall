package com.iafenvoy.iceandfire.entity.ai;

import com.iafenvoy.iceandfire.config.IafCommonConfig;
import com.iafenvoy.iceandfire.entity.DragonBaseEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * Hiro wild dragon temperament (user request 2026-11-30): wild dragons fly over the map without hunting players.
 * <ul>
 *     <li>A wild dragon targets a player only with a reason: the player hurt it (a grudge, remembered for a while),
 *     came close to its nest/den, or carries/stole its egg. Passing near a dragon is not a reason.</li>
 *     <li>It does not camp: after killing a player, losing sight of them, or chasing for too long, it calms down,
 *     forgets players for a while and flies away (unless it is at its own nest).</li>
 *     <li>Breath and fire/ice charges have a maximum duration and a cooldown for AI dragons (riders are not limited).</li>
 * </ul>
 * All of it can be turned off with {@code dragon.wildDragonsTerritorialOnly = false} (original behaviour).
 */
public final class HiroDragonTemperament {
    private HiroDragonTemperament() {
    }

    private static IafCommonConfig.DragonConfig cfg() {
        return IafCommonConfig.INSTANCE.dragon;
    }

    public static boolean enabled() {
        return cfg().wildDragonsTerritorialOnly.getValue();
    }

    private static boolean isWildAi(DragonBaseEntity dragon) {
        return !dragon.isTamed() && dragon.getControllingPassenger() == null && !dragon.getWorld().isClient;
    }

    // ---- reasons to fight a player --------------------------------------------------------------------------

    /** The player (or their projectile) hurt this dragon recently. */
    public static void recordAttack(DragonBaseEntity dragon, Entity attacker) {
        if (!enabled() || dragon.isTamed() || !(attacker instanceof PlayerEntity player) || player.isCreative()) return;
        long until = dragon.getWorld().getTime() + 20L * cfg().wildDragonGrudgeSeconds.getValue();
        dragon.hiroGrudges.put(player.getUuid(), until);
        dragon.hiroCalmUntil = 0; // being attacked ends any calm period
    }

    public static boolean hasGrudge(DragonBaseEntity dragon, Entity entity) {
        Long until = dragon.hiroGrudges.get(entity.getUuid());
        return until != null && until >= dragon.getWorld().getTime();
    }

    public static boolean isCalm(DragonBaseEntity dragon) {
        return dragon.getWorld().getTime() < dragon.hiroCalmUntil;
    }

    /** Close to this dragon's own nest or den, while the dragon is there to defend it, or carrying its egg. */
    public static boolean isDefendingTerritoryFrom(DragonBaseEntity dragon, PlayerEntity player) {
        double radius = cfg().wildDragonNestDefenseRadius.getValue();
        if (dragon.hasImmersiveNest()) {
            if (dragon.playerCarriesImmersiveNestEgg(player)) return true;
            Vec3d nest = Vec3d.ofCenter(dragon.immersiveNestPos);
            if (player.squaredDistanceTo(nest) <= radius * radius && dragon.squaredDistanceTo(nest) <= 160.0D * 160.0D) return true;
        }
        if (dragon.hasHomePosition && dragon.homePos != null) {
            BlockPos home = dragon.homePos.getPosition();
            if (home != null) {
                Vec3d den = Vec3d.ofCenter(home);
                double denRadius = radius * 0.6D;
                if (player.squaredDistanceTo(den) <= denRadius * denRadius && dragon.squaredDistanceTo(den) <= 160.0D * 160.0D) return true;
            }
        }
        return false;
    }

    /** Player rule used by DragonBaseEntity#shouldImmersiveDragonAttack when the temperament is enabled. */
    public static boolean shouldAttackPlayer(DragonBaseEntity dragon, PlayerEntity player) {
        // Calm wins over an old grudge; a new hit (recordAttack) ends the calm.
        if (isCalm(dragon)) return false;
        if (hasGrudge(dragon, player)) return true;
        return isDefendingTerritoryFrom(dragon, player);
    }

    /** Any death of a player (dragon, fall, lava, another dragon...): nearby wild dragons forget them and calm down. */
    public static void onPlayerDeath(PlayerEntity player) {
        if (!enabled()) return;
        var box = player.getBoundingBox().expand(192.0D);
        for (DragonBaseEntity dragon : player.getWorld().getEntitiesByClass(DragonBaseEntity.class, box, d -> !d.isTamed())) {
            boolean involved = dragon.hiroGrudges.remove(player.getUuid()) != null || dragon.getTarget() == player;
            if (involved) calmAndLeave(dragon, cfg().wildDragonCalmSeconds.getValue() * 20);
        }
    }

    // ---- not camping --------------------------------------------------------------------------------------

    public static void onKilledPlayer(DragonBaseEntity dragon, PlayerEntity player) {
        if (!enabled() || dragon.isTamed()) return;
        dragon.hiroGrudges.remove(player.getUuid());
        calmAndLeave(dragon, cfg().wildDragonCalmSeconds.getValue() * 20);
    }

    private static boolean isAtOwnNest(DragonBaseEntity dragon) {
        return dragon.hasImmersiveNest() && dragon.squaredDistanceTo(Vec3d.ofCenter(dragon.immersiveNestPos)) <= 100.0D * 100.0D;
    }

    private static void calmAndLeave(DragonBaseEntity dragon, int calmTicks) {
        dragon.setTarget(null);
        dragon.setBreathingFire(false);
        dragon.hiroPursuitTicks = 0;
        dragon.hiroLostSightTicks = 0;
        dragon.hiroCalmUntil = dragon.getWorld().getTime() + Math.max(0, calmTicks);
        // At its own nest it stays (it is home); anywhere else it goes back to travelling.
        if (!isAtOwnNest(dragon) && !dragon.isSleeping() && dragon.canMove())
            HiroDragonEcologyManager.forceDragonLeaveArea(dragon, 45.0D, 180.0D, 20 * 30, HiroDragonEcologyManager.MODE_FLYBY);
    }

    /** Server tick for every dragon (cheap). */
    public static void serverTick(DragonBaseEntity dragon) {
        if (!enabled()) return;
        if (dragon.hiroBreathCooldown > 0) dragon.hiroBreathCooldown--;
        if (dragon.hiroChargeCooldown > 0) dragon.hiroChargeCooldown--;
        long now = dragon.getWorld().getTime();
        if (!dragon.hiroGrudges.isEmpty()) dragon.hiroGrudges.values().removeIf(until -> until < now);
        if (!isWildAi(dragon)) {
            dragon.hiroBreathRunTicks = 0;
            return;
        }

        // Breath length cap (the cooldown starts in onBreathEnd).
        if (dragon.isBreathingFire()) {
            if (++dragon.hiroBreathRunTicks > cfg().dragonBreathMaxSeconds.getValue() * 20)
                dragon.setBreathingFire(false);
        } else dragon.hiroBreathRunTicks = 0;

        LivingEntity target = dragon.getTarget();
        if (target instanceof PlayerEntity player) {
            dragon.hiroPursuitTicks++;
            if (!player.isAlive() || player.isSpectator() || player.isCreative()) {
                calmAndLeave(dragon, cfg().wildDragonCalmSeconds.getValue() * 20);
                return;
            }
            dragon.hiroLostSightTicks = dragon.canSee(player) ? 0 : dragon.hiroLostSightTicks + 1;
            if (dragon.hiroLostSightTicks > cfg().wildDragonGiveUpUnseenSeconds.getValue() * 20) {
                // The player hid (cave, house): give up and forget them.
                dragon.hiroGrudges.remove(player.getUuid());
                calmAndLeave(dragon, cfg().wildDragonCalmSeconds.getValue() * 10);
                return;
            }
            boolean eggTheft = dragon.immersiveEggMissingTicks > 0;
            if (!eggTheft && dragon.hiroPursuitTicks > cfg().wildDragonMaxChaseSeconds.getValue() * 20) {
                dragon.hiroGrudges.remove(player.getUuid());
                calmAndLeave(dragon, cfg().wildDragonCalmSeconds.getValue() * 20);
            }
        } else {
            dragon.hiroPursuitTicks = 0;
            dragon.hiroLostSightTicks = 0;
        }
    }

    // ---- breath and charges -------------------------------------------------------------------------------

    /** True when an AI dragon must not start breathing yet. */
    public static boolean blockBreathStart(DragonBaseEntity dragon) {
        return enabled() && isWildOrTamedAi(dragon) && dragon.hiroBreathCooldown > 0;
    }

    public static void onBreathEnd(DragonBaseEntity dragon) {
        if (!enabled() || !isWildOrTamedAi(dragon)) return;
        double base = cfg().dragonBreathCooldownSeconds.getValue() * 20;
        dragon.hiroBreathCooldown = (int) (base * (0.8D + dragon.getRandom().nextDouble() * 0.5D));
        dragon.hiroBreathRunTicks = 0;
    }

    /** True when an AI dragon must not start another fire/ice/lightning charge yet; otherwise starts the cooldown. */
    public static boolean blockChargeAndArm(DragonBaseEntity dragon) {
        if (!enabled() || !isWildOrTamedAi(dragon)) return false;
        if (dragon.hiroChargeCooldown > 0) return true;
        double base = cfg().dragonChargeCooldownSeconds.getValue() * 20;
        dragon.hiroChargeCooldown = (int) (base * (0.8D + dragon.getRandom().nextDouble() * 0.5D));
        return false;
    }

    /** AI-controlled (no rider), wild or tamed: tamed dragons fighting on their own also pace their breath. */
    private static boolean isWildOrTamedAi(DragonBaseEntity dragon) {
        return dragon.getControllingPassenger() == null && !dragon.getWorld().isClient;
    }
}
