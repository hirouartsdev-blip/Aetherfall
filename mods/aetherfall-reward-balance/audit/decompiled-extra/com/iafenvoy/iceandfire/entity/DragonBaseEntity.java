package com.iafenvoy.iceandfire.entity;

import com.iafenvoy.iceandfire.IceAndFire;
import com.iafenvoy.iceandfire.config.IafCommonConfig;
import com.iafenvoy.iceandfire.data.DragonColor;
import com.iafenvoy.iceandfire.data.DragonType;
import com.iafenvoy.iceandfire.data.component.ChainData;
import com.iafenvoy.iceandfire.entity.ai.DragonAIAerialPursuitGoal;
import com.iafenvoy.iceandfire.entity.ai.DragonAIAirshipThreatGoal;
import com.iafenvoy.iceandfire.entity.ai.DragonAIAttackMeleeGoal;
import com.iafenvoy.iceandfire.entity.ai.DragonAIDomesticPatrolGoal;
import com.iafenvoy.iceandfire.entity.ai.DragonAIEscortGoal;
import com.iafenvoy.iceandfire.entity.ai.DragonAIGuardNestGoal;
import com.iafenvoy.iceandfire.entity.ai.DragonAIHighFlightWanderGoal;
import com.iafenvoy.iceandfire.entity.ai.DragonAILookIdleGoal;
import com.iafenvoy.iceandfire.entity.ai.DragonAIMateGoal;
import com.iafenvoy.iceandfire.entity.ai.DragonAIPatrolNestGoal;
import com.iafenvoy.iceandfire.entity.ai.DragonAIReturnToRoostGoal;
import com.iafenvoy.iceandfire.entity.ai.DragonAITargetGoal;
import com.iafenvoy.iceandfire.entity.ai.DragonAITargetItemsGoal;
import com.iafenvoy.iceandfire.entity.ai.DragonAITargetNonTamedGoal;
import com.iafenvoy.iceandfire.entity.ai.DragonAIWanderGoal;
import com.iafenvoy.iceandfire.entity.ai.DragonAIWatchClosestGoal;
import com.iafenvoy.iceandfire.entity.ai.DragonAIYoungSheepRaidGoal;
import com.iafenvoy.iceandfire.entity.ai.HiroDragonEcologyManager;
import com.iafenvoy.iceandfire.entity.ai.HiroNestLifecycle;
import com.iafenvoy.iceandfire.entity.ai.HiroTreasureCarry;
import com.iafenvoy.iceandfire.entity.util.ChainBuffer;
import com.iafenvoy.iceandfire.entity.util.HomePosition;
import com.iafenvoy.iceandfire.entity.util.IAnimalFear;
import com.iafenvoy.iceandfire.entity.util.ICustomMoveController;
import com.iafenvoy.iceandfire.entity.util.IDeadMob;
import com.iafenvoy.iceandfire.entity.util.IFlyingMount;
import com.iafenvoy.iceandfire.entity.util.IHasCustomizableAttributes;
import com.iafenvoy.iceandfire.entity.util.IMultipartEntity;
import com.iafenvoy.iceandfire.entity.util.ISyncMount;
import com.iafenvoy.iceandfire.entity.util.IVillagerFear;
import com.iafenvoy.iceandfire.entity.util.IafEntityUtil;
import com.iafenvoy.iceandfire.entity.util.ReversedBuffer;
import com.iafenvoy.iceandfire.entity.util.dragon.DragonSize;
import com.iafenvoy.iceandfire.entity.util.dragon.DragonUtils;
import com.iafenvoy.iceandfire.entity.util.dragon.IDragonFlute;
import com.iafenvoy.iceandfire.entity.util.dragon.IafDragonDestructionManager;
import com.iafenvoy.iceandfire.entity.util.dragon.IafDragonFlightManager;
import com.iafenvoy.iceandfire.entity.util.dragon.IafDragonLogic;
import com.iafenvoy.iceandfire.entity.util.dragon.IafDragonAttacks.Air;
import com.iafenvoy.iceandfire.entity.util.dragon.IafDragonAttacks.Ground;
import com.iafenvoy.iceandfire.entity.util.dragon.IafDragonFlightManager.FlightMoveHelper;
import com.iafenvoy.iceandfire.entity.util.dragon.IafDragonFlightManager.GroundMoveHelper;
import com.iafenvoy.iceandfire.entity.util.dragon.IafDragonFlightManager.PlayerFlightMoveHelper;
import com.iafenvoy.iceandfire.event.IafEvents;
import com.iafenvoy.iceandfire.event.IafEvents.DragonFire;
import com.iafenvoy.iceandfire.event.IafEvents.GriefBreakBlock;
import com.iafenvoy.iceandfire.item.DragonArmorItem;
import com.iafenvoy.iceandfire.item.DragonEggItem;
import com.iafenvoy.iceandfire.item.SummoningCrystalItem;
import com.iafenvoy.iceandfire.item.block.entity.DragonForgeInputBlockEntity;
import com.iafenvoy.iceandfire.item.block.util.DragonProof;
import com.iafenvoy.iceandfire.item.component.DragonSkullComponent;
import com.iafenvoy.iceandfire.network.payload.DragonSetBurnBlockS2CPayload;
import com.iafenvoy.iceandfire.network.payload.StartRidingMobC2SPayload;
import com.iafenvoy.iceandfire.network.payload.StartRidingMobS2CPayload;
import com.iafenvoy.iceandfire.registry.IafDataComponents;
import com.iafenvoy.iceandfire.registry.IafDragonColors;
import com.iafenvoy.iceandfire.registry.IafEntities;
import com.iafenvoy.iceandfire.registry.IafItems;
import com.iafenvoy.iceandfire.registry.IafRegistries;
import com.iafenvoy.iceandfire.registry.IafSounds;
import com.iafenvoy.iceandfire.registry.tag.IafBlockTags;
import com.iafenvoy.iceandfire.registry.tag.IafItemTags;
import com.iafenvoy.iceandfire.render.model.IFChainBuffer;
import com.iafenvoy.iceandfire.render.model.util.LegSolverQuadruped;
import com.iafenvoy.iceandfire.screen.handler.DragonScreenHandler;
import com.iafenvoy.iceandfire.world.DragonPosWorldData;
import com.iafenvoy.integration.IntegrationExecutor;
import com.iafenvoy.uranus.ServerHelper;
import com.iafenvoy.uranus.animation.Animation;
import com.iafenvoy.uranus.animation.AnimationHandler;
import com.iafenvoy.uranus.animation.IAnimatedEntity;
import com.iafenvoy.uranus.object.EntityUtil;
import com.iafenvoy.uranus.object.entity.pathfinding.raycoms.AdvancedPathNavigate;
import com.iafenvoy.uranus.object.entity.pathfinding.raycoms.IPassabilityNavigator;
import com.iafenvoy.uranus.object.entity.pathfinding.raycoms.PathingStuckHandler;
import com.iafenvoy.uranus.object.entity.pathfinding.raycoms.AdvancedPathNavigate.MovementType;
import com.iafenvoy.uranus.object.entity.pathfinding.raycoms.pathjobs.ICustomSizeNavigator;
import com.iafenvoy.uranus.object.item.FoodUtils;
import com.iafenvoy.uranus.util.RandomHelper;
import dev.architectury.networking.NetworkManager;
import dev.architectury.registry.menu.ExtendedMenuProvider;
import dev.architectury.registry.menu.MenuRegistry;
import it.unimi.dsi.fastutil.objects.ObjectListIterator;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.UUID;
import net.createmod.catnip.levelWrappers.SchematicLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerListener;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.FlyingMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.Entity.MoveFunction;
import net.minecraft.world.entity.Entity.RemovalReason;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier.Builder;
import net.minecraft.world.entity.ai.goal.SitWhenOrderedToGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.OwnerHurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.OwnerHurtTargetGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult.Type;
import org.jetbrains.annotations.Nullable;

