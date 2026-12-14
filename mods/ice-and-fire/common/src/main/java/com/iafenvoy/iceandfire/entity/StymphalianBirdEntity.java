package com.iafenvoy.iceandfire.entity;

import com.iafenvoy.iceandfire.config.IafCommonConfig;
import com.iafenvoy.iceandfire.entity.ai.StymphalianBirdAIAirTargetGoal;
import com.iafenvoy.iceandfire.entity.ai.StymphalianBirdAIFleeGoal;
import com.iafenvoy.iceandfire.entity.ai.StymphalianBirdAITargetGoal;
import com.iafenvoy.iceandfire.entity.util.IAnimalFear;
import com.iafenvoy.iceandfire.entity.util.IVillagerFear;
import com.iafenvoy.iceandfire.entity.util.StymphalianBirdFlock;
import com.iafenvoy.iceandfire.registry.IafEntities;
import com.iafenvoy.iceandfire.registry.IafSounds;
import com.iafenvoy.uranus.animation.Animation;
import com.iafenvoy.uranus.animation.AnimationHandler;
import com.iafenvoy.uranus.animation.IAnimatedEntity;
import net.minecraft.block.BlockState;
import net.minecraft.entity.*;
import net.minecraft.entity.ai.goal.*;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.ServerConfigHandler;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.*;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

