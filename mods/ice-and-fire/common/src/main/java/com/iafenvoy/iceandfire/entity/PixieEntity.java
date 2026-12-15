package com.iafenvoy.iceandfire.entity;

import com.google.common.base.Predicate;
import com.iafenvoy.iceandfire.entity.ai.*;
import com.iafenvoy.iceandfire.entity.ai.HiroMineralResonance;
import com.iafenvoy.iceandfire.item.block.entity.PixieHouseBlockEntity;
import com.iafenvoy.iceandfire.network.payload.UpdatePixieHouseS2CPayload;
import com.iafenvoy.iceandfire.registry.IafBlocks;
import com.iafenvoy.iceandfire.registry.IafEntities;
import com.iafenvoy.iceandfire.registry.IafItems;
import com.iafenvoy.iceandfire.registry.IafParticles;
import com.iafenvoy.iceandfire.registry.IafSounds;
import com.iafenvoy.iceandfire.registry.tag.IafItemTags;
import com.iafenvoy.uranus.ServerHelper;
import net.minecraft.block.Block;
import net.minecraft.block.CaveVines;
import net.minecraft.block.SweetBerryBushBlock;
import net.minecraft.block.PillarBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.*;
import net.minecraft.entity.ai.control.MoveControl;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.ai.goal.LookAtEntityGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

@SuppressWarnings("ALL")
public class PixieEntity extends TameableEntity {
    public static final TagKey<Item> COMMON_FRUITS = TagKey.of(RegistryKeys.ITEM, Identifier.of("c", "fruits"));
    public static final int COMMAND_FOLLOW = 0;
    public static final int COMMAND_SIT = 1;
    public static final int COMMAND_HOME = 2;
    public static final int MIN_AFFINITY_FOR_TAMING = 15;
    public static final int MIN_FAMILIARITY_FOR_TAMING = 5;
    public static final int MAX_FEAR_FOR_TAMING = 35;
    public static final int MIN_AFFINITY_FOR_COMMANDS = 60;
    public static final int MIN_AFFINITY_FOR_BERRY_HELP = 80;
    public static final int MIN_AFFINITY_FOR_MINOR_SUPPORT = 45;
    public static final int MIN_AFFINITY_FOR_COMBAT_SUPPORT = 65;
    public static final int SOCIAL_NONE = 0;
    public static final int SOCIAL_TAG_CHASER = 1;
    public static final int SOCIAL_TAG_RUNNER = 2;
    public static final int SOCIAL_CIRCLE = 3;
    public static final int SOCIAL_HIDE = 4;
    public static final int SOCIAL_SEEK = 5;
    public static final int SOCIAL_LOG_REST = 6;
    public static final int SOCIAL_POND_REFLECT = 7;
    public static final int SOCIAL_ADMIRE_FLOWER = 8;
    public static final int SOCIAL_DANCE = 9;
    public static final int SOCIAL_PLAYER_ORBIT = 10;
    public static final int QUEST_NONE = 0;
    public static final int QUEST_FIRE_DRAGON = 1;
    public static final int QUEST_ICE_DRAGON = 2;
    public static final int QUEST_LIGHTNING_DRAGON = 3;

