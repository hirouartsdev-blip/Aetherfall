package com.iafenvoy.iceandfire.entity.ai;

import com.iafenvoy.iceandfire.config.IafCommonConfig;
import com.iafenvoy.iceandfire.entity.DragonBaseEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;

import java.util.EnumSet;

/**
 * Hiro ImmersiveAI:
 * Wild adult dragons cruise at cinematic sky-island height instead of scraping the trees.
 * Normal travel target: Y 200-300, with long horizontal routes.
 */
public class DragonAIHighFlightWanderGoal extends Goal {
    private static final int SKY_MIN_Y = 200;
    private static final int SKY_MAX_Y = 300;
    private static final int MIN_TRAVEL_RANGE = 420;
    private static final int MAX_TRAVEL_RANGE = 900;

    private final DragonBaseEntity dragon;
    private Vec3d target;
    private int cooldown;

    public DragonAIHighFlightWanderGoal(DragonBaseEntity dragon) {
        this.dragon = dragon;
        this.setControls(EnumSet.of(Control.MOVE));
    }

    @Override
    public boolean canStart() {
        if (!this.dragon.canMove() || this.dragon.isSitting() || this.dragon.isSleeping() || this.dragon.isBaby()) return false;
        if (this.dragon.isTamed() || this.dragon.getTarget() != null || this.dragon.isFuelingForge()) return false;
        if (this.dragon.hasImmersiveNest()) return false;
        if (this.hasEcologyFlightOwner()) return false;
        if (this.cooldown-- > 0) return false;
        if (this.dragon.getRandom().nextInt(this.dragon.isFlying() || this.dragon.isHovering() ? 20 : 60) != 0) return false;

        this.target = this.findSkyTarget();
        return this.target != null;
    }

    @Override
    public boolean shouldContinue() {
        return this.target != null
                && this.dragon.canMove()
                && !this.dragon.isBaby()
                && !this.dragon.isTamed()
                && !this.dragon.hasImmersiveNest()
                && !this.hasEcologyFlightOwner()
                && this.dragon.getTarget() == null
                && this.dragon.squaredDistanceTo(this.target.x, this.target.y, this.target.z) > 144.0D;
    }

    @Override
    public void start() {
        this.dragon.setHovering(false);
        this.dragon.setFlying(true);
        this.dragon.flightManager.setFlightTarget(this.target);
    }

    @Override
    public void tick() {
        // The ecology manager owns migration, formation, raid and escape routes.
        if (this.hasEcologyFlightOwner()) return;
        if (this.target == null || this.dragon.squaredDistanceTo(this.target.x, this.target.y, this.target.z) < 256.0D) {
            this.target = this.findSkyTarget();
        }
        if (this.target != null) {
            this.dragon.setFlying(true);
            this.dragon.setHovering(false);
            this.dragon.flightManager.setFlightTarget(this.target);
        }
    }

    @Override
    public void stop() {
        this.cooldown = 20 * 12 + this.dragon.getRandom().nextInt(20 * 30);
    }

    private Vec3d findSkyTarget() {
        int range = MIN_TRAVEL_RANGE + this.dragon.getRandom().nextInt(MAX_TRAVEL_RANGE - MIN_TRAVEL_RANGE + 1);
        int x = this.dragon.getBlockX() + this.dragon.getRandom().nextInt(range * 2 + 1) - range;
        int z = this.dragon.getBlockZ() + this.dragon.getRandom().nextInt(range * 2 + 1) - range;

        // Long routes are intentional; their terrain must not synchronously load distant chunks.
        boolean destinationLoaded = this.dragon.getWorld().isChunkLoaded(new BlockPos(x, 0, z));
        int groundY = destinationLoaded
                ? this.dragon.getWorld().getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z)
                : this.dragon.getWorld().getBottomY() - 1;
        int configuredMaxFlight = IafCommonConfig.INSTANCE.dragon.maxFlight.getValue();
        int maxSky = Math.max(SKY_MIN_Y + 8, Math.min(SKY_MAX_Y, configuredMaxFlight));
        int minSky = Math.min(SKY_MIN_Y, maxSky - 8);
        int y = minSky + this.dragon.getRandom().nextInt(Math.max(1, maxSky - minSky + 1));

        // If terrain or a floating island is already high, cruise above it instead of clipping into it.
        y = Math.max(y, groundY + 25 + this.dragon.getRandom().nextInt(28));
        y = Math.min(y, configuredMaxFlight);
        y = Math.max(y, this.dragon.getBlockY() + (this.dragon.isFlying() ? -15 : 35));
        y = Math.min(y, configuredMaxFlight);

        BlockPos pos = BlockPos.ofFloored(x, y, z);
        for (int i = 0; destinationLoaded && i < 12 && !this.dragon.getWorld().isAir(pos); i++) {
            pos = pos.up();
        }
        return Vec3d.ofCenter(pos);
    }

    private boolean hasEcologyFlightOwner() {
        if (this.dragon.hiroEcologyMode == null) return false;
        return switch (this.dragon.hiroEcologyMode) {
            case HiroDragonEcologyManager.MODE_FLYBY, HiroDragonEcologyManager.MODE_MIGRATION,
                    HiroDragonEcologyManager.MODE_FLOCK_LEADER, HiroDragonEcologyManager.MODE_FLEE ->
                    this.dragon.getHiroFlyTarget() != null;
            case HiroDragonEcologyManager.MODE_FLOCK_FOLLOWER -> this.dragon.hiroTargetUuid != null;
            case HiroDragonEcologyManager.MODE_HOARD_ATTACK -> this.dragon.hiroHoardTargetPos != null;
            case HiroDragonEcologyManager.MODE_YOUNG_RAID -> true;
            default -> false;
        };
    }
}
