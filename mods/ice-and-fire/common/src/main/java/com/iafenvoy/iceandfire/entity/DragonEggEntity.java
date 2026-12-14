package com.iafenvoy.iceandfire.entity;

import com.google.common.collect.ImmutableList;
import com.iafenvoy.iceandfire.IceAndFire;
import com.iafenvoy.iceandfire.config.IafCommonConfig;
import com.iafenvoy.iceandfire.data.DragonColor;
import com.iafenvoy.iceandfire.data.DragonType;
import com.iafenvoy.iceandfire.entity.util.BlacklistedFromStatues;
import com.iafenvoy.iceandfire.entity.util.IDeadMob;
import com.iafenvoy.iceandfire.entity.ai.HiroNestLifecycle;
import com.iafenvoy.iceandfire.item.DragonEggItem;
import com.iafenvoy.iceandfire.item.block.entity.EggInIceBlockEntity;
import com.iafenvoy.iceandfire.registry.IafBlocks;
import com.iafenvoy.iceandfire.registry.IafDragonColors;
import com.iafenvoy.iceandfire.registry.IafDragonTypes;
import com.iafenvoy.iceandfire.registry.IafSounds;
import com.iafenvoy.uranus.object.BlockUtil;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.*;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.server.ServerConfigHandler;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.World;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public class DragonEggEntity extends LivingEntity implements BlacklistedFromStatues, IDeadMob {
    protected static final TrackedData<Optional<UUID>> OWNER_UNIQUE_ID = DataTracker.registerData(DragonEggEntity.class, TrackedDataHandlerRegistry.OPTIONAL_UUID);
    private static final Map<DragonType, EggTicker> TICKERS = new LinkedHashMap<>();
    private static final TrackedData<String> DRAGON_TYPE = DataTracker.registerData(DragonEggEntity.class, TrackedDataHandlerRegistry.STRING);
    private static final TrackedData<Integer> DRAGON_AGE = DataTracker.registerData(DragonEggEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Boolean> LOCATION_VALID = DataTracker.registerData(DragonEggEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private BlockPos wildNestPos;
    private UUID wildMother;
    private UUID wildFather;

    public DragonEggEntity(EntityType<DragonEggEntity> type, World worldIn) {
        super(type, worldIn);
    }

    public static DefaultAttributeContainer.Builder bakeAttributes() {
        return MobEntity.createMobAttributes()
                //HEALTH
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 10.0D)
                //SPEED
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0D);
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound tag) {
        super.writeCustomDataToNbt(tag);
        tag.putString("Color", this.getEggType().getName());
        tag.putInt("DragonAge", this.getDragonAge());
        if (this.wildNestPos != null) tag.putLong("HiroWildNest", this.wildNestPos.asLong());
        if (this.wildMother != null) tag.putUuid("HiroWildMother", this.wildMother);
        if (this.wildFather != null) tag.putUuid("HiroWildFather", this.wildFather);
        try {
            if (this.getOwnerId() == null) tag.putString("OwnerUUID", "");
            else tag.putString("OwnerUUID", this.getOwnerId().toString());
        } catch (Exception e) {
            IceAndFire.LOGGER.error("An error occurred while trying to read the NBT data of a dragon egg", e);
        }
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound tag) {
        super.readCustomDataFromNbt(tag);
        this.setEggType(DragonColor.getById(tag.getString("Color")));
        this.setDragonAge(tag.getInt("DragonAge"));
        this.wildNestPos = tag.contains("HiroWildNest") ? BlockPos.fromLong(tag.getLong("HiroWildNest")) : null;
        this.wildMother = tag.containsUuid("HiroWildMother") ? tag.getUuid("HiroWildMother") : null;
        this.wildFather = tag.containsUuid("HiroWildFather") ? tag.getUuid("HiroWildFather") : null;
        String s;

        if (tag.contains("OwnerUUID", 8)) s = tag.getString("OwnerUUID");
        else {
            String s1 = tag.getString("Owner");
            UUID converedUUID = ServerConfigHandler.getPlayerUuidByName(this.getServer(), s1);
            s = converedUUID == null ? s1 : converedUUID.toString();
        }
        if (!s.isEmpty()) this.setOwnerId(UUID.fromString(s));
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(DRAGON_TYPE, IafDragonColors.RED.getName());
        builder.add(DRAGON_AGE, 0);
        builder.add(OWNER_UNIQUE_ID, Optional.empty());
        builder.add(LOCATION_VALID, false);
    }

    @Override
    public boolean isInvulnerableTo(DamageSource i) {
        return i.getAttacker() != null && super.isInvulnerableTo(i);
    }

    public DragonColor getEggType() {
        return DragonColor.getById(this.getDataTracker().get(DRAGON_TYPE));
    }

    public void setEggType(DragonColor color) {
        this.getDataTracker().set(DRAGON_TYPE, color.getName());
    }

    public int getDragonAge() {
        return this.getDataTracker().get(DRAGON_AGE);
    }

    public void setDragonAge(int i) {
        this.getDataTracker().set(DRAGON_AGE, i);
    }

    public UUID getOwnerId() {
        return this.dataTracker.get(OWNER_UNIQUE_ID).orElse(null);
    }

    public void setOwnerId(UUID uuid) {
        this.dataTracker.set(OWNER_UNIQUE_ID, Optional.ofNullable(uuid));
    }

    public boolean isLocationValid() {
        return this.dataTracker.get(LOCATION_VALID);
    }

    public void setLocationValid(boolean valid) {
        this.dataTracker.set(LOCATION_VALID, valid);
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.getWorld().isClient && !this.isRemoved()) {
            this.setAir(200);
            this.updateEggCondition();
        }
    }

    public void updateEggCondition() {
        DragonType dragonType = this.getEggType().getType();
        EggTicker ticker = TICKERS.get(dragonType);
        boolean hatched = this.getDragonAge() > IafCommonConfig.INSTANCE.dragon.eggBornTime.getValue();
        if (this.isWildNestEgg()) {
            // A clutch is incubated by its nest; fire/ice/weather rules remain for player-placed eggs.
            boolean sheltered = this.getBlockPos().isWithinDistance(this.wildNestPos, 4)
                    && this.getWorld().getBlockState(this.wildNestPos).isOf(IafBlocks.NEST.get());
            this.setLocationValid(sheltered);
            if (sheltered) this.setDragonAge(this.getDragonAge() + 1);
        } else if (ticker != null) this.setLocationValid(ticker.tick(this, this.getWorld(), this.getBlockPos(), hatched));

        if (hatched && !this.isRemoved()) {
            DragonBaseEntity dragon = dragonType.createEntity(this.getWorld());
            if (dragon == null) return;
            dragon.setVariant(this.getEggType().getName());
            dragon.setGender(this.getRandom().nextBoolean());
            dragon.setPosition(this.getBlockPos().getX() + 0.5, this.getBlockPos().getY() + 1, this.getBlockPos().getZ() + 0.5);
            dragon.setHunger(50);
            if (this.hasCustomName()) dragon.setCustomName(this.getCustomName());
            if (this.getOwnerId() != null) {
                dragon.setTamed(true, true);
                dragon.setOwnerUuid(this.getOwnerId());
            }
            if (!this.getWorld().spawnEntity(dragon)) return;
            HiroNestLifecycle.onHatched(this, dragon);
            this.getWorld().playSound(this.getX(), this.getY() + this.getStandingEyeHeight(), this.getZ(), IafSounds.EGG_HATCH.get(), this.getSoundCategory(), 2.5F, 1.0F, false);
            this.discard();
        }
    }

    @Override
    public SoundEvent getHurtSound(DamageSource damageSourceIn) {
        return null;
    }

    @Override
    public Iterable<ItemStack> getArmorItems() {
        return ImmutableList.of();
    }

    @Override
    public ItemStack getEquippedStack(EquipmentSlot slotIn) {
        return ItemStack.EMPTY;
    }

    @Override
    public void equipStack(EquipmentSlot slotIn, ItemStack stack) {

    }

    @Override
    public boolean damage(DamageSource var1, float var2) {
        if (var1.isIn(DamageTypeTags.IS_FIRE) && this.getEggType().getType() == IafDragonTypes.FIRE)
            return false;
        if (!this.getWorld().isClient && !var1.isIn(DamageTypeTags.BYPASSES_INVULNERABILITY) && !this.isRemoved()) {
            this.notifyNearbyNestDragons(var1.getAttacker());
            this.dropStack(this.getItem());
        }
        this.remove(RemovalReason.KILLED);
        return true;
    }

    private void notifyNearbyNestDragons(Entity thief) {
        if (this.isWildNestEgg()) {
            HiroNestLifecycle.onEggTaken(this, thief, false);
            return;
        }
        for (DragonBaseEntity dragon : this.getWorld().getNonSpectatingEntities(DragonBaseEntity.class, new Box(this.getBlockPos()).expand(130.0D, 90.0D, 130.0D))) {
            if (!dragon.isAlive() || !dragon.hasImmersiveNest()) continue;
            if (dragon.dragonType != this.getEggType().getType()) continue;
            if (dragon.isInsideImmersiveNestZone(this, 34.0D)) {
                dragon.markImmersiveEggStolen(thief);
            }
        }
    }

    @Override
    public ActionResult interact(PlayerEntity player, Hand hand) {
        // Hiro ImmersiveAI: stealth egg pickup. Shift + right click collects the egg as an item.
        // Nearby wild parents are notified, so stealing from a sleeping female is possible but dangerous.
        if (!player.isSneaking()) return super.interact(player, hand);

        if (!this.getWorld().isClient) {
            ItemStack eggStack = this.getItem();
            if (!eggStack.isEmpty()) {
                player.getInventory().insertStack(eggStack);
                if (!eggStack.isEmpty()) player.dropItem(eggStack, false);
            }
            this.notifyNearbyImmersiveParents(player);
            this.discard();
        }
        return ActionResult.SUCCESS;
    }

    private void notifyNearbyImmersiveParents(PlayerEntity player) {
        if (this.isWildNestEgg()) {
            HiroNestLifecycle.onEggTaken(this, player, true);
            return;
        }
        DragonType eggDragonType = this.getEggType().getType();
        for (DragonBaseEntity dragon : this.getWorld().getNonSpectatingEntities(DragonBaseEntity.class, this.getBoundingBox().expand(140.0D, 90.0D, 140.0D))) {
            if (dragon.isAlive() && !dragon.isTamed() && !dragon.isBaby() && dragon.dragonType == eggDragonType
                    && dragon.isInsideImmersiveNestZone(this, 12)) {
                dragon.markImmersiveEggStolen(player);
            }
        }
    }

    private ItemStack getItem() {
        ItemStack stack = new ItemStack(DragonEggItem.EGGS.getOrDefault(this.getEggType(), Items.AIR));
        HiroNestLifecycle.tagEggItem(this, stack);
        return stack;
    }

    public void setWildNest(BlockPos nest, UUID mother, UUID father) {
        this.wildNestPos = nest.toImmutable();
        this.wildMother = mother;
        this.wildFather = father;
    }

    public boolean isWildNestEgg() { return this.wildNestPos != null && this.getOwnerId() == null; }
    public BlockPos getWildNestPos() { return this.wildNestPos; }
    public UUID getWildMother() { return this.wildMother; }
    public UUID getWildFather() { return this.wildFather; }
    public UUID[] getWildParents() { return new UUID[]{this.wildMother, this.wildFather}; }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public Arm getMainArm() {
        return Arm.RIGHT;
    }

    @Override
    protected void pushAway(Entity entity) {
    }

    @Override
    public boolean canBeTurnedToStone() {
        return false;
    }

    public void onPlayerPlace(PlayerEntity player) {
        this.setOwnerId(player.getUuid());
    }

    @Override
    public boolean isMobDead() {
        return true;
    }

    public static void register(DragonType type, EggTicker ticker) {
        TICKERS.put(type, ticker);
    }

    static {
        register(IafDragonTypes.FIRE, (entity, world, pos, hatched) -> {
            boolean valid = BlockUtil.isBurning(world.getBlockState(pos));
            if (valid) entity.setDragonAge(entity.getDragonAge() + 1);
            if (hatched)
                world.playSound(entity.getX(), entity.getY() + entity.getStandingEyeHeight(), entity.getZ(), SoundEvents.BLOCK_FIRE_EXTINGUISH, entity.getSoundCategory(), 2.5F, 1.0F, false);
            return valid;
        });
        register(IafDragonTypes.ICE, (entity, world, pos, hatched) -> {
            BlockState state = world.getBlockState(pos);
            if (state.isOf(Blocks.WATER) && entity.getRandom().nextInt(500) == 0) {
                world.setBlockState(pos, IafBlocks.EGG_IN_ICE.get().getDefaultState());
                world.playSound(entity.getX(), entity.getY() + entity.getStandingEyeHeight(), entity.getZ(), SoundEvents.BLOCK_GLASS_BREAK, entity.getSoundCategory(), 2.5F, 1.0F, false);
                if (world.getBlockEntity(pos) instanceof EggInIceBlockEntity eggInIce) {
                    eggInIce.type = entity.getEggType();
                    eggInIce.ownerUUID = entity.getOwnerId();
                }
                entity.remove(RemovalReason.DISCARDED);
            }
            return false;
        });
        register(IafDragonTypes.LIGHTNING, (entity, world, pos, hatched) -> {
            boolean isRainingAt = world.hasRain(pos) || world.hasRain(BlockPos.ofFloored(entity.getX(), entity.getY() + entity.getHeight(), entity.getZ()));
            boolean valid = world.isSkyVisible(pos.up()) && isRainingAt;
            if (valid) entity.setDragonAge(entity.getDragonAge() + 1);
            if (hatched) {
                LightningEntity bolt = EntityType.LIGHTNING_BOLT.create(world);
                assert bolt != null;
                bolt.setPosition(entity.getX(), entity.getY(), entity.getZ());
                bolt.setCosmetic(true);
                if (!world.isClient) world.spawnEntity(bolt);
                world.playSound(entity.getX(), entity.getY() + entity.getStandingEyeHeight(), entity.getZ(), SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, entity.getSoundCategory(), 2.5F, 1.0F, false);
            }
            return valid;
        });
    }

    @FunctionalInterface
    public interface EggTicker {
        boolean tick(DragonEggEntity entity, World world, BlockPos pos, boolean hatched);
    }
}