    public static final float[][] PARTICLE_RGB = new float[][]{new float[]{1F, 0.752F, 0.792F}, new float[]{0.831F, 0.662F, 1F}, new float[]{0.513F, 0.843F, 1F}, new float[]{0.654F, 0.909F, 0.615F}, new float[]{0.996F, 0.788F, 0.407F}};
    public static final int STEAL_COOLDOWN = 3000;
    private static final TrackedData<Integer> COLOR = DataTracker.registerData(PixieEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> COMMAND = DataTracker.registerData(PixieEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> AFFINITY = DataTracker.registerData(PixieEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> FAMILIARITY = DataTracker.registerData(PixieEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> FEAR = DataTracker.registerData(PixieEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> RESPECT = DataTracker.registerData(PixieEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> SOCIAL_STATE = DataTracker.registerData(PixieEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> DRAGON_QUEST_TYPE = DataTracker.registerData(PixieEntity.class, TrackedDataHandlerRegistry.INTEGER);
    // Hiro hotfix: custom pseudo-shoulder state. Do NOT use vanilla passenger riding for
    // the pixie shoulder, because PlayerEntity constantly repositions passengers at the
    // default riding point while PixieEntity also tries to move to the shoulder. The two
    // systems fight every tick and cause the visible head/shoulder flicker.
    // -1 = not on shoulder, 0 = left shoulder, 1 = right shoulder.
    private static final TrackedData<Integer> SHOULDER_SLOT = DataTracker.registerData(PixieEntity.class, TrackedDataHandlerRegistry.INTEGER);
    public final RegistryEntry<StatusEffect>[] positivePotions = new RegistryEntry[]{StatusEffects.STRENGTH, StatusEffects.JUMP_BOOST, StatusEffects.SPEED, StatusEffects.LUCK, StatusEffects.HASTE};
    public final RegistryEntry<StatusEffect>[] negativePotions = new RegistryEntry[]{StatusEffects.WEAKNESS, StatusEffects.NAUSEA, StatusEffects.SLOWNESS, StatusEffects.UNLUCK, StatusEffects.MINING_FATIGUE};
    public boolean slowSpeed = false;
    public int ticksUntilHouseAI;
    public int ticksHeldItemFor;
    public int stealCooldown = 0;
    private BlockPos housePos;
    private boolean isSitting;
    @Nullable
    private UUID bondPlayerUUID;
    @Nullable
    private UUID dragonQuestPlayerUUID;
    @Nullable
    private BlockPos homeHousePos;
    private int fruitGiftCooldown = 0;
    private int peacefulTicksNearBondedPlayer = 0;
    private int socialTicks = 0;
    private int socialCooldown = 120;
    private int socialLookTicks = 0;
    private boolean forcedSocial = false;
    private float socialAngle = 0;
    @Nullable
    private UUID socialPartnerUUID;
    @Nullable
    private UUID socialPlayerUUID;
    @Nullable
    private BlockPos socialTargetPos;
    @Nullable
    private BlockPos socialCenterPos;
    private int dragonQuestSupportCooldown = 0;
    private int shoulderCrouchTicks = 0;
    private int combatSupportCooldown = 0;
    private int defenseModeTicks = 0;
    private int returnToShoulderCooldown = 0;
    private int lastOwnerHurtTime = 0;
    private boolean shouldReturnToShoulder = false;
    @Nullable
    private BlockPos gardenPlantTarget;
    @Nullable
    private BlockPos berryHarvestTarget;
    private int gardeningCooldown = 0;
    private int berryHarvestCooldown = 0;
    private boolean carryingBerryForOwner = false;
    private boolean hiroOfferedEmerald = false;
    private boolean hiroOfferedDiamond = false;
    private boolean hiroOfferedFlower = false;
    private boolean hiroOfferedFruit = false;

    public PixieEntity(EntityType<? extends PixieEntity> type, World worldIn) {
        super(type, worldIn);
        this.moveControl = new AIMoveControl(this);
        this.experiencePoints = 3;
        this.setEquipmentDropChance(EquipmentSlot.MAINHAND, 0F);
    }

    public static BlockPos getPositionRelativetoGround(Entity entity, World world, double x, double z, Random rand) {
        BlockPos pos = BlockPos.ofFloored(x, entity.getBlockY(), z);
        for (int yDown = 0; yDown < 3; yDown++) {
            if (!world.isAir(pos.down(yDown))) {
                return pos.up(yDown);
            }
        }
        return pos;
    }

    public static BlockPos findAHouse(Entity entity, World world) {
        for (int xSearch = -10; xSearch < 10; xSearch++) {
            for (int ySearch = -10; ySearch < 10; ySearch++) {
                for (int zSearch = -10; zSearch < 10; zSearch++) {
                    if (world.getBlockEntity(entity.getBlockPos().add(xSearch, ySearch, zSearch)) != null && world.getBlockEntity(entity.getBlockPos().add(xSearch, ySearch, zSearch)) instanceof PixieHouseBlockEntity house) {
                        if (!house.hasPixie) {
                            return entity.getBlockPos().add(xSearch, ySearch, zSearch);
                        }
                    }
                }
            }
        }
        return entity.getBlockPos();
    }

    public static DefaultAttributeContainer.Builder bakeAttributes() {
        return MobEntity.createMobAttributes()
                //HEALTH
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 10D)
                //SPEED
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.25D);
    }

    public boolean isPixieSitting() {
        if (this.getWorld().isClient) {
            boolean isSitting = (this.dataTracker.get(TAMEABLE_FLAGS) & 1) != 0;
            this.isSitting = isSitting;
            this.setSitting(isSitting);
            return isSitting;
        }
        return this.isSitting;
    }

    public void setPixieSitting(boolean sitting) {
        if (!this.getWorld().isClient) {
            this.isSitting = sitting;
            this.setInSittingPose(sitting);
        }
        byte b0 = this.dataTracker.get(TAMEABLE_FLAGS);
        if (sitting) {
            this.dataTracker.set(TAMEABLE_FLAGS, (byte) (b0 | 1));
        } else {
            this.dataTracker.set(TAMEABLE_FLAGS, (byte) (b0 & -2));
        }
    }

    private void updateSittingLanding() {
        // Hiro fix: pixies are naturally floaty. If we simply zero their velocity while
        // sitting, a pixie commanded in mid-air stays frozen there. Sitting now means:
        // cancel AI, descend softly, then stay locked once she reaches a solid surface.
        if (!this.getWorld().isClient && this.getSocialState() != SOCIAL_NONE) {
            this.clearSocialState();
        } else {
            this.getNavigation().stop();
        }
        this.noClip = false;
        this.setNoGravity(false);
        if (!this.getWorld().isClient && this.getTarget() != null) {
            this.setTarget(null);
        }

        Vec3d velocity = this.getVelocity();
        if (this.isOnGround() || this.verticalCollision && velocity.y <= 0.0D) {
            this.setVelocity(Vec3d.ZERO);
        } else {
            double descent = this.isTouchingWater() ? -0.025D : -0.085D;
            double y = velocity.y < descent ? Math.max(velocity.y, -0.18D) : descent;
            this.setVelocity(0.0D, y, 0.0D);
        }
        this.fallDistance = 0;
    }

    @Override
    public boolean isSitting() {
        return this.isPixieSitting();
    }

    @Override
    public int getXpToDrop() {
        return 3;
    }

    @Override
    public boolean isBreedingItem(ItemStack stack) {
        return stack.isOf(Items.SUGAR);
    }

    public static boolean isPixieFlower(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (!(stack.getItem() instanceof BlockItem blockItem)) {
            return false;
        }
        return blockItem.getBlock().getDefaultState().isIn(BlockTags.FLOWERS);
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        if (!this.getWorld().isClient && this.getRandom().nextInt(3) == 0 && !this.getStackInHand(Hand.MAIN_HAND).isEmpty()) {
            this.dropStack(this.getStackInHand(Hand.MAIN_HAND), 0);
            this.setStackInHand(Hand.MAIN_HAND, ItemStack.EMPTY);
            this.stealCooldown = STEAL_COOLDOWN;
            return true;
        }
        if (this.isOwnerClose() && ((source.getAttacker() != null && source == this.getWorld().getDamageSources().fallingBlock(source.getAttacker())) || source == this.getWorld().getDamageSources().inWall() || this.getOwner() != null && source.getAttacker() == this.getOwner())) {
            return false;
        }
        return super.damage(source, amount);
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        boolean invulnerable = super.isInvulnerableTo(source);
        if (!invulnerable) {
            Entity owner = this.getOwner();
            if (owner != null && source.getAttacker() == owner) {
                return true;
            }
        }
        return invulnerable;
    }

    @Override
    public void onDeath(DamageSource cause) {
        if (!this.getWorld().isClient && !this.getStackInHand(Hand.MAIN_HAND).isEmpty()) {
            this.dropStack(this.getStackInHand(Hand.MAIN_HAND), 0);
            this.setStackInHand(Hand.MAIN_HAND, ItemStack.EMPTY);
        }
        super.onDeath(cause);
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(COLOR, 0);
        builder.add(COMMAND, 0);
        builder.add(AFFINITY, 0);
        builder.add(FAMILIARITY, 0);
        builder.add(FEAR, 0);
        builder.add(RESPECT, 0);
        builder.add(SOCIAL_STATE, SOCIAL_NONE);
        builder.add(DRAGON_QUEST_TYPE, QUEST_NONE);
        builder.add(SHOULDER_SLOT, -1);
    }

    @Override
    protected void pushAway(Entity entityIn) {
        if (this.getOwner() != entityIn) {
            entityIn.pushAwayFrom(this);
        }
    }

    @Override
    protected void fall(double y, boolean onGroundIn, BlockState state, BlockPos pos) {
    }

    @Override
    public ActionResult interactMob(PlayerEntity player, Hand hand) {
        ItemStack held = player.getStackInHand(hand);

        if (this.isOwner(player)) {
            // Owner interaction must always cancel cinematic/social states first, otherwise
            // debug/social AI can steal control from commands, shoulder riding and sitting.
            if (!this.getWorld().isClient) {
                this.clearSocialState();
            }

            if (held.isIn(IafItemTags.HEAL_PIXIE) && this.getHealth() < this.getMaxHealth()) {
                this.heal(5);
                if (!player.isCreative()) held.decrement(1);
                this.playSound(IafSounds.PIXIE_TAUNT.get(), 1F, 1F);
                return ActionResult.SUCCESS;
            }

            if (held.isEmpty()) {
                if (this.isOnOwnerShoulder() || this.hasVehicle()) {
                    this.dismountFromShoulder(player, false);
                    return ActionResult.SUCCESS;
                }

                if (player.isSneaking()) {
                    this.setCommand(this.getCommand() + 1);
                    if (this.getCommand() > COMMAND_HOME) this.setCommand(COMMAND_FOLLOW);
                    if (this.getCommand() == COMMAND_HOME && !this.tryBindHomeHouse(player)) {
                        this.setCommand(COMMAND_FOLLOW);
                        player.sendMessage(Text.literal("Nao encontrei uma casa de fada perto o bastante.").formatted(Formatting.YELLOW), true);
                        return ActionResult.SUCCESS;
                    }
                    Text msg = switch (this.getCommand()) {
                        case COMMAND_SIT -> Text.literal("Modo da fada: sentada.").formatted(Formatting.YELLOW);
                        case COMMAND_HOME -> Text.literal("Modo da fada: cuidando da casa.").formatted(Formatting.LIGHT_PURPLE);
                        default -> Text.literal("Modo da fada: seguindo voce.").formatted(Formatting.GREEN);
                    };
                    player.sendMessage(msg, true);
                    return ActionResult.SUCCESS;
                }

                if (this.countOwnerShoulderPixies(player) >= 2) {
                    player.sendMessage(Text.literal("Voce ja tem uma fada em cada ombro.").formatted(Formatting.YELLOW), true);
                    return ActionResult.SUCCESS;
                }

                if (this.mountOnOwnerShoulder(player)) {
                    return ActionResult.SUCCESS;
                }

                this.setCommand(COMMAND_FOLLOW);
                this.setPixieSitting(false);
                this.setShoulderSlot(-1);
                return ActionResult.SUCCESS;
            }

            return ActionResult.PASS;
        } else if (this.tryCompleteDragonQuest(player, held)) {
            return ActionResult.SUCCESS;
        } else if (this.acceptGiftFrom(player, hand, held)) {
            return ActionResult.SUCCESS;
        } else if (held.getItem() == IafBlocks.JAR_EMPTY.get().asItem() && !this.isTamed()) {
            if (!player.isCreative()) held.decrement(1);
            Block jar = switch (this.getColor()) {
                case 0 -> IafBlocks.JAR_PIXIE_0.get();
                case 1 -> IafBlocks.JAR_PIXIE_1.get();
                case 2 -> IafBlocks.JAR_PIXIE_2.get();
                case 3 -> IafBlocks.JAR_PIXIE_3.get();
                case 4 -> IafBlocks.JAR_PIXIE_4.get();
                default -> Blocks.AIR;
            };
            ItemStack stack = new ItemStack(jar, 1);
            if (!this.getWorld().isClient) {
                if (!this.getStackInHand(Hand.MAIN_HAND).isEmpty()) {
                    this.dropStack(this.getStackInHand(Hand.MAIN_HAND), 0.0F);
                    this.stealCooldown = STEAL_COOLDOWN;
                }

                this.dropStack(stack, 0.0F);
            }
            this.remove(RemovalReason.DISCARDED);
            return ActionResult.SUCCESS;
        }
        return super.interactMob(player, hand);
    }

    public boolean isOnOwnerShoulder() {
        return this.dataTracker.get(SHOULDER_SLOT) >= 0;
    }

    private int getShoulderSlot() {
        return MathHelper.clamp(this.dataTracker.get(SHOULDER_SLOT), -1, 1);
    }

    private void setShoulderSlot(int slot) {
        this.dataTracker.set(SHOULDER_SLOT, slot < 0 ? -1 : MathHelper.clamp(slot, 0, 1));
    }

    private int countOwnerShoulderPixies(PlayerEntity owner) {
        int count = 0;
        for (PixieEntity pixie : this.getWorld().getEntitiesByClass(PixieEntity.class, owner.getBoundingBox().expand(4.0D), candidate -> candidate.isAlive() && candidate.isOwner(owner) && candidate.isOnOwnerShoulder())) {
            count++;
        }
        return count;
    }

    private int getFreeShoulderSlot(PlayerEntity owner) {
        boolean leftUsed = false;
        boolean rightUsed = false;
        for (PixieEntity pixie : this.getWorld().getEntitiesByClass(PixieEntity.class, owner.getBoundingBox().expand(4.0D), candidate -> candidate.isAlive() && candidate.isOwner(owner) && candidate.isOnOwnerShoulder())) {
            if (pixie.getId() == this.getId()) continue;
            if (pixie.getShoulderSlot() == 0) leftUsed = true;
            if (pixie.getShoulderSlot() == 1) rightUsed = true;
        }
        if (!leftUsed) return 0;
        if (!rightUsed) return 1;
        return -1;
    }

    private int getShoulderIndex(PlayerEntity owner) {
        int slot = this.getShoulderSlot();
        if (slot >= 0) return slot;
        return 0;
    }

    private boolean mountOnOwnerShoulder(PlayerEntity owner) {
        int slot = this.getFreeShoulderSlot(owner);
        if (slot < 0) {
            return false;
        }
        this.stopRiding();
        this.clearSocialState();
        this.setShoulderSlot(slot);
        this.setCommand(COMMAND_SIT);
        this.setPixieSitting(true);
        this.updateShoulderPosition(owner);
        return true;
    }

    private void updateShoulderPosition(PlayerEntity owner) {
        int shoulderIndex = this.getShoulderIndex(owner);
        double side = shoulderIndex == 0 ? -1.0D : 1.0D;

        float yawRad = owner.bodyYaw * ((float) Math.PI / 180F);

        double rightX = Math.cos(yawRad);
        double rightZ = Math.sin(yawRad);
        double backX = Math.sin(yawRad);
        double backZ = -Math.cos(yawRad);

        double sideOffset = 0.40D;
        double backOffset = 0.08D;
        double heightOffset = owner.isSneaking() ? 1.05D : 1.40D;

        double x = owner.getX() + rightX * sideOffset * side + backX * backOffset;
        double y = owner.getY() + heightOffset;
        double z = owner.getZ() + rightZ * sideOffset * side + backZ * backOffset;

        this.noClip = true;
        this.setNoGravity(true);
        this.fallDistance = 0;
        this.getNavigation().stop();
        this.setVelocity(Vec3d.ZERO);
        // Use setPosition every tick instead of refreshPositionAfterTeleport to avoid
        // a second interpolation/teleport fight on the client.
        this.setPosition(x, y, z);
        this.setYaw(owner.bodyYaw);
        this.bodyYaw = owner.bodyYaw;
        this.headYaw = owner.bodyYaw;
    }

    @Override
    protected void initGoals() {
        this.goalSelector.add(0, new SwimGoal(this));
        this.goalSelector.add(1, new PixieAIFollowOwnerGoal(this, 1.0D, 2.0F, 4.0F));
        this.goalSelector.add(2, new PixieAIPickupItemGoal<>(this, false));
        this.goalSelector.add(2, new PixieAIFleeGoal<>(this, PlayerEntity.class, 10, (Predicate<PlayerEntity>) entity -> true));
        this.goalSelector.add(2, new PixieAIStealGoal(this));
        this.goalSelector.add(3, new PixieAIMoveRandomGoal(this));
        this.goalSelector.add(4, new PixieAIEnterHouseGoal(this));
        this.goalSelector.add(6, new LookAtEntityGoal(this, PlayerEntity.class, 6.0F));
        this.goalSelector.add(7, new LookAroundGoal(this));
    }

    @Override
    public EntityData initialize(ServerWorldAccess worldIn, LocalDifficulty difficultyIn, SpawnReason reason, EntityData spawnDataIn) {
        spawnDataIn = super.initialize(worldIn, difficultyIn, reason, spawnDataIn);
        this.setColor(this.random.nextInt(5));
        this.setStackInHand(Hand.MAIN_HAND, ItemStack.EMPTY);
        return spawnDataIn;
    }

    private boolean isBeyondHeight() {
        if (this.getY() > this.getWorld().getTopY()) return true;
        BlockPos height = this.getWorld().getTopPosition(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, this.getBlockPos());
        int maxY = 20 + height.getY();
        return this.getY() > maxY;
    }

    public int getCommand() {
        return this.dataTracker.get(COMMAND);
    }

    public void setCommand(int command) {
        this.dataTracker.set(COMMAND, MathHelper.clamp(command, COMMAND_FOLLOW, COMMAND_HOME));
        if (command != COMMAND_SIT && this.isOnOwnerShoulder()) {
            this.setShoulderSlot(-1);
            this.noClip = false;
            this.setNoGravity(false);
        }
        if (this.getSocialState() != SOCIAL_NONE) {
            this.clearSocialState();
        }
        this.setPixieSitting(command == COMMAND_SIT);
        if (command != COMMAND_SIT) {
            this.getNavigation().stop();
        }
    }

    @Override
    public void tickMovement() {
        super.tickMovement();

        // Legacy cleanup: older hotfixes used vanilla passenger riding for the shoulder.
        // Convert that state into our custom shoulder slot immediately so PlayerEntity no
        // longer fights the pixie's manual shoulder position.
        if (this.getVehicle() instanceof PlayerEntity legacyOwner && this.isOwner(legacyOwner)) {
            this.stopRiding();
            if (!this.isOnOwnerShoulder()) {
                int slot = this.getFreeShoulderSlot(legacyOwner);
                this.setShoulderSlot(slot < 0 ? 0 : slot);
            }
        }

        LivingEntity shoulderOwnerEntity = this.getOwner();
        if (this.isOnOwnerShoulder() && shoulderOwnerEntity instanceof PlayerEntity owner && this.isOwner(owner)) {
            this.clearSocialState();
            if (this.getCommand() != COMMAND_SIT) this.setCommand(COMMAND_SIT);
            this.setPixieSitting(true);
            this.updateShoulderPosition(owner);

            this.updateShoulderSupport(owner);

            // desce automaticamente na agua
            if (this.shouldLeaveShoulderBecauseOwnerIsInWater(owner)) {
                this.dismountFromShoulder(owner, false);
                return;
            }

            // abaixar por alguns ticks faz a fada descer
            if (owner.isSneaking()) {
                this.shoulderCrouchTicks++;
                if (this.shoulderCrouchTicks >= 8) {
                    this.dismountFromShoulder(owner, false);
                    return;
                }
            } else {
                this.shoulderCrouchTicks = 0;
            }

            return;
        } else {
            if (this.isOnOwnerShoulder()) {
                this.setShoulderSlot(-1);
            }
            this.noClip = false;
            this.setNoGravity(false);
            this.shoulderCrouchTicks = 0;
        }

        if (!this.getWorld().isClient) {
            // NOTE: This code was taken from HippogryphEntity basically same idea
            if (this.isPixieSitting() && this.getCommand() != 1)
                this.setPixieSitting(false);
            if (!this.isPixieSitting() && this.getCommand() == 1)
                this.setPixieSitting(true);
            if (this.isPixieSitting()) {
                this.updateSittingLanding();
            }
        }
        if (this.stealCooldown > 0)
            this.stealCooldown--;
        if (!this.getMainHandStack().isEmpty() && !this.isTamed())
            this.ticksHeldItemFor++;
        else
            this.ticksHeldItemFor = 0;

        if (!this.isPixieSitting() && !this.isGroundSocialState() && !this.isBeyondHeight())
            this.setVelocity(this.getVelocity().add(0, 0.08, 0));
        if (this.getWorld().isClient && this.shouldSpawnPixieParticles())
            this.getWorld().addParticle(IafParticles.PIXIE_DUST.get(), this.getX() + (double) (this.random.nextFloat() * this.getWidth() * 2F) - (double) this.getWidth(), this.getY() + (double) (this.random.nextFloat() * this.getHeight()), this.getZ() + (double) (this.random.nextFloat() * this.getWidth() * 2F) - (double) this.getWidth(), PARTICLE_RGB[this.getColor()][0], PARTICLE_RGB[this.getColor()][1], PARTICLE_RGB[this.getColor()][2]);
        if (this.ticksUntilHouseAI > 0)
            this.ticksUntilHouseAI--;
        if (!this.getWorld().isClient) {
            if (this.housePos != null && this.squaredDistanceTo(Vec3d.ofCenter(this.housePos)) < 1.5F && this.getWorld().getBlockEntity(this.housePos) != null && this.getWorld().getBlockEntity(this.housePos) instanceof PixieHouseBlockEntity house) {
                if (house.hasPixie) this.housePos = null;
                else {
                    house.hasPixie = true;
                    house.pixieType = this.getColor();
                    house.pixieItems.set(0, this.getStackInHand(Hand.MAIN_HAND));
                    house.tamedPixie = this.isTamed();
                    house.pixieOwnerUUID = this.getOwnerUuid();
                    ServerHelper.sendToAll(new UpdatePixieHouseS2CPayload(this.housePos, true, this.getColor()));
                    this.remove(RemovalReason.DISCARDED);
                }
            }
        }
        if (!this.getWorld().isClient) {
            this.tickRelationshipAndHome();
            this.tickSocialBehavior();
            this.tickDragonQuestSupport();
            this.updateOwnerDamageDefenseMode();
            this.updateHomeMode();
            this.updatePixieGardening();
            this.updatePixieBerryHarvest();
            this.updateReturnToShoulder();
        }
        if (this.getOwner() != null && this.isOwnerClose() && this.age % 80 == 0 && this.getAffinity() >= 45) {
            this.getOwner().addStatusEffect(new StatusEffectInstance(this.positivePotions[this.getColor()], 100, this.getAffinity() >= 90 ? 1 : 0, false, false));
        }
    }

    public int getColor() {
        return MathHelper.clamp(this.getDataTracker().get(COLOR), 0, 4);
    }

    public void setColor(int color) {
        this.getDataTracker().set(COLOR, color);
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound compound) {
        this.setColor(compound.getInt("Color"));

        this.stealCooldown = compound.getInt("StealCooldown");
        this.ticksHeldItemFor = compound.getInt("HoldingTicks");

        this.setPixieSitting(compound.getBoolean("PixieSitting"));
        this.setCommand(compound.getInt("Command"));
        this.setAffinity(compound.getInt("Affinity"));
        this.setFamiliarity(compound.getInt("Familiarity"));
        this.setFear(compound.getInt("Fear"));
        this.setRespect(compound.getInt("Respect"));
        this.setSocialState(compound.getInt("SocialState"));
        this.setDragonQuestType(compound.getInt("DragonQuestType"));
        if (compound.containsUuid("BondPlayerUUID")) this.bondPlayerUUID = compound.getUuid("BondPlayerUUID");
        if (compound.containsUuid("DragonQuestPlayerUUID")) this.dragonQuestPlayerUUID = compound.getUuid("DragonQuestPlayerUUID");
        this.hiroOfferedEmerald = compound.getBoolean("HiroPixieOfferedEmerald");
        this.hiroOfferedDiamond = compound.getBoolean("HiroPixieOfferedDiamond");
        this.hiroOfferedFlower = compound.getBoolean("HiroPixieOfferedFlower");
        this.hiroOfferedFruit = compound.getBoolean("HiroPixieOfferedFruit");
        if (compound.contains("HomeHouseX")) this.homeHousePos = new BlockPos(compound.getInt("HomeHouseX"), compound.getInt("HomeHouseY"), compound.getInt("HomeHouseZ"));
        this.defenseModeTicks = compound.getInt("DefenseModeTicks");
        this.returnToShoulderCooldown = compound.getInt("ReturnToShoulderCooldown");
        if (compound.contains("ShoulderSlot")) this.setShoulderSlot(compound.getInt("ShoulderSlot"));
        this.gardeningCooldown = compound.getInt("GardeningCooldown");
        this.berryHarvestCooldown = compound.getInt("BerryHarvestCooldown");

        super.readCustomDataFromNbt(compound);

        if (this.isTamed() && !compound.contains("Familiarity") && this.getAffinity() >= MIN_AFFINITY_FOR_COMMANDS) {
            this.setFamiliarity(MIN_FAMILIARITY_FOR_TAMING);
        }
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound compound) {
        compound.putInt("Color", this.getColor());
        compound.putInt("Command", this.getCommand());
        compound.putInt("StealCooldown", this.stealCooldown);
        compound.putInt("HoldingTicks", this.ticksHeldItemFor);
        compound.putBoolean("PixieSitting", this.isPixieSitting());
        compound.putInt("Affinity", this.getAffinity());
        compound.putInt("Familiarity", this.getFamiliarity());
        compound.putInt("Fear", this.getFear());
        compound.putInt("Respect", this.getRespect());
        compound.putInt("SocialState", this.getSocialState());
        compound.putInt("DragonQuestType", this.getDragonQuestType());
        if (this.bondPlayerUUID != null) compound.putUuid("BondPlayerUUID", this.bondPlayerUUID);
        if (this.dragonQuestPlayerUUID != null) compound.putUuid("DragonQuestPlayerUUID", this.dragonQuestPlayerUUID);
        compound.putBoolean("HiroPixieOfferedEmerald", this.hiroOfferedEmerald);
        compound.putBoolean("HiroPixieOfferedDiamond", this.hiroOfferedDiamond);
        compound.putBoolean("HiroPixieOfferedFlower", this.hiroOfferedFlower);
        compound.putBoolean("HiroPixieOfferedFruit", this.hiroOfferedFruit);
        if (this.homeHousePos != null) {
            compound.putInt("HomeHouseX", this.homeHousePos.getX());
            compound.putInt("HomeHouseY", this.homeHousePos.getY());
            compound.putInt("HomeHouseZ", this.homeHousePos.getZ());
        }
        compound.putInt("DefenseModeTicks", this.defenseModeTicks);
        compound.putInt("ReturnToShoulderCooldown", this.returnToShoulderCooldown);
        compound.putInt("ShoulderSlot", this.getShoulderSlot());
        compound.putInt("GardeningCooldown", this.gardeningCooldown);
        compound.putInt("BerryHarvestCooldown", this.berryHarvestCooldown);
        super.writeCustomDataToNbt(compound);
    }

    @Override
    public PassiveEntity createChild(ServerWorld serverWorld, PassiveEntity ageable) {
        return null;
    }

    public void setHousePosition(BlockPos blockPos) {
        this.housePos = blockPos;
    }

    public BlockPos getHousePos() {
        return this.housePos;
    }

    public boolean isOwnerClose() {
        return this.isTamed() && this.getOwner() != null && this.squaredDistanceTo(this.getOwner()) < 100;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return IafSounds.PIXIE_IDLE.get();
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource damageSourceIn) {
        return IafSounds.PIXIE_HURT.get();
    }

    @Override
    protected SoundEvent getDeathSound() {
        return IafSounds.PIXIE_DIE.get();
    }

    @Override
    public boolean isTeammate(Entity entityIn) {
        if (this.isTamed()) {
            LivingEntity livingentity = this.getOwner();
            if (entityIn == livingentity)
                return true;
            if (entityIn instanceof TameableEntity tameable)
                return tameable.isOwner(livingentity);
            if (livingentity != null)
                return livingentity.isTeammate(entityIn);
        }
        return super.isTeammate(entityIn);
    }

    public int getAffinity() {
        return this.dataTracker.get(AFFINITY);
    }

    public void setAffinity(int affinity) {
        this.dataTracker.set(AFFINITY, MathHelper.clamp(affinity, 0, 100));
    }

    public int getFamiliarity() {
        return this.dataTracker.get(FAMILIARITY);
    }

    public void setFamiliarity(int familiarity) {
        this.dataTracker.set(FAMILIARITY, MathHelper.clamp(familiarity, 0, 100));
    }

    public int getFear() {
        return this.dataTracker.get(FEAR);
    }

    public void setFear(int fear) {
        this.dataTracker.set(FEAR, MathHelper.clamp(fear, 0, 100));
    }

    public int getRespect() {
        return this.dataTracker.get(RESPECT);
    }

    public void setRespect(int respect) {
        this.dataTracker.set(RESPECT, MathHelper.clamp(respect, 0, 100));
    }

    public int getSocialState() {
        return this.dataTracker.get(SOCIAL_STATE);
    }

    public void setSocialState(int state) {
        this.dataTracker.set(SOCIAL_STATE, MathHelper.clamp(state, SOCIAL_NONE, SOCIAL_PLAYER_ORBIT));
    }

    public int getDragonQuestType() {
        return this.dataTracker.get(DRAGON_QUEST_TYPE);
    }

    public void setDragonQuestType(int questType) {
        this.dataTracker.set(DRAGON_QUEST_TYPE, MathHelper.clamp(questType, QUEST_NONE, QUEST_LIGHTNING_DRAGON));
    }

    public boolean isGroundSocialState() {
        int state = this.getSocialState();
        return state == SOCIAL_TAG_CHASER || state == SOCIAL_TAG_RUNNER || state == SOCIAL_CIRCLE
                || state == SOCIAL_HIDE || state == SOCIAL_SEEK || state == SOCIAL_LOG_REST
                || state == SOCIAL_POND_REFLECT || state == SOCIAL_ADMIRE_FLOWER
                || state == SOCIAL_DANCE || state == SOCIAL_PLAYER_ORBIT;
    }

    public boolean shouldBlockNormalPixieAI() {
        // Hiro fix: commanded/tamed pixies must not have generic AI fighting the command layer.
        // Sitting = absolutely locked in place; Home = local patrol only; Shoulder = manual positioning.
        return this.getSocialState() != SOCIAL_NONE || this.isPixieSitting() || this.isHomeMode() || this.isOnOwnerShoulder();
    }

    private boolean shouldSpawnPixieParticles() {
        if (this.isGroundSocialState()) return this.random.nextInt(10) == 0;
        if (this.isPixieSitting()) return this.random.nextInt(8) == 0;
        if (this.isOwnerClose()) return this.random.nextInt(3) == 0;
        return true;
    }

    private boolean isFruitGift(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (stack.isIn(COMMON_FRUITS) || stack.isIn(IafItemTags.TAME_PIXIE)) return true;
        if (stack.contains(DataComponentTypes.FOOD)) {
            String id = String.valueOf(Registries.ITEM.getId(stack.getItem())).toLowerCase(java.util.Locale.ROOT);
            return id.contains("apple") || id.contains("berry") || id.contains("berries") || id.contains("melon") || id.contains("fruit") || id.contains("grape") || id.contains("mango") || id.contains("peach") || id.contains("pear") || id.contains("banana");
        }
        return false;
    }

    private int getGiftAffinityValue(ItemStack stack) {
        if (stack.contains(DataComponentTypes.FOOD) && stack.get(DataComponentTypes.FOOD) != null)
            return MathHelper.clamp(2 + stack.get(DataComponentTypes.FOOD).nutrition() / 2, 2, 6);
        return 3;
    }

    public boolean acceptGiftFrom(PlayerEntity player, Hand hand, ItemStack stack) {
        if (stack.isEmpty() || this.fruitGiftCooldown > 0) return false;

        if (!this.isTamed() && HiroMineralResonance.scorePlayerInventory(player) >= HiroMineralResonance.DANGEROUS) {
            this.setFear(this.getFear() + 4);
            this.setRespect(this.getRespect() - 2);
            this.fruitGiftCooldown = 20 * 30;
            if (!this.getWorld().isClient) player.sendMessage(Text.literal("A fada recua. O brilho pesado que voce carrega parece incomodar.").formatted(Formatting.GRAY), true);
            return true;
        }

        boolean acceptedOffering = false;
        if (stack.isOf(Items.EMERALD)) {
            this.hiroOfferedEmerald = true;
            acceptedOffering = true;
        } else if (stack.isOf(Items.DIAMOND)) {
            this.hiroOfferedDiamond = true;
            acceptedOffering = true;
        } else if (isPixieFlower(stack) && this.isMatchingPixieFlower(stack)) {
            this.hiroOfferedFlower = true;
            acceptedOffering = true;
        } else if (this.isFruitGift(stack)) {
            this.hiroOfferedFruit = true;
            acceptedOffering = true;
        }

        if (!acceptedOffering) return false;
        if (this.bondPlayerUUID == null) this.bondPlayerUUID = player.getUuid();
        if (!player.getUuid().equals(this.bondPlayerUUID)) {
            this.setFear(this.getFear() + 2);
            player.sendMessage(Text.literal("Fada: ela ainda está ligada a outra presença..."), true);
            return true;
        }

        if (!player.isCreative()) stack.decrement(1);
        this.fruitGiftCooldown = 20 * 18;
        this.setAffinity(this.getAffinity() + (this.hiroOfferedFruit ? 6 : 4));
        this.setFamiliarity(this.getFamiliarity() + 2);
        this.setFear(this.getFear() - 2);
        this.setRespect(this.getRespect() + 2);
        this.playSound(IafSounds.PIXIE_TAUNT.get(), 0.7F, 1.1F + this.random.nextFloat() * 0.2F);

        if (!this.isTamed() && this.hiroOfferedEmerald && this.hiroOfferedDiamond && this.hiroOfferedFlower && this.hiroOfferedFruit) {
            this.setOwner(player);
            this.setPixieSitting(true);
            this.setCommand(COMMAND_SIT);
            this.setAffinity(Math.max(this.getAffinity(), 45));
            this.setFamiliarity(Math.max(this.getFamiliarity(), 20));
            player.sendMessage(Text.literal("A fada aceitou a oferenda completa e decidiu ficar com voce.").formatted(Formatting.LIGHT_PURPLE), true);
        }
        return true;
    }

    private boolean isMatchingPixieFlower(ItemStack stack) {
        if (!isPixieFlower(stack)) return false;
        String id = Registries.ITEM.getId(stack.getItem()).getPath();
        return switch (this.getColor()) {
            case 0 -> id.contains("pink") || id.contains("peony") || id.contains("tulip");
            case 1 -> id.contains("allium") || id.contains("lilac") || id.contains("purple");
            case 2 -> id.contains("blue") || id.contains("cornflower") || id.contains("orchid");
            case 3 -> id.contains("daisy") || id.contains("lily") || id.contains("azure") || id.contains("white");
            case 4 -> id.contains("dandelion") || id.contains("sunflower") || id.contains("yellow");
            default -> true;
        };
    }

    public void receiveDroppedGiftFrom(PlayerEntity player, ItemStack stack) {
        if (stack.isEmpty() || !this.isFruitGift(stack)) return;
        if (this.bondPlayerUUID == null) this.bondPlayerUUID = player.getUuid();
        if (player.getUuid().equals(this.bondPlayerUUID)) {
            this.setAffinity(this.getAffinity() + getGiftAffinityValue(stack));
            this.setFear(this.getFear() - 1);
            this.tryTameFromRelationship(player);
        }
    }

    private void tryTameFromRelationship(PlayerEntity player) {
        if (!this.isTamed() && this.getAffinity() >= MIN_AFFINITY_FOR_TAMING && this.getFamiliarity() >= MIN_FAMILIARITY_FOR_TAMING && this.getFear() <= MAX_FEAR_FOR_TAMING) {
            this.setOwner(player);
            this.setPixieSitting(true);
            this.setCommand(COMMAND_SIT);
            player.sendMessage(Text.literal("Fada: confiança formada. Ela decidiu ficar com você."), true);
        }
    }

    private void showRelationship(PlayerEntity player) {
        Formatting color = this.getAffinity() >= 90 ? Formatting.LIGHT_PURPLE : this.getAffinity() >= 60 ? Formatting.GREEN : this.getAffinity() >= 30 ? Formatting.YELLOW : Formatting.GRAY;
        player.sendMessage(Text.literal("Fada: afinidade " + this.getAffinity() + "% | convivência " + this.getFamiliarity() + "% | medo " + this.getFear() + "% | respeito " + this.getRespect() + "%").formatted(color), true);
    }

    public void debugSetRelationship(int affinity, int familiarity, int fear, int respect, PlayerEntity player) {
        this.setAffinity(affinity);
        this.setFamiliarity(familiarity);
        this.setFear(fear);
        this.setRespect(respect);
        this.bondPlayerUUID = player.getUuid();
        this.showRelationship(player);
        this.tryTameFromRelationship(player);
    }

    private void tickRelationshipAndHome() {
        if (this.fruitGiftCooldown > 0) this.fruitGiftCooldown--;
        if (this.bondPlayerUUID != null && this.age % 20 == 0) {
            PlayerEntity player = this.getWorld().getPlayerByUuid(this.bondPlayerUUID);
            if (player != null && this.squaredDistanceTo(player) < 12 * 12 && this.getTarget() == null) {
                this.peacefulTicksNearBondedPlayer += 20;
                if (this.peacefulTicksNearBondedPlayer >= 20 * 90) {
                    this.peacefulTicksNearBondedPlayer = 0;
                    this.setFamiliarity(this.getFamiliarity() + 1);
                    this.setFear(this.getFear() - 1);
                    this.tryTameFromRelationship(player);
                }
            }
        }
        this.updateWildHouseAnchor();
    }

    private void tickDragonQuestSupport() {
        // Hiro Ecology: dragon missions were intentionally retired.
        // Keep this stub to safely clear old NBT from worlds that already had quest data.
        if (this.getDragonQuestType() != QUEST_NONE || this.dragonQuestPlayerUUID != null) {
            this.dragonQuestPlayerUUID = null;
            this.setDragonQuestType(QUEST_NONE);
        }
    }

    public void startDragonQuestFor(PlayerEntity player, int questType, boolean debug) {
        // Retired by design: fadas are now tamed by the hidden offering set
        // emerald + diamond + matching flower + fruit, then affinity grows by convivência.
        this.dragonQuestPlayerUUID = null;
        this.setDragonQuestType(QUEST_NONE);
        if (debug && !this.getWorld().isClient) {
            player.sendMessage(Text.literal("Fada: missões de dragão foram removidas. Use esmeralda, diamante, flor compatível e fruta."), false);
        }
    }

    public boolean tryCompleteDragonQuest(PlayerEntity player, ItemStack stack) {
        return false;
    }

    public void completeDragonQuest(PlayerEntity player, boolean debug) {
        this.dragonQuestPlayerUUID = null;
        this.setDragonQuestType(QUEST_NONE);
        if (debug && !this.getWorld().isClient) {
            player.sendMessage(Text.literal("Fada: missões de dragão estão desativadas."), false);
        }
    }

    private String getDragonQuestName() {
        return switch (this.getDragonQuestType()) {
            case QUEST_FIRE_DRAGON -> "dragão de fogo";
            case QUEST_ICE_DRAGON -> "dragão de gelo";
            case QUEST_LIGHTNING_DRAGON -> "dragão de raio";
            default -> "nenhuma";
        };
    }

    public String getSocialStateName() {
        return switch (this.getSocialState()) {
            case SOCIAL_TAG_CHASER -> "pega-pega: pegadora";
            case SOCIAL_TAG_RUNNER -> "pega-pega: fugindo";
            case SOCIAL_CIRCLE -> "correndo em círculos";
            case SOCIAL_HIDE -> "pixconde: escondida";
            case SOCIAL_SEEK -> "pixconde: procurando";
            case SOCIAL_LOG_REST -> "reunião no tronco";
            case SOCIAL_POND_REFLECT -> "refletindo perto da água";
            case SOCIAL_ADMIRE_FLOWER -> "admirando flores";
            case SOCIAL_DANCE -> "dançando";
            case SOCIAL_PLAYER_ORBIT -> "volta no jogador";
            default -> "nenhum";
        };
    }

    public void clearSocialState() {
        this.setSocialState(SOCIAL_NONE);
        this.socialTicks = 0;
        this.forcedSocial = false;
        this.socialPartnerUUID = null;
        this.socialPlayerUUID = null;
        this.socialTargetPos = null;
        this.socialCenterPos = null;
        if (this.getCommand() != COMMAND_SIT) this.setPixieSitting(false);
        this.socialCooldown = 80 + this.random.nextInt(160);
        this.getNavigation().stop();
    }

    private void startSocialState(int state, int ticks, boolean forced) {
        this.setSocialState(state);
        this.socialTicks = ticks;
        this.forcedSocial = forced;
        this.setPixieSitting(false);
        this.getNavigation().stop();
        this.socialAngle = this.random.nextFloat() * ((float) Math.PI * 2F);
    }

    public boolean debugForceSocial(String mode, PlayerEntity player) {
        mode = mode.toLowerCase(java.util.Locale.ROOT);
        return switch (mode) {
            case "tag" -> this.tryStartTag(true);
            case "circle" -> this.tryStartCircle(true);
            case "player_orbit" -> this.tryStartPlayerOrbit(player, true);
            case "hide" -> this.tryStartHideAndSeek(true);
            case "log_rest" -> this.tryStartLogRest(true);
            case "pond_reflect" -> this.tryStartPondReflect(true);
            case "flower_admire" -> this.tryStartAdmireFlower(true);
            case "dance" -> this.tryStartDance(true);
            case "stop" -> { this.clearSocialState(); yield true; }
            default -> false;
        };
    }

    private void tickSocialBehavior() {
        if (this.getSocialState() == SOCIAL_NONE) {
            if (this.socialCooldown > 0) this.socialCooldown--;
            if (this.socialCooldown <= 0) this.tryStartAmbientSocial();
            return;
        }

        // Pet/command gameplay must win over cinematic behavior. This prevents social AI
        // from breaking follow/sit/home/shoulder interactions.
        if (this.isTamed() || this.hasVehicle() || this.isOnOwnerShoulder() || this.getTarget() != null) {
            this.clearSocialState();
            return;
        }

        // Ambient social life is a daytime thing. Forced debug scenes can still run for testing.
        if (!this.forcedSocial && !this.isSocialDaytime()) {
            this.clearSocialState();
            return;
        }

        if (this.socialLookTicks > 0) {
            this.socialLookTicks--;
        }

        this.socialTicks--;
        if (this.socialTicks <= 0) {
            this.clearSocialState();
            return;
        }

        switch (this.getSocialState()) {
            case SOCIAL_TAG_CHASER -> this.updateTagChaser();
            case SOCIAL_TAG_RUNNER -> this.updateTagRunner();
            case SOCIAL_CIRCLE -> this.updateCircleMovement();
            case SOCIAL_HIDE -> this.updateHideMovement();
            case SOCIAL_SEEK -> this.updateSeekMovement();
            case SOCIAL_LOG_REST -> this.updateQuietSpot(false);
            case SOCIAL_POND_REFLECT -> this.updateQuietSpot(true);
            case SOCIAL_ADMIRE_FLOWER -> this.updateAdmireFlower();
            case SOCIAL_DANCE -> this.updateDance();
            case SOCIAL_PLAYER_ORBIT -> this.updatePlayerOrbit();
        }
    }

    private boolean isSocialDaytime() {
        long dayTime = this.getWorld().getTimeOfDay() % 24000L;
        return dayTime >= 1000L && dayTime <= 11500L;
    }

    private boolean isQuietSocialTime() {
        long dayTime = this.getWorld().getTimeOfDay() % 24000L;
        return dayTime >= 1000L && dayTime <= 13000L;
    }

    private void tryStartAmbientSocial() {
        if (this.isTamed() || this.hasVehicle() || this.isOnOwnerShoulder() || this.getTarget() != null || this.isPixieSitting() || !this.getStackInHand(Hand.MAIN_HAND).isEmpty()) {
            this.socialCooldown = 120 + this.random.nextInt(220);
            return;
        }

        // During dusk/night the pixies should calm down and stay near home, not keep playing.
        if (!this.isSocialDaytime()) {
            this.socialCooldown = 400 + this.random.nextInt(700);
            return;
        }

        int roll = this.random.nextInt(100);
        boolean ok;
        if (roll < 18) ok = this.tryStartTag(false);
        else if (roll < 32) ok = this.tryStartCircle(false);
        else if (roll < 44) ok = this.tryStartHideAndSeek(false);
        else if (roll < 58) ok = this.tryStartLogRest(false);
        else if (roll < 68) ok = this.tryStartPondReflect(false);
        else if (roll < 86) ok = this.tryStartAdmireFlower(false);
        else ok = this.tryStartDance(false);

        if (!ok) this.socialCooldown = 180 + this.random.nextInt(320);
    }

    @Nullable
    private PixieEntity findNearbyFreePixie(double radius) {
        List<PixieEntity> pixies = this.getWorld().getEntitiesByClass(PixieEntity.class, this.getBoundingBox().expand(radius),
                pixie -> pixie != this && pixie.isAlive() && !pixie.isTamed() && pixie.getSocialState() == SOCIAL_NONE && !pixie.isPixieSitting());
        if (pixies.isEmpty()) return null;
        pixies.sort(Comparator.comparingDouble(this::squaredDistanceTo));
        return pixies.getFirst();
    }

    private boolean tryStartTag(boolean forced) {
        PixieEntity partner = this.findNearbyFreePixie(forced ? 24 : 12);
        if (partner == null) return false;
        this.socialPartnerUUID = partner.getUuid();
        partner.socialPartnerUUID = this.getUuid();
        this.startSocialState(SOCIAL_TAG_CHASER, 20 * 12, forced);
        partner.startSocialState(SOCIAL_TAG_RUNNER, 20 * 12, forced);
        return true;
    }

    private boolean tryStartCircle(boolean forced) {
        BlockPos center = this.getBlockPos();
        PixieEntity partner = this.findNearbyFreePixie(forced ? 24 : 10);
        this.socialCenterPos = center;
        this.startSocialState(SOCIAL_CIRCLE, 20 * 10, forced);
        if (partner != null) {
            partner.socialCenterPos = center;
            partner.socialAngle = this.socialAngle + (float) Math.PI;
            partner.startSocialState(SOCIAL_CIRCLE, 20 * 10, forced);
        }
        return true;
    }

    private boolean tryStartPlayerOrbit(PlayerEntity player, boolean forced) {
        this.socialPlayerUUID = player.getUuid();
        this.startSocialState(SOCIAL_PLAYER_ORBIT, 20 * 7, forced);
        PixieEntity partner = this.findNearbyFreePixie(18);
        if (partner != null) {
            partner.socialPlayerUUID = player.getUuid();
            partner.socialAngle = this.socialAngle + (float) Math.PI;
            partner.startSocialState(SOCIAL_PLAYER_ORBIT, 20 * 7, forced);
        }
        return true;
    }

    private boolean tryStartHideAndSeek(boolean forced) {
        List<PixieEntity> pixies = this.getWorld().getEntitiesByClass(PixieEntity.class, this.getBoundingBox().expand(forced ? 22 : 13),
                pixie -> pixie != this && pixie.isAlive() && !pixie.isTamed() && pixie.getSocialState() == SOCIAL_NONE && !pixie.isPixieSitting());
        if (pixies.isEmpty()) return false;
        this.startSocialState(SOCIAL_SEEK, 20 * 18, forced);
        for (PixieEntity pixie : pixies) {
            BlockPos hide = pixie.findHideSpotNear(this.getBlockPos(), 10);
            if (hide != null) {
                pixie.socialTargetPos = hide;
                pixie.socialPartnerUUID = this.getUuid();
                pixie.startSocialState(SOCIAL_HIDE, 20 * 18 + pixie.random.nextInt(60), forced);
            }
        }
        return true;
    }

    private boolean tryStartLogRest(boolean forced) {
        BlockPos seat = this.findHorizontalLogSeatNear(this.getBlockPos(), forced ? 16 : 10);
        if (seat == null) return false;
        this.socialTargetPos = seat.up();
        this.startSocialState(SOCIAL_LOG_REST, 20 * 18, forced);
        List<PixieEntity> pixies = this.getWorld().getEntitiesByClass(PixieEntity.class, this.getBoundingBox().expand(12),
                pixie -> pixie != this && pixie.isAlive() && !pixie.isTamed() && pixie.getSocialState() == SOCIAL_NONE && !pixie.isPixieSitting());
        for (PixieEntity pixie : pixies) {
            BlockPos otherSeat = pixie.findHorizontalLogSeatNear(seat, 5);
            if (otherSeat != null) {
                pixie.socialTargetPos = otherSeat.up();
                pixie.startSocialState(SOCIAL_LOG_REST, 20 * 16 + pixie.random.nextInt(80), forced);
            }
        }
        return true;
    }

    private boolean tryStartPondReflect(boolean forced) {
        BlockPos spot = this.findPondReflectionSpotNear(this.getBlockPos(), forced ? 20 : 12);
        if (spot == null) return false;
        this.socialTargetPos = spot;
        this.startSocialState(SOCIAL_POND_REFLECT, 20 * 14, forced);
        return true;
    }

    private boolean tryStartAdmireFlower(boolean forced) {
        BlockPos flower = this.findFlowerNear(this.getBlockPos(), forced ? 16 : 8);
        if (flower == null) return false;
        this.socialTargetPos = this.findStandSpotNear(flower, 2);
        if (this.socialTargetPos == null) return false;
        this.startSocialState(SOCIAL_ADMIRE_FLOWER, 20 * 9, forced);
        return true;
    }

    private boolean tryStartDance(boolean forced) {
        this.startSocialState(SOCIAL_DANCE, 20 * 10, forced);
        return true;
    }

    private void updateTagChaser() {
        PixieEntity partner = this.getSocialPartner();
        if (partner == null || !partner.isAlive() || partner.getSocialState() == SOCIAL_NONE) {
            this.clearSocialState();
            return;
        }

        double dist = this.squaredDistanceTo(partner);

        if (dist < 0.45D) {
            this.pushAwayFromPixie(partner, 0.08D);
            partner.pushAwayFromPixie(this, 0.06D);
        }

        double speed = this.socialLookTicks > 0 ? 0.070D : 0.088D;
        this.groundMoveToward(partner.getX(), partner.getY(), partner.getZ(), speed);

        if (dist < 1.05D && this.socialLookTicks <= 0 && partner.socialLookTicks <= 0) {
            int remainingTicks = Math.max(Math.min(this.socialTicks, 20 * 7), 20 * 4);

            this.setSocialState(SOCIAL_TAG_RUNNER);
            partner.setSocialState(SOCIAL_TAG_CHASER);

            this.socialTicks = remainingTicks;
            partner.socialTicks = remainingTicks;

            this.socialLookTicks = 35;
            partner.socialLookTicks = 35;

            this.pushAwayFromPixie(partner, 0.18D);
            partner.pushAwayFromPixie(this, 0.18D);

            this.playSound(IafSounds.PIXIE_TAUNT.get(), 0.18F, 1.45F + this.random.nextFloat() * 0.15F);
        }
    }


    private void updateTagRunner() {
        PixieEntity partner = this.getSocialPartner();
        if (partner == null || partner.getSocialState() == SOCIAL_NONE) {
            this.clearSocialState();
            return;
        }

        double centerX = this.socialCenterPos == null ? this.getX() : this.socialCenterPos.getX() + 0.5D;
        double centerZ = this.socialCenterPos == null ? this.getZ() : this.socialCenterPos.getZ() + 0.5D;

        double dx = this.getX() - partner.getX();
        double dz = this.getZ() - partner.getZ();
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 0.12D) {
            double angle = this.age * 0.31D + this.getId();
            dx = Math.cos(angle);
            dz = Math.sin(angle);
            len = 1.0D;
        }
        dx /= len;
        dz /= len;

        boolean tooClose = this.squaredDistanceTo(partner) < 1.20D;
        double wiggleX = Math.cos(this.age * 0.17D + this.getId()) * 0.55D;
        double wiggleZ = Math.sin(this.age * 0.17D + this.getId()) * 0.55D;
        double runDistance = tooClose ? 3.0D : 2.05D;

        double targetX = this.getX() + dx * runDistance + wiggleX;
        double targetZ = this.getZ() + dz * runDistance + wiggleZ;

        double fromCenterX = targetX - centerX;
        double fromCenterZ = targetZ - centerZ;
        if (fromCenterX * fromCenterX + fromCenterZ * fromCenterZ > 20.0D) {
            targetX = targetX * 0.55D + centerX * 0.45D;
            targetZ = targetZ * 0.55D + centerZ * 0.45D;
        }

        this.groundMoveToward(targetX, this.getY(), targetZ, tooClose ? 0.110D : 0.088D);
    }


    private void updateCircleMovement() {
        Vec3d center = this.socialCenterPos == null ? this.getPos() : Vec3d.ofCenter(this.socialCenterPos);
        this.socialAngle += 0.070F;
        double targetX = center.x + Math.cos(this.socialAngle) * 1.45D;
        double targetZ = center.z + Math.sin(this.socialAngle) * 1.45D;
        this.groundMoveToward(targetX, center.y, targetZ, 0.068D);
        // Do not stare at the center. Looking along the route makes the circle feel natural.
        double nextX = center.x + Math.cos(this.socialAngle + 0.45F) * 1.45D;
        double nextZ = center.z + Math.sin(this.socialAngle + 0.45F) * 1.45D;
        this.lookAtXZ(nextX, nextZ);
    }


    private void updatePlayerOrbit() {
        PlayerEntity player = this.socialPlayerUUID == null ? null : this.getWorld().getPlayerByUuid(this.socialPlayerUUID);
        if (player == null) {
            this.clearSocialState();
            return;
        }

        this.socialAngle += 0.068F;
        double radius = 1.75D;
        double targetX = player.getX() + Math.cos(this.socialAngle) * radius;
        double targetZ = player.getZ() + Math.sin(this.socialAngle) * radius;

        this.groundMoveToward(targetX, player.getY(), targetZ, 0.073D);

        // Look toward the next point of the circle, not directly at the player.
        double nextX = player.getX() + Math.cos(this.socialAngle + 0.48F) * radius;
        double nextZ = player.getZ() + Math.sin(this.socialAngle + 0.48F) * radius;
        this.lookAtXZ(nextX, nextZ);
    }


    private void updateHideMovement() {
        if (this.socialTargetPos == null) {
            this.clearSocialState();
            return;
        }
        Vec3d target = Vec3d.ofBottomCenter(this.socialTargetPos);
        if (this.squaredDistanceTo(target) > 0.80D) {
            this.setPixieSitting(false);
            this.groundMoveToward(target.x, target.y, target.z, 0.060D);
        } else {
            this.setVelocity(Vec3d.ZERO);
            this.lookAtXZ(target.x + (this.random.nextDouble() - 0.5D) * 0.4D, target.z + (this.random.nextDouble() - 0.5D) * 0.4D);
        }
    }


    private void updateSeekMovement() {
        PixieEntity hidden = this.findNearestHiddenPixie();
        if (hidden == null) {
            this.clearSocialState();
            return;
        }

        this.groundMoveToward(hidden.getX(), hidden.getY(), hidden.getZ(), 0.066D);

        if (this.squaredDistanceTo(hidden) < 1.45D && this.socialLookTicks <= 0) {
            hidden.clearSocialState();
            hidden.socialCooldown = 120 + hidden.random.nextInt(160);
            hidden.pushAwayFromPixie(this, 0.22D);
            this.pushAwayFromPixie(hidden, 0.14D);
            this.socialLookTicks = 25;
            this.playSound(IafSounds.PIXIE_TAUNT.get(), 0.18F, 1.35F + this.random.nextFloat() * 0.12F);
        }
    }


    private void updateQuietSpot(boolean pond) {
        if (this.socialTargetPos == null) {
            this.clearSocialState();
            return;
        }

        if (this.getSocialState() == SOCIAL_LOG_REST && this.isLogSeatOccupiedByAnotherPixie(this.socialTargetPos)) {
            BlockPos replacement = this.findHorizontalLogSeatNear(this.socialTargetPos, 5);
            if (replacement != null) {
                this.socialTargetPos = replacement.up();
            }
        }

        Vec3d target = Vec3d.ofBottomCenter(this.socialTargetPos);
        double dx = target.x - this.getX();
        double dz = target.z - this.getZ();
        double horizontalSqr = dx * dx + dz * dz;
        double vertical = Math.abs(target.y - this.getY());

        if (horizontalSqr > 0.42D || vertical > 0.80D) {
            // Do not enter sitting animation while travelling. This was causing the
            // "dragging while seated" look.
            this.setPixieSitting(false);
            this.groundMoveToward(target.x, target.y, target.z, 0.056D);
            return;
        }

        this.refreshPositionAfterTeleport(target.x, target.y, target.z);
        this.setVelocity(Vec3d.ZERO);
        this.setPixieSitting(true);

        if (pond) {
            BlockPos water = this.findNearbyWaterBlock(this.getBlockPos(), 4);
            if (water != null) {
                this.lookAtXZ(water.getX() + 0.5D, water.getZ() + 0.5D);
            }
        } else if (this.socialCenterPos != null) {
            this.lookAtXZ(this.socialCenterPos.getX() + 0.5D, this.socialCenterPos.getZ() + 0.5D);
        }
    }


    private void updateAdmireFlower() {
        if (this.socialTargetPos == null) {
            this.clearSocialState();
            return;
        }

        Vec3d target = Vec3d.ofBottomCenter(this.socialTargetPos);
        if (this.squaredDistanceTo(target) > 0.65D) {
            this.setPixieSitting(false);
            this.groundMoveToward(target.x, target.y, target.z, 0.052D);
            return;
        }

        this.setVelocity(Vec3d.ZERO);
        BlockPos flower = this.findFlowerNear(this.getBlockPos(), 5);
        if (flower != null) {
            this.lookAtXZ(flower.getX() + 0.5D, flower.getZ() + 0.5D);
        }
    }


    private void updateDance() {
        this.setPixieSitting(false);
        this.setVelocity(this.getVelocity().multiply(0.55D, 1.0D, 0.55D));
        if (this.age % 34 == 0) {
            this.setVelocity(this.getVelocity().add((this.random.nextDouble() - 0.5D) * 0.08D, 0.12D, (this.random.nextDouble() - 0.5D) * 0.08D));
        }
    }


    @Nullable
    private PixieEntity getSocialPartner() {
        if (this.socialPartnerUUID == null) return null;
        for (PixieEntity pixie : this.getWorld().getEntitiesByClass(PixieEntity.class, this.getBoundingBox().expand(32), pixie -> pixie.getUuid().equals(this.socialPartnerUUID)))
            return pixie;
        return null;
    }

    @Nullable
    private PixieEntity findNearestHiddenPixie() {
        List<PixieEntity> hidden = this.getWorld().getEntitiesByClass(PixieEntity.class, this.getBoundingBox().expand(24),
                pixie -> pixie != this && pixie.isAlive() && pixie.getSocialState() == SOCIAL_HIDE);
        if (hidden.isEmpty()) return null;
        hidden.sort(Comparator.comparingDouble(this::squaredDistanceTo));
        return hidden.getFirst();
    }

    private void pushAwayFromPixie(PixieEntity other, double strength) {
        double dx = this.getX() - other.getX();
        double dz = this.getZ() - other.getZ();
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 0.05D) { double angle = this.random.nextFloat() * Math.PI * 2.0D; dx = Math.cos(angle); dz = Math.sin(angle); len = 1.0D; }
        dx /= len;
        dz /= len;
        Vec3d v = this.getVelocity();
        this.setVelocity(v.x + dx * strength, Math.max(v.y, 0.06D), v.z + dz * strength);
    }

    private void groundMoveToward(double targetX, double targetY, double targetZ, double speed) {
        double dx = targetX - this.getX();
        double dz = targetZ - this.getZ();
        double dist = Math.sqrt(dx * dx + dz * dz);
        if (dist < 0.06D) {
            return;
        }

        dx /= dist;
        dz /= dist;

        double yVel = this.getVelocity().y;
        BlockPos feet = this.getBlockPos();
        BlockPos front = BlockPos.ofFloored(this.getX() + dx * 0.55D, this.getY() + 0.05D, this.getZ() + dz * 0.55D);

        boolean blockedAhead = !this.getWorld().getBlockState(front).getCollisionShape(this.getWorld(), front).isEmpty();
        boolean canStepUp = blockedAhead
                && this.getWorld().getBlockState(front.up()).getCollisionShape(this.getWorld(), front.up()).isEmpty()
                && this.getWorld().getBlockState(front.up(2)).getCollisionShape(this.getWorld(), front.up(2)).isEmpty();

        if (this.horizontalCollision || canStepUp || targetY > this.getY() + 0.45D) {
            yVel = Math.max(yVel, 0.34D);
        } else if (this.getWorld().isAir(feet.down())) {
            yVel = Math.max(yVel - 0.045D, -0.18D);
        } else {
            yVel *= 0.45D;
        }

        this.setVelocity(dx * speed, yVel, dz * speed);
        this.lookAtXZ(targetX, targetZ);
    }


    private void lookAtXZ(double x, double z) {
        double dx = x - this.getX();
        double dz = z - this.getZ();
        if (dx * dx + dz * dz > 0.001D) {
            this.setYaw(-((float) MathHelper.atan2(dx, dz)) * (180F / (float) Math.PI));
            this.bodyYaw = this.getYaw();
        }
    }

    @Nullable
    private BlockPos findHorizontalLogSeatNear(BlockPos origin, int radius) {
        for (int y = -2; y <= 2; y++) {
            for (int r = 0; r <= radius; r++) {
                for (int x = -r; x <= r; x++) {
                    for (int z = -r; z <= r; z++) {
                        if (r > 0 && Math.abs(x) != r && Math.abs(z) != r) continue;
                        BlockPos log = origin.add(x, y, z);
                        BlockState state = this.getWorld().getBlockState(log);
                        if (state.isIn(BlockTags.LOGS) && state.contains(PillarBlock.AXIS) && state.get(PillarBlock.AXIS) != Direction.Axis.Y && this.getWorld().isAir(log.up())) {
                            BlockPos seat = log.up();
                            if (!this.isLogSeatOccupiedByAnotherPixie(seat)) return log;
                        }
                    }
                }
            }
        }
        return null;
    }

    private boolean isLogSeatOccupiedByAnotherPixie(@Nullable BlockPos seatTargetPos) {
        if (seatTargetPos == null) return false;
        Vec3d seatCenter = Vec3d.ofBottomCenter(seatTargetPos);
        List<PixieEntity> nearbyPixies = this.getWorld().getEntitiesByClass(PixieEntity.class, new net.minecraft.util.math.Box(seatTargetPos.getX(), seatTargetPos.getY(), seatTargetPos.getZ(), seatTargetPos.getX() + 1, seatTargetPos.getY() + 1, seatTargetPos.getZ() + 1).expand(0.95D),
                pixie -> pixie != this && pixie.isAlive() && pixie.getSocialState() == SOCIAL_LOG_REST);
        for (PixieEntity pixie : nearbyPixies) {
            if (pixie.socialTargetPos != null && pixie.socialTargetPos.equals(seatTargetPos)) return true;
            double dx = pixie.getX() - seatCenter.x;
            double dz = pixie.getZ() - seatCenter.z;
            if (dx * dx + dz * dz < 0.72D) return true;
        }
        return false;
    }

    @Nullable
    private BlockPos findPondReflectionSpotNear(BlockPos origin, int radius) {
        BlockPos water = this.findNearbyWaterBlock(origin, radius);
        if (water == null) return null;
        for (Direction direction : Direction.Type.HORIZONTAL) {
            BlockPos base = water.offset(direction);
            for (int dy = 0; dy <= 2; dy++) {
                BlockPos stand = base.up(dy);
                if (this.isGoodGroundStandSpot(stand)) return stand;
            }
        }
        return null;
    }

    @Nullable
    private BlockPos findNearbyWaterBlock(BlockPos origin, int radius) {
        for (int y = -4; y <= 3; y++) {
            for (int r = 1; r <= radius; r++) {
                for (int x = -r; x <= r; x++) {
                    for (int z = -r; z <= r; z++) {
                        if (Math.abs(x) != r && Math.abs(z) != r) continue;
                        BlockPos pos = origin.add(x, y, z);
                        FluidState fluid = this.getWorld().getFluidState(pos);
                        if (fluid.getFluid() == Fluids.WATER || fluid.getFluid() == Fluids.FLOWING_WATER) return pos;
                    }
                }
            }
        }
        return null;
    }

    @Nullable
    private BlockPos findFlowerNear(BlockPos origin, int radius) {
        for (int y = -2; y <= 3; y++) {
            for (int r = 1; r <= radius; r++) {
                for (int x = -r; x <= r; x++) {
                    for (int z = -r; z <= r; z++) {
                        if (Math.abs(x) != r && Math.abs(z) != r) continue;
                        BlockPos pos = origin.add(x, y, z);
                        if (this.getWorld().getBlockState(pos).isIn(BlockTags.FLOWERS)) return pos;
                    }
                }
            }
        }
        return null;
    }

    @Nullable
    private BlockPos findHideSpotNear(BlockPos origin, int radius) {
        Direction[] dirs = new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
        for (int y = -1; y <= 2; y++) {
            for (int r = 2; r <= radius; r++) {
                for (int x = -r; x <= r; x++) {
                    for (int z = -r; z <= r; z++) {
                        if (Math.abs(x) != r && Math.abs(z) != r) continue;
                        BlockPos cover = origin.add(x, y, z);
                        Direction d = dirs[this.random.nextInt(dirs.length)];
                        BlockPos stand = cover.offset(d);
                        if (!this.getWorld().getBlockState(cover).isAir() && this.getWorld().getBlockState(cover).isSolidBlock(this.getWorld(), cover) && this.isGoodGroundStandSpot(stand)) return stand;
                    }
                }
            }
        }
        return null;
    }

    @Nullable
    private BlockPos findStandSpotNear(BlockPos center, int radius) {
        for (Direction direction : Direction.Type.HORIZONTAL) {
            BlockPos stand = center.offset(direction);
            if (this.isGoodGroundStandSpot(stand)) return stand;
        }
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                BlockPos stand = center.add(x, 0, z);
                if (this.isGoodGroundStandSpot(stand)) return stand;
            }
        }
        return null;
    }

    private boolean isGoodGroundStandSpot(BlockPos pos) {
        return this.getWorld().isAir(pos) && !this.getWorld().isAir(pos.down()) && this.getWorld().getBlockState(pos.down()).isSolidBlock(this.getWorld(), pos.down());
    }

    public static BlockPos findAnyPixieHouse(Entity entity, World world, int radius) {
        BlockPos origin = entity.getBlockPos();
        for (int y = -8; y <= 8; y++) {
            for (int r = 0; r <= radius; r++) {
                for (int x = -r; x <= r; x++) {
                    for (int z = -r; z <= r; z++) {
                        if (r > 0 && Math.abs(x) != r && Math.abs(z) != r) continue;
                        BlockPos pos = origin.add(x, y, z);
                        if (world.getBlockEntity(pos) instanceof PixieHouseBlockEntity) return pos;
                    }
                }
            }
        }
        return null;
    }

    private void updateWildHouseAnchor() {
        if (this.isTamed() || this.getTarget() != null || this.getSocialState() != SOCIAL_NONE) return;
        if (this.homeHousePos == null || !(this.getWorld().getBlockEntity(this.homeHousePos) instanceof PixieHouseBlockEntity)) {
            if ((this.age + this.getId()) % 80 != 0) return;
            BlockPos found = PixieEntity.findAnyPixieHouse(this, this.getWorld(), 32);
            if (found != null) this.homeHousePos = found.toImmutable();
        }
        if (this.homeHousePos == null) return;
        double dist = this.squaredDistanceTo(Vec3d.ofCenter(this.homeHousePos));
        if (dist > 30.0D * 30.0D) {
            this.setPixieSitting(false);
            this.getMoveControl().moveTo(this.homeHousePos.getX() + 0.5D, this.homeHousePos.getY() + 1.25D, this.homeHousePos.getZ() + 0.5D, 0.38D);
        } else if (dist > 22.0D * 22.0D && !this.getMoveControl().isMoving() && this.random.nextInt(18) == 0) {
            BlockPos target = this.findWildHouseWanderTarget();
            if (target != null) this.getMoveControl().moveTo(target.getX() + 0.5D, target.getY() + 0.8D, target.getZ() + 0.5D, 0.26D);
        }
    }

    @Nullable
    private BlockPos findWildHouseWanderTarget() {
        if (this.homeHousePos == null) return null;
        for (int i = 0; i < 12; i++) {
            int x = this.homeHousePos.getX() + this.random.nextInt(41) - 20;
            int z = this.homeHousePos.getZ() + this.random.nextInt(41) - 20;
            BlockPos pos = PixieEntity.getPositionRelativetoGround(this, this.getWorld(), x, z, this.random);
            if (this.getWorld().isAir(pos)) return pos;
        }
        return null;
    }


    public boolean isHomeMode() {
        return this.getCommand() == COMMAND_HOME;
    }

    private boolean tryBindHomeHouse(PlayerEntity player) {
        BlockPos found = PixieEntity.findAnyPixieHouse(this, this.getWorld(), 8);
        if (found != null && this.squaredDistanceTo(Vec3d.ofCenter(found)) <= 81.0D) {
            this.homeHousePos = found.toImmutable();
            return true;
        }
        return false;
    }

    private boolean shouldLeaveShoulderBecauseOwnerIsInWater(PlayerEntity owner) {
        return owner.isTouchingWater() || owner.isSubmergedInWater() || owner.isSwimming();
    }

    private boolean canActAsCompanionFor(PlayerEntity owner) {
        return this.isTamed() && this.isOwner(owner) && this.getAffinity() >= MIN_AFFINITY_FOR_COMMANDS && this.getFamiliarity() >= MIN_FAMILIARITY_FOR_TAMING;
    }

    private void dismountFromShoulder(PlayerEntity owner, boolean sitAfterDismount) {
        this.stopRiding();
        this.setShoulderSlot(-1);
        this.noClip = false;
        this.setNoGravity(false);

        float yawRad = owner.bodyYaw * ((float) Math.PI / 180F);
        double rightX = Math.cos(yawRad);
        double rightZ = Math.sin(yawRad);
        double side = this.getRandom().nextBoolean() ? 1.0D : -1.0D;

        this.refreshPositionAfterTeleport(owner.getX() + rightX * side * 0.75D, owner.getY() + 0.15D, owner.getZ() + rightZ * side * 0.75D);
        this.setVelocity(Vec3d.ZERO);
        this.setCommand(sitAfterDismount ? COMMAND_SIT : COMMAND_FOLLOW);
        this.setPixieSitting(sitAfterDismount);
        this.defenseModeTicks = 0;
        this.returnToShoulderCooldown = sitAfterDismount ? 200 : 80;
        this.shoulderCrouchTicks = 0;
        this.shouldReturnToShoulder = false;
    }

    private void updateShoulderSupport(PlayerEntity owner) {
        int affinity = this.getAffinity();
        if (affinity < MIN_AFFINITY_FOR_MINOR_SUPPORT) {
            return;
        }
        int amplifier = affinity >= 90 ? 2 : affinity >= 65 ? 1 : 0;
        if (this.age % 60 == 0) {
            owner.addStatusEffect(new StatusEffectInstance(this.positivePotions[this.getColor()], 100, amplifier, false, false));
            if (affinity >= 65) {
                owner.addStatusEffect(new StatusEffectInstance(StatusEffects.REGENERATION, 80, 0, false, false));
            }
        }
        if (this.combatSupportCooldown > 0) {
            this.combatSupportCooldown--;
        }
    }

    private void updateOwnerDamageDefenseMode() {
        LivingEntity ownerEntity = this.getOwner();
        if (!(ownerEntity instanceof PlayerEntity owner) || !this.isOwner(owner)) {
            return;
        }

        int hurtTime = owner.hurtTime;
        boolean ownerJustTookDamage = hurtTime > 0 && this.lastOwnerHurtTime <= 0;
        this.lastOwnerHurtTime = hurtTime;

        if (ownerJustTookDamage && this.isOnOwnerShoulder() && this.getAffinity() >= MIN_AFFINITY_FOR_COMBAT_SUPPORT) {
            this.jumpFromShoulderToDefend(owner);
        }

        if (this.defenseModeTicks > 0) {
            this.defenseModeTicks--;
            this.tryDefenseAction(owner);
        }

        if (this.returnToShoulderCooldown > 0) {
            this.returnToShoulderCooldown--;
        }
    }

    private void jumpFromShoulderToDefend(PlayerEntity owner) {
        this.stopRiding();
        this.noClip = false;
        this.setCommand(COMMAND_FOLLOW);
        this.setPixieSitting(false);
        this.shoulderCrouchTicks = 0;

        Vec3d look = owner.getRotationVec(1.0F);
        Vec3d right = new Vec3d(-look.z, 0, look.x).normalize();
        if (right.lengthSquared() < 0.01D) {
            right = new Vec3d(1, 0, 0);
        }

        double side = this.getRandom().nextBoolean() ? 1.0D : -1.0D;
        this.refreshPositionAfterTeleport(owner.getX() + right.x * side * 0.8D, owner.getY() + 1.1D, owner.getZ() + right.z * side * 0.8D);
        this.setVelocity(right.multiply(side * 0.12D).add(0, 0.08D, 0));

        this.defenseModeTicks = 160;
        this.returnToShoulderCooldown = 180;
        this.shouldReturnToShoulder = true;
        this.combatSupportCooldown = Math.min(this.combatSupportCooldown, 20);
    }

    private void tryDefenseAction(PlayerEntity owner) {
        if (this.combatSupportCooldown > 0) {
            this.combatSupportCooldown--;
            return;
        }

        LivingEntity target = owner.getAttacker();
        if (target == null || !target.isAlive() || target.squaredDistanceTo(owner) > 256.0D || target == owner || this.isTeammate(target)) {
            target = null;
            for (LivingEntity nearby : this.getWorld().getEntitiesByClass(LivingEntity.class, owner.getBoundingBox().expand(12.0D), entity -> entity != owner && entity != this && entity.isAlive() && !this.isTeammate(entity))) {
                target = nearby;
                break;
            }
        }

        if (target == null) {
            return;
        }

        int affinity = this.getAffinity();
        int amplifier = affinity >= 90 ? 2 : affinity >= 75 ? 1 : 0;
        target.addStatusEffect(new StatusEffectInstance(this.negativePotions[this.getColor()], 100, amplifier, false, false));

        if (affinity >= 90) {
            Vec3d dir = target.getPos().add(0, target.getHeight() * 0.5D, 0).subtract(this.getPos().add(0, this.getHeight() * 0.5D, 0)).normalize();
            PixieChargeEntity charge = new PixieChargeEntity(IafEntities.PIXIE_CHARGE.get(), this.getWorld(), owner, dir.x, dir.y, dir.z);
            charge.refreshPositionAfterTeleport(owner.getX(), owner.getEyeY() - 0.2D, owner.getZ());
            this.getWorld().spawnEntity(charge);
        }

        this.combatSupportCooldown = affinity >= 90 ? 50 : 70;
    }

    private void updateReturnToShoulder() {
        // Hiro fix: home/sit commands are explicit player orders and must never auto-teleport/move back to shoulder.
        if (this.isHomeMode() || this.isPixieSitting()) {
            this.shouldReturnToShoulder = false;
            return;
        }
        if (!this.shouldReturnToShoulder || this.hasVehicle() || this.isOnOwnerShoulder() || this.defenseModeTicks > 0 || this.returnToShoulderCooldown > 0) {
            return;
        }

        LivingEntity ownerEntity = this.getOwner();
        if (!(ownerEntity instanceof PlayerEntity owner) || !this.canActAsCompanionFor(owner) || this.shouldLeaveShoulderBecauseOwnerIsInWater(owner)) {
            this.returnToShoulderCooldown = 80;
            return;
        }

        if (this.squaredDistanceTo(owner) > 9.0D) {
            this.getMoveControl().moveTo(owner.getX(), owner.getEyeY(), owner.getZ(), 0.35D);
            return;
        }

        if (this.countOwnerShoulderPixies(owner) < 2) {
            if (this.mountOnOwnerShoulder(owner)) {
                this.shouldReturnToShoulder = false;
            } else {
                this.setCommand(COMMAND_FOLLOW);
                this.setPixieSitting(false);
                this.setShoulderSlot(-1);
            }
        }
    }

    private void updateHomeMode() {
        if (!this.isTamed() || this.homeHousePos == null || !this.isHomeMode() || this.hasVehicle() || this.isOnOwnerShoulder()) {
            return;
        }
        if (this.isPixieSitting()) {
            this.setPixieSitting(false);
        }
        ItemStack held = this.getStackInHand(Hand.MAIN_HAND);
        if (PixieEntity.isPixieFlower(held) || this.carryingBerryForOwner) {
            return;
        }
        double distanceToHome = this.squaredDistanceTo(Vec3d.ofCenter(this.homeHousePos));
        if (distanceToHome > 144.0D) {
            // Walk/fly home instead of teleporting to the owner. Home mode belongs to the house, not the player.
            this.getMoveControl().moveTo(this.homeHousePos.getX() + 0.5D, this.homeHousePos.getY() + 1.2D, this.homeHousePos.getZ() + 0.5D, 0.45D);
            return;
        }
        if (!this.getMoveControl().isMoving() && this.getRandom().nextInt(35) == 0) {
            BlockPos target = this.homeHousePos.add(this.random.nextInt(13) - 6, this.random.nextInt(5) - 1, this.random.nextInt(13) - 6);
            if (this.getWorld().isAir(target)) {
                this.getMoveControl().moveTo(target.getX() + 0.5D, target.getY() + 0.8D, target.getZ() + 0.5D, 0.25D);
            }
        }
    }

    private void updatePixieBerryHarvest() {
        if (!this.isTamed() || this.getAffinity() < MIN_AFFINITY_FOR_BERRY_HELP || this.hasVehicle() || this.isOnOwnerShoulder() || this.isPixieSitting() || this.isHomeMode()) {
            this.berryHarvestTarget = null;
            this.carryingBerryForOwner = false;
            return;
        }

        LivingEntity ownerEntity = this.getOwner();
        if (!(ownerEntity instanceof PlayerEntity owner) || !this.isOwner(owner)) {
            this.berryHarvestTarget = null;
            this.carryingBerryForOwner = false;
            return;
        }

        ItemStack held = this.getStackInHand(Hand.MAIN_HAND);
        if (this.carryingBerryForOwner) {
            if (held.isEmpty()) {
                this.carryingBerryForOwner = false;
                return;
            }
            if (this.squaredDistanceTo(owner) > 2.25D) {
                this.getMoveControl().moveTo(owner.getX(), owner.getY() + owner.getHeight() * 0.65D, owner.getZ(), 0.42D);
                return;
            }
            ItemStack delivery = held.copy();
            if (owner.getInventory().insertStack(delivery)) {
                this.setStackInHand(Hand.MAIN_HAND, ItemStack.EMPTY);
            } else {
                this.dropStack(held.copy(), 0.25F);
                this.setStackInHand(Hand.MAIN_HAND, ItemStack.EMPTY);
            }
            this.carryingBerryForOwner = false;
            this.berryHarvestTarget = null;
            this.berryHarvestCooldown = 80 + this.random.nextInt(80);
            this.playSound(IafSounds.PIXIE_TAUNT.get(), 0.8F, 1.6F);
            return;
        }

        if (!held.isEmpty()) {
            return;
        }
        if (this.berryHarvestCooldown > 0) {
            this.berryHarvestCooldown--;
            return;
        }
        if (this.squaredDistanceTo(owner) > 144.0D) {
            this.berryHarvestTarget = null;
            return;
        }
        if (this.berryHarvestTarget == null || !this.isRipeBerryBlock(this.berryHarvestTarget)) {
            this.berryHarvestTarget = this.findRipeBerryBlockNear(owner.getBlockPos(), 10);
            if (this.berryHarvestTarget == null) {
                this.berryHarvestCooldown = 30;
                return;
            }
        }
        Vec3d targetCenter = Vec3d.ofCenter(this.berryHarvestTarget);
        if (this.squaredDistanceTo(targetCenter) > 2.0D) {
            this.getMoveControl().moveTo(targetCenter.x, targetCenter.y + 0.4D, targetCenter.z, 0.38D);
            return;
        }
        ItemStack harvest = this.harvestBerryBlock(this.berryHarvestTarget);
        if (!harvest.isEmpty()) {
            this.setStackInHand(Hand.MAIN_HAND, harvest);
            this.carryingBerryForOwner = true;
            this.berryHarvestTarget = null;
            this.berryHarvestCooldown = 10;
            return;
        }
        this.berryHarvestTarget = null;
        this.berryHarvestCooldown = 30;
    }

    @Nullable
    private BlockPos findRipeBerryBlockNear(BlockPos center, int radius) {
        BlockPos.Mutable mutable = new BlockPos.Mutable();
        for (int tries = 0; tries < 180; tries++) {
            int x = center.getX() + this.random.nextInt(radius * 2 + 1) - radius;
            int y = center.getY() + this.random.nextInt(9) - 4;
            int z = center.getZ() + this.random.nextInt(radius * 2 + 1) - radius;
            mutable.set(x, y, z);
            if (this.isRipeBerryBlock(mutable)) {
                return mutable.toImmutable();
            }
        }
        return null;
    }

    private boolean isRipeBerryBlock(BlockPos pos) {
        BlockState state = this.getWorld().getBlockState(pos);
        if (state.getBlock() instanceof SweetBerryBushBlock && state.contains(SweetBerryBushBlock.AGE)) {
            return state.get(SweetBerryBushBlock.AGE) >= 3;
        }
        if (state.contains(CaveVines.BERRIES)) {
            return state.get(CaveVines.BERRIES);
        }
        Identifier blockId = Registries.BLOCK.getId(state.getBlock());
        String id = blockId.getPath();
        return (id.contains("berry") || id.contains("berries")) && !state.isAir();
    }

    private ItemStack harvestBerryBlock(BlockPos pos) {
        BlockState state = this.getWorld().getBlockState(pos);
        if (state.getBlock() instanceof SweetBerryBushBlock && state.contains(SweetBerryBushBlock.AGE)) {
            int age = state.get(SweetBerryBushBlock.AGE);
            if (age < 3) {
                return ItemStack.EMPTY;
            }
            int amount = 1 + this.random.nextInt(2);
            this.getWorld().setBlockState(pos, state.with(SweetBerryBushBlock.AGE, 1), 2);
            return new ItemStack(Items.SWEET_BERRIES, amount);
        }
        if (state.contains(CaveVines.BERRIES) && state.get(CaveVines.BERRIES)) {
            this.getWorld().setBlockState(pos, state.with(CaveVines.BERRIES, false), 2);
            return new ItemStack(Items.GLOW_BERRIES, 1);
        }
        Identifier blockId = Registries.BLOCK.getId(state.getBlock());
        String id = blockId.getPath();
        if ((id.contains("berry") || id.contains("berries"))) {
            ItemStack stack = new ItemStack(state.getBlock().asItem());
            if (!stack.isEmpty()) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    private void updatePixieGardening() {
        if (!this.isTamed() || this.homeHousePos == null || !this.isHomeMode() || this.hasVehicle() || this.isOnOwnerShoulder() || this.isPixieSitting()) {
            this.gardenPlantTarget = null;
            return;
        }
        if (this.gardeningCooldown > 0) {
            this.gardeningCooldown--;
            return;
        }
        ItemStack held = this.getStackInHand(Hand.MAIN_HAND);
        if (!PixieEntity.isPixieFlower(held) || !(held.getItem() instanceof BlockItem blockItem)) {
            this.gardenPlantTarget = null;
            return;
        }
        BlockState flowerState = blockItem.getBlock().getDefaultState();
        if (Vec3d.ofCenter(this.homeHousePos).squaredDistanceTo(this.getPos()) > 121.0D) {
            this.gardenPlantTarget = null;
            this.getMoveControl().moveTo(this.homeHousePos.getX() + 0.5D, this.homeHousePos.getY() + 1.1D, this.homeHousePos.getZ() + 0.5D, 0.38D);
            return;
        }
        if (this.gardenPlantTarget == null || !this.canPlantFlowerAt(flowerState, this.gardenPlantTarget)) {
            this.gardenPlantTarget = this.findGardenPlantTarget(flowerState);
            if (this.gardenPlantTarget == null) {
                this.gardeningCooldown = 40;
                return;
            }
        }
        Vec3d targetCenter = Vec3d.ofCenter(this.gardenPlantTarget);
        if (this.squaredDistanceTo(targetCenter) > 2.0D) {
            this.getMoveControl().moveTo(targetCenter.x, targetCenter.y + 0.35D, targetCenter.z, 0.28D);
            return;
        }
        if (this.canPlantFlowerAt(flowerState, this.gardenPlantTarget)) {
            this.getWorld().setBlockState(this.gardenPlantTarget, flowerState, 3);
            held.decrement(1);
            if (held.isEmpty()) {
                this.setStackInHand(Hand.MAIN_HAND, ItemStack.EMPTY);
            }
            this.gardenPlantTarget = null;
            this.gardeningCooldown = 100 + this.random.nextInt(80);
            this.playSound(IafSounds.PIXIE_TAUNT.get(), 1F, 1.5F);
            return;
        }
        this.gardenPlantTarget = null;
        this.gardeningCooldown = 20;
    }

    @Nullable
    private BlockPos findGardenPlantTarget(BlockState flowerState) {
        if (this.homeHousePos == null) {
            return null;
        }
        for (int i = 0; i < 64; i++) {
            int x = this.homeHousePos.getX() + this.random.nextInt(17) - 8;
            int z = this.homeHousePos.getZ() + this.random.nextInt(17) - 8;
            for (int y = this.homeHousePos.getY() - 3; y <= this.homeHousePos.getY() + 4; y++) {
                BlockPos plantPos = new BlockPos(x, y, z);
                if (this.canPlantFlowerAt(flowerState, plantPos)) {
                    return plantPos.toImmutable();
                }
            }
        }
        return null;
    }

    private boolean canPlantFlowerAt(BlockState flowerState, BlockPos plantPos) {
        if (plantPos == null || this.homeHousePos == null) {
            return false;
        }
        if (Vec3d.ofCenter(this.homeHousePos).squaredDistanceTo(Vec3d.ofCenter(plantPos)) > 8.75D * 8.75D) {
            return false;
        }
        return this.getWorld().isAir(plantPos) && flowerState.canPlaceAt(this.getWorld(), plantPos);
    }


    class AIMoveControl extends MoveControl {
        public AIMoveControl(PixieEntity pixie) {
            super(pixie);
        }

        @Override
        public void tick() {
            if (PixieEntity.this.isPixieSitting() && !PixieEntity.this.isOnOwnerShoulder()) {
                this.state = State.WAIT;
                PixieEntity.this.updateSittingLanding();
                return;
            }
            float speedMod = 1;
            if (PixieEntity.this.slowSpeed) speedMod = 2F;
            if (this.state == State.MOVE_TO) {
                if (PixieEntity.this.horizontalCollision) {
                    PixieEntity.this.setYaw(this.entity.getYaw() + 180.0F);
                    speedMod = 0.1F;
                    BlockPos target = PixieEntity.getPositionRelativetoGround(PixieEntity.this, PixieEntity.this.getWorld(), PixieEntity.this.getX() + PixieEntity.this.random.nextInt(15) - 7, PixieEntity.this.getZ() + PixieEntity.this.random.nextInt(15) - 7, PixieEntity.this.random);
                    this.targetX = target.getX();
                    this.targetY = target.getY();
                    this.targetZ = target.getZ();
                }
                double d0 = this.targetX - PixieEntity.this.getX();
                double d1 = this.targetY - PixieEntity.this.getY();
                double d2 = this.targetZ - PixieEntity.this.getZ();
                double d3 = d0 * d0 + d1 * d1 + d2 * d2;
                d3 = Math.sqrt(d3);

                if (d3 < PixieEntity.this.getBoundingBox().getAverageSideLength()) {
                    this.state = State.WAIT;
                    PixieEntity.this.setVelocity(PixieEntity.this.getVelocity().multiply(0.5D, 0.5D, 0.5D));
                } else {
                    PixieEntity.this.setVelocity(PixieEntity.this.getVelocity().add(d0 / d3 * 0.05D * this.speed * speedMod, d1 / d3 * 0.05D * this.speed * speedMod, d2 / d3 * 0.05D * this.speed * speedMod));

                    if (PixieEntity.this.getTarget() == null) {
                        PixieEntity.this.setYaw(-((float) MathHelper.atan2(PixieEntity.this.getVelocity().x, PixieEntity.this.getVelocity().z)) * (180F / (float) Math.PI));
                        PixieEntity.this.bodyYaw = PixieEntity.this.getYaw();
                    } else {
                        double d4 = PixieEntity.this.getTarget().getX() - PixieEntity.this.getX();
                        double d5 = PixieEntity.this.getTarget().getZ() - PixieEntity.this.getZ();
                        PixieEntity.this.setYaw(-((float) MathHelper.atan2(d4, d5)) * (180F / (float) Math.PI));
                        PixieEntity.this.bodyYaw = PixieEntity.this.getYaw();
                    }
                }
            }
        }
    }


}