package com.iafenvoy.iceandfire.entity.ai;

import com.iafenvoy.iceandfire.data.DragonType;
import com.iafenvoy.iceandfire.entity.DragonBaseEntity;
import com.iafenvoy.iceandfire.entity.GorgonEntity;
import com.iafenvoy.iceandfire.registry.IafDragonTypes;
import com.iafenvoy.iceandfire.registry.IafEntities;
import com.iafenvoy.iceandfire.registry.tag.IafEntityTags;
import net.minecraft.block.AbstractChestBlock;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class HiroDragonEcologyManager {
    private HiroDragonEcologyManager() {}

    public static final String MODE_NONE = "";
    public static final String MODE_FLYBY = "flyby";
    public static final String MODE_MIGRATION = "migration";
    public static final String MODE_FLOCK_LEADER = "flock_leader";
    public static final String MODE_FLOCK_FOLLOWER = "flock_follower";
    public static final String MODE_YOUNG_RAID = "young_raid";
    public static final String MODE_FLEE = "flee";
    public static final String MODE_HOARD_ATTACK = "hoard_attack";

    public static final int TAMED_NORMAL = 0;
    public static final int TAMED_HOME_PATROL = 1;
    public static final int TAMED_GIFT_HUNT = 2;

    private static final Map<String, Map<BlockPos, Integer>> HOARDS = new HashMap<>();
    private static int serverTickCounter = 0;

    private static final int YOUNG_RAID_AREA_COOLDOWN = 20 * 60 * 60;
    private static final int HOARD_ATTACK_AREA_COOLDOWN = 20 * 60 * 60; // long cooldown: treasure raids must feel rare.

    public static void serverTick(MinecraftServer server) {
        serverTickCounter++;
        if (serverTickCounter % 200 != 0) return;

        for (ServerWorld world : server.getWorlds()) {
            if (world.getPlayers().isEmpty()) continue;
            // Natural ecology rolls are intentionally slow and per-world, not per-dragon.
            if (serverTickCounter % 6000 == 0) {
                int consideredPlayers = 0;
                for (ServerPlayerEntity player : world.getPlayers()) {
                    if (player.isCreative() || player.isSpectator()) continue;
                    // Rotate the chosen player instead of multiplying event frequency by player count.
                    int candidate = Math.floorMod(serverTickCounter / 6000, world.getPlayers().size());
                    if (world.getPlayers().indexOf(player) != candidate || consideredPlayers++ > 0) continue;
                    // Minezinho 2026-11-30: dragons now come from Book of Dragons; Ice and Fire dragon events are off
                    // unless dragon.ecologyDragonEvents is enabled.
                    final boolean dragonEvents = com.iafenvoy.iceandfire.config.IafCommonConfig.INSTANCE.dragon.ecologyDragonEvents.getValue();
                    int score = HiroMineralResonance.scorePlayerInventory(player);
                    if (dragonEvents && score >= HiroMineralResonance.BEACON && world.random.nextInt(5) == 0 && !hasWildDragonNear(player, 160.0D)) spawnFlybyNearPlayer(player, randomDragonType(world), true);
                    // Ambient flybys should happen sometimes even without wealth: visible world life, not a constant attack.
                    if (dragonEvents && world.random.nextInt(10) == 0 && !hasWildDragonNear(player, 170.0D)) spawnFlybyNearPlayer(player, randomDragonType(world), false);
                    // A sheep abduction is a rare event, with both local and world-wide persisted cooldowns.
                    if (dragonEvents && world.random.nextInt(16) == 0) trySpawnYoungRaidNearPlayer(player, null, false);

                    // Wealth in a chest must be discovered near active players, never by scanning unloaded worlds.
                    // This keeps the system server-safe and turns concentrated diamonds/netherite into living risk.
                    BlockPos hoard = findDangerousHoardAround(world, player.getBlockPos(), 14);
                    if (hoard != null && isAreaReady(world, hoard, "hoard")) {
                        int hoardScore = scanHoard(world, hoard, true);
                        if (hoardScore >= HiroMineralResonance.BEACON && world.random.nextInt(12) == 0 && noGorgonNear(world, hoard, 96.0D)) {
                            spawnGorgonNearHoard(world, hoard);
                            setAreaCooldown(world, hoard, "hoard", HOARD_ATTACK_AREA_COOLDOWN / 2);
                        } else if (dragonEvents && world.random.nextInt(hoardScore >= HiroMineralResonance.BEACON ? 4 : 7) == 0) {
                            DragonBaseEntity raider = spawnHoardAttack(world, hoard, randomDragonType(world));
                            if (raider != null) setAreaCooldown(world, hoard, "hoard", HOARD_ATTACK_AREA_COOLDOWN);
                        }
                    }

                    if (dragonEvents && world.random.nextInt(32) == 0 && !hasWildDragonNear(player, 180.0D)) spawnMigrationPairNearPlayer(player, randomDragonType(world));
                    if (dragonEvents && world.random.nextInt(120) == 0 && !hasWildDragonNear(player, 220.0D)) spawnFlockNearPlayer(player, randomDragonType(world));
                }
            }
        }
    }

    public static void updateDragonTick(DragonBaseEntity dragon) {
        if (dragon == null || dragon.getWorld().isClient) return;
        dragon.hiroModeTicks++;

        if (dragon.hiroFleeTicks > 0) dragon.hiroFleeTicks--;
        if (dragon.hiroDropPreyCooldown > 0) dragon.hiroDropPreyCooldown--;
        if (dragon.hiroHoardCooldown > 0) dragon.hiroHoardCooldown--;

        dragon.updateHiroCarriedPrey();
        tickNaturalCourtship(dragon);

        if (dragon.isTamed()) {
            // Domesticated dragons never keep wild event state.
            if (!dragon.hiroEcologyMode.isEmpty()) {
                dragon.hiroEcologyMode = MODE_NONE;
                dragon.hiroTargetUuid = null;
                dragon.hiroHoardTargetPos = null;
            }
            return;
        }

        if (MODE_FLYBY.equals(dragon.hiroEcologyMode) || MODE_MIGRATION.equals(dragon.hiroEcologyMode) || MODE_FLOCK_LEADER.equals(dragon.hiroEcologyMode)) {
            keepDragonOnHighRoute(dragon);
            if (dragon.hiroModeTicks > 20 * 140 && dragon.getTarget() == null && dragon.getHiroCarriedPrey() == null && !HiroTreasureCarry.hasTreasure(dragon) && !dragon.isInLove() && !dragon.hasImmersiveNest()) {
                dragon.remove(Entity.RemovalReason.DISCARDED);
            }
        }

        if (MODE_FLOCK_FOLLOWER.equals(dragon.hiroEcologyMode)) {
            followFlockLeader(dragon);
            if (dragon.hiroModeTicks > 20 * 160 && dragon.getTarget() == null && dragon.getHiroCarriedPrey() == null) {
                dragon.remove(Entity.RemovalReason.DISCARDED);
            }
        }

        if (MODE_HOARD_ATTACK.equals(dragon.hiroEcologyMode) && dragon.hiroHoardTargetPos != null) {
            flyToHoardAndRaid(dragon, dragon.hiroHoardTargetPos);
        }

        if (MODE_FLEE.equals(dragon.hiroEcologyMode)) {
            keepDragonOnHighRoute(dragon);
            if (dragon.hiroModeTicks > 20 * 55 && dragon.getTarget() == null && dragon.getHiroCarriedPrey() == null) {
                dragon.remove(Entity.RemovalReason.DISCARDED);
            }
        }

        if (MODE_YOUNG_RAID.equals(dragon.hiroEcologyMode) && dragon.hiroModeTicks > 20 * 55 && dragon.getHiroCarriedPrey() == null) {
            // Failsafe: if the sheep grab failed, the dragon must not loiter around the player/farm forever.
            forceDragonLeaveArea(dragon, 70.0D, 210.0D, 20 * 45, MODE_FLEE);
        }
    }

    public static void forceDragonLeaveArea(DragonBaseEntity dragon, double heightGain, double distance, int ticks, String mode) {
        if (dragon == null) return;
        Vec3d direction = dragon.getRotationVec(1.0F);
        Vec3d flat = new Vec3d(direction.x, 0.0D, direction.z);
        if (flat.lengthSquared() < 0.01D) flat = new Vec3d(1.0D, 0.0D, 0.0D);
        dragon.setTarget(null);
        dragon.setBreathingFire(false);
        dragon.hiroTargetUuid = null;
        dragon.hiroFleeTicks = ticks;
        dragon.setFlying(true);
        dragon.setHovering(false);
        dragon.setHiroFlyTarget(dragon.getPos().add(flat.normalize().multiply(distance)).add(0.0D, heightGain, 0.0D), ticks, mode == null ? MODE_FLEE : mode);
    }

    private static void keepDragonOnHighRoute(DragonBaseEntity dragon) {
        Vec3d target = dragon.getHiroFlyTarget();
        if (target == null) return;
        dragon.setSleeping(false);
        dragon.setFlying(true);
        dragon.setHovering(false);
        if (dragon.hiroModeTicks % 40 == 0) dragon.flightManager.setFlightTarget(target);
    }

    private static void followFlockLeader(DragonBaseEntity dragon) {
        if (!(dragon.getWorld() instanceof ServerWorld serverWorld) || dragon.hiroTargetUuid == null) return;
        Entity entity = serverWorld.getEntity(dragon.hiroTargetUuid);
        if (!(entity instanceof DragonBaseEntity leader) || leader.isRemoved()) {
            dragon.hiroEcologyMode = MODE_FLYBY;
            return;
        }
        double angle = (dragon.hiroFormationIndex * 57.0D + dragon.age * 1.2D) * Math.PI / 180.0D;
        double radius = 18.0D + (dragon.hiroFormationIndex % 4) * 7.0D;
        Vec3d target = leader.getPos().add(Math.cos(angle) * radius, -4.0D + (dragon.hiroFormationIndex % 3) * 4.0D, Math.sin(angle) * radius);
        dragon.setSleeping(false);
        dragon.setFlying(true);
        dragon.setHovering(false);
        if (dragon.hiroModeTicks % 20 == 0) dragon.flightManager.setFlightTarget(target);
    }

    private static void flyToHoardAndRaid(DragonBaseEntity dragon, BlockPos pos) {
        if (!(dragon.getWorld() instanceof ServerWorld world)) return;
        if (dragon.hiroHoardCooldown > 0) return;

        Inventory inventory = getHoardInventory(world, pos);
        if (inventory == null || HiroMineralResonance.scoreInventory(inventory) < HiroMineralResonance.DANGEROUS) {
            dragon.hiroEcologyMode = MODE_NONE;
            dragon.hiroHoardTargetPos = null;
            dragon.setBreathingFire(false);
            return;
        }

        dragon.setSleeping(false);
        dragon.setFlying(true);
        dragon.setHovering(false);

        Vec3d chest = Vec3d.ofCenter(pos);
        Vec3d flatToChest = new Vec3d(chest.x - dragon.getX(), 0.0D, chest.z - dragon.getZ());
        if (flatToChest.lengthSquared() < 1.0D) flatToChest = new Vec3d(dragon.getRotationVec(1.0F).x, 0.0D, dragon.getRotationVec(1.0F).z);
        if (flatToChest.lengthSquared() < 1.0D) flatToChest = new Vec3d(1.0D, 0.0D, 0.0D);
        Vec3d direction = flatToChest.normalize();

        // Cinematic raid path: the dragon approaches high, dives across the chest, breathes on the hoard,
        // then rips the treasure open. This is intentionally deterministic for debug/hoard attacks:
        // if the chest really is rich enough, the attack should not miss because the dragon hovered weirdly.
        Vec3d diveStart = chest.subtract(direction.multiply(58.0D)).add(0.0D, 32.0D + dragon.getDragonStage() * 5.0D, 0.0D);
        Vec3d strafeEnd = chest.add(direction.multiply(12.0D)).add(0.0D, 6.0D, 0.0D);
        double distanceSq = dragon.squaredDistanceTo(chest);

        if (distanceSq > 92.0D * 92.0D) {
            dragon.setBreathingFire(false);
            if (dragon.age % 20 == 0) dragon.flightManager.setFlightTarget(diveStart);
            return;
        }

        if (dragon.age % 8 == 0) dragon.flightManager.setFlightTarget(strafeEnd);
        // Reach the hoard before removing stacks. Burning the chest first can destroy its inventory.
        dragon.setBreathingFire(false);

        // After a few seconds of rasante/breath, force the actual raid. The breath makes the scene visible;
        // raidHoardBlock moves valuable stacks away and breaks the chest so the gameplay result is guaranteed.
        if (distanceSq < 24.0D * 24.0D) {
            if (raidHoardBlock(dragon, pos)) {
                dragon.hiroHoardCooldown = 20 * 20;
                dragon.hiroHoardTargetPos = null;
                dragon.setBreathingFire(false);
                dragon.hiroEcologyMode = MODE_FLYBY;
                if (!HiroTreasureCarry.hasTreasure(dragon)) dragon.setHiroFlyTarget(strafeEnd.add(direction.multiply(100.0D)).add(0.0D, 40.0D, 0.0D), 20 * 80, MODE_FLYBY);
            } else {
                dragon.hiroEcologyMode = MODE_NONE;
                dragon.hiroHoardTargetPos = null;
                dragon.setBreathingFire(false);
            }
        }
    }

    private static void performHoardRakeBreath(DragonBaseEntity dragon, BlockPos pos) {
        if (!(dragon.getWorld() instanceof ServerWorld world)) return;
        Vec3d aim = Vec3d.ofCenter(pos).add(0.0D, 0.75D, 0.0D);
        dragon.getLookControl().lookAt(aim.x, aim.y, aim.z, 180.0F, 180.0F);
        dragon.burnProgress = Math.min(45, dragon.burnProgress + 4);
        dragon.fireBreathTicks = Math.max(dragon.fireBreathTicks, 28);
        dragon.setBreathingFire(true);
        dragon.breathAttack(aim.x, aim.y, aim.z, false);
        scorchHoardArea(world, pos, 2);
    }

    private static void scorchHoardArea(ServerWorld world, BlockPos pos, int radius) {
        if (!world.isChunkLoaded(pos) || !world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)) return;
        for (BlockPos scan : BlockPos.iterate(pos.add(-radius, -1, -radius), pos.add(radius, 1, radius))) {
            BlockPos p = scan.toImmutable();
            if (!world.isChunkLoaded(p)) continue;
            if (p.getManhattanDistance(pos) > radius + 1) continue;
            BlockPos firePos = p.up();
            if (!world.getBlockState(p).isAir() && world.getBlockState(firePos).isAir() && Blocks.FIRE.getDefaultState().canPlaceAt(world, firePos)) {
                world.setBlockState(firePos, Blocks.FIRE.getDefaultState(), 3);
            }
        }
    }

    public static boolean isAirshipLike(Entity entity) {
        if (entity == null) return false;
        String name = entity.getClass().getName().toLowerCase(Locale.ROOT);
        return name.contains("aeronautic") || name.contains("airship") || name.contains("contraption") || name.contains("sable") || name.contains("valkyrien");
    }

    public static DragonType randomDragonType(ServerWorld world) {
        int r = world.random.nextInt(3);
        return r == 0 ? IafDragonTypes.FIRE : r == 1 ? IafDragonTypes.ICE : IafDragonTypes.LIGHTNING;
    }

    public static DragonBaseEntity spawnDragon(ServerWorld world, DragonType type, Vec3d pos, int stage, boolean male) {
        if (!world.isChunkLoaded(BlockPos.ofFloored(pos))) return null;
        DragonBaseEntity dragon = createDragon(world, type);
        if (dragon == null) return null;
        dragon.refreshPositionAndAngles(pos.x, pos.y, pos.z, world.random.nextFloat() * 360.0F, 0.0F);
        dragon.initialize(world, world.getLocalDifficulty(BlockPos.ofFloored(pos)), SpawnReason.EVENT, null);
        dragon.setGender(male);
        dragon.setAgeInDays(ageForStage(stage));
        dragon.setHunger(70);
        dragon.setSleeping(false);
        dragon.setFlying(true);
        dragon.setHovering(false);
        return world.spawnEntity(dragon) ? dragon : null;
    }

    public static DragonBaseEntity createDragon(ServerWorld world, DragonType type) {
        EntityType<? extends DragonBaseEntity> entityType;
        if (type == IafDragonTypes.ICE) entityType = IafEntities.ICE_DRAGON.get();
        else if (type == IafDragonTypes.LIGHTNING) entityType = IafEntities.LIGHTNING_DRAGON.get();
        else entityType = IafEntities.FIRE_DRAGON.get();
        return entityType.create(world);
    }

    private static int ageForStage(int stage) {
        return switch (MathHelper.clamp(stage, 1, 5)) {
            case 1 -> 12;
            case 2 -> 34;
            case 3 -> 58;
            case 4 -> 84;
            default -> 112;
        };
    }

    public static DragonBaseEntity spawnFlybyNearPlayer(ServerPlayerEntity player, DragonType type, boolean highThreat) {
        ServerWorld world = (ServerWorld) player.getWorld();
        double angle = world.random.nextDouble() * Math.PI * 2.0D;
        // Keep within common 10-12 chunk simulation/view ranges. Too far = pretty idea, frozen entity.
        double spawnDistance = highThreat ? 132.0D : 116.0D;
        double passDistance = highThreat ? 72.0D : 88.0D;
        double endDistance = highThreat ? 310.0D : 260.0D;
        int y = MathHelper.clamp((int) player.getY() + 35 + world.random.nextInt(42), 150, 300);
        Vec3d start = player.getPos().add(Math.cos(angle) * spawnDistance, y - player.getY(), Math.sin(angle) * spawnDistance);
        Vec3d end = player.getPos().add(Math.cos(angle + Math.PI) * endDistance, y + world.random.nextInt(30) - 15 - player.getY(), Math.sin(angle + Math.PI) * endDistance);
        DragonBaseEntity dragon = spawnDragon(world, type, start, highThreat ? 4 : 3 + world.random.nextInt(2), world.random.nextBoolean());
        if (dragon != null) {
            dragon.setHiroFlyTarget(end, 20 * 120, MODE_FLYBY);
            dragon.flightManager.setFlightTarget(player.getPos().add(Math.cos(angle + Math.PI / 2.0D) * passDistance, y - player.getY(), Math.sin(angle + Math.PI / 2.0D) * passDistance));
        }
        return dragon;
    }

    public static void spawnMigrationPairNearPlayer(ServerPlayerEntity player, DragonType type) {
        ServerWorld world = (ServerWorld) player.getWorld();
        double angle = world.random.nextDouble() * Math.PI * 2.0D;
        int y = MathHelper.clamp((int) player.getY() + 45 + world.random.nextInt(55), 170, 310);
        Vec3d center = player.getPos().add(0, y - player.getY(), 0);
        Vec3d a = center.add(Math.cos(angle) * 80, 0, Math.sin(angle) * 80);
        Vec3d b = a.add(-Math.sin(angle) * 24, 0, Math.cos(angle) * 24);
        DragonBaseEntity female = spawnDragon(world, type, a, 4, false);
        DragonBaseEntity male = spawnDragon(world, type, b, 4, true);
        if (female != null && male != null) {
            female.hiroTargetUuid = male.getUuid();
            male.hiroTargetUuid = female.getUuid();
            female.setHiroFlyTarget(center, 20 * 180, MODE_MIGRATION);
            male.setHiroFlyTarget(center, 20 * 180, MODE_MIGRATION);
        }
    }

    public static void spawnFlockNearPlayer(ServerPlayerEntity player, DragonType type) {
        ServerWorld world = (ServerWorld) player.getWorld();
        double angle = world.random.nextDouble() * Math.PI * 2.0D;
        int y = MathHelper.clamp((int) player.getY() + 65 + world.random.nextInt(55), 205, 335);
        Vec3d start = player.getPos().add(Math.cos(angle) * 165, y - player.getY(), Math.sin(angle) * 165);
        Vec3d end = player.getPos().add(Math.cos(angle + Math.PI) * 390, 20, Math.sin(angle + Math.PI) * 390);
        DragonBaseEntity elder = spawnDragon(world, type, start, 5, world.random.nextBoolean());
        if (elder == null) return;
        elder.setHiroFlyTarget(end, 20 * 160, MODE_FLOCK_LEADER);
        int followers = 5 + world.random.nextInt(6);
        for (int i = 0; i < followers; i++) {
            int stage = i < 2 ? 4 : 2 + world.random.nextInt(2);
            Vec3d p = start.add(world.random.nextGaussian() * 18, -6 + world.random.nextInt(16), world.random.nextGaussian() * 18);
            DragonBaseEntity d = spawnDragon(world, type, p, stage, world.random.nextBoolean());
            if (d != null) {
                d.hiroTargetUuid = elder.getUuid();
                d.hiroFormationIndex = i + 1;
                d.hiroEcologyMode = MODE_FLOCK_FOLLOWER;
            }
        }
    }

    public static boolean trySpawnYoungRaidNearPlayer(ServerPlayerEntity player, DragonType forcedType, boolean debug) {
        return trySpawnYoungRaidNearPlayer(player, forcedType, 0, debug);
    }

    public static boolean trySpawnYoungRaidNearPlayer(ServerPlayerEntity player, DragonType forcedType, int forcedStage, boolean debug) {
        ServerWorld world = (ServerWorld) player.getWorld();
        AnimalEntity sheep = findExposedSheepNear(player, debug ? 96 : 72);
        if (sheep == null) return false;
        if (!debug) {
            if (!isAreaReady((ServerWorld) sheep.getWorld(), sheep.getBlockPos(), "young_raid")) return false;
            if (!isAreaReady(world, BlockPos.ORIGIN, "world_young_raid")) return false;
            if (hasWildDragonNear(sheep, 120.0D)) return false;
        }
        DragonType type = forcedType == null ? randomDragonType(world) : forcedType;
        // Most sheep thieves are now smaller Stage 2 juveniles. Stage 3 teenagers still can raid,
        // but they should not be the only raiders; otherwise the event looks like an adult attack.
        int stage = forcedStage >= 2 && forcedStage <= 3 ? forcedStage : (world.random.nextInt(100) < 68 ? 2 : 3);
        double angle = world.random.nextDouble() * Math.PI * 2.0D;
        int y = MathHelper.clamp((int) sheep.getY() + 36 + world.random.nextInt(38), 120, 255);
        Vec3d start = sheep.getPos().add(Math.cos(angle) * 95, y - sheep.getY(), Math.sin(angle) * 95);
        DragonBaseEntity dragon = spawnDragon(world, type, start, stage, world.random.nextBoolean());
        if (dragon == null) return false;
        dragon.hiroEcologyMode = MODE_YOUNG_RAID;
        dragon.hiroTargetUuid = sheep.getUuid();
        dragon.hiroModeTicks = 0;
        dragon.flightManager.setFlightTarget(sheep.getPos().add(0, stage == 2 ? 18 : 28, 0));
        if (!debug) {
            setAreaCooldown(world, sheep.getBlockPos(), "young_raid", YOUNG_RAID_AREA_COOLDOWN);
            setAreaCooldown(world, BlockPos.ORIGIN, "world_young_raid", 20 * 60 * 30);
        }
        return true;
    }

    public static AnimalEntity findExposedSheepNear(PlayerEntity player, double radius) {
        List<AnimalEntity> animals = player.getWorld().getEntitiesByClass(AnimalEntity.class, player.getBoundingBox().expand(radius, 40, radius), animal -> animal.isAlive() && !animal.isBaby() && !animal.hasVehicle() && animal.getType().isIn(IafEntityTags.SHEEP) && animal.getCustomName() == null);
        for (AnimalEntity animal : animals) {
            BlockPos pos = animal.getBlockPos();
            if (animal.getWorld().isSkyVisible(pos.up()) && animal.getWorld().getBlockState(pos.up()).isAir()) return animal;
        }
        return null;
    }

    public static Inventory getHoardInventory(World world, BlockPos pos) {
        if (world == null || pos == null || !world.isChunkLoaded(pos)) return null;
        BlockState state = world.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock chestBlock) {
            for (BlockPos neighbor : new BlockPos[]{pos.north(), pos.south(), pos.east(), pos.west()})
                if (!world.isChunkLoaded(neighbor)) return null;
            // Important: for double chests, the BlockEntity at one side only exposes half of the storage.
            // ChestBlock.getInventory returns the combined double-chest inventory, which is what players see.
            Inventory combined = ChestBlock.getInventory(chestBlock, state, world, pos, true);
            if (combined != null) return combined;
        }
        BlockEntity blockEntity = world.getBlockEntity(pos);
        return blockEntity instanceof Inventory inventory ? inventory : null;
    }

    public static int scanHoard(World world, BlockPos pos, boolean remember) {
        Inventory inventory = getHoardInventory(world, pos);
        if (inventory == null) return 0;
        int score = HiroMineralResonance.scoreInventory(inventory);
        if (remember && !world.isClient && score >= HiroMineralResonance.WARNING) {
            String key = world.getRegistryKey().getValue().toString();
            Map<BlockPos, Integer> remembered = HOARDS.computeIfAbsent(key, k -> new java.util.LinkedHashMap<>());
            if (remembered.size() >= 512 && !remembered.containsKey(pos)) remembered.remove(remembered.keySet().iterator().next());
            remembered.put(pos.toImmutable(), score);
        }
        return score;
    }

    public static DragonBaseEntity spawnHoardAttack(ServerWorld world, BlockPos pos, DragonType type) {
        int score = scanHoard(world, pos, true);
        if (score < HiroMineralResonance.DANGEROUS) return null;
        double angle = world.random.nextDouble() * Math.PI * 2.0D;
        int y = MathHelper.clamp(pos.getY() + 100, 190, 330);
        Vec3d start = Vec3d.ofCenter(pos).add(Math.cos(angle) * 135, y - pos.getY(), Math.sin(angle) * 135);
        DragonBaseEntity dragon = spawnDragon(world, type, start, score >= HiroMineralResonance.BEACON ? 5 : 4, world.random.nextBoolean());
        if (dragon != null) {
            dragon.hiroEcologyMode = MODE_HOARD_ATTACK;
            dragon.hiroHoardTargetPos = pos.toImmutable();
            dragon.hiroModeTicks = 0;
        }
        return dragon;
    }

    public static boolean raidHoardBlock(DragonBaseEntity dragon, BlockPos pos) {
        if (!(dragon.getWorld() instanceof ServerWorld world) || !world.isChunkLoaded(pos)
                || !world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)
                || dragon.squaredDistanceTo(Vec3d.ofCenter(pos)) > 24 * 24 || HiroTreasureCarry.hasTreasure(dragon)) return false;
        BlockState state = world.getBlockState(pos);
        if (!(state.getBlock() instanceof AbstractChestBlock)) return false;
        Inventory inventory = getHoardInventory(world, pos);
        if (inventory == null) return false;
        int score = HiroMineralResonance.scoreInventory(inventory);
        if (score < HiroMineralResonance.DANGEROUS) return false;

        // Items spawn at the dragon's mouth and travel physically to a loaded stash.
        // Decrement only after a successful entity spawn, so cancellation cannot delete treasure.
        BlockPos treasureDrop = findDragonTreasureDrop(world, dragon, pos);
        int maxStacks = 3;
        int movedStacks = 0;
        for (int i = 0; i < inventory.size() && movedStacks < maxStacks; i++) {
            ItemStack stack = inventory.getStackInSlot(i);
            if (HiroMineralResonance.scoreStack(stack) <= 0) continue;
            ItemStack taken = stack.copy();
            int amount = score >= HiroMineralResonance.BEACON ? Math.max(1, (int) Math.ceil(stack.getCount() * 0.75D)) : Math.max(1, stack.getCount() / 2);
            taken.setCount(Math.min(amount, stack.getCount()));
            if (!HiroTreasureCarry.take(dragon, taken, treasureDrop)) continue;
            stack.decrement(taken.getCount());
            movedStacks++;
        }
        if (movedStacks == 0) return false;
        inventory.markDirty();

        // Destroy only the selected chest. Its linked half remains; unrelated neighbors are never torn down.
        breakHoardChestBlock(world, pos);
        return true;
    }

    private static BlockPos findDragonTreasureDrop(ServerWorld world, DragonBaseEntity dragon, BlockPos hoardPos) {
        if (dragon.hasImmersiveNest() && world.isChunkLoaded(dragon.immersiveNestPos)) return dragon.immersiveNestPos.up();
        Vec3d away = dragon.getPos().subtract(Vec3d.ofCenter(hoardPos));
        if (away.lengthSquared() < 1.0D) away = dragon.getRotationVec(1.0F);
        Vec3d stashVec = Vec3d.ofCenter(hoardPos).add(new Vec3d(away.x, 0.0D, away.z).normalize().multiply(96.0D));
        BlockPos rough = BlockPos.ofFloored(stashVec);
        if (!world.isChunkLoaded(rough)) {
            stashVec = Vec3d.ofCenter(hoardPos).add(new Vec3d(away.x, 0.0D, away.z).normalize().multiply(48));
            rough = BlockPos.ofFloored(stashVec);
        }
        if (!world.isChunkLoaded(rough)) return dragon.getBlockPos();
        return world.getTopPosition(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, rough).up();
    }

    private static void breakHoardChestBlock(ServerWorld world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        if (!(state.getBlock() instanceof AbstractChestBlock)) return;
        world.syncWorldEvent(2001, pos, net.minecraft.block.Block.getRawIdFromState(state));
        world.breakBlock(pos, true);
    }

    public static GorgonEntity spawnGorgonNearHoard(ServerWorld world, BlockPos pos) {
        GorgonEntity gorgon = IafEntities.GORGON.get().create(world);
        if (gorgon == null) return null;
        BlockPos rough = pos.add(world.random.nextInt(49) - 24, 0, world.random.nextInt(49) - 24);
        if (!world.isChunkLoaded(rough)) return null;
        BlockPos surface = world.getTopPosition(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, rough);
        gorgon.refreshPositionAndAngles(surface.getX() + 0.5, surface.getY(), surface.getZ() + 0.5, world.random.nextFloat() * 360F, 0F);
        gorgon.initialize(world, world.getLocalDifficulty(surface), SpawnReason.EVENT, null);
        world.spawnEntity(gorgon);
        return gorgon;
    }

    private static boolean hasWildDragonNear(Entity center, double radius) {
        return !center.getWorld().getEntitiesByClass(DragonBaseEntity.class, center.getBoundingBox().expand(radius, radius, radius), dragon -> dragon.isAlive() && !dragon.isTamed()).isEmpty();
    }

    private static boolean isAreaReady(ServerWorld world, BlockPos pos, String type) {
        return HiroEcologyWorldData.get(world).ready(world, pos, type);
    }

    private static void setAreaCooldown(ServerWorld world, BlockPos pos, String type, int ticks) {
        HiroEcologyWorldData.get(world).coolDown(world, pos, type, ticks);
    }

    private static boolean noGorgonNear(ServerWorld world, BlockPos pos, double radius) {
        return world.getEntitiesByClass(GorgonEntity.class, new Box(pos).expand(radius, 48.0D, radius), Entity::isAlive).isEmpty();
    }

    private static BlockPos findDangerousHoardAround(ServerWorld world, BlockPos center, int radius) {
        BlockPos best = null;
        int bestScore = 0;
        Map<BlockPos, Integer> known = HOARDS.get(world.getRegistryKey().getValue().toString());
        if (known != null) {
            for (BlockPos pos : known.keySet()) {
                if (!pos.isWithinDistance(center, radius * 2) || !world.isChunkLoaded(pos)) continue;
                int score = scanHoard(world, pos, false);
                if (score > bestScore) { bestScore = score; best = pos; }
            }
            if (bestScore >= HiroMineralResonance.DANGEROUS) return best;
        }
        // Spread first-time discovery across slow ecology passes: at most512 block checks per chosen player.
        int diameter = radius * 2 + 1;
        int volume = diameter * diameter * 17;
        int start = Math.floorMod(serverTickCounter / 6000 * 512, volume);
        for (int offset = 0; offset < Math.min(512, volume); offset++) {
            int index = (start + offset) % volume;
            BlockPos pos = center.add(index % diameter - radius, index / (diameter * diameter) - 8, index / diameter % diameter - radius);
            if (!world.isChunkLoaded(pos) || !(world.getBlockState(pos).getBlock() instanceof AbstractChestBlock)) continue;
            int score = scanHoard(world, pos, true);
            if (score > bestScore) { bestScore = score; best = pos; }
        }
        return bestScore >= HiroMineralResonance.DANGEROUS ? best : null;
    }

    private static void tickNaturalCourtship(DragonBaseEntity dragon) {
        if (!(dragon.getWorld() instanceof ServerWorld world) || dragon.isMale() || dragon.isTamed()
                || dragon.isModelDead() || dragon.getDragonStage() < 4 || dragon.hasImmersiveNest() || dragon.isInLove()
                || dragon.getBreedingAge() > 0 || dragon.getTarget() != null || dragon.age % 100 != 0
                || !world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)) return;
        boolean migrating = MODE_MIGRATION.equals(dragon.hiroEcologyMode);
        if (!migrating && world.random.nextInt(60) != 0) return;
        for (DragonBaseEntity partner : world.getEntitiesByClass(DragonBaseEntity.class, dragon.getBoundingBox().expand(64, 48, 64), Entity::isAlive)) {
            if (!partner.isMale() || partner.isTamed() || partner.isModelDead() || partner.hasImmersiveNest()
                    || partner.getDragonStage() < 4 || partner.getBreedingAge() > 0 || partner.getTarget() != null
                    || partner.dragonType != dragon.dragonType) continue;
            if (migrating && !partner.getUuid().equals(dragon.hiroTargetUuid)) continue;
            dragon.setLoveTicks(1200);
            partner.setLoveTicks(1200);
            dragon.hiroEcologyMode = MODE_NONE;
            partner.hiroEcologyMode = MODE_NONE;
            dragon.hiroTargetUuid = null;
            partner.hiroTargetUuid = null;
            dragon.setSleeping(false);
            partner.setSleeping(false);
            break;
        }
    }

    public static void sendDebug(PlayerEntity player, String message, Formatting formatting) {
        player.sendMessage(Text.literal(message).formatted(formatting), false);
    }
}
