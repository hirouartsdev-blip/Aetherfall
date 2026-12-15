package dev.obscuria.aquamirae.common.entity;

import dev.obscuria.aquamirae.Aquamirae;
import dev.obscuria.aquamirae.common.entity.ai.ScuttlerAvoidEntityGoal;
import dev.obscuria.aquamirae.common.entity.ai.ScuttlerSearchForItemsGoal;
import dev.obscuria.aquamirae.common.entity.ai.ScuttlerStrollGoal;
import dev.obscuria.aquamirae.config.CommonConfig;
import dev.obscuria.aquamirae.config.ConfiguredAttribute;
import dev.obscuria.aquamirae.registry.AquamiraeEntityTypes;
import dev.obscuria.aquamirae.registry.AquamiraeItems;
import dev.obscuria.aquamirae.registry.AquamiraeSounds;
import dev.obscuria.aquamirae.registry.tags.AquamiraeBlockTags;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.network.syncher.SynchedEntityData.Builder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.EasingType;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.animation.AnimatableManager.ControllerRegistrar;
import software.bernie.geckolib.constant.DefaultAnimations;
import software.bernie.geckolib.util.GeckoLibUtil;

public class Scuttler extends Animal implements GeoEntity {
   protected static final EntityDataAccessor<Boolean> DATA_ID_BEETLED = SynchedEntityData.defineId(Scuttler.class, EntityDataSerializers.BOOLEAN);
   protected static final RawAnimation ANIM_BEETLED = RawAnimation.begin().thenLoop("misc.beetled");
   public float localInSnow;
   public float localInSnowO;
   public float localInWater;
   public float localInWaterO;
   protected final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
   protected int ticksSinceEaten;

   public Scuttler(EntityType<? extends Scuttler> type, Level level) {
      super(type, level);
      this.setPathfindingMalus(PathType.WATER, 0.0F);
      this.setCanPickUpLoot(true);
   }

   public ItemStack getStolenItem() {
      return this.getItemBySlot(EquipmentSlot.MAINHAND);
   }

   public void setStolenItem(ItemStack stack) {
      this.setItemSlot(EquipmentSlot.MAINHAND, stack);
   }

   public boolean isBeetled() {
      return (Boolean)this.entityData.get(DATA_ID_BEETLED);
   }

   public void setBeetled(boolean beetled) {
      this.entityData.set(DATA_ID_BEETLED, beetled);
   }

   public boolean canMove() {
      return !this.isBeetled();
   }

   public double getBaseScale() {
      return this.getAttributeBaseValue(Attributes.SCALE);
   }

   public void setBaseScale(double value) {
      Objects.requireNonNull(this.getAttribute(Attributes.SCALE)).setBaseValue(value);
   }

   public void addBaseScale(double value) {
      this.setBaseScale(this.getBaseScale() + value);
   }

   protected void registerGoals() {
      this.goalSelector.addGoal(1, new ScuttlerAvoidEntityGoal(this, Player.class, 6.0F, 1.4, 1.4));
      this.goalSelector.addGoal(2, new ScuttlerSearchForItemsGoal(this));
      this.goalSelector.addGoal(3, new ScuttlerStrollGoal(this, 1.0));
   }

   public void tick() {
      super.tick();
      this.localInSnowO = this.localInSnow;
      this.localInWaterO = this.localInWater;
      this.localInSnow = Mth.clamp(this.localInSnow + (this.getInBlockState().is(Blocks.SNOW) ? 0.25F : -0.25F), 0.0F, 1.0F);
      this.localInWater = Mth.clamp(this.localInWater + (this.getInBlockState().is(Blocks.WATER) ? 0.25F : -0.25F), 0.0F, 1.0F);
      this.floatOnWater();
      this.checkInsideBlocks();
      if (!this.level().isClientSide()) {
         if (this.isBeetled() && this.tickCount % 18 == 0) {
            float pitch = 0.95F + 0.1F * this.random.nextFloat();
            this.playSound(AquamiraeSounds.ENTITY_SCUTTLER_UPSIDED, 0.35F, pitch);
         }
      }
   }