public abstract class DragonBaseEntity
   extends TamableAnimal
   implements ExtendedMenuProvider,
   IPassabilityNavigator,
   ISyncMount,
   IFlyingMount,
   IMultipartEntity,
   IAnimatedEntity,
   IDragonFlute,
   IDeadMob,
   IVillagerFear,
   IAnimalFear,
   IHasCustomizableAttributes,
   ICustomSizeNavigator,
   ICustomMoveController,
   ContainerListener {
   public static final int FLIGHT_CHANCE_PER_TICK = 1500;
   private static final ResourceLocation ARMOR_MODIFIER = ResourceLocation.fromNamespaceAndPath("iceandfire", "armor_modifier");
   private static final EntityDataAccessor<Integer> HUNGER = SynchedEntityData.defineId(DragonBaseEntity.class, EntityDataSerializers.INT);
   private static final EntityDataAccessor<Integer> AGE_TICKS = SynchedEntityData.defineId(DragonBaseEntity.class, EntityDataSerializers.INT);
   private static final EntityDataAccessor<Boolean> GENDER = SynchedEntityData.defineId(DragonBaseEntity.class, EntityDataSerializers.BOOLEAN);
   private static final EntityDataAccessor<String> VARIANT = SynchedEntityData.defineId(DragonBaseEntity.class, EntityDataSerializers.STRING);
   private static final EntityDataAccessor<Boolean> SLEEPING = SynchedEntityData.defineId(DragonBaseEntity.class, EntityDataSerializers.BOOLEAN);
   private static final EntityDataAccessor<Boolean> FIREBREATHING = SynchedEntityData.defineId(DragonBaseEntity.class, EntityDataSerializers.BOOLEAN);
   private static final EntityDataAccessor<Boolean> HOVERING = SynchedEntityData.defineId(DragonBaseEntity.class, EntityDataSerializers.BOOLEAN);
   private static final EntityDataAccessor<Boolean> FLYING = SynchedEntityData.defineId(DragonBaseEntity.class, EntityDataSerializers.BOOLEAN);
   private static final EntityDataAccessor<Boolean> MODEL_DEAD = SynchedEntityData.defineId(DragonBaseEntity.class, EntityDataSerializers.BOOLEAN);
   private static final EntityDataAccessor<Integer> DEATH_STAGE = SynchedEntityData.defineId(DragonBaseEntity.class, EntityDataSerializers.INT);
   private static final EntityDataAccessor<Byte> CONTROL_STATE = SynchedEntityData.defineId(DragonBaseEntity.class, EntityDataSerializers.BYTE);
   private static final EntityDataAccessor<Boolean> TACKLE = SynchedEntityData.defineId(DragonBaseEntity.class, EntityDataSerializers.BOOLEAN);
   private static final EntityDataAccessor<Boolean> AGINGDISABLED = SynchedEntityData.defineId(DragonBaseEntity.class, EntityDataSerializers.BOOLEAN);
   private static final EntityDataAccessor<Integer> COMMAND = SynchedEntityData.defineId(DragonBaseEntity.class, EntityDataSerializers.INT);
   private static final EntityDataAccessor<Float> DRAGON_PITCH = SynchedEntityData.defineId(DragonBaseEntity.class, EntityDataSerializers.FLOAT);
   private static final EntityDataAccessor<Boolean> CRYSTAL_BOUND = SynchedEntityData.defineId(DragonBaseEntity.class, EntityDataSerializers.BOOLEAN);
   private static final EntityDataAccessor<String> CUSTOM_POSE = SynchedEntityData.defineId(DragonBaseEntity.class, EntityDataSerializers.STRING);
   public static Animation ANIMATION_FIRECHARGE;
   public static Animation ANIMATION_EAT;
   public static Animation ANIMATION_SPEAK;
   public static Animation ANIMATION_BITE;
   public static Animation ANIMATION_SHAKEPREY;
   public static Animation ANIMATION_WINGBLAST;
   public static Animation ANIMATION_ROAR;
   public static Animation ANIMATION_EPIC_ROAR;
   public static Animation ANIMATION_TAILWHACK;
   public final DragonType dragonType;
   public final double minimumDamage;
   public final double maximumDamage;
   public final double minimumHealth;
   public final double maximumHealth;
   public final double minimumSpeed;
   public final double maximumSpeed;
   public final double minimumArmor;
   public final double maximumArmor;
   public final float[] prevAnimationProgresses = new float[10];
   public final LegSolverQuadruped legSolver;
   public final IafDragonLogic logic;
   public final IafDragonFlightManager flightManager;
   public final boolean allowLocalMotionControl = true;
   public final boolean allowMousePitchControl = true;
   public float sitProgress;
   public float sleepProgress;
   public float hoverProgress;
   public float flyProgress;
   public float fireBreathProgress;
   public float diveProgress;
   public float prevDiveProgress;
   public float prevFireBreathProgress;
   public int fireStopTicks;
   public int flyTicks;
   public float modelDeadProgress;
   public float prevModelDeadProgress;
   public float ridingProgress;
   public float tackleProgress;
   public boolean isSwimming;
   public float prevSwimProgress;
   public float swimProgress;
   public int ticksSwiming;
   public int swimCycle;
   public boolean isDaytime;
   public int flightCycle;
   public HomePosition homePos;
   public boolean hasHomePosition = false;
   public BlockPos immersiveNestPos = null;
   public UUID immersiveMateUuid = null;
   public boolean immersiveNestMother = false;
   public int immersiveEggMissingTicks = 0;
   public int immersiveNestRageTicks = 0;
   public int immersiveNestScanCooldown = 0;
   public String hiroEcologyMode = "";
   @Nullable
   public UUID hiroTargetUuid = null;
   @Nullable
   public UUID hiroCarriedPreyUuid = null;
   @Nullable
   public BlockPos hiroHoardTargetPos = null;
   @Nullable
   public BlockPos hiroHomePatrolCenter = null;
   public int hiroTamedMode = 0;
   public int hiroModeTicks = 0;
   public int hiroFleeTicks = 0;
   public int hiroDropPreyCooldown = 0;
   public int hiroHoardCooldown = 0;
   public int hiroFormationIndex = 0;
   public double hiroFlyTargetX = 0.0;
   public double hiroFlyTargetY = 0.0;
   public double hiroFlyTargetZ = 0.0;
   public IFChainBuffer roll_buffer;
   public IFChainBuffer pitch_buffer;
   public IFChainBuffer pitch_buffer_body;
   public ReversedBuffer turn_buffer;
   public ChainBuffer tail_buffer;
   public int spacebarTicks;
   public int walkCycle;
   public BlockPos burningTarget;
   public int burnProgress;
   public double burnParticleX;
   public double burnParticleY;
   public double burnParticleZ;
   public float prevDragonPitch;
   public Air airAttack;
   public Ground groundAttack;
   public boolean usingGroundAttack = true;
   public int hoverTicks;
   public int tacklingTicks;
   public int ticksStill;
   public int navigatorType;
   public SimpleContainer dragonInventory;
   public boolean lookingForRoostAIFlag = false;
   public int flyHovering;
   public boolean hasHadHornUse = false;
   public int blockBreakCounter;
   public int fireBreathTicks;
   protected boolean gliding = false;
   protected float glidingSpeedBonus = 0.0F;
   protected float riderWalkingExtraY = 0.0F;
   private int prevFlightCycle;
   private boolean isModelDead;
   private int animationTick;
   private Animation currentAnimation;
   private float lastScale;
   private DragonPartEntity headPart;
   private DragonPartEntity neckPart;
   private DragonPartEntity rightWingUpperPart;
   private DragonPartEntity rightWingLowerPart;
   private DragonPartEntity leftWingUpperPart;
   private DragonPartEntity leftWingLowerPart;
   private DragonPartEntity tail1Part;
   private DragonPartEntity tail2Part;
   private DragonPartEntity tail3Part;
   private DragonPartEntity tail4Part;
   private boolean isOverAir;
   private int brushedTime;

   public DragonBaseEntity(
      EntityType<? extends DragonBaseEntity> t,
      Level world,
      DragonType type,
      double minimumDamage,
      double maximumDamage,
      double minimumHealth,
      double maximumHealth,
      double minimumSpeed,
      double maximumSpeed
   ) {
      super(t, world);
      this.dragonType = type;
      this.minimumDamage = minimumDamage;
      this.maximumDamage = maximumDamage;
      this.minimumHealth = minimumHealth;
      this.maximumHealth = maximumHealth;
      this.minimumSpeed = minimumSpeed;
      this.maximumSpeed = maximumSpeed;
      this.minimumArmor = 1.0;
      this.maximumArmor = 20.0;
      ANIMATION_EAT = Animation.create(20);
      this.createInventory();
      if (world.isClientSide) {
         this.roll_buffer = new IFChainBuffer();
         this.pitch_buffer = new IFChainBuffer();
         this.pitch_buffer_body = new IFChainBuffer();
         this.turn_buffer = new ReversedBuffer();
         this.tail_buffer = new ChainBuffer();
      }

      this.legSolver = new LegSolverQuadruped(0.3F, 0.35F, 0.2F, 1.45F, 1.0F);
      this.flightManager = new IafDragonFlightManager(this);
      this.logic = this.createDragonLogic();
      this.noCulling = true;
      this.switchNavigator(0);
      this.randomizeAttacks();
      this.lastScale = 0.0F;
   }

   public static Builder bakeAttributes() {
      return Mob.createMobAttributes()
         .add(Attributes.MAX_HEALTH, 20.0)
         .add(Attributes.MOVEMENT_SPEED, 0.3)
         .add(Attributes.ATTACK_DAMAGE, 1.0)
         .add(Attributes.FOLLOW_RANGE, (double)Math.min(2048, (Integer)IafCommonConfig.INSTANCE.dragon.targetSearchLength.getValue()))
         .add(Attributes.ARMOR, 4.0);
   }

   public void setConfigurableAttributes() {
      this.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue((double)Math.min(2048, (Integer)IafCommonConfig.INSTANCE.dragon.targetSearchLength.getValue()));
   }

   public boolean hasImmersiveNest() {
      return this.immersiveNestPos != null;
   }

   public void setImmersiveNest(BlockPos pos, @Nullable DragonBaseEntity mate, boolean mother) {
      if (pos != null) {
         this.immersiveNestPos = pos.immutable();
         this.immersiveNestMother = mother;
         this.immersiveMateUuid = mate == null ? null : mate.getUUID();
         this.homePos = new HomePosition(pos, this.level());
         this.hasHomePosition = true;
         this.lookingForRoostAIFlag = false;
      }
   }

   public void markImmersiveEggStolen(@Nullable Entity thief) {
      HiroNestLifecycle.recordTheft(this, thief, false);
   }

   public boolean isInsideImmersiveNestZone(Entity entity, double radius) {
      return this.hasImmersiveNest() && entity.distanceToSqr(Vec3.atCenterOf(this.immersiveNestPos)) <= radius * radius;
   }

   public boolean isInsideImmersivePersonalZone(Entity entity) {
      double radius = 22.0 + (double)this.getDragonStage() * 5.0;
      return this.distanceToSqr(entity) <= radius * radius;
   }

   public boolean isImmersiveNestEggPresent() {
      return HiroNestLifecycle.eggPresent(this);
   }

   public boolean playerCarriesImmersiveNestEgg(Player player) {
      return HiroNestLifecycle.carriesEgg(this, player);
   }

   public boolean isImmersiveAirThreat(Entity entity) {
      return entity instanceof LivingEntity && !(entity instanceof DragonBaseEntity)
         ? entity instanceof IFlyingMount
            || entity instanceof FlyingMob
            || entity instanceof AmphithereEntity
            || entity instanceof HippogryphEntity
            || entity instanceof StymphalianBirdEntity
            || !entity.onGround() && entity.getY() > this.getY() + 3.0
         : false;
   }

   public boolean shouldImmersiveDragonAttack(Entity entity) {
      if (!(entity instanceof LivingEntity livingEntity)
         || this.isTame()
         || this.isBaby()
         || !DragonUtils.isAlive(livingEntity)
         || entity.getType() == this.getType()) {
         return false;
      }

      if (entity instanceof Player player && player.isCreative()) {
         return false;
      }

      if (this.getDragonStage() < 4 && this.immersiveEggMissingTicks <= 0 && this.immersiveNestRageTicks <= 0) {
         return false;
      } else if (this.isSleeping() && this.immersiveEggMissingTicks <= 0 && this.immersiveNestRageTicks <= 0) {
         return false;
      } else if (this.immersiveEggMissingTicks > 0) {
         return HiroNestLifecycle.isKnownThief(this, entity);
      } else if (this.immersiveNestRageTicks > 0) {
         return entity instanceof Player
            ? this.isInsideImmersiveNestZone(entity, 90.0) || this.isInsideImmersivePersonalZone(entity)
            : this.isImmersiveAirThreat(entity) && (this.isInsideImmersiveNestZone(entity, 110.0) || this.isInsideImmersivePersonalZone(entity));
      } else if (entity instanceof Player) {
         return this.isInsideImmersivePersonalZone(entity) || this.isInsideImmersiveNestZone(entity, 72.0);
      } else {
         return this.isImmersiveAirThreat(entity)
            ? this.isInsideImmersivePersonalZone(entity) || this.isInsideImmersiveNestZone(entity, 92.0)
            : this.getHunger() < 35 && this.getRandom().nextInt(100) < 3 && DragonUtils.canHostilesTarget(entity) && this.shouldTarget(entity);
      }
   }

   private void updateImmersiveNestLogic() {
      HiroNestLifecycle.tick(this);
   }

   public boolean isHiroWildDragon() {
      return !this.isTame() && !this.isModelDead();
   }

   public boolean canUseHiroYoungRaidAI() {
      return this.isHiroWildDragon() && this.getDragonStage() >= 2 && this.getDragonStage() <= 3 && this.canMove();
   }

   public boolean canUseHiroTerritoryAI() {
      return this.isHiroWildDragon() && this.getDragonStage() >= 4 && this.canMove();
   }

   public void setHiroFlyTarget(Vec3 target, int ticks, String mode) {
      if (target != null) {
         this.hiroFlyTargetX = target.x;
         this.hiroFlyTargetY = target.y;
         this.hiroFlyTargetZ = target.z;
         this.hiroModeTicks = 0;
         this.hiroEcologyMode = mode == null ? "" : mode;
         this.setSleeping(false);
         this.setFlying(true);
         this.setHovering(false);
         this.flightManager.setFlightTarget(target);
      }
   }

   @Nullable
   public Vec3 getHiroFlyTarget() {
      return this.hiroFlyTargetX == 0.0 && this.hiroFlyTargetY == 0.0 && this.hiroFlyTargetZ == 0.0
         ? null
         : new Vec3(this.hiroFlyTargetX, this.hiroFlyTargetY, this.hiroFlyTargetZ);
   }

   @Nullable
   public LivingEntity getHiroCarriedPrey() {
      if (this.hiroCarriedPreyUuid != null && this.level() instanceof ServerLevel serverWorld) {
         if (serverWorld.getEntity(this.hiroCarriedPreyUuid) instanceof LivingEntity living && living.isAlive()) {
            return living;
         }

         return null;
      } else {
         return null;
      }
   }

   public void startCarryingHiroPrey(LivingEntity prey) {
      if (prey != null && prey != this && this.getHiroCarriedPrey() == null) {
         this.hiroCarriedPreyUuid = prey.getUUID();
         this.hiroDropPreyCooldown = 240;
         prey.stopRiding();
         prey.setNoGravity(true);
         prey.fallDistance = 0.0F;
         if (prey instanceof Mob mob) {
            mob.setNoAi(true);
            mob.setTarget(null);
         }

         this.setFlying(true);
         this.setHovering(false);
      }
   }

   public void releaseHiroCarriedPrey(boolean rescued) {
      LivingEntity prey = this.getHiroCarriedPrey();
      if (prey != null) {
         prey.setNoGravity(false);
         prey.fallDistance = 0.0F;
         prey.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, rescued ? 160 : 100, 0, false, true));
         if (prey instanceof Mob mob) {
            mob.setNoAi(false);
         }

         prey.setDeltaMovement(this.getDeltaMovement().scale(0.25).add(0.0, -0.05, 0.0));
      }

      this.hiroCarriedPreyUuid = null;
      this.hiroDropPreyCooldown = 500;
      if (!this.isTame()) {
         this.setTarget(null);
         this.hiroFleeTicks = 400;
         this.hiroEcologyMode = "flee";
         this.setHiroFlyTarget(this.position().add(this.getViewVector(1.0F).scale(180.0)).add(0.0, 70.0, 0.0), 700, "flee");
      }
   }

   public void updateHiroCarriedPrey() {
      LivingEntity prey = this.getHiroCarriedPrey();
      if (prey == null) {
         if (this.hiroCarriedPreyUuid != null) {
            this.hiroCarriedPreyUuid = null;
         }
      } else {
         Vec3 back = this.getViewVector(1.0F).scale(-1.0);
         double dropY = Math.max(1.3, (double)this.getBbHeight() * 0.35);
         Vec3 pos = this.position().add(back.scale(1.25)).add(0.0, -dropY, 0.0);
         BlockPos blockPos = BlockPos.containing(pos);

         for (int safetySteps = 0;
            safetySteps < 6 && (!this.level().getBlockState(blockPos).isAir() || !this.level().getBlockState(blockPos.above()).isAir());
            safetySteps++
         ) {
            pos = pos.add(0.0, 0.55, 0.0);
            blockPos = BlockPos.containing(pos);
         }

         prey.setPos(pos.x, pos.y, pos.z);
         prey.setDeltaMovement(Vec3.ZERO);
         prey.fallDistance = 0.0F;
      }
   }

   public BlockPos getRestrictCenter() {
      return this.homePos == null ? super.getRestrictCenter() : this.homePos.getPosition();
   }

   public float getRestrictRadius() {
      return (float)((Integer)IafCommonConfig.INSTANCE.dragon.wanderFromHomeDistance.getValue()).intValue();
   }

   public String getHomeDimensionName() {
      return this.homePos == null ? "" : this.homePos.getDimension();
   }

   public boolean hasRestriction() {
      return this.hasHomePosition && this.getHomeDimensionName().equals(DragonUtils.getDimensionName(this.level())) || super.hasRestriction();
   }

   protected void registerGoals() {
      this.goalSelector.addGoal(1, new SitWhenOrderedToGoal(this));
      this.goalSelector.addGoal(2, new DragonAIMateGoal(this, 1.0));
      this.goalSelector.addGoal(3, new DragonAIReturnToRoostGoal(this, 1.0));
      this.goalSelector.addGoal(4, new DragonAIEscortGoal(this, 1.0));
      this.goalSelector.addGoal(4, new DragonAIYoungSheepRaidGoal(this));
      this.goalSelector.addGoal(4, new DragonAIDomesticPatrolGoal(this));
      this.goalSelector.addGoal(4, new DragonAIAirshipThreatGoal(this));
      this.goalSelector.addGoal(5, new DragonAIAerialPursuitGoal(this));
      this.goalSelector.addGoal(5, new DragonAIAttackMeleeGoal(this, 1.5, false));
      this.goalSelector.addGoal(6, new TemptGoal(this, 1.0, Ingredient.of(IafItemTags.TEMPT_DRAGON), false));
      this.goalSelector.addGoal(7, new DragonAIGuardNestGoal(this));
      this.goalSelector.addGoal(7, new DragonAIPatrolNestGoal(this));
      this.goalSelector.addGoal(8, new DragonAIHighFlightWanderGoal(this));
      this.goalSelector.addGoal(9, new DragonAIWanderGoal(this, 1.0));
      this.goalSelector.addGoal(9, new DragonAIWatchClosestGoal(this, LivingEntity.class, 6.0F));
      this.goalSelector.addGoal(9, new DragonAILookIdleGoal(this));
      this.targetSelector.addGoal(1, new OwnerHurtTargetGoal(this));
      this.targetSelector.addGoal(2, new OwnerHurtByTargetGoal(this));
      this.targetSelector.addGoal(3, new HurtByTargetGoal(this, new Class[0]));
      this.targetSelector.addGoal(4, new DragonAITargetItemsGoal(this, 60, false, false, true));
      this.targetSelector.addGoal(5, new DragonAITargetNonTamedGoal(this, LivingEntity.class, false, this::shouldImmersiveDragonAttack));
      this.targetSelector.addGoal(6, new DragonAITargetGoal(this, LivingEntity.class, true, this::shouldImmersiveDragonAttack));
      this.targetSelector.addGoal(7, new DragonAITargetItemsGoal(this, false));
   }

   protected abstract boolean shouldTarget(Entity var1);

   public void updateScale(float scale) {
      if (this.headPart == null || this.headPart.isRemoved()) {
         this.headPart = new DragonPartEntity(this, 1.55F, 0.0F, 0.6F, 0.5F, 0.35F, 1.5F);
         this.level().addFreshEntity(this.headPart);
      }

      this.headPart.updateScale(scale);
      if (this.neckPart == null || this.neckPart.isRemoved()) {
         this.neckPart = new DragonPartEntity(this, 0.85F, 0.0F, 0.7F, 0.5F, 0.2F, 1.0F);
         this.level().addFreshEntity(this.neckPart);
      }

      this.neckPart.updateScale(scale);
      if (this.rightWingUpperPart == null || this.rightWingUpperPart.isRemoved()) {
         this.rightWingUpperPart = new DragonPartEntity(this, 1.0F, 90.0F, 0.5F, 0.85F, 0.3F, 0.5F);
         this.level().addFreshEntity(this.rightWingUpperPart);
      }

      this.rightWingUpperPart.updateScale(scale);
      if (this.rightWingLowerPart == null || this.rightWingLowerPart.isRemoved()) {
         this.rightWingLowerPart = new DragonPartEntity(this, 1.4F, 100.0F, 0.3F, 0.85F, 0.2F, 0.5F);
         this.level().addFreshEntity(this.rightWingLowerPart);
      }

      this.rightWingLowerPart.updateScale(scale);
      if (this.leftWingUpperPart == null || this.leftWingUpperPart.isRemoved()) {
         this.leftWingUpperPart = new DragonPartEntity(this, 1.0F, -90.0F, 0.5F, 0.85F, 0.3F, 0.5F);
         this.level().addFreshEntity(this.leftWingUpperPart);
      }

      this.leftWingUpperPart.updateScale(scale);
      if (this.leftWingLowerPart == null || this.leftWingLowerPart.isRemoved()) {
         this.leftWingLowerPart = new DragonPartEntity(this, 1.4F, -100.0F, 0.3F, 0.85F, 0.2F, 0.5F);
         this.level().addFreshEntity(this.leftWingLowerPart);
      }

      this.leftWingLowerPart.updateScale(scale);
      if (this.tail1Part == null || this.tail1Part.isRemoved()) {
         this.tail1Part = new DragonPartEntity(this, -0.75F, 0.0F, 0.6F, 0.35F, 0.35F, 1.0F);
         this.level().addFreshEntity(this.tail1Part);
      }

      this.tail1Part.updateScale(scale);
      if (this.tail2Part == null || this.tail2Part.isRemoved()) {
         this.tail2Part = new DragonPartEntity(this, -1.15F, 0.0F, 0.45F, 0.35F, 0.35F, 1.0F);
         this.level().addFreshEntity(this.tail2Part);
      }

      this.tail2Part.updateScale(scale);
      if (this.tail3Part == null || this.tail3Part.isRemoved()) {
         this.tail3Part = new DragonPartEntity(this, -1.5F, 0.0F, 0.35F, 0.35F, 0.35F, 1.0F);
         this.level().addFreshEntity(this.tail3Part);
      }

      this.tail3Part.updateScale(scale);
      if (this.tail4Part == null || this.tail4Part.isRemoved()) {
         this.tail4Part = new DragonPartEntity(this, -1.95F, 0.0F, 0.25F, 0.45F, 0.3F, 1.5F);
         this.level().addFreshEntity(this.tail4Part);
      }

      this.tail4Part.updateScale(scale);
   }

   public void removeParts() {
      if (this.headPart != null) {
         this.headPart.remove(RemovalReason.DISCARDED);
         this.headPart = null;
      }

      if (this.neckPart != null) {
         this.neckPart.remove(RemovalReason.DISCARDED);
         this.neckPart = null;
      }

      if (this.rightWingUpperPart != null) {
         this.rightWingUpperPart.remove(RemovalReason.DISCARDED);
         this.rightWingUpperPart = null;
      }

      if (this.rightWingLowerPart != null) {
         this.rightWingLowerPart.remove(RemovalReason.DISCARDED);
         this.rightWingLowerPart = null;
      }

      if (this.leftWingUpperPart != null) {
         this.leftWingUpperPart.remove(RemovalReason.DISCARDED);
         this.leftWingUpperPart = null;
      }

      if (this.leftWingLowerPart != null) {
         this.leftWingLowerPart.remove(RemovalReason.DISCARDED);
         this.leftWingLowerPart = null;
      }

      if (this.tail1Part != null) {
         this.tail1Part.remove(RemovalReason.DISCARDED);
         this.tail1Part = null;
      }

      if (this.tail2Part != null) {
         this.tail2Part.remove(RemovalReason.DISCARDED);
         this.tail2Part = null;
      }

      if (this.tail3Part != null) {
         this.tail3Part.remove(RemovalReason.DISCARDED);
         this.tail3Part = null;
      }

      if (this.tail4Part != null) {
         this.tail4Part.remove(RemovalReason.DISCARDED);
         this.tail4Part = null;
      }
   }

   public void updateParts() {
      if (!this.isRemoved()) {
         this.headPart.copyPosition(this);
         this.neckPart.copyPosition(this);
         this.rightWingUpperPart.copyPosition(this);
         this.rightWingLowerPart.copyPosition(this);
         this.leftWingUpperPart.copyPosition(this);
         this.leftWingLowerPart.copyPosition(this);
         this.tail1Part.copyPosition(this);
         this.tail2Part.copyPosition(this);
         this.tail3Part.copyPosition(this);
         this.tail4Part.copyPosition(this);
         IafEntityUtil.updatePart(this.headPart, this);
         IafEntityUtil.updatePart(this.neckPart, this);
         IafEntityUtil.updatePart(this.rightWingUpperPart, this);
         IafEntityUtil.updatePart(this.rightWingLowerPart, this);
         IafEntityUtil.updatePart(this.leftWingUpperPart, this);
         IafEntityUtil.updatePart(this.leftWingLowerPart, this);
         IafEntityUtil.updatePart(this.tail1Part, this);
         IafEntityUtil.updatePart(this.tail2Part, this);
         IafEntityUtil.updatePart(this.tail3Part, this);
         IafEntityUtil.updatePart(this.tail4Part, this);
      }
   }

   public void updateBurnTarget() {
      if (this.burningTarget != null && !this.isSleeping() && !this.isModelDead() && !this.isBaby()) {
         float maxDist = (float)(115 * this.getDragonStage());
         if (this.level().getBlockEntity(this.burningTarget) instanceof DragonForgeInputBlockEntity forge
            && forge.isAssembled()
            && this.distanceToSqr((double)this.burningTarget.getX() + 0.5, (double)this.burningTarget.getY() + 0.5, (double)this.burningTarget.getZ() + 0.5)
               < (double)maxDist
            && this.canPositionBeSeen((double)this.burningTarget.getX() + 0.5, (double)this.burningTarget.getY() + 0.5, (double)this.burningTarget.getZ() + 0.5)
            )
          {
            this.getLookControl()
               .setLookAt(
                  (double)this.burningTarget.getX() + 0.5, (double)this.burningTarget.getY() + 0.5, (double)this.burningTarget.getZ() + 0.5, 180.0F, 180.0F
               );
            this.breathFireAtPos(this.burningTarget);
            this.setBreathingFire(true);
            return;
         }

         if (!this.level().isClientSide) {
            ServerHelper.sendToAll(new DragonSetBurnBlockS2CPayload(this.getId(), true, this.burningTarget));
         }

         this.burningTarget = null;
      }
   }

   protected abstract void breathFireAtPos(BlockPos var1);

   protected PathingStuckHandler createStuckHandler() {
      return PathingStuckHandler.createStuckHandler();
   }

   protected PathNavigation createNavigation(Level worldIn) {
      return this.createNavigator(worldIn, MovementType.WALKING);
   }

   protected PathNavigation createNavigator(Level worldIn, MovementType type) {
      return this.createNavigator(worldIn, type, this.createStuckHandler());
   }

   protected PathNavigation createNavigator(Level worldIn, MovementType type, PathingStuckHandler stuckHandler) {
      return this.createNavigator(worldIn, type, stuckHandler, 4.0F);
   }

   protected PathNavigation createNavigator(Level worldIn, MovementType type, PathingStuckHandler stuckHandler, float width) {
      AdvancedPathNavigate newNavigator = new AdvancedPathNavigate(this, this.level(), type, width, 4.0F);
      this.navigation = newNavigator;
      newNavigator.setCanFloat(true);
      newNavigator.getNodeEvaluator().setCanOpenDoors(true);
      return newNavigator;
   }

   public void switchNavigator(int navigatorType) {
      if (navigatorType == 0) {
         this.moveControl = new GroundMoveHelper(this);
         this.navigation = this.createNavigator(this.level(), MovementType.WALKING, this.createStuckHandler().withTeleportSteps(5));
         this.navigatorType = 0;
         this.setFlying(false);
         this.setHovering(false);
      } else if (navigatorType == 1) {
         this.moveControl = new FlightMoveHelper(this);
         this.navigation = this.createNavigator(this.level(), MovementType.FLYING);
         this.navigatorType = 1;
      } else {
         this.moveControl = new PlayerFlightMoveHelper(this);
         this.navigation = this.createNavigator(this.level(), MovementType.FLYING);
         this.navigatorType = 2;
      }
   }

   public boolean canRide(Entity rider) {
      return true;
   }

   protected void customServerAiStep() {
      super.customServerAiStep();
      this.breakBlocks(false);
   }

   public void checkDespawn() {
      if ((Boolean)IafCommonConfig.INSTANCE.dragon.canDespawn.getValue()) {
         super.checkDespawn();
      }
   }

   public boolean canDestroyBlock(BlockPos pos, BlockState state) {
      return state.getBlock().defaultDestroyTime() <= 100.0F;
   }

   public boolean isMobDead() {
      return this.isModelDead();
   }

   public int getMaxHeadYRot() {
      return 30 * this.getDragonStage() / 5;
   }

   @Nullable
   public AbstractContainerMenu createMenu(int syncId, Inventory inv, Player player) {
      return new DragonScreenHandler(syncId, this.dragonInventory, player.getInventory(), this);
   }

   public void saveExtraData(FriendlyByteBuf buf) {
      buf.writeInt(this.getId());
   }

   public int getAmbientSoundInterval() {
      return 90;
   }

   protected void tickDeath() {
      this.deathTime = 0;
      this.setModelDead(true);
      this.ejectPassengers();
      if (this.getDeathStage() >= this.getAgeInDays() / 5) {
         this.remove(RemovalReason.KILLED);

         for (int k = 0; k < 40; k++) {
            double d2 = this.random.nextGaussian() * 0.02;
            double d0 = this.random.nextGaussian() * 0.02;
            double d1 = this.random.nextGaussian() * 0.02;
            if (this.level().isClientSide) {
               this.level()
                  .addParticle(
                     ParticleTypes.CLOUD,
                     this.getX() + (double)(this.random.nextFloat() * this.getBbWidth() * 2.0F) - (double)this.getBbWidth(),
                     this.getY() + (double)(this.random.nextFloat() * this.getBbHeight()),
                     this.getZ() + (double)(this.random.nextFloat() * this.getBbWidth() * 2.0F) - (double)this.getBbWidth(),
                     d2,
                     d0,
                     d1
                  );
            }
         }

         this.spawnDeathParticles();
      }
   }

   protected void spawnDeathParticles() {
   }

   public void spawnBabyParticles() {
   }

   public void remove(RemovalReason reason) {
      this.removeParts();
      super.remove(reason);
   }

   public int getBaseExperienceReward() {
      return switch (this.getDragonStage()) {
         case 2 -> 20;
         case 3 -> 150;
         case 4 -> 300;
         case 5 -> 650;
         default -> 5;
      };
   }

   public boolean isNoAi() {
      return this.isModelDead() || super.isNoAi();
   }

   protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder) {
      super.defineSynchedData(builder);
      builder.define(HUNGER, 0);
      builder.define(AGE_TICKS, 0);
      builder.define(GENDER, false);
      builder.define(VARIANT, IafDragonColors.RED.getName());
      builder.define(SLEEPING, false);
      builder.define(FIREBREATHING, false);
      builder.define(HOVERING, false);
      builder.define(FLYING, false);
      builder.define(DEATH_STAGE, 0);
      builder.define(MODEL_DEAD, false);
      builder.define(CONTROL_STATE, (byte)0);
      builder.define(TACKLE, false);
      builder.define(AGINGDISABLED, false);
      builder.define(COMMAND, 0);
      builder.define(DRAGON_PITCH, 0.0F);
      builder.define(CRYSTAL_BOUND, false);
      builder.define(CUSTOM_POSE, "");
   }

   public boolean isGoingUp() {
      return ((Byte)this.entityData.get(CONTROL_STATE) & 1) == 1;
   }

   public boolean isGoingDown() {
      return ((Byte)this.entityData.get(CONTROL_STATE) >> 1 & 1) == 1;
   }

   public boolean isAggressive() {
      return ((Byte)this.entityData.get(CONTROL_STATE) >> 2 & 1) == 1;
   }

   public boolean isStriking() {
      return ((Byte)this.entityData.get(CONTROL_STATE) >> 3 & 1) == 1;
   }

   public boolean isDismounting() {
      return ((Byte)this.entityData.get(CONTROL_STATE) >> 4 & 1) == 1;
   }

   public void up(boolean up) {
      this.setStateField(0, up);
   }

   public void down(boolean down) {
      this.setStateField(1, down);
   }

   public void attack(boolean attack) {
      this.setStateField(2, attack);
   }

   public void strike(boolean strike) {
      this.setStateField(3, strike);
   }

   public void dismount(boolean dismount) {
      this.setStateField(4, dismount);
   }

   private void setStateField(int i, boolean newState) {
      byte prevState = (Byte)this.entityData.get(CONTROL_STATE);
      if (newState) {
         this.entityData.set(CONTROL_STATE, (byte)(prevState | 1 << i));
      } else {
         this.entityData.set(CONTROL_STATE, (byte)(prevState & ~(1 << i)));
      }
   }

   public byte getControlState() {
      return (Byte)this.entityData.get(CONTROL_STATE);
   }

   public void setControlState(byte state) {
      this.entityData.set(CONTROL_STATE, state);
   }

   public int getCommand() {
      return (Integer)this.entityData.get(COMMAND);
   }

   public void setCommand(int command) {
      this.entityData.set(COMMAND, command);
      this.setOrderedToSit(command == 1);
   }

   public float getDragonPitch() {
      return (Float)this.entityData.get(DRAGON_PITCH);
   }

   public void setDragonPitch(float pitch) {
      this.entityData.set(DRAGON_PITCH, pitch);
   }

   public void incrementDragonPitch(float pitch) {
      this.entityData.set(DRAGON_PITCH, this.getDragonPitch() + pitch);
   }

   public void decrementDragonPitch(float pitch) {
      this.entityData.set(DRAGON_PITCH, this.getDragonPitch() - pitch);
   }

   public void addAdditionalSaveData(CompoundTag compound) {
      super.addAdditionalSaveData(compound);
      HiroNestLifecycle.write(this, compound);
      HiroTreasureCarry.write(this, compound);
      compound.putInt("Hunger", this.getHunger());
      compound.putInt("AgeTicks", this.getAgeInTicks());
      compound.putBoolean("Gender", this.isMale());
      compound.putString("Variant", this.getVariant());
      compound.putBoolean("Sleeping", this.isSleeping());
      compound.putBoolean("TamedDragon", this.isTame());
      compound.putBoolean("FireBreathing", this.isBreathingFire());
      compound.putBoolean("AttackDecision", this.usingGroundAttack);
      compound.putBoolean("Hovering", this.isHovering());
      compound.putBoolean("Flying", this.isFlying());
      compound.putInt("DeathStage", this.getDeathStage());
      compound.putBoolean("ModelDead", this.isModelDead());
      compound.putFloat("DeadProg", this.modelDeadProgress);
      compound.putBoolean("Tackle", this.isTackling());
      compound.putBoolean("HasHomePosition", this.hasHomePosition);
      compound.putString("CustomPose", this.getCustomPose());
      if (this.immersiveNestPos != null) {
         compound.putBoolean("HiroHasImmersiveNest", true);
         compound.putInt("HiroImmersiveNestX", this.immersiveNestPos.getX());
         compound.putInt("HiroImmersiveNestY", this.immersiveNestPos.getY());
         compound.putInt("HiroImmersiveNestZ", this.immersiveNestPos.getZ());
         compound.putBoolean("HiroImmersiveNestMother", this.immersiveNestMother);
         compound.putInt("HiroImmersiveEggMissingTicks", this.immersiveEggMissingTicks);
         compound.putInt("HiroImmersiveNestRageTicks", this.immersiveNestRageTicks);
         if (this.immersiveMateUuid != null) {
            compound.putUUID("HiroImmersiveMateUuid", this.immersiveMateUuid);
         }
      }

      compound.putString("HiroEcologyMode", this.hiroEcologyMode == null ? "" : this.hiroEcologyMode);
      compound.putInt("HiroTamedMode", this.hiroTamedMode);
      compound.putInt("HiroModeTicks", this.hiroModeTicks);
      compound.putInt("HiroFleeTicks", this.hiroFleeTicks);
      compound.putInt("HiroDropPreyCooldown", this.hiroDropPreyCooldown);
      compound.putInt("HiroHoardCooldown", this.hiroHoardCooldown);
      compound.putInt("HiroFormationIndex", this.hiroFormationIndex);
      compound.putDouble("HiroFlyTargetX", this.hiroFlyTargetX);
      compound.putDouble("HiroFlyTargetY", this.hiroFlyTargetY);
      compound.putDouble("HiroFlyTargetZ", this.hiroFlyTargetZ);
      if (this.hiroTargetUuid != null) {
         compound.putUUID("HiroTargetUuid", this.hiroTargetUuid);
      }

      if (this.hiroCarriedPreyUuid != null) {
         compound.putUUID("HiroCarriedPreyUuid", this.hiroCarriedPreyUuid);
      }

      if (this.hiroHoardTargetPos != null) {
         compound.putInt("HiroHoardTargetX", this.hiroHoardTargetPos.getX());
         compound.putInt("HiroHoardTargetY", this.hiroHoardTargetPos.getY());
         compound.putInt("HiroHoardTargetZ", this.hiroHoardTargetPos.getZ());
      }

      if (this.hiroHomePatrolCenter != null) {
         compound.putInt("HiroHomePatrolX", this.hiroHomePatrolCenter.getX());
         compound.putInt("HiroHomePatrolY", this.hiroHomePatrolCenter.getY());
         compound.putInt("HiroHomePatrolZ", this.hiroHomePatrolCenter.getZ());
      }

      if (this.homePos != null && this.hasHomePosition) {
         this.homePos.write(compound);
      }

      compound.putBoolean("AgingDisabled", this.isAgingDisabled());
      compound.putInt("Command", this.getCommand());
      if (this.dragonInventory != null) {
         compound.put(
            "Items",
            (Tag)ItemStack.OPTIONAL_CODEC
               .listOf()
               .encodeStart(RegistryOps.create(NbtOps.INSTANCE, this.level().registryAccess()), this.dragonInventory.getItems())
               .resultOrPartial(IceAndFire.LOGGER::error)
               .orElse(new ListTag())
         );
      }

      compound.putBoolean("CrystalBound", this.isBoundToCrystal());
      this.removeParts();
      this.lastScale = 0.0F;
      compound.putInt("BrushedTime", this.brushedTime);
   }

   public void readAdditionalSaveData(CompoundTag compound) {
      super.readAdditionalSaveData(compound);
      HiroNestLifecycle.read(this, compound);
      HiroTreasureCarry.read(this, compound);
      this.setHunger(compound.getInt("Hunger"));
      this.setAgeInTicks(compound.getInt("AgeTicks"));
      this.setGender(compound.getBoolean("Gender"));
      this.setVariant(compound.getString("Variant"));
      this.setInSittingPose(compound.getBoolean("Sleeping"));
      this.setTame(compound.getBoolean("TamedDragon"), true);
      this.setBreathingFire(compound.getBoolean("FireBreathing"));
      this.usingGroundAttack = compound.getBoolean("AttackDecision");
      this.setHovering(compound.getBoolean("Hovering"));
      this.setFlying(compound.getBoolean("Flying"));
      this.setDeathStage(compound.getInt("DeathStage"));
      this.setModelDead(compound.getBoolean("ModelDead"));
      this.modelDeadProgress = compound.getFloat("DeadProg");
      this.setCustomPose(compound.getString("CustomPose"));
      this.hasHomePosition = compound.getBoolean("HasHomePosition");
      if (this.hasHomePosition && compound.getInt("HomeAreaX") != 0 && compound.getInt("HomeAreaY") != 0 && compound.getInt("HomeAreaZ") != 0) {
         this.homePos = new HomePosition(compound, this.level());
      }

      if (compound.getBoolean("HiroHasImmersiveNest")) {
         this.immersiveNestPos = new BlockPos(
            compound.getInt("HiroImmersiveNestX"), compound.getInt("HiroImmersiveNestY"), compound.getInt("HiroImmersiveNestZ")
         );
         this.immersiveNestMother = compound.getBoolean("HiroImmersiveNestMother");
         this.immersiveEggMissingTicks = compound.getInt("HiroImmersiveEggMissingTicks");
         this.immersiveNestRageTicks = compound.getInt("HiroImmersiveNestRageTicks");
         if (compound.hasUUID("HiroImmersiveMateUuid")) {
            this.immersiveMateUuid = compound.getUUID("HiroImmersiveMateUuid");
         }
      }

      this.hiroEcologyMode = compound.getString("HiroEcologyMode");
      this.hiroTamedMode = compound.getInt("HiroTamedMode");
      this.hiroModeTicks = compound.getInt("HiroModeTicks");
      this.hiroFleeTicks = compound.getInt("HiroFleeTicks");
      this.hiroDropPreyCooldown = compound.getInt("HiroDropPreyCooldown");
      this.hiroHoardCooldown = compound.getInt("HiroHoardCooldown");
      this.hiroFormationIndex = compound.getInt("HiroFormationIndex");
      this.hiroFlyTargetX = compound.getDouble("HiroFlyTargetX");
      this.hiroFlyTargetY = compound.getDouble("HiroFlyTargetY");
      this.hiroFlyTargetZ = compound.getDouble("HiroFlyTargetZ");
      if (compound.hasUUID("HiroTargetUuid")) {
         this.hiroTargetUuid = compound.getUUID("HiroTargetUuid");
      }

      if (compound.hasUUID("HiroCarriedPreyUuid")) {
         this.hiroCarriedPreyUuid = compound.getUUID("HiroCarriedPreyUuid");
      }

      if (compound.contains("HiroHoardTargetX")) {
         this.hiroHoardTargetPos = new BlockPos(compound.getInt("HiroHoardTargetX"), compound.getInt("HiroHoardTargetY"), compound.getInt("HiroHoardTargetZ"));
      }

      if (compound.contains("HiroHomePatrolX")) {
         this.hiroHomePatrolCenter = new BlockPos(compound.getInt("HiroHomePatrolX"), compound.getInt("HiroHomePatrolY"), compound.getInt("HiroHomePatrolZ"));
      }

      this.setTackling(compound.getBoolean("Tackle"));
      this.setAgingDisabled(compound.getBoolean("AgingDisabled"));
      this.setCommand(compound.getInt("Command"));
      this.createInventory();
      List<ItemStack> stacks = ItemStack.OPTIONAL_CODEC
         .listOf()
         .parse(RegistryOps.create(NbtOps.INSTANCE, this.level().registryAccess()), compound.get("Items"))
         .resultOrPartial(IceAndFire.LOGGER::error)
         .orElse(List.of());

      for (int i = 0; i < stacks.size() && i < this.dragonInventory.getContainerSize(); i++) {
         this.dragonInventory.setItem(i, stacks.get(i));
      }

      this.setCrystalBound(compound.getBoolean("CrystalBound"));
      this.setConfigurableAttributes();
      this.updateAttributes();
      this.brushedTime = compound.getInt("BrushedTime");
   }

   public int getContainerSize() {
      return 5;
   }

   protected void createInventory() {
      SimpleContainer tempInventory = this.dragonInventory;
      this.dragonInventory = new SimpleContainer(this.getContainerSize());
      if (tempInventory != null) {
         tempInventory.removeListener(this);
         int i = Math.min(tempInventory.getContainerSize(), this.dragonInventory.getContainerSize());

         for (int j = 0; j < i; j++) {
            ItemStack itemstack = tempInventory.getItem(j);
            if (!itemstack.isEmpty()) {
               this.dragonInventory.setItem(j, itemstack.copy());
            }
         }
      }

      this.dragonInventory.addListener(this);
      this.updateContainerEquipment();
   }

   protected void updateContainerEquipment() {
      if (!this.level().isClientSide) {
         this.updateAttributes();
      }
   }

   public boolean hasInventoryChanged(Container pInventory) {
      return this.dragonInventory != pInventory;
   }

   public LivingEntity getControllingPassenger() {
      for (Entity passenger : this.getPassengers()) {
         if (passenger instanceof LivingEntity living
            && this.getTarget() != living
            && this.isTame()
            && this.getOwnerUUID() != null
            && this.getOwnerUUID().equals(living.getUUID())) {
            return living;
         }
      }

      return null;
   }

   public Player getRidingPlayer() {
      LivingEntity var2 = this.getControllingPassenger();
      return var2 instanceof Player ? (Player)var2 : null;
   }

   public void updateAttributes() {
      double age = (double)Math.min(this.getAgeInDays(), 125);
      double healthStep = (this.maximumHealth - this.minimumHealth) / 125.0;
      double attackStep = (this.maximumDamage - this.minimumDamage) / 125.0;
      double speedStep = (this.maximumSpeed - this.minimumSpeed) / 125.0;
      double armorStep = (this.maximumArmor - this.minimumArmor) / 125.0;
      this.getAttribute(Attributes.MAX_HEALTH).setBaseValue((double)Math.round(this.minimumHealth + healthStep * age));
      this.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue((double)Math.round(this.minimumDamage + attackStep * age));
      this.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(this.minimumSpeed + speedStep * age);
      double baseValue = this.minimumArmor + armorStep * (double)this.getAgeInDays();
      this.getAttribute(Attributes.ARMOR).setBaseValue(baseValue);
      if (!this.level().isClientSide) {
         this.getAttribute(Attributes.ARMOR).removeModifier(ARMOR_MODIFIER);
         this.getAttribute(Attributes.ARMOR).addPermanentModifier(new AttributeModifier(ARMOR_MODIFIER, this.calculateArmorModifier(), Operation.ADD_VALUE));
      }

      this.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue((double)Math.min(2048, (Integer)IafCommonConfig.INSTANCE.dragon.targetSearchLength.getValue()));
   }

   public int getHunger() {
      return (Integer)this.entityData.get(HUNGER);
   }

   public void setHunger(int hunger) {
      this.entityData.set(HUNGER, Mth.clamp(hunger, 0, 100));
   }

   public String getVariant() {
      return (String)this.entityData.get(VARIANT);
   }

   public void setVariant(String variant) {
      this.entityData.set(VARIANT, variant);
   }

   public int getAgeInDays() {
      return Mth.clamp(
         (Integer)this.entityData.get(AGE_TICKS) / 24000, 0, this.isTame() ? (Integer)IafCommonConfig.INSTANCE.dragon.maxTamedDragonAge.getValue() : 128
      );
   }

   public void setAgeInDays(int age) {
      this.entityData.set(AGE_TICKS, age * 24000);
   }

   public int getAgeInTicks() {
      return (Integer)this.entityData.get(AGE_TICKS);
   }

   public void setAgeInTicks(int age) {
      this.entityData.set(AGE_TICKS, age);
   }

   public int getDeathStage() {
      return (Integer)this.entityData.get(DEATH_STAGE);
   }

   public void setDeathStage(int stage) {
      this.entityData.set(DEATH_STAGE, stage);
   }

   public boolean isMale() {
      return (Boolean)this.entityData.get(GENDER);
   }

   public boolean isModelDead() {
      return this.level().isClientSide ? (this.isModelDead = (Boolean)this.entityData.get(MODEL_DEAD)) : this.isModelDead;
   }

   public void setModelDead(boolean modeldead) {
      this.entityData.set(MODEL_DEAD, modeldead);
      if (!this.level().isClientSide) {
         this.isModelDead = modeldead;
      }
   }

   public boolean isHovering() {
      return (Boolean)this.entityData.get(HOVERING);
   }

   public void setHovering(boolean hovering) {
      this.entityData.set(HOVERING, hovering);
   }

   public boolean isFlying() {
      return (Boolean)this.entityData.get(FLYING);
   }

   public void setFlying(boolean flying) {
      this.entityData.set(FLYING, flying);
   }

   public boolean useFlyingPathFinder() {
      return this.isFlying() && this.getControllingPassenger() == null;
   }

   public void setGender(boolean male) {
      this.entityData.set(GENDER, male);
   }

   public boolean isSleeping() {
      return (Boolean)this.entityData.get(SLEEPING);
   }

   public void setSleeping(boolean sleeping) {
      this.entityData.set(SLEEPING, sleeping);
   }

   public boolean isBlinking() {
      return this.tickCount % 50 > 43;
   }

   public boolean isBreathingFire() {
      return (Boolean)this.entityData.get(FIREBREATHING);
   }

   public void setBreathingFire(boolean breathing) {
      this.entityData.set(FIREBREATHING, breathing);
   }

   protected boolean canAddPassenger(Entity passenger) {
      return this.getPassengers().size() < 2;
   }

   public boolean isOrderedToSit() {
      return ((Byte)this.entityData.get(DATA_FLAGS_ID) & 1) != 0;
   }

   public void setOrderedToSit(boolean sitting) {
      byte b0 = (Byte)this.entityData.get(DATA_FLAGS_ID);
      if (sitting) {
         this.entityData.set(DATA_FLAGS_ID, (byte)(b0 | 1));
         this.getNavigation().stop();
      } else {
         this.entityData.set(DATA_FLAGS_ID, (byte)(b0 & -2));
      }
   }

   public void setInSittingPose(boolean sleeping) {
      this.entityData.set(SLEEPING, sleeping);
      if (sleeping) {
         this.getNavigation().stop();
      }
   }

   public String getCustomPose() {
      return (String)this.entityData.get(CUSTOM_POSE);
   }

   public void setCustomPose(String customPose) {
      this.entityData.set(CUSTOM_POSE, customPose);
      this.modelDeadProgress = 20.0F;
   }

   public void riderShootFire(Entity controller) {
   }

   private double calculateArmorModifier() {
      double val = 1.0;
      EquipmentSlot[] slots = new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

      for (EquipmentSlot slot : slots) {
         if (this.getItemBySlot(slot).getItem() instanceof DragonArmorItem dragonArmor) {
            val += dragonArmor.type.protection();
         }
      }

      return val;
   }

   public boolean canMove() {
      return !this.isOrderedToSit()
         && !this.isSleeping()
         && this.getControllingPassenger() == null
         && !this.isPassenger()
         && !this.isModelDead()
         && this.sleepProgress == 0.0F
         && this.getAnimation() != ANIMATION_SHAKEPREY;
   }

   public boolean isFuelingForge() {
      return this.burningTarget != null && this.level().getBlockEntity(this.burningTarget) instanceof DragonForgeInputBlockEntity;
   }

   public boolean isAlive() {
      return this.isModelDead() ? !this.isRemoved() : super.isAlive();
   }

   public InteractionResult interactAt(Player player, Vec3 vec, InteractionHand hand) {
      ItemStack stack = player.getItemInHand(hand);
      if (stack.getItem() == IafItems.DRAGON_DEBUG_STICK.get()) {
         this.logic.debug();
         return InteractionResult.SUCCESS;
      } else {
         return super.interactAt(player, vec, hand);
      }
   }

   public InteractionResult mobInteract(Player player, InteractionHand hand) {
      ItemStack stack = player.getMainHandItem();
      int lastDeathStage = Math.min(this.getAgeInDays() / 5, 25);
      if (stack == ItemStack.EMPTY) {
         stack = player.getItemInHand(hand);
      }

      if (stack.getItem() == IafItems.DRAGON_DEBUG_STICK.get()) {
         this.logic.debug();
         return InteractionResult.SUCCESS;
      } else if (!this.isModelDead()) {
         if (stack.getItem() == IafItems.CREATIVE_DRAGON_MEAL.get()) {
            this.setTame(true, true);
            this.tame(player);
            this.setHunger(this.getHunger() + 20);
            this.heal(Math.min(this.getHealth(), (float)((int)(this.getMaxHealth() / 2.0F))));
            this.playSound(SoundEvents.GENERIC_EAT, this.getSoundVolume(), this.getVoicePitch());
            this.spawnItemCrackParticles(stack.getItem());
            this.spawnItemCrackParticles(Items.BONE);
            this.spawnItemCrackParticles(Items.BONE_MEAL);
            if (!player.isCreative()) {
               stack.shrink(1);
            }

            this.brushedTime = 0;
            return InteractionResult.SUCCESS;
         } else if (this.isFood(stack) && this.isMature()) {
            this.setAge(0);
            this.usePlayerItem(player, InteractionHand.MAIN_HAND, stack);
            this.setInLove(player);
            return InteractionResult.SUCCESS;
         } else {
            if (this.isOwnedBy(player)) {
               if (stack.is(Items.BRUSH)
                  && (Boolean)IafCommonConfig.INSTANCE.dragon.enableBrushDragonScales.getValue()
                  && this.getDragonStage() >= 3
                  && (double)this.brushedTime < (double)this.getDragonStage() * (Double)IafCommonConfig.INSTANCE.dragon.brushTimesMul.getValue()) {
                  if (this.level() instanceof ServerLevel serverWorld) {
                     DragonColor color = DragonColor.getById(this.getVariant());
                     Vec3 pos = this.position();
                     EntityUtil.item(
                        serverWorld,
                        pos.x,
                        pos.y,
                        pos.z,
                        new ItemStack(
                           color.getScaleItem(), new Random().nextInt((Integer)IafCommonConfig.INSTANCE.dragon.maxBrushScalesDropPerTime.getValue()) + 1
                        ),
                        0
                     );
                  }

                  this.brushedTime++;
                  return InteractionResult.SUCCESS;
               }

               if (stack.getItem() == this.dragonType.getCrystalItem() && !SummoningCrystalItem.hasDragon(stack)) {
                  this.setCrystalBound(true);
                  CompoundTag compound = new CompoundTag();
                  CompoundTag dragonTag = new CompoundTag();
                  dragonTag.putUUID("DragonUUID", this.getUUID());
                  if (this.getCustomName() != null) {
                     dragonTag.putString("CustomName", this.getCustomName().getString());
                  }

                  compound.put("Dragon", dragonTag);
                  stack.set((DataComponentType)IafDataComponents.CRYSTAL_DRAGON_DATA.get(), compound);
                  this.playSound(SoundEvents.BOTTLE_FILL_DRAGONBREATH, 1.0F, 1.0F);
                  player.swing(hand);
                  return InteractionResult.SUCCESS;
               }

               this.tame(player);
               if (stack.getItem() == IafItems.DRAGON_HORN.get()) {
                  return super.mobInteract(player, hand);
               }

               if (stack.isEmpty() && !player.isShiftKeyDown()) {
                  if (!this.level().isClientSide && player instanceof ServerPlayer serverPlayer) {
                     int dragonStage = this.getDragonStage();
                     if (dragonStage < 2) {
                        if (player.getPassengers().size() >= 3) {
                           return InteractionResult.FAIL;
                        }

                        this.startRiding(player, true);
                        NetworkManager.sendToPlayer(serverPlayer, new StartRidingMobS2CPayload(this.getId(), true, true));
                     } else if (dragonStage > 2 && !player.isPassenger()) {
                        player.setShiftKeyDown(false);
                        player.startRiding(this, true);
                        NetworkManager.sendToPlayer(serverPlayer, new StartRidingMobS2CPayload(this.getId(), true, false));
                        this.setInSittingPose(false);
                     }

                     this.getNavigation().stop();
                  }

                  return InteractionResult.SUCCESS;
               }

               if (stack.isEmpty() && player.isShiftKeyDown()) {
                  if (player instanceof ServerPlayer serverPlayer) {
                     MenuRegistry.openExtendedMenu(serverPlayer, this);
                  }

                  return InteractionResult.sidedSuccess(this.level().isClientSide);
               }

               int itemFoodAmount = FoodUtils.getFoodPoints(stack, true, this.dragonType.piscivore());
               if (itemFoodAmount > 0 && (this.getHunger() < 100 || this.getHealth() < this.getMaxHealth())) {
                  this.setHunger(this.getHunger() + itemFoodAmount);
                  this.setHealth(Math.min(this.getMaxHealth(), (float)((int)(this.getHealth() + (float)itemFoodAmount / 10.0F))));
                  this.playSound(SoundEvents.GENERIC_EAT, this.getSoundVolume(), this.getVoicePitch());
                  this.spawnItemCrackParticles(stack.getItem());
                  if (!player.isCreative()) {
                     stack.shrink(1);
                  }

                  return InteractionResult.SUCCESS;
               }

               Item stackItem = stack.getItem();
               if (stackItem == IafItems.DRAGON_MEAL.get()
                  && this.getAgeInDays() < (this.isTame() ? (Integer)IafCommonConfig.INSTANCE.dragon.maxTamedDragonAge.getValue() : 128)) {
                  this.setAgingDisabled(false);
                  this.growDragon(1);
                  this.setHunger(this.getHunger() + 20);
                  this.heal(Math.min(this.getHealth(), (float)((int)(this.getMaxHealth() / 2.0F))));
                  this.playSound(SoundEvents.GENERIC_EAT, this.getSoundVolume(), this.getVoicePitch());
                  this.spawnItemCrackParticles(stackItem);
                  this.spawnItemCrackParticles(Items.BONE);
                  this.spawnItemCrackParticles(Items.BONE_MEAL);
                  if (!player.isCreative()) {
                     stack.shrink(1);
                  }

                  if (this.brushedTime > 0) {
                     this.brushedTime--;
                  }

                  return InteractionResult.SUCCESS;
               }

               if (stackItem == IafItems.SICKLY_DRAGON_MEAL.get() && !this.isAgingDisabled()) {
                  this.setHunger(this.getHunger() + 20);
                  this.heal(this.getMaxHealth());
                  this.playSound(SoundEvents.ZOMBIE_VILLAGER_CURE, this.getSoundVolume(), this.getVoicePitch());
                  this.spawnItemCrackParticles(stackItem);
                  this.spawnItemCrackParticles(Items.BONE);
                  this.spawnItemCrackParticles(Items.BONE_MEAL);
                  this.spawnItemCrackParticles(Items.POISONOUS_POTATO);
                  this.spawnItemCrackParticles(Items.POISONOUS_POTATO);
                  this.setAgingDisabled(true);
                  if (!player.isCreative()) {
                     stack.shrink(1);
                  }

                  return InteractionResult.SUCCESS;
               }

               if (stackItem == IafItems.DRAGON_STAFF.get()) {
                  if (player.isShiftKeyDown()) {
                     if (this.hasHomePosition) {
                        this.hasHomePosition = false;
                        player.displayClientMessage(Component.translatable("dragon.command.remove_home"), true);
                     } else {
                        BlockPos pos = this.blockPosition();
                        this.homePos = new HomePosition(pos, this.level());
                        this.hasHomePosition = true;
                        player.displayClientMessage(
                           Component.translatable("dragon.command.new_home", new Object[]{pos.getX(), pos.getY(), pos.getZ(), this.homePos.getDimension()}),
                           true
                        );
                     }
                  } else {
                     this.playSound(SoundEvents.ZOMBIE_INFECT, this.getSoundVolume(), this.getVoicePitch());
                     if (!this.level().isClientSide) {
                        this.setCommand(this.getCommand() + 1);
                        if (this.getCommand() > 2) {
                           this.setCommand(0);
                        }
                     }

                     String commandText = "stand";
                     if (this.getCommand() == 1) {
                        commandText = "sit";
                     } else if (this.getCommand() == 2) {
                        commandText = "escort";
                     }

                     player.displayClientMessage(Component.translatable("dragon.command." + commandText), true);
                  }

                  return InteractionResult.SUCCESS;
               }
            }

            return InteractionResult.PASS;
         }
      } else if (this.level().isClientSide || this.getDeathStage() >= lastDeathStage || !player.mayBuild()) {
         return super.mobInteract(player, hand);
      } else if (!stack.isEmpty()
         && stack.getItem() != null
         && stack.getItem() == Items.GLASS_BOTTLE
         && this.getDeathStage() < lastDeathStage / 2
         && (Boolean)IafCommonConfig.INSTANCE.dragon.lootBlood.getValue()) {
         if (!player.isCreative()) {
            stack.shrink(1);
         }

         this.setDeathStage(this.getDeathStage() + 1);
         player.getInventory().add(new ItemStack(this.getBloodItem(), 1));
         return InteractionResult.SUCCESS;
      } else if (!stack.isEmpty()) {
         return InteractionResult.PASS;
      } else {
         if (this.getDeathStage() >= lastDeathStage - 1 && (Boolean)IafCommonConfig.INSTANCE.dragon.lootSkull.getValue()) {
            ItemStack skull = new ItemStack(this.getSkull());
            skull.set((DataComponentType)IafDataComponents.DRAGON_SKULL.get(), new DragonSkullComponent(this.getDragonStage(), this.getAgeInDays()));
            this.spawnAtLocation(skull, 1.0F);
            this.remove(RemovalReason.DISCARDED);
         } else if (this.getDeathStage() == lastDeathStage / 2 - 1 && (Boolean)IafCommonConfig.INSTANCE.dragon.lootHeart.getValue()) {
            ItemStack heart = new ItemStack(this.getHeartItem(), 1);
            this.spawnAtLocation(heart, 1.0F);
         } else {
            ItemStack drop = this.getRandomDrop();
            if (!drop.isEmpty()) {
               this.spawnAtLocation(drop, 1.0F);
            }
         }

         this.setDeathStage(this.getDeathStage() + 1);
         return InteractionResult.SUCCESS;
      }
   }

   public boolean canFallInLove() {
      return this.isMature() && super.canFallInLove();
   }

   public abstract ItemLike getHeartItem();

   public abstract Item getBloodItem();

   public abstract Item getFleshItem();

   public abstract Item getSkull();

   private ItemStack getRandomDrop() {
      ItemStack stack = this.getItemFromLootTable();
      if (stack.getItem() == IafItems.DRAGON_BONE.get()) {
         this.playSound(SoundEvents.SKELETON_AMBIENT, 1.0F, 1.0F);
      } else {
         this.playSound((SoundEvent)SoundEvents.ARMOR_EQUIP_LEATHER.value(), 1.0F, 1.0F);
      }

      return stack;
   }

   public boolean canPositionBeSeen(double x, double y, double z) {
      HitResult result = this.level()
         .clip(
            new ClipContext(new Vec3(this.getX(), this.getY() + (double)this.getEyeHeight(), this.getZ()), new Vec3(x, y, z), Block.COLLIDER, Fluid.NONE, this)
         );
      double dist = result.getLocation().distanceToSqr(x, y, z);
      return dist <= 1.0 || result.getType() == Type.MISS;
   }

   public abstract ResourceLocation getDeadLootTable();

   public ItemStack getItemFromLootTable() {
      assert this.getServer() != null;

      LootTable lootTable = this.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, this.getDeadLootTable()));
      net.minecraft.world.level.storage.loot.LootParams.Builder lootparams$builder = new net.minecraft.world.level.storage.loot.LootParams.Builder(
            (ServerLevel)this.level()
         )
         .withParameter(LootContextParams.THIS_ENTITY, this)
         .withParameter(LootContextParams.ORIGIN, this.position())
         .withParameter(LootContextParams.DAMAGE_SOURCE, this.level().damageSources().generic());
      if (lootTable != null) {
         ObjectListIterator var3 = lootTable.getRandomItems(lootparams$builder.create(LootContextParamSets.ENTITY)).iterator();

         while (var3.hasNext()) {
            ItemStack itemstack = (ItemStack)var3.next();
            if (!(itemstack.getItem() instanceof DragonEggItem)) {
               return itemstack;
            }
         }
      }

      return ItemStack.EMPTY;
   }

   public boolean requiresCustomPersistence() {
      return true;
   }

   public boolean isPersistenceRequired() {
      return true;
   }

   public void growDragon(int ageInDays) {
      if (!this.isAgingDisabled()) {
         this.setAgeInDays(this.getAgeInDays() + ageInDays);
         this.setBoundingBox(this.getBoundingBox());
         if (this.level().isClientSide && this.getAgeInDays() % 25 == 0) {
            for (int i = 0; (float)i < this.getRenderSize() * 4.0F; i++) {
               float f = (float)((double)this.getRandom().nextFloat() * (this.getBoundingBox().maxX - this.getBoundingBox().minX) + this.getBoundingBox().minX);
               float f1 = (float)((double)this.getRandom().nextFloat() * (this.getBoundingBox().maxY - this.getBoundingBox().minY) + this.getBoundingBox().minY);
               float f2 = (float)((double)this.getRandom().nextFloat() * (this.getBoundingBox().maxZ - this.getBoundingBox().minZ) + this.getBoundingBox().minZ);
               double motionX = this.getRandom().nextGaussian() * 0.07;
               double motionY = this.getRandom().nextGaussian() * 0.07;
               double motionZ = this.getRandom().nextGaussian() * 0.07;
               this.level().addParticle(ParticleTypes.HAPPY_VILLAGER, (double)f, (double)f1, (double)f2, motionX, motionY, motionZ);
            }
         }

         if (this.getDragonStage() >= 2) {
            this.removeVehicle();
         }

         this.updateAttributes();
      }
   }

   public void spawnItemCrackParticles(Item item) {
      for (int i = 0; i < 15; i++) {
         double motionX = this.getRandom().nextGaussian() * 0.07;
         double motionY = this.getRandom().nextGaussian() * 0.07;
         double motionZ = this.getRandom().nextGaussian() * 0.07;
         Vec3 headVec = this.getHeadPosition();
         if (!this.level().isClientSide) {
            ((ServerLevel)this.level())
               .sendParticles(
                  new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(item)), headVec.x, headVec.y, headVec.z, 1, motionX, motionY, motionZ, 0.1
               );
         } else {
            this.level()
               .addParticle(new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(item)), headVec.x, headVec.y, headVec.z, motionX, motionY, motionZ);
         }
      }
   }

   public boolean isTimeToWake() {
      return this.level() instanceof ServerLevel && !this.isTame() && this.hasImmersiveNest()
         ? HiroNestLifecycle.shouldStayAwake(this)
         : this.level().isDay() || this.getCommand() == 2;
   }

   private boolean isStuck() {
      boolean skip = this.isChained() || this.isTame();
      if (skip) {
         return false;
      } else {
         boolean checkNavigation = this.ticksStill > 80 && this.canMove() && !this.isHovering();
         if (!checkNavigation) {
            return false;
         } else {
            PathNavigation navigation = this.getNavigation();
            Path path = navigation.getPath();
            return !navigation.isDone() && (path == null || path.getEndNode() != null || this.blockPosition().distSqr(path.getEndNode().asBlockPos()) > 15.0);
         }
      }
   }

   public boolean isOverAir() {
      return this.isOverAir;
   }

   private boolean isOverAirLogic() {
      return this.level().isEmptyBlock(BlockPos.containing((double)this.getBlockX(), this.getBoundingBox().minY - 1.0, (double)this.getBlockZ()));
   }

   public boolean isDiving() {
      return false;
   }

   public boolean isBeyondHeight() {
      return this.getY() > (double)this.level().getMaxBuildHeight()
         ? true
         : this.getY() > (double)((Integer)IafCommonConfig.INSTANCE.dragon.maxFlight.getValue()).intValue();
   }

   private int calculateDownY() {
      if (this.getNavigation().getPath() != null) {
         Path path = this.getNavigation().getPath();
         Vec3 p = path.getEntityPosAtNode(this, Math.min(path.getNodeCount() - 1, path.getNextNodeIndex() + 1));
         if (p.y < this.getY() - 1.0) {
            return -1;
         }
      }

      return 1;
   }

   public void breakBlock(BlockPos position) {
      if (!this.isTame()) {
         if (!((GriefBreakBlock)IafEvents.ON_GRIEF_BREAK_BLOCK.invoker())
            .onBreakBlock(this, (double)position.getX(), (double)position.getY(), (double)position.getZ())) {
            BlockState state = this.level().getBlockState(position);
            float hardness = !IafCommonConfig.INSTANCE.dragon.griefing.getValue() && this.getDragonStage() > 3 ? 5.0F : 2.0F;
            if (this.isBreakable(position, state, hardness, this)) {
               this.setDeltaMovement(this.getDeltaMovement().multiply(0.6F, 1.0, 0.6F));
               if (!this.level().isClientSide()) {
                  this.level()
                     .destroyBlock(
                        position,
                        !state.is(IafBlockTags.DRAGON_BLOCK_BREAK_NO_DROPS)
                           && (double)this.random.nextFloat() <= (Double)IafCommonConfig.INSTANCE.dragon.blockBreakingDropChance.getValue()
                     );
               }
            }
         }
      }
   }

   public void breakBlocks(boolean force) {
      if (!this.isTame()) {
         boolean doBreak = force;
         if (this.blockBreakCounter > 0 || (Integer)IafCommonConfig.INSTANCE.dragon.breakBlockCooldown.getValue() == 0) {
            this.blockBreakCounter--;
            if (this.blockBreakCounter == 0 || (Integer)IafCommonConfig.INSTANCE.dragon.breakBlockCooldown.getValue() == 0) {
               doBreak = true;
            }
         }

         if (doBreak
            && this.level().getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)
            && DragonUtils.canGrief(this)
            && !this.isModelDead()
            && this.getDragonStage() >= 3
            && (this.canMove() || this.getControllingPassenger() != null)) {
            int bounds = 1;
            int flightModifier = this.isFlying() && this.getTarget() != null ? -1 : 1;
            int yMinus = this.calculateDownY();
            BlockPos.betweenClosedStream(
                  (int)Math.floor(this.getBoundingBox().minX) - 1,
                  (int)Math.floor(this.getBoundingBox().minY) + yMinus,
                  (int)Math.floor(this.getBoundingBox().minZ) - 1,
                  (int)Math.floor(this.getBoundingBox().maxX) + 1,
                  (int)Math.floor(this.getBoundingBox().maxY) + 1 + flightModifier,
                  (int)Math.floor(this.getBoundingBox().maxZ) + 1
               )
               .forEach(this::breakBlock);
         }
      }
   }

   protected boolean isBreakable(BlockPos pos, BlockState state, float hardness, DragonBaseEntity entity) {
      return state.blocksMotion()
         && !state.isAir()
         && state.getFluidState().isEmpty()
         && !state.getShape(this.level(), pos).isEmpty()
         && state.getDestroySpeed(this.level(), pos) >= 0.0F
         && state.getDestroySpeed(this.level(), pos) <= hardness
         && DragonUtils.canDragonBreak(state, entity)
         && this.canDestroyBlock(pos, state);
   }

   public void spawnGroundEffects() {
      if (this.level().isClientSide) {
         for (int i = 0; (float)i < this.getRenderSize(); i++) {
            for (int i1 = 0; i1 < 20; i1++) {
               float radius = 0.75F * (0.7F * this.getRenderSize() / 3.0F) * -3.0F;
               float angle = (float) (Math.PI / 180.0) * this.yBodyRot + (float)i1 * 1.0F;
               double extraX = (double)(radius * Mth.sin((float)(Math.PI + (double)angle)));
               double extraY = 0.8F;
               double extraZ = (double)(radius * Mth.cos(angle));
               BlockPos ground = this.getGround(BlockPos.containing(this.getX() + extraX, this.getY() + 0.8F - 1.0, this.getZ() + extraZ));
               BlockState BlockState = this.level().getBlockState(ground);
               if (BlockState.isAir()) {
                  double motionX = this.getRandom().nextGaussian() * 0.07;
                  double motionY = this.getRandom().nextGaussian() * 0.07;
                  double motionZ = this.getRandom().nextGaussian() * 0.07;
                  this.level()
                     .addParticle(
                        new BlockParticleOption(ParticleTypes.BLOCK, BlockState),
                        true,
                        this.getX() + extraX,
                        (double)ground.getY() + 0.8F,
                        this.getZ() + extraZ,
                        motionX,
                        motionY,
                        motionZ
                     );
               }
            }
         }
      }
   }

   private BlockPos getGround(BlockPos blockPos) {
      while (this.level().isEmptyBlock(blockPos) && blockPos.getY() > 1) {
         blockPos = blockPos.below();
      }

      return blockPos;
   }

   public boolean isActuallyBreathingFire() {
      return this.fireBreathTicks > 20 && this.isBreathingFire();
   }

   public boolean doesWantToLand() {
      return this.flyTicks > 6000 || this.isGoingDown() || this.flyTicks > 40 && this.flyProgress == 0.0F || this.isChained() && this.flyTicks > 100;
   }

   public abstract String getVariantName(int var1);

   public void positionRider(Entity passenger, MoveFunction callback) {
      super.positionRider(passenger, callback);
      if (this.hasPassenger(passenger)) {
         if (this.getControllingPassenger() != null && this.getControllingPassenger().getUUID().equals(passenger.getUUID())) {
            if (this.isModelDead()) {
               passenger.stopRiding();
            }

            this.setYRot(passenger.getYRot());
            this.setYHeadRot(passenger.getYHeadRot());
            this.setXRot(passenger.getXRot());
            Vec3 riderPos = this.getRiderPosition();
            passenger.setPos(riderPos.x, riderPos.y + (double)passenger.getBbHeight(), riderPos.z);
         } else {
            this.updatePreyInMouth(passenger);
         }
      }
   }

   private float bob(float speed, float degree, boolean bounce, float f, float f1) {
      double a = (double)(Mth.sin(f * speed) * f1 * degree);
      float bob = (float)(a - (double)(f1 * degree));
      if (bounce) {
         bob = (float)(-Math.abs(a));
      }

      return bob * this.getRenderSize() / 3.0F;
   }

   protected void updatePreyInMouth(Entity prey) {
      if (this.getAnimation() != ANIMATION_SHAKEPREY) {
         this.setAnimation(ANIMATION_SHAKEPREY);
      }

      if (this.getAnimation() == ANIMATION_SHAKEPREY && this.getAnimationTick() > 55 && prey != null) {
         float baseDamage = (float)this.getAttribute(Attributes.ATTACK_DAMAGE).getValue();
         float damage = baseDamage * 2.0F;
         boolean didDamage = prey.hurt(this.level().damageSources().mobAttack(this), damage);
         if (didDamage && (Boolean)IafCommonConfig.INSTANCE.dragon.canHealFromBiting.getValue()) {
            this.heal(damage * 0.5F);
         }

         if (!(prey instanceof Player)) {
            this.setHunger(this.getHunger() + 1);
         }

         prey.stopRiding();
      } else {
         this.yBodyRot = this.getYRot();
         float modTick_0 = (float)(this.getAnimationTick() - 25);
         float modTick_1 = this.getAnimationTick() > 25 && this.getAnimationTick() < 55
            ? 8.0F * Mth.clamp(Mth.sin((float)(Math.PI + (double)modTick_0 * 0.25)), -0.8F, 0.8F)
            : 0.0F;
         float modTick_2 = this.getAnimationTick() > 30 ? 10.0F : (float)Math.max(0, this.getAnimationTick() - 20);
         float radius = 0.75F * (0.6F * this.getRenderSize() / 3.0F) * -3.0F;
         float angle = (float) (Math.PI / 180.0) * this.yBodyRot + 3.15F + modTick_1 * 2.0F * 0.015F;
         double extraX = (double)(radius * Mth.sin((float)(Math.PI + (double)angle)));
         double extraZ = (double)(radius * Mth.cos(angle));
         double extraY = modTick_2 == 0.0F
            ? 0.0
            : 0.035F * ((double)(this.getRenderSize() / 3.0F) + (double)modTick_2 * 0.5 * (double)(this.getRenderSize() / 3.0F));

         assert prey != null;

         prey.setPos(this.getX() + extraX, this.getY() + extraY, this.getZ() + extraZ);
      }
   }

   public int getDragonStage() {
      int age = this.getAgeInDays();
      if (age >= 100) {
         return 5;
      } else if (age >= 75) {
         return 4;
      } else if (age >= 50) {
         return 3;
      } else {
         return age >= 25 ? 2 : 1;
      }
   }

   public boolean isTeen() {
      return this.getDragonStage() == 3;
   }

   public boolean isMature() {
      return this.getDragonStage() >= 4;
   }

   public boolean shouldDropLoot() {
      return this.isMature();
   }

   public boolean isBaby() {
      return this.getDragonStage() < 2;
   }

   public SpawnGroupData finalizeSpawn(ServerLevelAccessor worldIn, DifficultyInstance difficultyIn, MobSpawnType reason, SpawnGroupData spawnDataIn) {
      spawnDataIn = super.finalizeSpawn(worldIn, difficultyIn, reason, spawnDataIn);
      this.setGender(this.getRandom().nextBoolean());
      int age = this.getRandom().nextInt(80) + 1;
      this.growDragon(age);
      this.setVariant(((DragonColor)RandomHelper.randomOne(this.dragonType.colors())).getName());
      this.setInSittingPose(false);
      double healthStep = (this.maximumHealth - this.minimumHealth) / 125.0;
      this.heal((float)Math.round(this.minimumHealth + healthStep * (double)age));
      this.usingGroundAttack = true;
      this.setHunger(50);
      return spawnDataIn;
   }

   public boolean hurt(DamageSource dmg, float i) {
      if (this.isModelDead() && dmg != this.level().damageSources().fellOutOfWorld()) {
         return false;
      } else if (this.isVehicle() && dmg.getEntity() != null && this.getControllingPassenger() != null && dmg.getEntity() == this.getControllingPassenger()) {
         return false;
      } else if ((dmg.type().msgId().contains("arrow") || this.getVehicle() != null && dmg.getEntity() != null && dmg.getEntity().is(this.getVehicle()))
         && this.isPassenger()) {
         return false;
      } else if (!dmg.is(DamageTypes.IN_WALL) && !dmg.is(DamageTypes.FALLING_BLOCK) && !dmg.is(DamageTypes.CRAMMING)) {
         if (!this.level().isClientSide && dmg.getEntity() != null && this.getRandom().nextInt(4) == 0) {
            this.roar();
         }

         if (i > 0.0F && this.isSleeping()) {
            this.setInSittingPose(false);
            if (!this.isTame() && dmg.getEntity() instanceof Player) {
               this.setTarget((Player)dmg.getEntity());
            }
         }

         if (!this.level().isClientSide && i > 0.0F) {
            if (this.getHiroCarriedPrey() != null) {
               this.releaseHiroCarriedPrey(true);
            }

            if (!this.isTame() && dmg.getEntity() instanceof LivingEntity living && (!(living instanceof Player player) || !player.isCreative())) {
               this.setSleeping(false);
               this.setFlying(true);
               this.setHovering(false);
               if (this.getDragonStage() >= 2 && this.getDragonStage() <= 3 && "young_raid".equals(this.hiroEcologyMode)) {
                  this.setTarget(null);
                  this.hiroFleeTicks = 600;
                  this.setHiroFlyTarget(this.position().add(this.getViewVector(1.0F).scale(220.0)).add(0.0, 85.0, 0.0), 700, "flee");
               } else {
                  this.setTarget(living);
                  this.immersiveNestRageTicks = Math.max(this.immersiveNestRageTicks, 400);
               }
            }
         }

         boolean hiroDamageResult = super.hurt(dmg, i);
         if (!this.level().isClientSide && this.getDragonStage() >= 2 && this.getDragonStage() <= 3 && "flee".equals(this.hiroEcologyMode)) {
            this.setTarget(null);
         }

         return hiroDamageResult;
      } else {
         return false;
      }
   }

   public void refreshDimensions() {
      super.refreshDimensions();
      float scale = Math.min(this.getRenderSize() * 0.35F, 7.0F);
      if (scale != this.lastScale) {
         this.updateScale(this.getRenderSize() / 3.0F);
      }

      this.lastScale = scale;
   }

   public float maxUpStep() {
      return Math.max(1.2F, 1.2F + (float)(Math.min(this.getAgeInDays(), 125) - 25) * 1.8F / 100.0F);
   }

   public void tick() {
      super.tick();
      this.prevModelDeadProgress = this.modelDeadProgress;
      this.prevDiveProgress = this.diveProgress;
      this.prevAnimationProgresses[0] = this.sitProgress;
      this.prevAnimationProgresses[1] = this.sleepProgress;
      this.prevAnimationProgresses[2] = this.hoverProgress;
      this.prevAnimationProgresses[3] = this.flyProgress;
      this.prevAnimationProgresses[4] = this.fireBreathProgress;
      this.prevAnimationProgresses[5] = this.ridingProgress;
      this.prevAnimationProgresses[6] = this.tackleProgress;
      if (!(Boolean)IntegrationExecutor.getWhenLoad("ponder", () -> () -> this.level() instanceof SchematicLevel, () -> false)) {
         this.refreshDimensions();
         this.updateParts();
      }

      this.prevDragonPitch = this.getDragonPitch();
      this.level().getProfiler().push("dragonLogic");
      this.getAttribute(Attributes.STEP_HEIGHT).setBaseValue((double)this.maxUpStep());
      this.isOverAir = this.isOverAirLogic();
      this.logic.updateDragonCommon();
      if (this.isModelDead()) {
         if (!this.level().isClientSide
            && this.level().isEmptyBlock(BlockPos.containing((double)this.getBlockX(), this.getBoundingBox().minY, (double)this.getBlockZ()))
            && this.getY() > -1.0) {
            this.move(MoverType.SELF, new Vec3(0.0, -0.2F, 0.0));
         }

         this.setBreathingFire(false);
         float dragonPitch = this.getDragonPitch();
         if (dragonPitch > 0.0F) {
            dragonPitch = Math.min(0.0F, dragonPitch - 5.0F);
            this.setDragonPitch(dragonPitch);
         }

         if (dragonPitch < 0.0F) {
            this.setDragonPitch(Math.max(0.0F, dragonPitch + 5.0F));
         }
      } else if (this.level().isClientSide) {
         this.logic.updateDragonClient();
      } else {
         this.updateImmersiveNestLogic();
         HiroDragonEcologyManager.updateDragonTick(this);
         this.logic.updateDragonServer();
         this.logic.updateDragonAttack();
      }

      this.level().getProfiler().pop();
      this.level().getProfiler().push("dragonFlight");
      if (this.useFlyingPathFinder() && !this.level().isClientSide) {
         this.flightManager.update();
      }

      this.level().getProfiler().pop();
      this.level().getProfiler().pop();
      if (!this.level().isClientSide()) {
         if ((Boolean)IafCommonConfig.INSTANCE.dragon.digWhenStuck.getValue() && this.isStuck()) {
            this.breakBlocks(true);
            this.resetStuck();
         }

         HiroTreasureCarry.tick(this);
      }
   }

   private void resetStuck() {
      this.ticksStill = 0;
   }

   public void aiStep() {
      super.aiStep();
      if (this.level().getDifficulty() == Difficulty.PEACEFUL && this.getTarget() instanceof Player) {
         this.setTarget(null);
      }

      if (this.isModelDead()) {
         if (this.isVehicle()) {
            this.ejectPassengers();
         }

         this.setHovering(false);
         this.setFlying(false);
      }

      AnimationHandler.INSTANCE.updateAnimations(this);
      if (this.animationTick > this.getAnimation().getDuration() && !this.level().isClientSide) {
         this.animationTick = 0;
      }
   }

   public EntityDimensions getDimensions(Pose poseIn) {
      return this.getType().getDimensions().scale(this.getAgeScale());
   }

   public float getAgeScale() {
      return Math.min(this.getRenderSize() * 0.35F, 7.0F);
   }

   protected void checkFallDamage(double y, boolean onGroundIn, BlockState state, BlockPos pos) {
   }

   public float getRenderSize() {
      DragonSize size = DragonSize.getSize(this.getDragonStage());
      float step = size.step() / 25.0F;
      return this.getAgeInDays() > 125 ? size.x0() + step * 25.0F : size.x0() + step * (float)this.getAgeFactor();
   }

   private int getAgeFactor() {
      return this.getDragonStage() > 1 ? this.getAgeInDays() - 25 * (this.getDragonStage() - 1) : this.getAgeInDays();
   }

   public boolean doHurtTarget(Entity entityIn) {
      this.getLookControl().setLookAt(entityIn, 30.0F, 30.0F);
      return !this.isTackling() && !this.isModelDead()
         ? entityIn.hurt(this.level().damageSources().mobAttack(this), (float)((int)this.getAttribute(Attributes.ATTACK_DAMAGE).getValue()))
         : false;
   }

   public void rideTick() {
      Entity entity = this.getVehicle();
      if (this.isPassenger() && !entity.isAlive()) {
         this.stopRiding();
      } else {
         this.setDeltaMovement(0.0, 0.0, 0.0);
         this.tick();
         if (this.isPassenger()) {
            this.updateRiding(entity);
         }
      }
   }

   public void updateRiding(Entity riding) {
      if (riding != null && riding.hasPassenger(this) && riding instanceof Player player) {
         int i = riding.getPassengers().indexOf(this);
         float radius = (i == 2 ? -0.2F : 0.5F) + (float)(player.isFallFlying() ? 2 : 0);
         float angle = (float) (Math.PI / 180.0) * player.yBodyRot + (float)(i == 1 ? 90 : (i == 0 ? -90 : 0));
         double extraX = (double)(radius * Mth.sin((float)(Math.PI + (double)angle)));
         double extraZ = (double)(radius * Mth.cos(angle));
         double extraY = (riding.isShiftKeyDown() ? 1.2 : 1.4) + (i == 2 ? 0.4 : 0.0);
         this.yHeadRot = player.yHeadRot;
         this.setYRot(this.yHeadRot);
         this.setPos(riding.getX() + extraX, riding.getY() + extraY, riding.getZ() + extraZ);
         if ((this.getControlState() == 16 || player.isFallFlying()) && !riding.isPassenger()) {
            this.stopRiding();
            if (this.level().isClientSide) {
               NetworkManager.sendToServer(new StartRidingMobC2SPayload(this.getId(), false, true));
            }
         }
      }
   }

   public int getAnimationTick() {
      return this.animationTick;
   }

   public void setAnimationTick(int tick) {
      this.animationTick = tick;
   }

   public Animation getAnimation() {
      return this.isModelDead() ? NO_ANIMATION : this.currentAnimation;
   }

   public void setAnimation(Animation animation) {
      if (!this.isModelDead()) {
         this.currentAnimation = animation;
      }
   }

   public void playAmbientSound() {
      if (!this.isSleeping() && !this.isModelDead() && !this.level().isClientSide) {
         if (this.getAnimation() == IAnimatedEntity.NO_ANIMATION) {
            this.setAnimation(ANIMATION_SPEAK);
         }

         super.playAmbientSound();
      }
   }

   protected void playHurtSound(DamageSource source) {
      if (!this.isModelDead()) {
         if (this.getAnimation() == IAnimatedEntity.NO_ANIMATION && !this.level().isClientSide) {
            this.setAnimation(ANIMATION_SPEAK);
         }

         super.playHurtSound(source);
      }
   }

   public Animation[] getAnimations() {
      return new Animation[]{IAnimatedEntity.NO_ANIMATION, ANIMATION_EAT};
   }

   public AgeableMob getBreedOffspring(ServerLevel serverWorld, AgeableMob ageable) {
      return null;
   }

   public boolean canMate(Animal otherAnimal) {
      if (otherAnimal instanceof DragonBaseEntity dragon
         && otherAnimal != this
         && otherAnimal.getClass() == this.getClass()
         && (this.isMale() && !dragon.isMale() || !this.isMale() && dragon.isMale())) {
         return true;
      }

      return false;
   }

   public DragonEggEntity createEgg() {
      DragonEggEntity dragon = new DragonEggEntity((EntityType)IafEntities.DRAGON_EGG.get(), this.level());
      dragon.setEggType((DragonColor)IafRegistries.DRAGON_COLOR.byId(new Random().nextInt(4) + this.getStartMetaForType()));
      dragon.setPos((double)Mth.floor(this.getX()) + 0.5, (double)(Mth.floor(this.getY()) + 1), (double)Mth.floor(this.getZ()) + 0.5);
      return dragon;
   }

   public int getStartMetaForType() {
      return 0;
   }

   public boolean isTargetBlocked(Vec3 target) {
      if (target != null) {
         BlockHitResult rayTrace = this.level()
            .clip(new ClipContext(this.position().add(0.0, (double)this.getEyeHeight(), 0.0), target, Block.COLLIDER, Fluid.NONE, this));
         BlockPos sidePos = rayTrace.getBlockPos();
         return !this.level().isEmptyBlock(sidePos) ? true : rayTrace.getType() == Type.BLOCK;
      } else {
         return false;
      }
   }

   private double getFlySpeed() {
      return (2.0 + (double)this.getAgeInDays() / 125.0 * 2.0) * (double)(this.isTackling() ? 2 : 1);
   }

   public boolean isTackling() {
      return (Boolean)this.entityData.get(TACKLE);
   }

   public void setTackling(boolean tackling) {
      this.entityData.set(TACKLE, tackling);
   }

   public boolean isAgingDisabled() {
      return (Boolean)this.entityData.get(AGINGDISABLED);
   }

   public void setAgingDisabled(boolean isAgingDisabled) {
      this.entityData.set(AGINGDISABLED, isAgingDisabled);
   }

   public boolean isBoundToCrystal() {
      return (Boolean)this.entityData.get(CRYSTAL_BOUND);
   }

   public void setCrystalBound(boolean crystalBound) {
      this.entityData.set(CRYSTAL_BOUND, crystalBound);
   }

   public float getDistanceSquared(Vec3 Vector3d) {
      float f = (float)(this.getX() - Vector3d.x);
      float f1 = (float)(this.getY() - Vector3d.y);
      float f2 = (float)(this.getZ() - Vector3d.z);
      return f * f + f1 * f1 + f2 * f2;
   }

   public boolean isImmobile() {
      return this.getHealth() <= 0.0F || this.isOrderedToSit() && !this.isVehicle() || this.isModelDead() || this.isPassenger();
   }

   public boolean isInWater() {
      return super.isInWater() && this.getFluidHeight(FluidTags.WATER) > (double)Mth.floor((float)this.getDragonStage() / 2.0F);
   }

   public void travel(Vec3 pTravelVector) {
      if (this.getAnimation() == ANIMATION_SHAKEPREY || !this.canMove() && !this.isVehicle() || this.isOrderedToSit()) {
         if (this.getNavigation().getPath() != null) {
            this.getNavigation().stop();
         }

         pTravelVector = new Vec3(0.0, 0.0, 0.0);
      }

      Objects.requireNonNull(this);
      if (this.getControllingPassenger() != null) {
         LivingEntity rider = this.getControllingPassenger();
         if (rider == null) {
            super.travel(pTravelVector);
            return;
         }

         if (this.isHovering() || this.isFlying()) {
            double forward = (double)rider.zza;
            double strafing = (double)rider.xxa;
            double vertical = 0.0;
            float speed = (float)this.getAttributeValue(Attributes.MOVEMENT_SPEED);
            float airSpeedModifier = (float)(5.2F + 1.0 * Mth.map((double)speed, this.minimumSpeed, this.maximumSpeed, 0.0, 1.5));
            speed *= airSpeedModifier;
            if (forward > 0.0) {
               this.setFlying(true);
               this.setHovering(false);
            }

            this.setTackling(this.isAggressive() && this.getXRot() > -5.0F && this.getDeltaMovement().length() > 1.0);
            Objects.requireNonNull(this);
            this.gliding = rider.isSprinting() && rider.zza > 0.0F;
            double diveFactor = 0.0;
            double climbFactor = 0.0;
            double flapAssist = 0.0;
            if (!this.gliding) {
               speed += this.glidingSpeedBonus;
               forward *= rider.zza > 0.0F ? 1.0 : 0.5;
               strafing *= 0.4F;
               if (this.isGoingUp() && !this.isGoingDown()) {
                  vertical = 1.0;
               } else if (this.isGoingDown() && !this.isGoingUp()) {
                  vertical = -1.0;
               } else {
                  this.isControlledByLocalInstance();
               }
            } else {
               float riderPitch = rider.getXRot();
               diveFactor = (double)Mth.clamp(riderPitch / 55.0F, 0.0F, 1.0F);
               climbFactor = (double)Mth.clamp(-riderPitch / 50.0F, 0.0F, 1.0F);
               Vec3 currentVelocity = this.getDeltaMovement();
               double horizontalVelocity = Math.sqrt(currentVelocity.x * currentVelocity.x + currentVelocity.z * currentVelocity.z);
               this.glidingSpeedBonus = (float)Mth.clamp(
                  (double)this.glidingSpeedBonus
                     + diveFactor * (0.045 + Math.max(0.0, -currentVelocity.y) * 0.11)
                     - climbFactor * (0.032 + horizontalVelocity * 0.018),
                  -0.65,
                  2.25
               );
               speed *= (float)(1.18 + diveFactor * 0.32 - climbFactor * 0.08);
               speed += this.glidingSpeedBonus;
               strafing *= 0.12F;
               forward = (double)Mth.clamp(Mth.abs(Mth.cos(riderPitch * (float) (Math.PI / 180.0))), 0.25F, 1.0F);
               vertical = -diveFactor * 0.95 + climbFactor * 0.55;
               if (this.isGoingDown() && !this.isGoingUp()) {
                  vertical -= 0.35;
                  this.glidingSpeedBonus = (float)Mth.clamp((double)this.glidingSpeedBonus + 0.025, -0.65, 2.25);
               }

               if (this.isGoingUp() && !this.isGoingDown()) {
                  flapAssist = 0.22 + Math.max(0.0, 0.35 - horizontalVelocity) * 0.35;
                  vertical += flapAssist;
                  this.glidingSpeedBonus = (float)Mth.clamp((double)this.glidingSpeedBonus - 0.035, -0.65, 2.25);
               }

               if (climbFactor > 0.65 && horizontalVelocity < 0.28 && flapAssist <= 0.0) {
                  vertical -= 0.22 * climbFactor;
                  forward *= 0.65;
               }
            }

            this.glidingSpeedBonus = this.glidingSpeedBonus - (float)((double)this.glidingSpeedBonus * (this.gliding ? 0.018 : 0.03));
            if (this.isControlledByLocalInstance()) {
               float flyingSpeed = speed * 0.1F;
               this.setSpeed(flyingSpeed);
               this.moveRelative(flyingSpeed, new Vec3(strafing, vertical, forward));
               this.move(MoverType.SELF, this.getDeltaMovement());
               this.setDeltaMovement(this.getDeltaMovement().multiply(new Vec3(0.9, 0.9, 0.9)));
               if (this.gliding) {
                  Vec3 glideVelocity = this.getDeltaMovement();
                  Vec3 lookDirection = rider.getViewVector(1.0F);
                  Vec3 horizontalLook = new Vec3(lookDirection.x, 0.0, lookDirection.z);
                  double horizontalLookLength = Math.sqrt(horizontalLook.x * horizontalLook.x + horizontalLook.z * horizontalLook.z);
                  if (horizontalLookLength > 1.0E-4) {
                     horizontalLook = horizontalLook.scale(1.0 / horizontalLookLength);
                  }

                  if (diveFactor > 0.0) {
                     double diveDrive = 0.018 + diveFactor * 0.045 + Math.max(0.0, -glideVelocity.y) * 0.04;
                     glideVelocity = glideVelocity.add(horizontalLook.x * diveDrive, -0.018 * diveFactor, horizontalLook.z * diveDrive);
                  }

                  if (climbFactor > 0.0) {
                     double horizontalGlideSpeed = Math.sqrt(glideVelocity.x * glideVelocity.x + glideVelocity.z * glideVelocity.z);
                     double liftFromSpeed = Math.min(0.08 * climbFactor, horizontalGlideSpeed * 0.09);
                     glideVelocity = glideVelocity.add(0.0, liftFromSpeed, 0.0).multiply(1.0 - 0.035 * climbFactor, 1.0, 1.0 - 0.035 * climbFactor);
                  }

                  if (flapAssist > 0.0) {
                     double wingBeatDrive = 0.035 + flapAssist * 0.08;
                     glideVelocity = glideVelocity.add(horizontalLook.x * wingBeatDrive, 0.045 + flapAssist * 0.04, horizontalLook.z * wingBeatDrive);
                  }

                  double horizontalGlideSpeed = Math.sqrt(glideVelocity.x * glideVelocity.x + glideVelocity.z * glideVelocity.z);
                  if (climbFactor > 0.7 && horizontalGlideSpeed < 0.2 && flapAssist <= 0.0) {
                     glideVelocity = glideVelocity.add(0.0, -0.055 * climbFactor, 0.0);
                  }

                  this.setDeltaMovement(glideVelocity);
               }

               Vec3 currentMotion = this.getDeltaMovement();
               if (this.horizontalCollision) {
                  currentMotion = new Vec3(currentMotion.x, 0.1, currentMotion.z);
               }

               this.setDeltaMovement(currentMotion);
               this.calculateEntityAnimation(false);
            } else {
               this.setDeltaMovement(Vec3.ZERO);
            }

            this.tryCheckInsideBlocks();
            this.updatePitch(this.yOld - this.getY());
         } else if (!this.isInWater() && !this.isInLava()) {
            double forwardx = (double)rider.zza;
            double strafingx = (double)(rider.xxa * 0.5F);
            double verticalx = pTravelVector.y;
            float speedx = (float)this.getAttributeValue(Attributes.MOVEMENT_SPEED);
            float groundSpeedModifier = (float)(1.8F * this.getFlightSpeedModifier());
            speedx *= groundSpeedModifier;
            forwardx *= (double)speedx;
            forwardx *= rider.isSprinting() ? 1.2F : 1.0;
            forwardx *= rider.zza > 0.0F ? 1.0 : 0.2F;
            if (this.isControlledByLocalInstance()) {
               this.setSpeed(speedx);
               super.travel(new Vec3(strafingx, verticalx, forwardx));
            } else {
               this.setDeltaMovement(Vec3.ZERO);
            }

            this.tryCheckInsideBlocks();
            this.updatePitch(this.yOld - this.getY());
         } else {
            double forwardx = (double)rider.zza;
            double strafingx = (double)rider.xxa;
            double verticalx = 0.0;
            float speedx = (float)this.getAttributeValue(Attributes.MOVEMENT_SPEED);
            if (this.isGoingUp() && !this.isGoingDown()) {
               verticalx = 0.5;
            } else if (this.isGoingDown() && !this.isGoingUp()) {
               verticalx = -0.5;
            }

            this.setSpeed(speedx);
            this.setZza((float)forwardx);
            super.travel(pTravelVector.add(strafingx, verticalx, forwardx));
         }
      } else {
         super.travel(pTravelVector);
      }
   }

   public void updatePitch(double verticalDelta) {
      if (this.isOverAir() && !this.isPassenger()) {
         if (!this.isHovering()) {
            this.incrementDragonPitch((float)verticalDelta * 10.0F);
         }

         this.setDragonPitch(Mth.clamp(this.getDragonPitch(), -60.0F, 40.0F));
         float plateau = 2.0F;
         float planeDist = (float)((Math.abs(this.getDeltaMovement().x) + Math.abs(this.getDeltaMovement().z)) * 6.0);
         if (this.getDragonPitch() > 2.0F) {
            this.decrementDragonPitch(planeDist * Math.abs(this.getDragonPitch()) / 90.0F);
         }

         if (this.getDragonPitch() < -2.0F) {
            this.incrementDragonPitch(planeDist * Math.abs(this.getDragonPitch()) / 90.0F);
         }

         if (this.getDragonPitch() > 2.0F) {
            this.decrementDragonPitch(1.0F);
         } else if (this.getDragonPitch() < -2.0F) {
            this.incrementDragonPitch(1.0F);
         }

         if (this.getControllingPassenger() == null && this.getDragonPitch() < -45.0F && planeDist < 3.0F && this.isFlying() && !this.isHovering()) {
            this.setHovering(true);
         }
      } else if (Mth.abs(this.getDragonPitch()) < 1.0F) {
         this.setDragonPitch(0.0F);
      } else {
         this.setDragonPitch(this.getDragonPitch() / 1.5F);
      }
   }

   public void updateRider() {
      Entity controllingPassenger = this.getControllingPassenger();
      if (controllingPassenger instanceof Player rider) {
         this.ticksStill = 0;
         this.hoverTicks = 0;
         this.flyTicks = 0;
         if (this.isGoingUp()) {
            if (!this.isFlying() && !this.isHovering()) {
               this.spacebarTicks += 2;
            }
         } else if (this.isDismounting() && (this.isFlying() || this.isHovering())) {
            this.setCommand(2);
         }

         if (this.spacebarTicks > 0) {
            this.spacebarTicks--;
         }

         if (this.spacebarTicks > 20
            && this.getOwner() != null
            && this.getPassengers().contains(this.getOwner())
            && !this.isFlying()
            && !this.isHovering()
            && !this.isInWater()) {
            this.setHovering(true);
            this.spacebarTicks = 0;
            this.glidingSpeedBonus = 0.0F;
         }

         if (this.isFlying() || this.isHovering()) {
            if (rider.zza > 0.0F) {
               this.setFlying(true);
               this.setHovering(false);
            } else {
               this.setFlying(false);
               this.setHovering(true);
            }

            if (!this.isOverAir() && this.isFlying() && rider.getXRot() > 10.0F && !this.isInWater()) {
               this.setHovering(false);
               this.setFlying(false);
            }

            if (!this.isOverAir() && this.isGoingDown() && !this.isInWater()) {
               this.setFlying(false);
               this.setHovering(false);
            }
         }

         if (this.isTackling()) {
            this.tacklingTicks++;
            if (this.tacklingTicks == 40) {
               this.tacklingTicks = 0;
            }

            if (!this.isFlying() && this.onGround()) {
               this.tacklingTicks = 0;
               this.setTackling(false);
            }

            List<Entity> victims = this.level()
               .getEntities(
                  this,
                  this.getBoundingBox().expandTowards(2.0, 2.0, 2.0),
                  potentialVictim -> potentialVictim != rider && potentialVictim instanceof LivingEntity
               );
            victims.forEach(victim -> this.logic.attackTarget(victim, rider, (float)(this.getDragonStage() * 3)));
         }

         if (this.isStriking() && this.getControllingPassenger() != null && this.getDragonStage() > 1) {
            this.setBreathingFire(true);
            this.riderShootFire(this.getControllingPassenger());
            this.fireStopTicks = 10;
         }

         if (this.isAggressive() && this.getControllingPassenger() != null && this.getControllingPassenger() instanceof Player) {
            LivingEntity target = DragonUtils.riderLookingAtEntity(
               this, this.getControllingPassenger(), (double)this.getDragonStage() + (this.getBoundingBox().maxX - this.getBoundingBox().minX)
            );
            if (this.getAnimation() != ANIMATION_BITE) {
               this.setAnimation(ANIMATION_BITE);
            }

            if (target != null && !DragonUtils.hasSameOwner(this, target)) {
               int damage = (int)this.getAttribute(Attributes.ATTACK_DAMAGE).getValue();
               boolean didDamage = this.logic.attackTarget(target, rider, (float)damage);
               if (didDamage && (Boolean)IafCommonConfig.INSTANCE.dragon.canHealFromBiting.getValue()) {
                  this.heal((float)damage * 0.1F);
               }
            }
         }

         if (this.getTarget() != null && !this.getPassengers().isEmpty() && this.getOwner() != null && this.getPassengers().contains(this.getOwner())) {
            this.setTarget(null);
         }

         if (this.getInBlockState().getFluidState().isSource() && this.isInWater() && !this.isGoingUp()) {
            this.setFlying(false);
            this.setHovering(false);
         }
      } else if (controllingPassenger instanceof DreadQueenEntity) {
         Player ridingPlayer = this.getRidingPlayer();
         if (ridingPlayer != null) {
            if (this.isGoingUp()) {
               if (!this.isFlying() && !this.isHovering()) {
                  this.spacebarTicks += 2;
               }
            } else if (this.isDismounting() && (this.isFlying() || this.isHovering())) {
               this.setDeltaMovement(this.getDeltaMovement().add(0.0, -0.04, 0.0));
               this.setFlying(false);
               this.setHovering(false);
            }
         }

         if (!this.isDismounting() && (this.isFlying() || this.isHovering())) {
            this.setDeltaMovement(this.getDeltaMovement().add(0.0, 0.01, 0.0));
         }

         if (this.isStriking() && this.getControllingPassenger() != null && this.getDragonStage() > 1) {
            this.setBreathingFire(true);
            this.riderShootFire(this.getControllingPassenger());
            this.fireStopTicks = 10;
         }

         if (this.isAggressive() && this.getControllingPassenger() != null && this.getControllingPassenger() instanceof Player) {
            LivingEntity targetx = DragonUtils.riderLookingAtEntity(
               this, this.getControllingPassenger(), (double)this.getDragonStage() + (this.getBoundingBox().maxX - this.getBoundingBox().minX)
            );
            if (this.getAnimation() != ANIMATION_BITE) {
               this.setAnimation(ANIMATION_BITE);
            }

            if (targetx != null && !DragonUtils.hasSameOwner(this, targetx)) {
               this.logic.attackTarget(targetx, ridingPlayer, (float)((int)this.getAttribute(Attributes.ATTACK_DAMAGE).getValue()));
            }
         }

         if (this.isFlying()) {
            if (!this.isHovering()
               && this.getControllingPassenger() != null
               && !this.onGround()
               && Math.max(Math.abs(this.getDeltaMovement().x()), Math.abs(this.getDeltaMovement().z())) < 0.1F) {
               this.setHovering(true);
               this.setFlying(false);
            }
         } else if (this.isHovering()
            && this.getControllingPassenger() != null
            && !this.onGround()
            && Math.max(Math.abs(this.getDeltaMovement().x()), Math.abs(this.getDeltaMovement().z())) > 0.1F) {
            this.setFlying(true);
            this.usingGroundAttack = false;
            this.setHovering(false);
         }

         if (this.spacebarTicks > 0) {
            this.spacebarTicks--;
         }

         if (this.spacebarTicks > 20 && this.getOwner() != null && this.getPassengers().contains(this.getOwner()) && !this.isFlying() && !this.isHovering()) {
            this.setHovering(true);
         }

         if (this.isVehicle() && !this.isOverAir() && this.isFlying() && !this.isHovering() && this.flyTicks > 40) {
            this.setFlying(false);
         }
      }
   }

   public void move(MoverType pType, Vec3 pPos) {
      if (this.isOrderedToSit() && !this.isVehicle()) {
         pPos = new Vec3(0.0, pPos.y(), 0.0);
      }

      if (this.isVehicle()) {
         if (this.isControlledByLocalInstance()) {
            if (this.horizontalCollision) {
               this.setDeltaMovement(this.getDeltaMovement().multiply(0.6F, 1.0, 0.6F));
            }

            super.move(pType, pPos);
         } else {
            super.move(pType, pPos);
         }

         this.setNoGravity(this.isHovering() || this.isFlying());
      } else {
         this.setNoGravity(false);
         super.move(pType, pPos);
      }
   }

   public void updateCheckPlayer() {
      double checkLength = this.getBoundingBox().getSize() * 3.0;
      Player player = this.level().getNearestPlayer(this, checkLength);
      if (this.isSleeping() && player != null && !this.isOwnedBy(player) && !player.isCreative()) {
         this.setInSittingPose(false);
         this.setOrderedToSit(false);
         this.setTarget(player);
      }
   }

   public boolean isDirectPathBetweenPoints(Vec3 vec1, Vec3 vec2) {
      BlockHitResult rayTrace = this.level()
         .clip(new ClipContext(vec1, new Vec3(vec2.x, vec2.y + (double)this.getBbHeight() * 0.5, vec2.z), Block.COLLIDER, Fluid.NONE, this));
      return rayTrace.getType() != Type.BLOCK;
   }

   public void die(DamageSource cause) {
      super.die(cause);
      this.setHunger(this.getHunger() + FoodUtils.getFoodPoints(this));
   }

   protected void removePassenger(Entity passenger) {
      super.removePassenger(passenger);
      if (passenger instanceof Player player) {
         this.onHearFlute(player);
      }
   }

   public void onHearFlute(Player player) {
      if (this.isTame() && this.isOwnedBy(player)) {
         if (this.isFlying() || this.isHovering()) {
            this.setFlying(false);
            this.setHovering(false);
         }

         this.navigation.stop();
      }
   }

   public abstract SoundEvent getRoarSound();

   public void roar() {
      if (!GorgonEntity.isStoneMob(this) && !this.isModelDead()) {
         if (this.random.nextBoolean()) {
            if (this.getAnimation() != ANIMATION_EPIC_ROAR) {
               this.setAnimation(ANIMATION_EPIC_ROAR);
               this.playSound(this.getRoarSound(), this.getSoundVolume() + 3.0F + (float)Math.max(0, this.getDragonStage() - 2), this.getVoicePitch() * 0.7F);
            }

            if (this.getDragonStage() > 3) {
               int size = (this.getDragonStage() - 3) * 30;

               for (Entity entity : this.level().getEntities(this, this.getBoundingBox().expandTowards((double)size, (double)size, (double)size))) {
                  boolean isStrongerDragon = entity instanceof DragonBaseEntity && ((DragonBaseEntity)entity).getDragonStage() >= this.getDragonStage();
                  if (entity instanceof LivingEntity) {
                     LivingEntity living = (LivingEntity)entity;
                     if (!isStrongerDragon) {
                        if (!this.isOwnedBy(living) && !this.isOwnersPet(living)) {
                           if (living.getItemBySlot(EquipmentSlot.HEAD).getItem() != IafItems.EARPLUGS.get()) {
                              living.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 50 * size));
                           }
                        } else {
                           living.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 50 * size));
                        }
                     }
                  }
               }
            }
         } else {
            if (this.getAnimation() != ANIMATION_ROAR) {
               this.setAnimation(ANIMATION_ROAR);
               this.playSound(this.getRoarSound(), this.getSoundVolume() + 2.0F + (float)Math.max(0, this.getDragonStage() - 3), this.getVoicePitch());
            }

            if (this.getDragonStage() > 3) {
               int size = (this.getDragonStage() - 3) * 30;

               for (Entity entityx : this.level().getEntities(this, this.getBoundingBox().expandTowards((double)size, (double)size, (double)size))) {
                  boolean isStrongerDragon = entityx instanceof DragonBaseEntity && ((DragonBaseEntity)entityx).getDragonStage() >= this.getDragonStage();
                  if (entityx instanceof LivingEntity) {
                     LivingEntity living = (LivingEntity)entityx;
                     if (!isStrongerDragon) {
                        if (!this.isOwnedBy(living) && !this.isOwnersPet(living)) {
                           living.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 30 * size));
                        } else {
                           living.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 30 * size));
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private boolean isOwnersPet(LivingEntity living) {
      return this.isTame()
         && this.getOwner() != null
         && living instanceof TamableAnimal
         && ((TamableAnimal)living).getOwner() != null
         && this.getOwner().is(((TamableAnimal)living).getOwner());
   }

   public boolean isDirectPathBetweenPoints(Entity entity, Vec3 vec1, Vec3 vec2) {
      HitResult movingobjectposition = this.level().clip(new ClipContext(vec1, vec2, Block.COLLIDER, Fluid.NONE, this));
      return movingobjectposition.getType() != Type.BLOCK;
   }

   public boolean shouldRenderEyes() {
      return !this.isSleeping() && !this.isModelDead() && !this.isBlinking() && !GorgonEntity.isStoneMob(this);
   }

   public boolean shouldAnimalsFear(Entity entity) {
      return DragonUtils.canTameDragonAttack(this, entity);
   }

   public boolean isChained() {
      return ChainData.get(this).getChainedTo().isEmpty();
   }

   protected void dropFromLootTable(DamageSource damageSourceIn, boolean attackedRecently) {
   }

   public HitResult rayTraceRider(Entity rider, double blockReachDistance, float partialTicks) {
      Vec3 Vector3d = rider.getEyePosition(partialTicks);
      Vec3 Vector3d1 = rider.getViewVector(partialTicks);
      Vec3 Vector3d2 = Vector3d.add(Vector3d1.x * blockReachDistance, Vector3d1.y * blockReachDistance, Vector3d1.z * blockReachDistance);
      return this.level().clip(new ClipContext(Vector3d, Vector3d2, Block.COLLIDER, Fluid.NONE, this));
   }

   protected float getRideHeightBase() {
      return 0.00223789F * Mth.square(this.getRenderSize()) + 0.23313718F * this.getRenderSize() - 1.7179043F;
   }

   protected float getRideHorizontalBase() {
      return 0.00336283F * Mth.square(this.getRenderSize()) + 0.19342425F * this.getRenderSize() - 0.026221339F;
   }

   public Vec3 getRiderPosition() {
      float extraXZ = 0.0F;
      float extraY = 0.0F;
      float pitchXZ = 0.0F;
      float pitchY = 0.0F;
      float dragonPitch = this.getDragonPitch();
      if (dragonPitch > 0.0F) {
         pitchXZ = Math.min(dragonPitch / 90.0F, 0.2F);
         pitchY = -(dragonPitch / 90.0F) * 0.6F;
      } else if (dragonPitch < 0.0F) {
         pitchXZ = Math.max(dragonPitch / 90.0F, -0.5F);
         pitchY = dragonPitch / 90.0F * 0.03F;
      }

      extraXZ += pitchXZ * this.getRenderSize();
      extraY += pitchY * this.getRenderSize();
      float linearFactor = Mth.map((float)Math.max(this.getAgeInDays() - 50, 0), 0.0F, 75.0F, 0.0F, 1.0F);
      LivingEntity rider = this.getControllingPassenger();
      if (rider != null && rider.getXRot() < 0.0F) {
         extraY += (float)Mth.map((double)rider.getXRot(), 60.0, -40.0, -0.1, 0.1);
      }

      if (!this.isHovering() && !this.isFlying()) {
         if (rider != null && rider.zza > 0.0F) {
            float MAX_RAISE_HEIGHT = 1.1F * linearFactor + this.getRideHeightBase() * 0.1F;
            this.riderWalkingExtraY = Math.min(MAX_RAISE_HEIGHT, this.riderWalkingExtraY + 0.1F);
         } else {
            this.riderWalkingExtraY = Math.max(0.0F, this.riderWalkingExtraY - 0.15F);
         }

         extraY += this.riderWalkingExtraY;
      } else {
         extraY += 1.1F * linearFactor;
         extraY += this.getRideHeightBase() * 0.6F;
      }

      float xzMod = this.getRideHorizontalBase() + extraXZ;
      float yMod = this.getRideHeightBase() + extraY;
      float headPosX = (float)(this.getX() + (double)(xzMod * Mth.cos((float)((double)(this.getYRot() + 90.0F) * Math.PI / 180.0))));
      float headPosY = (float)(this.getY() + (double)yMod);
      float headPosZ = (float)(this.getZ() + (double)(xzMod * Mth.sin((float)((double)(this.getYRot() + 90.0F) * Math.PI / 180.0))));
      return new Vec3((double)headPosX, (double)headPosY, (double)headPosZ);
   }

   public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
      return passenger.isInWall() ? this.position().add(0.0, 1.0, 0.0) : this.getRiderPosition().add(0.0, (double)passenger.getBbHeight(), 0.0);
   }

   public void kill() {
      this.remove(RemovalReason.KILLED);
      this.setDeathStage(this.getAgeInDays() / 5);
      this.setModelDead(false);
   }

   public boolean isAlliedTo(Entity entityIn) {
      if (this.isModelDead()) {
         return true;
      } else {
         if (this.isTame()) {
            LivingEntity livingentity = this.getOwner();
            if (entityIn == livingentity) {
               return true;
            }

            if (entityIn instanceof TamableAnimal entity) {
               return entity.isOwnedBy(livingentity);
            }

            if (livingentity != null) {
               return livingentity.isAlliedTo(entityIn);
            }
         }

         return super.isAlliedTo(entityIn);
      }
   }

   public Vec3 getHeadPosition() {
      float sitProg = this.sitProgress * 0.015F;
      float deadProg = this.modelDeadProgress * -0.02F;
      float hoverProg = this.hoverProgress * 0.03F;
      float flyProg = this.flyProgress * 0.01F;
      int tick;
      if (this.getAnimationTick() < 10) {
         tick = this.getAnimationTick();
      } else if (this.getAnimationTick() > 50) {
         tick = 60 - this.getAnimationTick();
      } else {
         tick = 10;
      }

      float epicRoarProg = this.getAnimation() == ANIMATION_EPIC_ROAR ? (float)tick * 0.1F : 0.0F;
      float sleepProg = this.sleepProgress * -0.025F;
      float pitchMulti = 0.0F;
      float pitchAdjustment = 0.0F;
      float pitchMinus = 0.0F;
      float dragonPitch = -this.getDragonPitch();
      if (this.isFlying() || this.isHovering()) {
         pitchMulti = Mth.sin((float)Math.toRadians((double)dragonPitch));
         pitchAdjustment = 1.2F;
         pitchMulti *= 2.1F * Math.abs(dragonPitch) / 90.0F;
         if (pitchMulti > 0.0F) {
            pitchMulti *= 1.5F - pitchMulti * 0.5F;
         }

         if (pitchMulti < 0.0F) {
            pitchMulti *= 1.3F - pitchMulti * 0.1F;
         }

         pitchMinus = 0.3F * Math.abs(dragonPitch / 90.0F);
         if (dragonPitch >= 0.0F) {
            pitchAdjustment = 0.6F * Math.abs(dragonPitch / 90.0F);
            pitchMinus = 0.95F * Math.abs(dragonPitch / 90.0F);
         }
      }

      float flightXz = 1.0F + flyProg + hoverProg;
      float xzMod = 1.7F * this.getRenderSize() * 0.3F * flightXz
         + this.getRenderSize() * (0.3F * Mth.sin((float)((double)(dragonPitch + 90.0F) * Math.PI / 180.0)) * pitchAdjustment - pitchMinus - hoverProg * 0.45F);
      float headPosX = (float)(this.getX() + (double)(xzMod * Mth.cos((float)((double)(this.getYRot() + 90.0F) * Math.PI / 180.0))));
      float headPosY = (float)(
         this.getY() + (double)((0.7F + sitProg + hoverProg + deadProg + epicRoarProg + sleepProg + flyProg + pitchMulti) * this.getRenderSize() * 0.3F)
      );
      float headPosZ = (float)(this.getZ() + (double)(xzMod * Mth.sin((float)((double)(this.getYRot() + 90.0F) * Math.PI / 180.0))));
      return new Vec3((double)headPosX, (double)headPosY, (double)headPosZ);
   }

   public final void breathAttack(double burnX, double burnY, double burnZ, boolean useCharge) {
      if (!((DragonFire)IafEvents.ON_DRAGON_FIRE_BLOCK.invoker()).onFireBlock(this, burnX, burnY, burnZ)) {
         if (useCharge) {
            this.performChargeAttack(burnX, burnY, burnZ);
         } else {
            this.performNormalBreathAttack(burnX, burnY, burnZ);
         }
      }
   }

   protected void performNormalBreathAttack(double burnX, double burnY, double burnZ) {
      this.getNavigation().stop();
      this.burnParticleX = burnX;
      this.burnParticleY = burnY;
      this.burnParticleZ = burnZ;
      Vec3 headPos = this.getHeadPosition();
      double d2 = burnX - headPos.x;
      double d3 = burnY - headPos.y;
      double d4 = burnZ - headPos.z;
      double distance = Math.max(2.5 * Math.sqrt(this.distanceToSqr(burnX, burnY, burnZ)), 0.0);
      double conqueredDistance = (double)this.burnProgress / 40.0 * distance;
      int increment = (int)Math.ceil(conqueredDistance / 100.0);
      int particleCount = this.getDragonStage() <= 3 ? 6 : 3;

      for (int i = 0; (double)i < conqueredDistance; i += increment) {
         double progressX = headPos.x + d2 * (double)i / distance;
         double progressY = headPos.y + d3 * (double)i / distance;
         double progressZ = headPos.z + d4 * (double)i / distance;
         if (this.canPositionBeSeen(progressX, progressY, progressZ)) {
            if (this.random.nextInt(particleCount) == 0) {
               Vec3 velocity = new Vec3(progressX, progressY, progressZ).subtract(headPos);
               if (this.level() instanceof ServerLevel serverWorld) {
                  serverWorld.sendParticles(this.createBreathParticle(), headPos.x, headPos.y, headPos.z, 0, velocity.x, velocity.y, velocity.z, 1.0);
               }
            }
         } else if (!this.level().isClientSide) {
            HitResult result = this.level()
               .clip(
                  new ClipContext(
                     new Vec3(this.getX(), this.getY() + (double)this.getEyeHeight(), this.getZ()),
                     new Vec3(progressX, progressY, progressZ),
                     Block.COLLIDER,
                     Fluid.NONE,
                     this
                  )
               );
            Vec3 vec3 = result.getLocation();
            BlockPos pos = BlockPos.containing(vec3);
            IafDragonDestructionManager.destroyAreaBreath(this.level(), pos, this);
         }
      }

      if ((double)this.burnProgress >= 40.0 && this.canPositionBeSeen(burnX, burnY, burnZ)) {
         double spawnX = burnX + (double)this.random.nextFloat() * 3.0 - 1.5;
         double spawnY = burnY + (double)this.random.nextFloat() * 3.0 - 1.5;
         double spawnZ = burnZ + (double)this.random.nextFloat() * 3.0 - 1.5;
         if (!this.level().isClientSide) {
            IafDragonDestructionManager.destroyAreaBreath(this.level(), BlockPos.containing(spawnX, spawnY, spawnZ), this);
         }
      }
   }

   protected void performChargeAttack(double burnX, double burnY, double burnZ) {
      if (this.getAnimation() != ANIMATION_FIRECHARGE) {
         this.setAnimation(ANIMATION_FIRECHARGE);
      } else if (this.getAnimationTick() == 20) {
         this.setYRot(this.yBodyRot);
         Vec3 headVec = this.getHeadPosition();
         double d2 = burnX - headVec.x;
         double d3 = burnY - headVec.y;
         double d4 = burnZ - headVec.z;
         float inaccuracy = 1.0F;
         d2 += this.random.nextGaussian() * 0.0075 * (double)inaccuracy;
         d3 += this.random.nextGaussian() * 0.0075 * (double)inaccuracy;
         d4 += this.random.nextGaussian() * 0.0075 * (double)inaccuracy;
         this.playSound((SoundEvent)IafSounds.FIREDRAGON_BREATH.get(), 4.0F, 1.0F);
         Entity charge = this.createCharge(d2, d3, d4);
         charge.setPos(headVec.x, headVec.y, headVec.z);
         if (!this.level().isClientSide) {
            this.level().addFreshEntity(charge);
         }

         this.randomizeAttacks();
      }
   }

   public abstract Entity createCharge(double var1, double var3, double var5);

   public abstract ParticleOptions createBreathParticle();

   public void randomizeAttacks() {
      this.airAttack = Air.values()[this.getRandom().nextInt(Air.values().length)];
      this.groundAttack = Ground.values()[this.getRandom().nextInt(Ground.values().length)];
   }

   public boolean shouldBlockExplode(Explosion explosionIn, BlockGetter worldIn, BlockPos pos, BlockState blockStateIn, float explosionPower) {
      return !(blockStateIn.getBlock() instanceof DragonProof) && DragonUtils.canDragonBreak(blockStateIn, this);
   }

   public void tryScorchTarget() {
      LivingEntity entity = this.getTarget();
      if (entity != null) {
         float distX = (float)(entity.getX() - this.getX());
         float distZ = (float)(entity.getZ() - this.getZ());
         if (this.isBreathingFire()) {
            if (this.isActuallyBreathingFire()) {
               this.setYRot(this.yBodyRot);
               if (this.tickCount % 5 == 0) {
                  this.playSound((SoundEvent)IafSounds.FIREDRAGON_BREATH.get(), 4.0F, 1.0F);
               }

               int breathTicks = Mth.clamp(this.fireBreathTicks, 0, 40);
               this.breathAttack(
                  this.getX() + (double)(distX * (float)breathTicks / 40.0F), entity.getY(), this.getZ() + (double)(distZ * (float)breathTicks / 40.0F), false
               );
            }
         } else {
            this.setBreathingFire(true);
         }
      }
   }

   public void setTarget(LivingEntity LivingEntityIn) {
      super.setTarget(LivingEntityIn);
      this.flightManager.onSetAttackTarget(LivingEntityIn);
   }

   public boolean wantsToAttack(LivingEntity target, LivingEntity owner) {
      if (this.isTame() && target instanceof TamableAnimal tamableTarget) {
         UUID targetOwner = tamableTarget.getOwnerUUID();
         if (targetOwner != null && targetOwner.equals(this.getOwnerUUID())) {
            return false;
         }
      }

      return super.wantsToAttack(target, owner);
   }

   public boolean canAttack(LivingEntity target) {
      return super.canAttack(target) && DragonUtils.isAlive(target);
   }

   public boolean isPart(Entity entityHit) {
      return this.headPart != null && this.headPart.is(entityHit)
         || this.neckPart != null && this.neckPart.is(entityHit)
         || this.leftWingLowerPart != null && this.leftWingLowerPart.is(entityHit)
         || this.rightWingLowerPart != null && this.rightWingLowerPart.is(entityHit)
         || this.leftWingUpperPart != null && this.leftWingUpperPart.is(entityHit)
         || this.rightWingUpperPart != null && this.rightWingUpperPart.is(entityHit)
         || this.tail1Part != null && this.tail1Part.is(entityHit)
         || this.tail2Part != null && this.tail2Part.is(entityHit)
         || this.tail3Part != null && this.tail3Part.is(entityHit)
         || this.tail4Part != null && this.tail4Part.is(entityHit);
   }

   public double getFlightSpeedModifier() {
      return (Double)IafCommonConfig.INSTANCE.dragon.dragonFlightSpeedMod.getValue();
   }

   public boolean isAllowedToTriggerFlight() {
      return (this.hasFlightClearance() && this.onGround() || this.isInWater())
         && !this.isOrderedToSit()
         && this.getPassengers().isEmpty()
         && !this.isBaby()
         && !this.isSleeping()
         && this.canMove();
   }

   public BlockPos getEscortPosition() {
      return this.getOwner() != null ? new BlockPos(this.getOwner().blockPosition()) : this.blockPosition();
   }

   public boolean shouldTPtoOwner() {
      return this.getOwner() != null && this.distanceTo(this.getOwner()) > 10.0F;
   }

   public boolean isSkeletal() {
      return this.getDeathStage() >= this.getAgeInDays() / 5 / 2;
   }

   public boolean save(CompoundTag compound) {
      return this.saveAsPassenger(compound);
   }

   public void playSound(SoundEvent soundIn, float volume, float pitch) {
      if (soundIn != SoundEvents.GENERIC_EAT
         && soundIn != this.getAmbientSound()
         && soundIn != this.getHurtSound(this.level().damageSources().generic())
         && soundIn != this.getDeathSound()
         && soundIn != this.getRoarSound()) {
         super.playSound(soundIn, volume, pitch);
      } else if (!this.isSilent() && this.headPart != null) {
         this.level().playSound(null, this.headPart.getX(), this.headPart.getY(), this.headPart.getZ(), soundIn, this.getSoundSource(), volume, pitch);
      }
   }

   public SoundSource getSoundSource() {
      return SoundSource.HOSTILE;
   }

   public boolean hasFlightClearance() {
      BlockPos topOfBB = BlockPos.containing((double)this.getBlockX(), this.getBoundingBox().maxY, (double)this.getBlockZ());

      for (int i = 1; i < 4; i++) {
         if (!this.level().isEmptyBlock(topOfBB.above(i))) {
            return false;
         }
      }

      return true;
   }

   public ItemStack getItemBySlot(EquipmentSlot slotIn) {
      return switch (slotIn) {
         case OFFHAND -> this.dragonInventory.getItem(0);
         case HEAD -> this.dragonInventory.getItem(1);
         case CHEST -> this.dragonInventory.getItem(2);
         case LEGS -> this.dragonInventory.getItem(3);
         case FEET -> this.dragonInventory.getItem(4);
         default -> super.getItemBySlot(slotIn);
      };
   }

   public void setItemSlot(EquipmentSlot slotIn, ItemStack stack) {
      switch (slotIn) {
         case OFFHAND:
            this.dragonInventory.setItem(0, stack);
            break;
         case HEAD:
            this.dragonInventory.setItem(1, stack);
            break;
         case CHEST:
            this.dragonInventory.setItem(2, stack);
            break;
         case LEGS:
            this.dragonInventory.setItem(3, stack);
            break;
         case FEET:
            this.dragonInventory.setItem(4, stack);
            break;
         default:
            super.getItemBySlot(slotIn);
            return;
      }

      this.dragonInventory.setChanged();
   }

   public SoundEvent getBabyFireSound() {
      return SoundEvents.FIRE_EXTINGUISH;
   }

   public boolean isPlayingAttackAnimation() {
      return this.getAnimation() == ANIMATION_BITE
         || this.getAnimation() == ANIMATION_SHAKEPREY
         || this.getAnimation() == ANIMATION_WINGBLAST
         || this.getAnimation() == ANIMATION_TAILWHACK;
   }

   protected IafDragonLogic createDragonLogic() {
      return new IafDragonLogic(this);
   }

   public int getFlightChancePerTick() {
      return 1500;
   }

   public void onClientRemoval() {
      if ((Boolean)IafCommonConfig.INSTANCE.dragon.chunkLoadSummonCrystal.getValue() && this.isBoundToCrystal()) {
         DragonPosWorldData data = DragonPosWorldData.get(this.level());
         if (data != null) {
            data.addDragon(this.getUUID(), this.blockPosition());
         }
      }

      super.onClientRemoval();
   }

   public int maxSearchNodes() {
      return (int)this.getAttribute(Attributes.FOLLOW_RANGE).getValue();
   }

   public boolean isSmallerThanBlock() {
      return false;
   }

   public float getXZNavSize() {
      return Math.max(1.4F, this.getBbWidth() / 2.0F);
   }

   public int getYNavSize() {
      return Mth.ceil(this.getBbHeight());
   }

   public void containerChanged(Container invBasic) {
      if (!this.level().isClientSide) {
         this.updateAttributes();
      }
   }

   public boolean canSprint() {
      return true;
   }

   public Vec3 handleRelativeFrictionAndCalculateMovement(Vec3 pDeltaMovement, float pFriction) {
      return this.moveControl instanceof PlayerFlightMoveHelper ? pDeltaMovement : super.handleRelativeFrictionAndCalculateMovement(pDeltaMovement, pFriction);
   }

   public boolean isBlockExplicitlyPassable(BlockState state, BlockPos pos, BlockPos entityPos) {
      return false;
   }

   public boolean isBlockExplicitlyNotPassable(BlockState state, BlockPos pos, BlockPos entityPos) {
      return false;
   }
}
