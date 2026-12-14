package com.iafenvoy.iceandfire.entity.ai;

import com.iafenvoy.iceandfire.entity.DragonBaseEntity;
import com.iafenvoy.iceandfire.entity.DragonEggEntity;
import com.iafenvoy.iceandfire.registry.IafBlocks;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.GameRules;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;

public class DragonAIMateGoal extends Goal {
    private static final BlockState NEST = IafBlocks.NEST.get().getDefaultState();
    private static final int ORGANIC_NEST_RADIUS = 7;
    private static final int MAX_NEST_BUILD_TIME = 20 * 28;

    final World theWorld;
    final double moveSpeed;
    private final DragonBaseEntity dragon;
    int spawnBabyDelay;
    private DragonBaseEntity targetMate;

    private BlockPos organicNestCenter;
    private final List<BlockPos> organicNestQueue = new ArrayList<>();
    private int organicBuildTicks;

    public DragonAIMateGoal(DragonBaseEntity dragon, double speedIn) {
        this.dragon = dragon;
        this.theWorld = dragon.getWorld();
        this.moveSpeed = speedIn;
        this.setControls(EnumSet.of(Control.MOVE, Control.LOOK));
    }

    @Override
    public boolean canStart() {
        // Hiro ImmersiveAI: only the female starts the natural nest sequence.
        // This prevents both parents from building/spawning duplicate eggs at the same time.
        if (this.dragon.isMale() || !this.dragon.isInLove() || !this.dragon.canMove()
                || this.dragon.hasImmersiveNest() || this.dragon.getDragonStage() < 4
                || !this.theWorld.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)) return false;
        this.targetMate = this.getNearbyMate();
        return this.targetMate != null;
    }

    @Override
    public boolean shouldContinue() {
        return this.targetMate != null
                && this.targetMate.isAlive()
                && !this.targetMate.hasImmersiveNest()
                && this.targetMate.isInLove()
                && this.dragon.isInLove()
                && this.spawnBabyDelay < MAX_NEST_BUILD_TIME;
    }

    /**
     * Backwards-friendly name used by older mappings in this project.
     */
    public boolean continueExecuting() {
        return this.shouldContinue();
    }

    @Override
    public void stop() {
        this.targetMate = null;
        this.spawnBabyDelay = 0;
        this.organicNestCenter = null;
        this.organicNestQueue.clear();
        this.organicBuildTicks = 0;
    }

    @Override
    public void tick() {
        if (this.targetMate == null) return;

        this.dragon.getLookControl().lookAt(this.targetMate, 10.0F, this.dragon.getMaxLookPitchChange());
        this.targetMate.getLookControl().lookAt(this.dragon, 10.0F, this.targetMate.getMaxLookPitchChange());
        ++this.spawnBabyDelay;

        if (this.organicNestCenter == null) {
            if (this.spawnBabyDelay % 40 != 1) { this.moveCoupleTogether(); return; }
            this.organicNestCenter = this.findOrganicNestCenter();
            if (this.organicNestCenter != null) this.prepareOrganicNestQueue(this.organicNestCenter);
        }

        if (this.organicNestCenter == null) {
            this.moveCoupleTogether();
            return;
        }

        this.moveCoupleToNest(this.organicNestCenter);

        double nestDistance = this.dragon.squaredDistanceTo(Vec3d.ofCenter(this.organicNestCenter));
        if (nestDistance > 36.0D * 36.0D || this.targetMate.squaredDistanceTo(Vec3d.ofCenter(this.organicNestCenter)) > 36 * 36) return;

        this.organicBuildTicks++;
        if (!this.organicNestQueue.isEmpty()) {
            this.buildNextOrganicNestBlocks();
            return;
        }

        if (this.organicBuildTicks >= 20 || this.spawnBabyDelay >= MAX_NEST_BUILD_TIME - 20) {
            this.spawnBaby();
        }
    }

    private void moveCoupleTogether() {
        this.dragon.getNavigation().startMovingTo(this.targetMate.getX(), this.targetMate.getY(), this.targetMate.getZ(), this.moveSpeed);
        this.dragon.setFlying(false);
        this.dragon.setHovering(false);
    }

    private void moveCoupleToNest(BlockPos center) {
        double x = center.getX() + 0.5D;
        double y = center.getY() + 1.0D;
        double z = center.getZ() + 0.5D;

        this.dragon.setSleeping(false);
        this.targetMate.setSleeping(false);
        this.dragon.setFlying(false);
        this.dragon.setHovering(false);
        this.dragon.getNavigation().startMovingTo(x, y, z, this.moveSpeed);

        if (this.targetMate.squaredDistanceTo(Vec3d.ofCenter(center)) > 18.0D * 18.0D) {
            double angle = this.targetMate.getRandom().nextDouble() * Math.PI * 2.0D;
            double patrolX = center.getX() + 0.5D + Math.cos(angle) * 14.0D;
            double patrolZ = center.getZ() + 0.5D + Math.sin(angle) * 14.0D;
            double patrolY = center.getY() + 8.0D;
            this.targetMate.setFlying(true);
            this.targetMate.setHovering(false);
            this.targetMate.flightManager.setFlightTarget(new Vec3d(patrolX, patrolY, patrolZ));
        }
    }

    private DragonBaseEntity getNearbyMate() {
        List<? extends DragonBaseEntity> list = this.theWorld.getNonSpectatingEntities(this.dragon.getClass(), this.dragon.getBoundingBox().expand(64.0D, 48.0D, 64.0D));
        double d0 = Double.MAX_VALUE;
        DragonBaseEntity mate = null;
        for (DragonBaseEntity partner : list) {
            if (partner != this.dragon && partner.isMale() && partner.isInLove() && !partner.hasImmersiveNest()
                    && partner.getDragonStage() >= 4 && partner.isTamed() == this.dragon.isTamed() && this.dragon.canBreedWith(partner)) {
                double d1 = this.dragon.squaredDistanceTo(partner);
                if (d1 < d0) {
                    mate = partner;
                    d0 = d1;
                }
            }
        }
        return mate;
    }

    private BlockPos findOrganicNestCenter() {
        BlockPos first = this.findGoodNestCenterNear(BlockPos.ofFloored(this.dragon.getPos()), 6, 32, 6);
        if (first != null) return first;
        if (this.targetMate != null) {
            BlockPos second = this.findGoodNestCenterNear(BlockPos.ofFloored(this.targetMate.getPos()), 8, 32, 6);
            if (second != null) return second;
        }
        BlockPos middle = BlockPos.ofFloored((this.dragon.getX() + this.targetMate.getX()) * 0.5D, Math.max(this.dragon.getY(), this.targetMate.getY()), (this.dragon.getZ() + this.targetMate.getZ()) * 0.5D);
        return this.findGoodNestCenterNear(middle, 0, 32, 6);
    }

    private BlockPos findGoodNestCenterNear(BlockPos origin, int minRadius, int maxRadius, int attempts) {
        Random random = this.dragon.getRandom();
        for (int i = 0; i < attempts; i++) {
            int radius = minRadius + random.nextInt(Math.max(1, maxRadius - minRadius + 1));
            double angle = random.nextDouble() * Math.PI * 2.0D;
            BlockPos probe = origin.add((int) Math.round(Math.cos(angle) * radius), 0, (int) Math.round(Math.sin(angle) * radius));
            BlockPos surface = this.findSurfaceBelow(probe, 58);
            if (surface != null && this.isGoodOrganicNestCenter(surface)) return surface;
        }
        BlockPos ownSurface = this.findSurfaceBelow(origin, 58);
        return ownSurface != null && this.isGoodOrganicNestCenter(ownSurface) ? ownSurface : null;
    }

    private BlockPos findSurfaceBelow(BlockPos origin, int verticalSearch) {
        if (!this.theWorld.isChunkLoaded(origin)) return null;
        int surfaceY = this.theWorld.getTopPosition(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, origin).getY() - 1;
        for (int y = surfaceY; y >= Math.max(this.theWorld.getBottomY(), surfaceY - 4); y--) {
            BlockPos pos = new BlockPos(origin.getX(), y, origin.getZ());
            BlockState state = this.theWorld.getBlockState(pos);
            if (this.canBecomeNestGround(pos, state) && this.theWorld.getBlockState(pos.up()).isAir()) {
                return pos;
            }
        }
        return null;
    }

    private boolean isGoodOrganicNestCenter(BlockPos center) {
        if (!this.theWorld.isRegionLoaded(center.add(-ORGANIC_NEST_RADIUS, 0, -ORGANIC_NEST_RADIUS), center.add(ORGANIC_NEST_RADIUS, 0, ORGANIC_NEST_RADIUS))) return false;
        if (!this.theWorld.getBlockState(center.up()).isAir()) return false;
        int validGround = 0;
        int blockedHeadroom = 0;
        int total = 0;
        int radius = ORGANIC_NEST_RADIUS;

        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                if (x * x + z * z > radius * radius) continue;
                total++;
                BlockPos ground = this.resolveLocalSurface(center.add(x, 0, z));
                if (ground != null && Math.abs(ground.getY() - center.getY()) <= 1 && this.canBecomeNestGround(ground, this.theWorld.getBlockState(ground))) {
                    validGround++;
                }
                BlockPos head = center.add(x, 1, z);
                if (!this.theWorld.getBlockState(head).isAir() && !this.theWorld.getBlockState(head).isReplaceable()) blockedHeadroom++;
            }
        }
        return total > 0 && validGround >= total * 0.90D && blockedHeadroom <= total * 0.08D;
    }

    private BlockPos resolveLocalSurface(BlockPos pos) {
        if (!this.theWorld.isChunkLoaded(pos)) return null;
        for (int y = pos.getY() + 1; y >= pos.getY() - 1; y--) {
            BlockPos scan = new BlockPos(pos.getX(), y, pos.getZ());
            BlockState state = this.theWorld.getBlockState(scan);
            if (this.canBecomeNestGround(scan, state) && this.theWorld.getBlockState(scan.up()).isAir()) return scan;
        }
        return null;
    }

    private boolean canBecomeNestGround(BlockPos pos, BlockState state) {
        if (!this.theWorld.isChunkLoaded(pos) || state.hasBlockEntity() || !state.getFluidState().isEmpty()) return false;
        return state.isIn(BlockTags.DIRT)
                || state.isOf(Blocks.GRASS_BLOCK)
                || state.isOf(Blocks.STONE)
                || state.isOf(Blocks.NETHERRACK)
                || state.isOf(Blocks.SAND)
                || state.isOf(Blocks.RED_SAND)
                || state.isOf(Blocks.GRAVEL)
                || state.isOf(IafBlocks.NEST.get());
    }

    private void prepareOrganicNestQueue(BlockPos center) {
        this.organicNestQueue.clear();
        int radius = ORGANIC_NEST_RADIUS;
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                double dist = Math.sqrt(x * x + z * z);
                if (dist > radius || dist > 4.2D && dist < 5.5D) continue;
                BlockPos surface = this.resolveLocalSurface(center.add(x, 0, z));
                if (surface != null) this.organicNestQueue.add(surface.toImmutable());
            }
        }
        // A soft inner bowl, a broken raised rim and a wide entrance, instead of a flat filled disk.
        this.organicNestQueue.sort(Comparator.comparingDouble(pos -> -this.squaredDistance(pos, center)));
    }

    private double squaredDistance(BlockPos a, BlockPos b) {
        double dx = a.getX() - b.getX();
        double dy = a.getY() - b.getY();
        double dz = a.getZ() - b.getZ();
        return dx * dx + dy * dy + dz * dz;
    }

    private void buildNextOrganicNestBlocks() {
        int blocksThisTick = 2 + this.dragon.getRandom().nextInt(3);
        for (int i = 0; i < blocksThisTick && !this.organicNestQueue.isEmpty(); i++) {
            BlockPos pos = this.organicNestQueue.remove(0);
            this.scorchNestBlock(pos);
        }
    }

    private void scorchNestBlock(BlockPos pos) {
        if (!this.theWorld.isChunkLoaded(pos) || !this.theWorld.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)) return;

        BlockState current = this.theWorld.getBlockState(pos);
        if (!this.canBecomeNestGround(pos, current)) return;

        BlockPos above = pos.up();
        BlockState aboveState = this.theWorld.getBlockState(above);
        if (!aboveState.isAir() && aboveState.isReplaceable()) this.theWorld.breakBlock(above, false);

        double dist = Math.sqrt(this.squaredDistance(pos, this.organicNestCenter));
        if (dist <= 4.2D) this.theWorld.setBlockState(pos, NEST);
        else if (dist >= 5.5D && !(pos.getX() > this.organicNestCenter.getX() && Math.abs(pos.getZ() - this.organicNestCenter.getZ()) <= 2)) {
            BlockState rim = this.dragon.getRandom().nextInt(3) == 0 ? Blocks.MOSSY_COBBLESTONE.getDefaultState() : Blocks.COBBLESTONE.getDefaultState();
            this.theWorld.setBlockState(pos, rim);
            if (dist < 6.5D && this.theWorld.getBlockState(above).isAir()) this.theWorld.setBlockState(above, rim);
        }

        for (int p = 0; p < 3; p++) {
            this.theWorld.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE,
                    pos.getX() + 0.5D,
                    pos.getY() + 1.15D,
                    pos.getZ() + 0.5D,
                    this.dragon.getRandom().nextGaussian() * 0.03D,
                    0.04D,
                    this.dragon.getRandom().nextGaussian() * 0.03D);
        }
    }

    private void spawnBaby() {
        if (this.targetMate == null || this.organicNestCenter == null || this.dragon.hasImmersiveNest()
                || this.targetMate.hasImmersiveNest() || !this.theWorld.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)) return;
        BlockPos center = this.organicNestCenter;
        if (!this.theWorld.isChunkLoaded(center) || !this.theWorld.getBlockState(center).isOf(IafBlocks.NEST.get())
                || !this.theWorld.getBlockState(center.up()).isAir()
                || this.dragon.squaredDistanceTo(Vec3d.ofCenter(center)) > 36 * 36
                || this.targetMate.squaredDistanceTo(Vec3d.ofCenter(center)) > 36 * 36) return;

        DragonEggEntity existingEgg = this.findExistingNestEgg(center);
        if (existingEgg == null) {
            DragonEggEntity egg = this.dragon.createEgg();
            if (egg != null) {
                egg.refreshPositionAndAngles(center.getX() + 0.5D, center.getY() + 1.0D, center.getZ() + 0.5D, 0.0F, 0.0F);
                if (!this.theWorld.spawnEntity(egg)) return;
                existingEgg = egg;
            }
        }
        if (existingEgg == null) return;

        this.dragon.setBreedingAge(6000);
        this.targetMate.setBreedingAge(6000);
        this.dragon.resetLoveTicks();
        this.targetMate.resetLoveTicks();
        HiroNestLifecycle.registerNest(this.dragon, this.targetMate, existingEgg, center);
        this.targetMate.setFlying(true);
        this.targetMate.setHovering(false);

        Random random = this.dragon.getRandom();
        for (int i = 0; i < 24; ++i) {
            final double d0 = random.nextGaussian() * 0.02D;
            final double d1 = random.nextGaussian() * 0.02D;
            final double d2 = random.nextGaussian() * 0.02D;
            final double d3 = random.nextDouble() * this.dragon.getWidth() * 2.0D - this.dragon.getWidth();
            final double d4 = 0.5D + random.nextDouble() * this.dragon.getHeight();
            final double d5 = random.nextDouble() * this.dragon.getWidth() * 2.0D - this.dragon.getWidth();
            this.theWorld.addParticle(ParticleTypes.HEART, this.dragon.getX() + d3, this.dragon.getY() + d4, this.dragon.getZ() + d5, d0, d1, d2);
        }

        if (this.theWorld.getGameRules().getBoolean(GameRules.DO_MOB_LOOT)) {
            this.theWorld.spawnEntity(new ExperienceOrbEntity(this.theWorld, this.dragon.getX(), this.dragon.getY(), this.dragon.getZ(), random.nextInt(15) + 10));
        }

        this.spawnBabyDelay = MAX_NEST_BUILD_TIME;
    }

    private DragonEggEntity findExistingNestEgg(BlockPos center) {
        List<DragonEggEntity> eggs = this.theWorld.getNonSpectatingEntities(DragonEggEntity.class, new net.minecraft.util.math.Box(center).expand(4.0D, 4.0D, 4.0D));
        for (DragonEggEntity egg : eggs) {
            if (egg.isAlive() && egg.getOwnerId() == null && egg.getEggType().getType() == this.dragon.dragonType) return egg;
        }
        return null;
    }

    private void finishOrganicNest(BlockPos center) {
        if (!this.theWorld.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)) return;
        int radius = ORGANIC_NEST_RADIUS;
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                if (x * x + z * z > 4 * 4) continue;
                BlockPos surface = this.resolveLocalSurface(center.add(x, 0, z));
                if (surface != null && this.canBecomeNestGround(surface, this.theWorld.getBlockState(surface))) {
                    this.theWorld.setBlockState(surface, NEST);
                }
            }
        }
    }
}