   public void aiStep() {
      super.aiStep();
      if (this.level() instanceof ServerLevel level) {
         if (this.isAlive() && this.isEffectiveAi()) {
            ItemStack stack = this.getStolenItem();
            if (this.canEat(stack)) {
               this.ticksSinceEaten++;
               if (this.ticksSinceEaten > 100) {
                  ItemStack result = stack.finishUsingItem(this.level(), this);
                  if (!result.isEmpty()) {
                     this.setStolenItem(result);
                  }

                  this.sendParticlesAroundSelf(ParticleTypes.HAPPY_VILLAGER, 16);
                  this.addBaseScale(0.25);
                  this.ticksSinceEaten = 0;
               } else if (this.ticksSinceEaten > 60 && (this.ticksSinceEaten - 2) % 4 == 0) {
                  this.playSound(this.getEatingSound(stack), 1.0F, 1.0F);
                  this.level().broadcastEntityEvent(this, (byte)45);
                  level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, stack), this.getX(), this.getEyeY(), this.getZ(), 6, 0.15, 0.15, 0.15, 0.02);
               }
            }

            if (this.getBaseScale() > 3.5 && this.tickCount % 10 == 0) {
               if (this.canEvolve()) {
                  this.evolveToShellback();
               }

               this.sendParticlesAroundSelf(ParticleTypes.HAPPY_VILLAGER, 4);
            }
         }
      }
   }

   public boolean canStandOnFluid(FluidState state) {
      return state.is(FluidTags.WATER);
   }

   public boolean hurt(DamageSource source, float amount) {
      if (!super.hurt(source, amount)) {
         return false;
      } else if (source.getEntity() == null) {
         return true;
      } else {
         this.maybeDropStolenItem();
         this.addDeltaMovement(new Vec3(0.0, 0.1, 0.0));
         this.setBeetled(!this.isBeetled());
         this.hurtMarked = true;
         return true;
      }
   }

   public ItemStack equipItemIfPossible(ItemStack stack) {
      if (!this.isBeetled() && this.getStolenItem().isEmpty()) {
         this.setStolenItem(stack);
         return stack;
      } else {
         return ItemStack.EMPTY;
      }
   }

   public void addAdditionalSaveData(CompoundTag tag) {
      super.addAdditionalSaveData(tag);
      tag.putBoolean("IsBeetled", this.isBeetled());
   }

   public void readAdditionalSaveData(CompoundTag tag) {
      super.readAdditionalSaveData(tag);
      this.setBeetled(tag.getBoolean("IsBeetled"));
   }

   public boolean isFood(ItemStack stack) {
      return stack.is((Item)AquamiraeItems.JELLYFISH_JELLY.get());
   }

   protected void defineSynchedData(Builder builder) {
      super.defineSynchedData(builder);
      builder.define(DATA_ID_BEETLED, false);
   }

   protected PathNavigation createNavigation(Level level) {
      return new Scuttler.ScuttlerPathNavigation(this, level);
   }

   protected void playStepSound(BlockPos pos, BlockState state) {
      if (this.canMove()) {
         this.playSound(AquamiraeSounds.ENTITY_SCUTTLER_STEP, 0.4F, 1.0F);
      }
   }

   protected SoundEvent getHurtSound(DamageSource source) {
      return AquamiraeSounds.ENTITY_SCUTTLER_HURT;
   }

   protected SoundEvent getDeathSound() {
      return AquamiraeSounds.ENTITY_SCUTTLER_DEATH;
   }

   public void registerControllers(ControllerRegistrar controllers) {
      controllers.add(
         new AnimationController(
               this,
               "Default",
               10,
               state -> ((Scuttler)state.getAnimatable()).isBeetled() ? state.setAndContinue(ANIM_BEETLED) : state.setAndContinue(DefaultAnimations.WALK)
            )
            .setOverrideEasingType(EasingType.EASE_IN_OUT_BACK)
      );
   }

   public AnimatableInstanceCache getAnimatableInstanceCache() {
      return this.cache;
   }

   @Nullable
   public AgeableMob getBreedOffspring(ServerLevel serverLevel, AgeableMob ageableMob) {
      return null;
   }

   public SpawnGroupData finalizeSpawn(
      ServerLevelAccessor level, DifficultyInstance difficulty, MobSpawnType spawnType, @Nullable SpawnGroupData spawnGroupData
   ) {
      ConfiguredAttribute.applyAttributes(this, CommonConfig.SCUTTLER_ATTRIBUTES);
      double variantModifier = Mth.clampedMap(this.getBaseScale(), 0.5, 1.5, -1.0, 1.0);
      if (this.getAttribute(Attributes.MOVEMENT_SPEED) != null) {
         AttributeModifier modifier = new AttributeModifier(Aquamirae.id("bonus"), variantModifier * -0.25, Operation.ADD_MULTIPLIED_TOTAL);
         Objects.requireNonNull(this.getAttribute(Attributes.MOVEMENT_SPEED)).addPermanentModifier(modifier);
      }

      if (this.getAttribute(Attributes.MAX_HEALTH) != null) {
         AttributeModifier modifier = new AttributeModifier(Aquamirae.id("bonus"), variantModifier * 0.5, Operation.ADD_MULTIPLIED_TOTAL);
         Objects.requireNonNull(this.getAttribute(Attributes.MAX_HEALTH)).addPermanentModifier(modifier);
      }

      this.setHealth(this.getMaxHealth());
      return super.finalizeSpawn(level, difficulty, spawnType, spawnGroupData);
   }

   protected void updateWalkAnimation(float partialTick) {
      super.updateWalkAnimation(partialTick * (float)Math.pow(this.getBaseScale(), -0.5));
   }

   private boolean canEvolve() {
      EntityDimensions dimensions = ((EntityType)AquamiraeEntityTypes.SHELLBACK.get()).getDimensions();
      return this.level().noCollision(dimensions.makeBoundingBox(this.getX(), this.getY(), this.getZ()));
   }

   private void evolveToShellback() {
      if (this.level() instanceof ServerLevel level) {
         Shellback entity = new Shellback((EntityType)AquamiraeEntityTypes.SHELLBACK.get(), this.level());
         entity.moveTo(this.getX(), this.getY(), this.getZ(), this.getYRot(), this.getXRot());
         entity.setYBodyRot(this.yBodyRot);
         entity.setYHeadRot(this.getYHeadRot());
         this.level().addFreshEntity(entity);
         DifficultyInstance difficulty = level.getCurrentDifficultyAt(this.blockPosition());
         entity.finalizeSpawn(level, difficulty, MobSpawnType.BREEDING, null);
         this.playSound(AquamiraeSounds.ENTITY_SCUTTLER_HURT, 1.0F, 1.0F);
         this.maybeDropStolenItem();
         this.discard();
      }
   }

   private void sendParticlesAroundSelf(ParticleOptions options, int count) {
      if (this.level() instanceof ServerLevel level) {
         double var6 = 0.25 * this.getBaseScale();
         level.sendParticles(options, this.getX(), this.getY() + var6 / 2.0, this.getZ(), count, var6, var6, var6, 0.02);
      }
   }

   private boolean canEat(ItemStack stack) {
      return this.getBaseScale() < 3.5 && stack.is((Item)AquamiraeItems.JELLYFISH_JELLY.get());
   }

   private void maybeDropStolenItem() {
      if (!this.getStolenItem().isEmpty()) {
         this.spawnAtLocation(this.getStolenItem());
         this.setStolenItem(ItemStack.EMPTY);
      }
   }

   private void floatOnWater() {
      if (this.isInWater()) {
         CollisionContext context = CollisionContext.of(this);
         if (context.isAbove(LiquidBlock.STABLE_SHAPE, this.blockPosition(), true) && !this.level().isWaterAt(this.blockPosition().above())) {
            this.setOnGround(true);
         } else {
            this.setDeltaMovement(this.getDeltaMovement().scale(0.5).add(0.0, 0.05, 0.0));
         }
      }
   }

   public static boolean checkSpawnRules(EntityType<Scuttler> type, ServerLevelAccessor level, MobSpawnType spawnType, BlockPos pos, RandomSource random) {
      return level.getBlockState(pos.below()).is(AquamiraeBlockTags.SCUTTLER_SPAWNABLE_ON);
   }

   static class ScuttlerNodeEvaluator extends WalkNodeEvaluator {
      protected boolean isAmphibious() {
         return true;
      }
   }

   static class ScuttlerPathNavigation extends GroundPathNavigation {
      ScuttlerPathNavigation(Scuttler scuttler, Level level) {
         super(scuttler, level);
      }

      protected PathFinder createPathFinder(int maxVisitedNodes) {
         this.nodeEvaluator = new Scuttler.ScuttlerNodeEvaluator();
         this.nodeEvaluator.setCanPassDoors(true);
         return new PathFinder(this.nodeEvaluator, maxVisitedNodes);
      }

      protected boolean hasValidPathType(PathType pathType) {
         return pathType == PathType.WATER || super.hasValidPathType(pathType);
      }

      public boolean isStableDestination(BlockPos pos) {
         return this.level.getBlockState(pos).is(Blocks.WATER) || super.isStableDestination(pos);
      }
   }
}
