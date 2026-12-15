package dev.obscuria.aquamirae.common.entity;

import dev.obscuria.aquamirae.Aquamirae;
import dev.obscuria.aquamirae.common.entity.animation.AnimController;
import dev.obscuria.aquamirae.common.entity.animation.AnimState;
import dev.obscuria.aquamirae.common.entity.animation.IAnimatable;
import dev.obscuria.aquamirae.config.CommonConfig;
import dev.obscuria.aquamirae.config.ConfiguredAttribute;
import dev.obscuria.aquamirae.registry.AquamiraeSounds;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.network.syncher.SynchedEntityData.Builder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LeapAtTargetGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.AbstractIllager;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

public class Maw extends Monster implements IAnimatable {
   protected static final EntityDataAccessor<ItemStack> DATA_ID_MOUTH_ITEM = SynchedEntityData.defineId(Maw.class, EntityDataSerializers.ITEM_STACK);
   protected static final ResourceKey<LootTable> TABLE_MOUTH_ITEM = ResourceKey.create(Registries.LOOT_TABLE, Aquamirae.id("entities/maw_random_item"));
   protected static final String TAG_MOUTH_ITEM = "MouthItem";
   protected static final double MOUTH_ITEM_CHANCE = 0.1;
   public final AnimState attackState = new AnimState("attack", 20);
   public final AnimState deathState = new AnimState("death", 40);
   public final AnimController controller = new AnimController(this, new AnimState[]{this.attackState, this.deathState});

   public Maw(EntityType<? extends Maw> type, Level level) {
      super(type, level);
      this.xpReward = 10;
   }

   public void setMouthItem(ItemStack stack) {
      this.entityData.set(DATA_ID_MOUTH_ITEM, stack);
   }

   public ItemStack getMouthItem() {
      return (ItemStack)this.entityData.get(DATA_ID_MOUTH_ITEM);
   }

   public AnimController getAnimationController() {
      return this.controller;
   }

   public void tick() {
      super.tick();
      this.controller.tick();
   }

   public boolean doHurtTarget(Entity entity) {
      this.attackState.play(this);
      return super.doHurtTarget(entity);
   }

   @Nullable
   public SpawnGroupData finalizeSpawn(
      ServerLevelAccessor level, DifficultyInstance difficulty, MobSpawnType spawnType, @Nullable SpawnGroupData spawnGroupData
   ) {
      this.generateMouthItem(level);
      ConfiguredAttribute.applyAttributes(this, CommonConfig.MAW_ATTRIBUTES);
      return super.finalizeSpawn(level, difficulty, spawnType, spawnGroupData);
   }

   public void addAdditionalSaveData(CompoundTag compound) {
      super.addAdditionalSaveData(compound);
      compound.put("MouthItem", this.getMouthItem().saveOptional(this.level().registryAccess()));
   }

   public void readAdditionalSaveData(CompoundTag compound) {
      super.readAdditionalSaveData(compound);
      if (compound.contains("MouthItem", 10)) {
         this.setMouthItem(ItemStack.parseOptional(this.level().registryAccess(), compound.getCompound("MouthItem")));
      }
   }

   protected void registerGoals() {
      this.goalSelector.addGoal(1, new FloatGoal(this));
      this.goalSelector.addGoal(2, new LeapAtTargetGoal(this, 0.4F));
      this.goalSelector.addGoal(3, new MeleeAttackGoal(this, 1.4, false));
      this.goalSelector.addGoal(4, new WaterAvoidingRandomStrollGoal(this, 0.8));
      this.targetSelector.addGoal(1, new HurtByTargetGoal(this, new Class[0]).setAlertOthers(new Class[0]));
      this.targetSelector.addGoal(2, new NearestAttackableTargetGoal(this, Player.class, false, false));
      this.targetSelector.addGoal(3, new NearestAttackableTargetGoal(this, AbstractIllager.class, false, false));
      this.targetSelector.addGoal(3, new NearestAttackableTargetGoal(this, AbstractVillager.class, false, false));
   }

   protected void defineSynchedData(Builder builder) {
      super.defineSynchedData(builder);
      builder.define(DATA_ID_MOUTH_ITEM, ItemStack.EMPTY);
   }

   protected void tickDeath() {
      this.controller.tickDeath(this.deathState);
   }

   protected void dropEquipment() {
      super.dropEquipment();
      ItemStack mouthItem = this.getMouthItem();
      if (!mouthItem.isEmpty()) {
         this.spawnAtLocation(mouthItem);
         this.setMouthItem(ItemStack.EMPTY);
      }
   }

   protected void playStepSound(BlockPos pos, BlockState state) {
      this.playSound(SoundEvents.GUARDIAN_FLOP, 0.2F, 0.75F);
   }

   protected SoundEvent getAmbientSound() {
      return AquamiraeSounds.ENTITY_GENERIC_DEEP_AMBIENT;
   }

   protected SoundEvent getHurtSound(DamageSource source) {
      return AquamiraeSounds.ENTITY_GENERIC_DEEP_HURT;
   }

   protected SoundEvent getDeathSound() {
      return AquamiraeSounds.ENTITY_GENERIC_DEEP_DEATH;
   }

   protected void generateMouthItem(ServerLevelAccessor accessor) {
      if (accessor instanceof ServerLevel level) {
         if (!(this.random.nextDouble() > 0.1)) {
            LootParams lootContext = new net.minecraft.world.level.storage.loot.LootParams.Builder(level)
               .withParameter(LootContextParams.THIS_ENTITY, this)
               .withParameter(LootContextParams.ORIGIN, this.position())
               .create(LootContextParamSets.GIFT);
            LootTable lootTable = level.getServer().reloadableRegistries().getLootTable(TABLE_MOUTH_ITEM);
            ObjectArrayList<ItemStack> items = lootTable.getRandomItems(lootContext);
            if (!items.isEmpty()) {
               this.setMouthItem((ItemStack)items.getFirst());
            }
         }
      }
   }

   public static boolean checkSpawnRules(EntityType<Maw> type, ServerLevelAccessor levelAccessor, MobSpawnType spawnType, BlockPos pos, RandomSource random) {
      return checkAnyLightMonsterSpawnRules(type, levelAccessor, spawnType, pos, random)
         && pos.getY() > levelAccessor.getSeaLevel() - 4
         && pos.getY() < levelAccessor.getSeaLevel() + 4
         && levelAccessor.getBrightness(LightLayer.BLOCK, pos) <= 4;
   }
}