public class StymphalianBirdEntity extends HostileEntity implements IAnimatedEntity, Monster, IVillagerFear, IAnimalFear {
    public static final Predicate<Entity> STYMPHALIAN_PREDICATE = entity -> entity instanceof StymphalianBirdEntity;
    public static final Animation ANIMATION_PECK = Animation.create(20);
    public static final Animation ANIMATION_SHOOT_ARROWS = Animation.create(30);
    public static final Animation ANIMATION_SPEAK = Animation.create(10);
    private static final int FLIGHT_CHANCE_PER_TICK = 100;
    private static final int MIN_TAME_FEEDINGS = 3;
    public static final int COMMAND_FOLLOW = 0;
    public static final int COMMAND_STAY = 1;
    public static final int COMMAND_HOME = 2;
    public static final int COMMAND_HUNT = 3;
    private static final TrackedData<Optional<UUID>> VICTOR_ENTITY = DataTracker.registerData(StymphalianBirdEntity.class, TrackedDataHandlerRegistry.OPTIONAL_UUID);
    private static final TrackedData<Optional<UUID>> OWNER_ENTITY = DataTracker.registerData(StymphalianBirdEntity.class, TrackedDataHandlerRegistry.OPTIONAL_UUID);
    private static final TrackedData<Boolean> FLYING = DataTracker.registerData(StymphalianBirdEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Boolean> TAMED = DataTracker.registerData(StymphalianBirdEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Integer> COMMAND = DataTracker.registerData(StymphalianBirdEntity.class, TrackedDataHandlerRegistry.INTEGER);
    public float flyProgress;
    public BlockPos airTarget;
    public StymphalianBirdFlock flock;
    private int animationTick;
    private Animation currentAnimation;
    private boolean isFlying;
    private int flyTicks;
    private int launchTicks;
    private boolean aiFlightLaunch = false;
    private int airBorneCounter;
    private int submissiveFeedings = 0;
    private int ownerLandRequestTicks = 0;
    private int ownerMarkedTargetCooldown = 0;
    private int homeWanderCooldown = 0;
    private int huntTimeout = 0;
    private int huntOrbitCooldown = 0;
    private BlockPos homePos;
    private UUID commandedTargetId;

    public StymphalianBirdEntity(EntityType<? extends HostileEntity> t, World worldIn) {
        super(t, worldIn);
    }

    public static DefaultAttributeContainer.Builder bakeAttributes() {
        return MobEntity.createMobAttributes()
                //HEALTH
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 24.0)
                //SPEED
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.3)
                //ATTACK
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 6)
                //FOLLOW RANGE
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, Math.min(2048, IafCommonConfig.INSTANCE.stymphalianBird.targetSearchLength.getValue()))
                //ARMOR
                .add(EntityAttributes.GENERIC_ARMOR, 4.0);
    }

    @Override
    protected void fall(double y, boolean onGroundIn, BlockState state, BlockPos pos) {
    }

    @Override
    protected void initGoals() {
        this.goalSelector.add(1, new SwimGoal(this));
        this.goalSelector.add(2, new StymphalianBirdAIFleeGoal(this, 10));
        this.goalSelector.add(3, new MeleeAttackGoal(this, 1.5D, false));
        this.goalSelector.add(5, new WanderAroundFarGoal(this, 1.0D));
        this.goalSelector.add(6, new StymphalianBirdAIAirTargetGoal(this));
        this.goalSelector.add(7, new LookAtEntityGoal(this, LivingEntity.class, 6.0F));
        this.goalSelector.add(8, new LookAroundGoal(this));
        this.targetSelector.add(1, new RevengeGoal(this));
        this.targetSelector.add(2, new StymphalianBirdAITargetGoal(this, LivingEntity.class, true));
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(VICTOR_ENTITY, Optional.empty());
        builder.add(OWNER_ENTITY, Optional.empty());
        builder.add(FLYING, Boolean.FALSE);
        builder.add(TAMED, Boolean.FALSE);
        builder.add(COMMAND, COMMAND_FOLLOW);
    }

    @Override
    public int getXpToDrop() {
        return 10;
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.getWorld().isClient && this.getWorld().getDifficulty() == Difficulty.PEACEFUL) {
            this.remove(RemovalReason.DISCARDED);
        }
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound tag) {
        super.writeCustomDataToNbt(tag);
        if (this.getVictorId() != null) {
            tag.putUuid("VictorUUID", this.getVictorId());
        }
        if (this.getOwnerId() != null) {
            tag.putUuid("OwnerUUID", this.getOwnerId());
        }
        tag.putBoolean("Flying", this.isFlying());
        tag.putBoolean("Tamed", this.isTamed());
        tag.putInt("Command", this.getCommand());
        tag.putInt("SubmissiveFeedings", this.submissiveFeedings);
        tag.putInt("OwnerLandRequestTicks", this.ownerLandRequestTicks);
        if (this.homePos != null) {
            tag.putInt("HomeX", this.homePos.getX());
            tag.putInt("HomeY", this.homePos.getY());
            tag.putInt("HomeZ", this.homePos.getZ());
        }
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound tag) {
        super.readCustomDataFromNbt(tag);
        UUID s;

        if (tag.containsUuid("VictorUUID")) {
            s = tag.getUuid("VictorUUID");
        } else {
            String s1 = tag.getString("VictorUUID");
            s = ServerConfigHandler.getPlayerUuidByName(this.getServer(), s1);
        }

        if (s != null) {
            try {
                this.setVictorId(s);
            } catch (Throwable ignored) {
            }
        }
        if (tag.containsUuid("OwnerUUID")) {
            this.setOwnerId(tag.getUuid("OwnerUUID"));
        }
        this.setFlying(tag.getBoolean("Flying"));
        this.setTamed(tag.getBoolean("Tamed"));
        this.setCommand(tag.getInt("Command"));
        this.submissiveFeedings = tag.getInt("SubmissiveFeedings");
        this.ownerLandRequestTicks = tag.getInt("OwnerLandRequestTicks");
        if (tag.contains("HomeX")) {
            this.homePos = new BlockPos(tag.getInt("HomeX"), tag.getInt("HomeY"), tag.getInt("HomeZ"));
        }
    }

    public boolean isFlying() {
        if (this.getWorld().isClient) {
            return this.isFlying = this.dataTracker.get(FLYING);
        }
        return this.isFlying;
    }

    public void setFlying(boolean flying) {
        this.dataTracker.set(FLYING, flying);
        if (!this.getWorld().isClient) {
            this.isFlying = flying;
        }
    }

    @Override
    public void onDeath(DamageSource cause) {
        if (cause.getAttacker() != null && cause.getAttacker() instanceof LivingEntity && !this.getWorld().isClient) {
            this.setVictorId(cause.getAttacker().getUuid());
            if (this.flock != null) {
                this.flock.setFearTarget((LivingEntity) cause.getAttacker());
            }
        }
        super.onDeath(cause);
    }

    public UUID getVictorId() {
        return this.dataTracker.get(VICTOR_ENTITY).orElse(null);
    }

    public void setVictorId(UUID uuid) {
        this.dataTracker.set(VICTOR_ENTITY, Optional.ofNullable(uuid));
    }

    public UUID getOwnerId() {
        return this.dataTracker.get(OWNER_ENTITY).orElse(null);
    }

    public void setOwnerId(UUID uuid) {
        this.dataTracker.set(OWNER_ENTITY, Optional.ofNullable(uuid));
    }

    public boolean isTamed() {
        return this.dataTracker.get(TAMED);
    }

    public void setTamed(boolean tamed) {
        this.dataTracker.set(TAMED, tamed);
        if (tamed) {
            this.setPersistent();
        }
    }

    public int getCommand() {
        return this.dataTracker.get(COMMAND);
    }

    public void setCommand(int command) {
        this.dataTracker.set(COMMAND, MathHelper.clamp(command, COMMAND_FOLLOW, COMMAND_HUNT));
    }

    public LivingEntity getStymphalianOwner() {
        UUID uuid = this.getOwnerId();
        return uuid == null ? null : this.getWorld().getPlayerByUuid(uuid);
    }

    public boolean isOwnedBy(PlayerEntity player) {
        return player != null && this.getOwnerId() != null && this.getOwnerId().equals(player.getUuid());
    }

    public boolean isCommandedHunting() {
        return this.isTamed() && this.getCommand() == COMMAND_HUNT && this.commandedTargetId != null;
    }

    @Override
    public boolean isTeammate(Entity entity) {
        if (entity == null) {
            return false;
        }
        if (this.isTamed()) {
            if (entity instanceof PlayerEntity player && this.isOwnedBy(player)) {
                return true;
            }
            if (entity instanceof StymphalianBirdEntity bird && this.getOwnerId() != null && this.getOwnerId().equals(bird.getOwnerId())) {
                return true;
            }
        }
        return super.isTeammate(entity);
    }

    private boolean isTameFood(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        Identifier itemId = Registries.ITEM.getId(stack.getItem());
        String id = itemId.getPath();
        return id.contains("beef") || id.contains("porkchop") || id.contains("chicken") || id.contains("mutton")
                || id.contains("rabbit") || id.contains("meat") || id.contains("venison") || id.contains("steak") || id.contains("flesh");
    }

    private void spawnTamingParticles(boolean success) {
        if (this.getWorld() instanceof ServerWorld serverWorld) {
            serverWorld.spawnParticles(success ? ParticleTypes.HEART : ParticleTypes.SMOKE,
                    this.getX(), this.getY() + this.getHeight() * 0.75D, this.getZ(),
                    success ? 8 : 6, 0.35D, 0.35D, 0.35D, 0.02D);
        }
    }

    private boolean isSubmissiveNearAnyPlayer() {
        if (this.isTamed() || this.getWorld().isClient) {
            return false;
        }
        return !this.getWorld().getEntitiesByClass(PlayerEntity.class, this.getBoundingBox().expand(10.0D), this::isSubmissiveFor).isEmpty();
    }

    private boolean isSubmissiveFor(PlayerEntity player) {
        if (this.isTamed() || player == null) {
            return false;
        }
        int nearbyBirds = this.getWorld().getEntitiesByClass(StymphalianBirdEntity.class,
                this.getBoundingBox().expand(18.0D), bird -> bird != this && bird.isAlive() && !bird.isTamed()).size();
        if (nearbyBirds > 0) {
            return false;
        }
        if (this.submissiveFeedings > 0) {
            return true;
        }
        return this.getHealth() <= this.getMaxHealth() * 0.28F;
    }

    public boolean isSubmissive() {
        return !this.isTamed() && (this.submissiveFeedings > 0 || this.getHealth() <= this.getMaxHealth() * 0.28F);
    }

    public void commandHuntTarget(PlayerEntity player, LivingEntity markedTarget) {
        if (markedTarget == null || !markedTarget.isAlive() || markedTarget == this || this.isTeammate(markedTarget)) {
            return;
        }
        this.commandedTargetId = markedTarget.getUuid();
        this.setCommand(COMMAND_HUNT);
        this.setTarget(markedTarget);
        this.ownerLandRequestTicks = 0;
        this.setFlying(true);
        this.aiFlightLaunch = true;
        this.huntTimeout = 20 * 60;
        this.huntOrbitCooldown = 0;
        this.airTarget = this.getAerialHuntOrbitTarget(markedTarget);
        this.getNavigation().stop();
        this.playSound(IafSounds.STYMPHALIAN_BIRD_ATTACK.get(), 1F, 1.3F);
        player.sendMessage(Text.literal("A ave recebeu sua ordem de caca.").formatted(Formatting.RED), true);
    }

    public void commandLandNearOwner(PlayerEntity player) {
        if (!this.isTamed() || !this.isOwnedBy(player)) {
            return;
        }
        this.setCommand(COMMAND_FOLLOW);
        this.setTarget(null);
        this.commandedTargetId = null;
        this.ownerLandRequestTicks = 20 * 12;
        this.airTarget = null;
        this.setFlying(true);
        this.aiFlightLaunch = true;
        player.sendMessage(Text.literal("A ave esta voltando para pousar perto de voce.").formatted(Formatting.YELLOW), true);
    }

    @Override
    public ActionResult interactMob(PlayerEntity player, Hand hand) {
        ItemStack held = player.getStackInHand(hand);
        if (this.isOwnedBy(player)) {
            if (this.isTameFood(held) && this.getHealth() < this.getMaxHealth()) {
                this.heal(6.0F);
                if (!player.isCreative()) held.decrement(1);
                this.playSound(SoundEvents.ENTITY_GENERIC_EAT, 1.0F, 1.1F);
                return ActionResult.SUCCESS;
            }
            if (player.isSneaking()) {
                LivingEntity target = this.getLookTarget(player, 64.0D);
                if (target != null && target != this && !this.isTeammate(target)) {
                    this.commandHuntTarget(player, target);
                    return ActionResult.SUCCESS;
                }
                BlockPos lookBlock = this.getLookBlock(player, 48.0D);
                if (lookBlock != null) {
                    this.homePos = lookBlock;
                    this.setCommand(COMMAND_HOME);
                    this.setTarget(null);
                    this.commandedTargetId = null;
                    player.sendMessage(Text.literal("Modo da ave: lar definido.").formatted(Formatting.GREEN), true);
                    return ActionResult.SUCCESS;
                }
            }
            if (held.isEmpty()) {
                if (this.getCommand() == COMMAND_STAY) {
                    this.setCommand(COMMAND_FOLLOW);
                    this.setFlying(true);
                    player.sendMessage(Text.literal("Modo da ave: seguindo voce.").formatted(Formatting.GREEN), true);
                } else {
                    this.setCommand(COMMAND_STAY);
                    this.setTarget(null);
                    this.airTarget = null;
                    player.sendMessage(Text.literal("Modo da ave: parada.").formatted(Formatting.YELLOW), true);
                }
                return ActionResult.SUCCESS;
            }
            return ActionResult.PASS;
        }
        if (!this.isTamed() && this.isSubmissiveFor(player) && this.isTameFood(held)) {
            this.heal(5.0F);
            this.submissiveFeedings++;
            if (!player.isCreative()) held.decrement(1);
            boolean success = this.submissiveFeedings >= MIN_TAME_FEEDINGS && (this.random.nextInt(3) == 0 || this.submissiveFeedings >= 6);
            if (success) {
                this.setTamed(true);
                this.setOwnerId(player.getUuid());
                this.setVictorId(null);
                this.commandedTargetId = null;
                this.setTarget(null);
                this.setCommand(COMMAND_STAY);
                this.flock = null;
                this.spawnTamingParticles(true);
                player.sendMessage(Text.literal("A ave entrou no seu bando.").formatted(Formatting.GREEN), true);
            } else {
                this.spawnTamingParticles(false);
                player.sendMessage(Text.literal("A ave esta menos hostil. Continue alimentando sem atacar.").formatted(Formatting.YELLOW), true);
            }
            this.playSound(SoundEvents.ENTITY_GENERIC_EAT, 1.0F, 1.0F);
            return ActionResult.SUCCESS;
        }
        if (!this.isTamed() && this.isSubmissiveFor(player)) {
            player.sendMessage(Text.literal("Ela esta ferida e isolada. Carne pode ganhar a confianca dela.").formatted(Formatting.YELLOW), true);
            return ActionResult.SUCCESS;
        }
        return super.interactMob(player, hand);
    }

    private BlockPos getLookBlock(PlayerEntity player, double range) {
        Vec3d start = player.getEyePos();
        Vec3d end = start.add(player.getRotationVec(1.0F).multiply(range));
        HitResult result = this.getWorld().raycast(new RaycastContext(start, end, RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, player));
        if (result instanceof BlockHitResult blockHit && result.getType() != HitResult.Type.MISS) {
            return blockHit.getBlockPos().offset(blockHit.getSide()).toImmutable();
        }
        return null;
    }

    private LivingEntity getLookTarget(PlayerEntity player, double range) {
        Vec3d start = player.getEyePos();
        Vec3d look = player.getRotationVec(1.0F).normalize();
        Box search = player.getBoundingBox().stretch(look.multiply(range)).expand(2.0D);
        LivingEntity best = null;
        double bestScore = 0.94D;
        for (LivingEntity entity : this.getWorld().getEntitiesByClass(LivingEntity.class, search,
                entity -> entity != player && entity != this && entity.isAlive() && !this.isTeammate(entity))) {
            Vec3d toEntity = entity.getBoundingBox().getCenter().subtract(start).normalize();
            double score = look.dotProduct(toEntity);
            if (score > bestScore && this.isDirectPathBetweenPoints(entity, start, entity.getBoundingBox().getCenter())) {
                bestScore = score;
                best = entity;
            }
        }
        return best;
    }

    public LivingEntity getVictor() {
        try {
            UUID uuid = this.getVictorId();
            return uuid == null ? null : this.getWorld().getPlayerByUuid(uuid);
        } catch (IllegalArgumentException var2) {
            return null;
        }
    }

    public void setVictor(LivingEntity player) {
        this.setVictorId(player.getUuid());
    }

    public boolean isVictor(LivingEntity entityIn) {
        return entityIn == this.getVictor();
    }

    public boolean isTargetBlocked(Vec3d target) {
        return this.getWorld().raycast(new RaycastContext(target, this.getCameraPosVec(1.0F), RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, this)).getType() == HitResult.Type.MISS;
    }

    @Override
    public boolean tryAttack(Entity entityIn) {
        if (this.getAnimation() == NO_ANIMATION) {
            this.setAnimation(ANIMATION_PECK);
        }
        return true;
    }


    @Override
    public void tickMovement() {
        super.tickMovement();
        if (this.getWorld().getDifficulty() == Difficulty.PEACEFUL && this.getTarget() instanceof PlayerEntity) {
            this.setTarget(null);
        }
        if (this.getTarget() != null && (this.getTarget() instanceof PlayerEntity && ((PlayerEntity) this.getTarget()).isCreative() || this.getVictor() != null && this.isVictor(this.getTarget()))) {
            this.setTarget(null);
        }
        if (this.isTamed()) {
            this.flock = null;
            if (this.getTarget() != null && this.isTeammate(this.getTarget())) {
                this.setTarget(null);
            }
            this.updateTamedBehavior();
        } else {
            if (this.flock == null) {
                StymphalianBirdFlock otherFlock = StymphalianBirdFlock.getNearbyFlock(this);
                if (otherFlock == null) {
                    this.flock = StymphalianBirdFlock.createFlock(this);
                } else {
                    this.flock = otherFlock;
                    this.flock.addToFlock(this);
                }
            } else {
                if (!this.flock.isLeader(this)) {
                    double dist = this.squaredDistanceTo(this.flock.getLeader());
                    if (dist > 360) {
                        this.setFlying(true);
                        this.navigation.stop();
                        this.airTarget = StymphalianBirdAIAirTargetGoal.getNearbyAirTarget(this.flock.getLeader());
                        this.aiFlightLaunch = false;
                    } else if (!this.flock.getLeader().isFlying()) {
                        this.setFlying(false);
                        this.airTarget = null;
                        this.aiFlightLaunch = false;
                    }
                    if (this.isOnGround() && dist < 40 && this.getAnimation() != ANIMATION_SHOOT_ARROWS) {
                        this.setFlying(false);
                    }
                }
                this.flock.update();
            }
        }
        if (!this.getWorld().isClient && this.getTarget() != null && this.getTarget().isAlive()) {
            double dist = this.squaredDistanceTo(this.getTarget());
            if (this.getAnimation() == ANIMATION_PECK && this.getAnimationTick() == 7) {
                if (dist < 1.5F) {
                    this.getTarget().damage(this.getWorld().getDamageSources().mobAttack(this), ((int) this.getAttributeInstance(EntityAttributes.GENERIC_ATTACK_DAMAGE).getValue()));
                }
                if (this.isOnGround()) {
                    this.setFlying(false);
                }
            }
            if (this.getAnimation() != ANIMATION_PECK && this.getAnimation() != ANIMATION_SHOOT_ARROWS && dist > 3 && dist < 225) {
                this.setAnimation(ANIMATION_SHOOT_ARROWS);
            }
            if (this.getAnimation() == ANIMATION_SHOOT_ARROWS) {
                LivingEntity target = this.getTarget();
                this.lookAtEntity(target, 360, 360);
                if (this.isFlying()) {
                    this.setYaw(this.bodyYaw);
                    if ((this.getAnimationTick() == 7 || this.getAnimationTick() == 14) && this.isDirectPathBetweenPoints(this, this.getPos(), target.getPos())) {
                        this.playSound(IafSounds.STYMPHALIAN_BIRD_ATTACK.get(), 1, 1);
                        for (int i = 0; i < 4; i++) {
                            float wingX = (float) (this.getX() + 1.8F * 0.5F * MathHelper.cos((float) ((this.getYaw() + 180 * (i % 2)) * Math.PI / 180)));
                            float wingZ = (float) (this.getZ() + 1.8F * 0.5F * MathHelper.sin((float) ((this.getYaw() + 180 * (i % 2)) * Math.PI / 180)));
                            float wingY = (float) (this.getY() + 1F);
                            double d0 = target.getX() - wingX;
                            double d1 = target.getBoundingBox().minY - wingY;
                            double d2 = target.getZ() - wingZ;
                            double d3 = Math.sqrt(d0 * d0 + d2 * d2);
                            StymphalianFeatherEntity entityarrow = new StymphalianFeatherEntity(IafEntities.STYMPHALIAN_FEATHER.get(), this.getWorld(), this);
                            entityarrow.setPosition(wingX, wingY, wingZ);
                            entityarrow.setVelocity(d0, d1 + d3 * 0.10000000298023224D, d2, 1.6F,
                                    14 - this.getWorld().getDifficulty().getId() * 4);
                            this.playSound(SoundEvents.ENTITY_SKELETON_SHOOT, 1.0F, 1.0F / (this.getRandom().nextFloat() * 0.4F + 0.8F));
                            this.getWorld().spawnEntity(entityarrow);
                        }
                    }
                } else {
                    this.setFlying(true);
                }
            }
        }
        boolean flying = this.isFlying() && !this.isOnGround() || this.airBorneCounter > 10 || this.getAnimation() == ANIMATION_SHOOT_ARROWS;
        if (flying && this.flyProgress < 20.0F) {
            this.flyProgress += 1F;
        } else if (!flying && this.flyProgress > 0.0F) {
            this.flyProgress -= 1F;
        }
        if (!this.isFlying() && this.airTarget != null && this.isOnGround() && !this.getWorld().isClient) {
            this.airTarget = null;
        }
        if (this.isFlying() && this.getTarget() == null) {
            this.flyAround();
        } else if (this.getTarget() != null) {
            this.flyTowardsTarget();
        }
        if (!this.getWorld().isClient && this.doesWantToLand() && !this.aiFlightLaunch && this.getAnimation() != ANIMATION_SHOOT_ARROWS) {
            this.setFlying(false);
            this.airTarget = null;
        }
        if (!this.getWorld().isClient && this.doesNotCollide(0, 0, 0) && !this.isFlying()) {
            this.setFlying(true);
            this.launchTicks = 0;
            this.flyTicks = 0;
            this.aiFlightLaunch = true;
        }
        if (!this.getWorld().isClient && this.isOnGround() && this.isFlying() && !this.aiFlightLaunch && this.getAnimation() != ANIMATION_SHOOT_ARROWS) {
            this.setFlying(false);
            this.airTarget = null;
        }
        if (!this.getWorld().isClient && !this.isTamed() && (this.flock == null || this.flock.isLeader(this)) && this.getRandom().nextInt(FLIGHT_CHANCE_PER_TICK) == 0 && !this.isFlying() && this.getPassengerList().isEmpty() && !this.isBaby() && this.isOnGround()) {
            this.setFlying(true);
            this.launchTicks = 0;
            this.flyTicks = 0;
            this.aiFlightLaunch = true;
        }
        if (!this.getWorld().isClient) {
            if (this.aiFlightLaunch && this.launchTicks < 40) {
                this.launchTicks++;
            } else {
                this.launchTicks = 0;
                this.aiFlightLaunch = false;
            }
            if (this.isFlying()) {
                this.flyTicks++;
            } else {
                this.flyTicks = 0;
            }
        }
        if (!this.isOnGround()) {
            this.airBorneCounter++;
        } else {
            this.airBorneCounter = 0;
        }
        if (this.getAnimation() == ANIMATION_SHOOT_ARROWS && !this.isFlying() && !this.getWorld().isClient) {
            this.setFlying(true);
            this.aiFlightLaunch = true;
        }
        com.iafenvoy.iceandfire.entity.ai.HiroCreatureMovementTuner.stabilizeAerial(
                this,
                this.isFlying(),
                false,
                this.getTarget() != null || this.airTarget != null,
                185.0D,
                245.0D,
                0.22D,
                0.40D
        );
        AnimationHandler.INSTANCE.updateAnimations(this);
    }


    private void updateTamedBehavior() {
        LivingEntity owner = this.getStymphalianOwner();
        if (owner == null) {
            return;
        }

        if (this.ownerLandRequestTicks > 0) {
            this.ownerLandRequestTicks--;
            this.setTarget(null);
            this.commandedTargetId = null;
            double dist = this.squaredDistanceTo(owner);
            if (dist > 9.0D) {
                this.setCommand(COMMAND_FOLLOW);
                this.setFlying(true);
                this.aiFlightLaunch = true;
                this.airTarget = BlockPos.ofFloored(owner.getX(), owner.getY() + 1.05D, owner.getZ());
            } else {
                this.ownerLandRequestTicks = 0;
                this.setCommand(COMMAND_STAY);
                this.airTarget = null;
                this.setFlying(false);
                this.aiFlightLaunch = false;
                this.getNavigation().stop();
            }
            return;
        }

        if (this.getCommand() == COMMAND_HUNT) {
            this.updateCommandedHunt(owner);
            return;
        }

        if (this.getCommand() == COMMAND_STAY) {
            this.airTarget = null;
            this.commandedTargetId = null;
            this.setTarget(null);
            if (this.isOnGround()) {
                this.setFlying(false);
            }
            return;
        }

        if (this.getCommand() == COMMAND_HOME) {
            this.updateHomeBehavior();
            return;
        }

        if (this.ownerMarkedTargetCooldown > 0) {
            this.ownerMarkedTargetCooldown--;
        }

        if (owner instanceof PlayerEntity playerOwner && this.getCommand() == COMMAND_FOLLOW && this.ownerMarkedTargetCooldown <= 0) {
            LivingEntity ownerMarkedTarget = null;
            if (ownerMarkedTarget != null && ownerMarkedTarget.isAlive() && ownerMarkedTarget != this && !this.isTeammate(ownerMarkedTarget) && ownerMarkedTarget.squaredDistanceTo(owner) < 4096.0D) {
                this.ownerMarkedTargetCooldown = 60;
                this.commandHuntTarget(playerOwner, ownerMarkedTarget);
                return;
            }
        }

        if (this.getTarget() == null && this.getCommand() == COMMAND_FOLLOW) {
            double dist = this.squaredDistanceTo(owner);
            if (owner instanceof PlayerEntity playerOwner && playerOwner.isSneaking()) {
                if (dist > 9.0D) {
                    this.setFlying(true);
                    this.aiFlightLaunch = true;
                    this.airTarget = BlockPos.ofFloored(owner.getX(), owner.getY() + 1.2D, owner.getZ());
                } else {
                    this.airTarget = null;
                    this.setFlying(false);
                    this.aiFlightLaunch = false;
                    this.getNavigation().stop();
                }
                return;
            }

            if (dist > 196.0D || this.airTarget == null || this.random.nextInt(45) == 0) {
                double angle = this.random.nextDouble() * Math.PI * 2.0D;
                double radius = 8.0D + this.random.nextDouble() * 5.0D;
                double x = owner.getX() + Math.cos(angle) * radius;
                double z = owner.getZ() + Math.sin(angle) * radius;
                double y = owner.getY() + owner.getHeight() + 4.0D + this.random.nextDouble() * 3.0D;
                this.setFlying(true);
                this.aiFlightLaunch = true;
                this.airTarget = BlockPos.ofFloored(x, y, z);
            } else if (dist < 36.0D) {
                double dx = this.getX() - owner.getX();
                double dz = this.getZ() - owner.getZ();
                double len = Math.sqrt(dx * dx + dz * dz);
                if (len < 0.001D) {
                    dx = this.random.nextBoolean() ? 1.0D : -1.0D;
                    dz = this.random.nextBoolean() ? 1.0D : -1.0D;
                    len = Math.sqrt(dx * dx + dz * dz);
                }
                dx /= len;
                dz /= len;
                this.setFlying(true);
                this.aiFlightLaunch = true;
                this.airTarget = BlockPos.ofFloored(owner.getX() + dx * 10.0D, owner.getY() + owner.getHeight() + 5.0D, owner.getZ() + dz * 10.0D);
            }
        }
    }

    private void updateHomeBehavior() {
        if (this.homePos == null) {
            this.homePos = this.getBlockPos();
        }
        if (this.getTarget() != null && !this.isTeammate(this.getTarget())) {
            this.setFlying(true);
            return;
        }
        this.setTarget(null);
        this.commandedTargetId = null;
        if (this.homeWanderCooldown > 0) {
            this.homeWanderCooldown--;
        }
        double dist = this.squaredDistanceTo(Vec3d.ofCenter(this.homePos));
        if (dist > 100.0D || this.airTarget == null || this.homeWanderCooldown <= 0) {
            this.setFlying(true);
            this.aiFlightLaunch = true;
            this.homeWanderCooldown = 60 + this.random.nextInt(100);
            this.airTarget = this.homePos.add(this.random.nextInt(15) - 7, 3 + this.random.nextInt(5), this.random.nextInt(15) - 7);
        }
    }

    private void updateCommandedHunt(LivingEntity owner) {
        LivingEntity target = this.getCommandedTarget();
        if (target == null || !target.isAlive() || this.isTeammate(target)) {
            this.setCommand(COMMAND_FOLLOW);
            this.commandedTargetId = null;
            this.setTarget(null);
            this.huntOrbitCooldown = 0;
            return;
        }
        if (owner != null && this.squaredDistanceTo(owner) > 65536.0D) {
            this.setCommand(COMMAND_FOLLOW);
            this.commandedTargetId = null;
            this.setTarget(null);
            this.huntOrbitCooldown = 0;
            return;
        }
        if (this.huntTimeout-- <= 0) {
            this.setCommand(COMMAND_FOLLOW);
            this.commandedTargetId = null;
            this.setTarget(null);
            this.huntOrbitCooldown = 0;
            return;
        }
        this.setTarget(target);
        this.setFlying(true);
        this.aiFlightLaunch = true;
        if (this.huntOrbitCooldown > 0) {
            this.huntOrbitCooldown--;
        }
        if (this.airTarget == null || this.huntOrbitCooldown <= 0 || this.squaredDistanceTo(Vec3d.ofCenter(this.airTarget)) < 9.0D) {
            this.airTarget = this.getAerialHuntOrbitTarget(target);
            this.huntOrbitCooldown = 20 + this.random.nextInt(25);
        }
    }

    private LivingEntity getCommandedTarget() {
        if (this.commandedTargetId == null) {
            return null;
        }
        LivingEntity current = this.getTarget();
        if (current != null && current.getUuid().equals(this.commandedTargetId)) {
            return current;
        }
        if (this.getWorld() instanceof ServerWorld serverWorld) {
            Entity entity = serverWorld.getEntity(this.commandedTargetId);
            if (entity instanceof LivingEntity living) {
                return living;
            }
        }
        for (LivingEntity living : this.getWorld().getEntitiesByClass(LivingEntity.class, this.getBoundingBox().expand(96.0D), entity -> entity.getUuid().equals(this.commandedTargetId))) {
            return living;
        }
        return null;
    }

    private BlockPos getAerialHuntOrbitTarget(LivingEntity target) {
        double angle = this.random.nextDouble() * Math.PI * 2.0D;
        double radius = 6.0D + this.random.nextDouble() * 7.0D;
        double x = target.getX() + Math.cos(angle) * radius;
        double z = target.getZ() + Math.sin(angle) * radius;
        double y = target.getY() + target.getHeight() + 4.0D + this.random.nextDouble() * 3.0D;
        return BlockPos.ofFloored(x, y, z);
    }

    private boolean shouldStayLandedForOwnerInteraction() {
        if (!this.isTamed() || this.getCommand() != COMMAND_FOLLOW) {
            return false;
        }
        LivingEntity owner = this.getStymphalianOwner();
        return owner instanceof PlayerEntity player && player.isSneaking() && this.squaredDistanceTo(owner) < 16.0D;
    }

    public boolean isDirectPathBetweenPoints(Entity entity, Vec3d vec1, Vec3d vec2) {
        return this.getWorld().raycast(new RaycastContext(vec1, vec2, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, this)).getType() == HitResult.Type.MISS;
    }

    public void flyAround() {
        if (this.airTarget != null && this.isFlying()) {
            if (!this.isTargetInAir() || this.flyTicks > 6000 || !this.isFlying()) {
                this.airTarget = null;
            }
            this.flyTowardsTarget();
        }
    }

    public void flyTowardsTarget() {
        if (this.airTarget != null && this.isTargetInAir() && this.isFlying() && this.getDistanceSquared(new Vec3d(this.airTarget.getX(), this.getY(), this.airTarget.getZ())) > 3) {
            double targetX = this.airTarget.getX() + 0.5D - this.getX();
            double targetY = Math.min(this.airTarget.getY(), 256) + 1D - this.getY();
            double targetZ = this.airTarget.getZ() + 0.5D - this.getZ();
            double motionX = (Math.signum(targetX) * 0.5D - this.getVelocity().x) * 0.100000000372529 * this.getFlySpeed(false);
            double motionY = (Math.signum(targetY) * 0.5D - this.getVelocity().y) * 0.100000000372529 * this.getFlySpeed(true);
            double motionZ = (Math.signum(targetZ) * 0.5D - this.getVelocity().z) * 0.100000000372529 * this.getFlySpeed(false);
            this.setVelocity(this.getVelocity().add(motionX, motionY, motionZ));
            float angle = (float) (Math.atan2(this.getVelocity().z, this.getVelocity().x) * 180.0D / Math.PI) - 90.0F;
            float rotation = MathHelper.wrapDegrees(angle - this.getYaw());
            this.forwardSpeed = 0.5F;
            this.prevYaw = this.getYaw();
            this.setYaw(this.getYaw() + rotation);
            if (!this.isFlying()) {
                this.setFlying(true);
            }
        } else {
            this.airTarget = null;
        }
        if (this.airTarget != null && this.isTargetInAir() && this.isFlying() && this.getDistanceSquared(new Vec3d(this.airTarget.getX(), this.getY(), this.airTarget.getZ())) < 3 && this.doesWantToLand()) {
            this.setFlying(false);
        }
    }

    private float getFlySpeed(boolean y) {
        float speed = 2;
        if (this.isCommandedHunting()) {
            speed = 3.5F;
        }
        if (!this.isTamed() && this.flock != null && !this.flock.isLeader(this) && this.squaredDistanceTo(this.flock.getLeader()) > 10) {
            speed = 4;
        }
        if (this.getAnimation() == ANIMATION_SHOOT_ARROWS && !y) {
            speed *= 0.05F;
        }
        return speed;
    }

    @Override
    public void playAmbientSound() {
        if (this.getAnimation() == IAnimatedEntity.NO_ANIMATION) {
            this.setAnimation(ANIMATION_SPEAK);
        }
        super.playAmbientSound();
    }

    @Override
    protected void playHurtSound(DamageSource source) {
        if (this.getAnimation() == IAnimatedEntity.NO_ANIMATION) {
            this.setAnimation(ANIMATION_SPEAK);
        }
        super.playHurtSound(source);
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return IafSounds.STYMPHALIAN_BIRD_IDLE.get();
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return IafSounds.STYMPHALIAN_BIRD_HURT.get();
    }

    @Override
    protected SoundEvent getDeathSound() {
        return IafSounds.STYMPHALIAN_BIRD_DIE.get();
    }

    @Override
    public EntityData initialize(ServerWorldAccess worldIn, LocalDifficulty difficultyIn, SpawnReason reason, EntityData spawnDataIn) {
        spawnDataIn = super.initialize(worldIn, difficultyIn, reason, spawnDataIn);
        this.getAttributeInstance(EntityAttributes.GENERIC_FOLLOW_RANGE).setBaseValue(IafCommonConfig.INSTANCE.stymphalianBird.targetSearchLength.getValue());
        return spawnDataIn;
    }

    @Override
    public void setTarget(LivingEntity entity) {
        if (entity != null && (this.isVictor(entity) || this.isTeammate(entity))) {
            return;
        }
        super.setTarget(entity);
        if (!this.isTamed() && this.flock != null && this.flock.isLeader(this) && entity != null) {
            this.flock.onLeaderAttack(entity);
        }
    }

    public float getDistanceSquared(Vec3d Vector3d) {
        float f = (float) (this.getX() - Vector3d.x);
        float f1 = (float) (this.getY() - Vector3d.y);
        float f2 = (float) (this.getZ() - Vector3d.z);
        return f * f + f1 * f1 + f2 * f2;
    }

    protected boolean isTargetInAir() {
        return this.airTarget != null && ((this.getWorld().getBlockState(this.airTarget).isAir()) || this.getWorld().getBlockState(this.airTarget).isAir());
    }

    public boolean doesWantToLand() {
        if (this.isSubmissiveNearAnyPlayer() || this.shouldStayLandedForOwnerInteraction()) {
            return true;
        }
        if (this.isTamed() && this.getCommand() != COMMAND_STAY) {
            return false;
        }
        if (!this.isTamed() && this.flock != null) {
            if (!this.flock.isLeader(this) && this.flock.getLeader() != null) {
                return this.flock.getLeader().doesWantToLand();
            }
        }
        return this.flyTicks > 500 || this.flyTicks > 40 && this.flyProgress == 0;
    }

    @Override
    public int getAnimationTick() {
        return this.animationTick;
    }

    @Override
    public void setAnimationTick(int tick) {
        this.animationTick = tick;
    }

    @Override
    public Animation getAnimation() {
        return this.currentAnimation;
    }

    @Override
    public void setAnimation(Animation animation) {
        this.currentAnimation = animation;
    }

    @Override
    public Animation[] getAnimations() {
        return new Animation[]{NO_ANIMATION, ANIMATION_PECK, ANIMATION_SHOOT_ARROWS, ANIMATION_SPEAK};
    }

    @Override
    public boolean shouldAnimalsFear(Entity entity) {
        return IafCommonConfig.INSTANCE.stymphalianBird.attackAnimals.getValue();
    }

    @Override
    public boolean isPersistent() {
        return true;
    }

    @Override
    public boolean canImmediatelyDespawn(double distanceToClosestPlayer) {
        return false;
    }
}
