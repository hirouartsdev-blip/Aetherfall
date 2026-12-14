package dev.arcanum.visualbridge.smoke;

import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/** Development-only real world tests. No Ice & Fire classes enter the production classpath. */
public final class DragonEcologySmoke {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String AI = "com.iafenvoy.iceandfire.entity.ai.";
    private static final AABB ARENA = new AABB(-64, 72, -48, 160, 180, 160);
    private final String worldName = "arcanum-dragon-ecology-smoke-" + UUID.randomUUID();
    private final long deadline = System.nanoTime() + 420_000_000_000L;
    private final List<String> failures = new CopyOnWriteArrayList<>();
    private final List<Observation> cases = new ArrayList<>();
    private final List<Entity> fixtures = new ArrayList<>();
    private final List<Mob> stressDragons = new ArrayList<>();
    private final List<Double> msptSamples = new ArrayList<>();
    private final AtomicInteger screenshots = new AtomicInteger();
    private volatile Observation active;
    private volatile int stage = -1, ticks;
    private volatile boolean prepared, done;
    private volatile int stressClientWarmupTicks;
    private boolean worldRequested, setupRequested, safeDirectory, finished;
    private long tickStarted;
    private Path directory;
    private ServerPlayer player;
    private ServerLevel level;
    private Mob mother, father, carrier;
    private LivingEntity egg;
    private UUID eggId;
    private Vec3 walkingStart, trailBeforeTeleport, carrierStart;
    private BlockPos chestPos, stashPos;
    private final Set<UUID> carriedItems = new HashSet<>();
    private boolean observedAbandonment;

    public DragonEcologySmoke() {
        NeoForge.EVENT_BUS.addListener(this::clientTick);
        NeoForge.EVENT_BUS.addListener(this::beforeServerTick);
        NeoForge.EVENT_BUS.addListener(this::serverTick);
        NeoForge.EVENT_BUS.addListener(this::rendered);
        LOGGER.info("AVB_DRAGON_ECOLOGY_SMOKE_START: real eggs, trail, transport, loot and 12-dragon tick sample");
    }

    private void clientTick(ClientTickEvent.Post event) {
        if (finished) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (System.nanoTime() > deadline) throw new IllegalStateException("Ecology smoke timeout");
            if (!worldRequested && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) {
                directory = mc.gameDirectory.toPath().toAbsolutePath().normalize();
                if (!directory.endsWith(Path.of("runs", "visual-smoke"))) throw new IllegalStateException("Unsafe game directory " + directory);
                safeDirectory = true;
                if (mc.screen instanceof AccessibilityOnboardingScreen onboarding) { onboarding.onClose(); return; }
                mc.options.pauseOnLostFocus = false;
                mc.options.hideGui = true;
                mc.options.bobView().set(false);
                mc.options.renderDistance().set(8);
                mc.options.simulationDistance().set(8);
                mc.options.framerateLimit().set(60);
                mc.options.fov().set(80);
                mc.options.gamma().set(1.0);
                mc.options.toggleModelPart(PlayerModelPart.CAPE, false);
                GameRules rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_MOBGRIEFING).set(false, null);
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                rules.getRule(GameRules.RULE_DOFIRETICK).set(false, null);
                rules.getRule(GameRules.RULE_SPAWN_CHUNK_RADIUS).set(0, null);
                worldRequested = true;
                mc.createWorldOpenFlows().createFreshLevel(worldName,
                        new LevelSettings(worldName, GameType.CREATIVE, false, Difficulty.NORMAL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(814393L, false, false),
                        registry -> registry.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
            }
            if (!setupRequested && mc.player != null && mc.level != null && mc.getSingleplayerServer() != null) {
                setupRequested = true;
                MinecraftServer server = mc.getSingleplayerServer();
                UUID id = mc.player.getUUID();
                server.execute(() -> prepare(server, id));
            }
            if (prepared && mc.player != null) {
                // Actual local-player movement packets are needed for the walking/jumping trail.
                mc.setCameraEntity(mc.player);
                mc.options.setCameraType(stage == 2 || stage == 3 ? CameraType.THIRD_PERSON_BACK : CameraType.FIRST_PERSON);
                mc.options.keyUp.setDown(!done && stage == 2 && ticks < 55);
                mc.options.keyJump.setDown(!done && stage == 2 && ticks >= 15 && ticks <= 18);
                if (stage == 6) stressClientWarmupTicks++;
            }
            if (done && screenshots.get() == 0) finish(mc);
        } catch (Throwable error) { LOGGER.error("AVB_DRAGON_ECOLOGY_CLIENT_EXCEPTION", error); fail(error.toString()); finish(mc); }
    }

    private void prepare(MinecraftServer server, UUID id) {
        try {
            if (!safeDirectory) throw new IllegalStateException("Unsafe ecology setup");
            player = server.getPlayerList().getPlayer(id);
            if (player == null) throw new IllegalStateException("Integrated player missing");
            level = player.serverLevel();
            level.setDayTime(6000);
            level.setWeatherParameters(6000, 0, false, false);
            for (int x = -32; x <= 132; x++) for (int z = -24; z <= 132; z++)
                level.setBlock(new BlockPos(x, 80, z), Blocks.STONE.defaultBlockState(), 3);
            Class.forName(AI + "HiroNestLifecycle");
            Class.forName(AI + "HiroTreasureCarry");
            nextCase();
            prepared = true;
            LOGGER.info("AVB_DRAGON_ECOLOGY_PREPARED: {}", worldName);
        } catch (Throwable error) { LOGGER.error("AVB_DRAGON_ECOLOGY_PREPARE_EXCEPTION", error); fail(error.toString()); done = true; }
    }

    private void nextCase() throws Exception {
        stage++;
        ticks = 0;
        if (stage >= 7) { done = true; return; }
        String name = switch (stage) {
            case 0 -> "hatch_once_wild"; case 1 -> "egg_pickup_identity"; case 2 -> "walking_jump_trail";
            case 3 -> "broken_trail_teleport"; case 4 -> "treasure_real_transport";
            case 5 -> "adult_death_no_egg"; default -> "twelve_dragons_mspt";
        };
        Observation result = new Observation(name);
        cases.add(result);
        active = result;
        if (stage == 0 || stage == 1 || stage >= 4) cleanupFixtures();
        if (stage == 0 || stage == 1) {
            family();
            if (stage == 0) {
                call(egg, "setDragonAge", 100000); // Accelerated incubation age; hatching itself uses real ticks.
                camera(new Vec3(24, 89, 25), new Vec3(0, 83, 0));
            } else {
                player.setGameMode(GameType.SURVIVAL);
                player.getAbilities().invulnerable = true;
                player.getAbilities().flying = false;
                player.getAbilities().mayfly = false;
                player.onUpdateAbilities();
                player.teleportTo(level, 0.5, 81, 1.5, 0, 0);
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                player.setShiftKeyDown(true);
                player.interactOn(egg, InteractionHand.MAIN_HAND);
                player.setShiftKeyDown(false);
                result.data.put("eggUuid", eggId.toString());
            }
        } else if (stage == 2) {
            mother.setNoAi(false);
            father.setNoAi(false);
            walkingStart = player.position();
            result.data.put("input", "normal forward key plus normal jump key; no per-tick teleport or velocity override");
        } else if (stage == 3) {
            trailBeforeTeleport = trail(nestData(mother));
            Vec3 old = player.position();
            player.teleportTo(level, old.x + 96, 81, old.z + 32, 0, 0);
            observedAbandonment = false;
            result.data.put("teleportDistance", old.distanceTo(player.position()));
            result.data.put("lastKnownTrail", trailBeforeTeleport.toString());
        } else if (stage == 4) {
            player.setGameMode(GameType.CREATIVE);
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            level.getGameRules().getRule(GameRules.RULE_MOBGRIEFING).set(true, level.getServer());
            carrier = dragon("fire_dragon", new Vec3(-8, 89, 0), false, false);
            stashPos = new BlockPos(24, 80, 48);
            level.setBlock(stashPos, BuiltInRegistries.BLOCK.get(id("nest")).defaultBlockState(), 3);
            call(carrier, "setImmersiveNest", stashPos, null, false);
            chestPos = new BlockPos(0, 81, 0);
            level.setBlock(chestPos, Blocks.CHEST.defaultBlockState(), 3);
            if (!(level.getBlockEntity(chestPos) instanceof ChestBlockEntity chest)) throw new IllegalStateException("Chest fixture missing");
            chest.setItem(0, new ItemStack(Items.NETHERITE_BLOCK, 8));
            chest.setChanged();
            carrierStart = carrier.position();
            require((boolean) staticCall("HiroDragonEcologyManager", "raidHoardBlock", carrier, chestPos), "Actual raid rejected nearby loaded chest");
            CompoundTag carry = new CompoundTag();
            staticCall("HiroTreasureCarry", "write", carrier, carry);
            var entries = carry.getCompound("HiroTreasureCarry").getList("Items", 10);
            carriedItems.clear();
            for (int i = 0; i < entries.size(); i++) carriedItems.add(entries.getCompound(i).getUUID("Id"));
            require(!carriedItems.isEmpty(), "Raid did not create carried ItemEntity UUIDs");
            for (UUID uuid : carriedItems) require(level.getEntity(uuid) instanceof ItemEntity, "Carry UUID is not a real ItemEntity");
            require(valuableCount() == 8, "Raid deleted or duplicated treasure immediately");
            result.data.put("sourceAmount", 8);
            result.data.put("realItemUuids", carriedItems.stream().map(UUID::toString).toList());
            camera(new Vec3(40, 95, 22), new Vec3(8, 89, 20));
        } else if (stage == 5) {
            level.getGameRules().getRule(GameRules.RULE_MOBGRIEFING).set(false, level.getServer());
            for (String type : List.of("fire_dragon", "ice_dragon", "lightning_dragon")) {
                Mob dead = dragon(type, new Vec3((stressDragons.size() - 1) * 20, 81, 0), true, true);
                call(dead, "setAgeInDays", 125);
                dead.hurt(level.damageSources().genericKill(), 100000);
                stressDragons.add(dead);
            }
            camera(new Vec3(22, 91, 35), new Vec3(0, 83, 0));
        } else {
            stressDragons.clear();
            stressClientWarmupTicks = 0;
            msptSamples.clear();
            for (int i = 0; i < 12; i++) {
                Vec3 point = new Vec3((i % 4) * 30, 89, (i / 4) * 32);
                Mob dragon = dragon("fire_dragon", point, false, true);
                Husk prey = EntityType.HUSK.create(level);
                if (prey == null) throw new IllegalStateException("Stress prey missing");
                prey.setNoAi(true);
                prey.setInvulnerable(true);
                prey.setPersistenceRequired();
                prey.setPos(point.x, 81, point.z + 12);
                level.addFreshEntity(prey);
                fixtures.add(prey);
                setEnum(dragon, "airAttack", "HOVER_BLAST");
                setField(dragon, "usingGroundAttack", false);
                call(dragon, "setFlying", true);
                dragon.setTarget(prey);
                stressDragons.add(dragon);
            }
            result.data.put("fixture", "12 real fire dragons, AI enabled, loaded arena, real invulnerable prey; at least 40 client/server warmup ticks +220 measured ticks");
            camera(new Vec3(120, 110, 96), new Vec3(45, 88, 32));
        }
        LOGGER.info("AVB_DRAGON_ECOLOGY_CASE: {}", name);
    }

    private void family() throws Exception {
        BlockPos nest = new BlockPos(0, 80, 0);
        level.setBlock(nest, BuiltInRegistries.BLOCK.get(id("nest")).defaultBlockState(), 3);
        mother = dragon("fire_dragon", new Vec3(-28, 81, 0), true, true);
        father = dragon("fire_dragon", new Vec3(28, 81, 0), true, false);
        Entity entity = BuiltInRegistries.ENTITY_TYPE.get(id("dragon_egg")).create(level);
        if (!(entity instanceof LivingEntity living) || !entity.getClass().getName().endsWith("DragonEggEntity")) throw new IllegalStateException("Egg mod fixture missing");
        egg = living;
        Object red = Class.forName("com.iafenvoy.iceandfire.registry.IafDragonColors").getField("RED").get(null);
        call(egg, "setEggType", red);
        eggId = egg.getUUID();
        egg.setPos(0.5, 81, 0.5);
        level.addFreshEntity(egg);
        fixtures.add(egg);
        staticCall("HiroNestLifecycle", "registerNest", mother, father, egg, nest);
        require(call(egg, "getOwnerId") == null, "Wild egg unexpectedly has player ownership");
    }

    private Mob dragon(String type, Vec3 position, boolean noAi, boolean female) throws Exception {
        Entity entity = BuiltInRegistries.ENTITY_TYPE.get(id(type)).create(level);
        if (!(entity instanceof Mob mob) || !entity.getClass().getName().contains("DragonEntity")) throw new IllegalStateException("Dragon fixture absent: " + type);
        call(mob, "setAgeInDays", 90);
        call(mob, "setGender", !female);
        call(mob, "setHunger", 100);
        mob.setNoAi(noAi);
        mob.setPersistenceRequired();
        mob.setPos(position);
        level.addFreshEntity(mob);
        fixtures.add(mob);
        return mob;
    }

    private void beforeServerTick(ServerTickEvent.Pre event) {
        if (prepared && !done && stage == 6 && player.getServer() == event.getServer()) tickStarted = System.nanoTime();
    }

    private void serverTick(ServerTickEvent.Post event) {
        if (!prepared || done || finished || player.getServer() != event.getServer()) return;
        try {
            if (active.completed) {
                if (active.captureRequested && screenshots.get() == 0) nextCase();
                return;
            }
            ticks++;
            Observation result = active;
            switch (stage) {
                case 0 -> {
                    List<Mob> children = level.getEntitiesOfClass(Mob.class, ARENA, entity -> entity.getClass().getName().endsWith("FireDragonEntity") && entity != mother && entity != father);
                    result.maximumCount = Math.max(result.maximumCount, children.size());
                    if (ticks >= 60) {
                        require(egg.isRemoved() && children.size() == 1 && result.maximumCount == 1, "Egg did not hatch exactly once");
                        if (children.size() == 1) {
                            Mob child = children.getFirst();
                            fixtures.add(child);
                            require(child instanceof TamableAnimal tame && !tame.isTame() && tame.getOwnerUUID() == null, "Wild hatchling became tamed");
                            CompoundTag memory = nestData(child);
                            require(memory.hasUUID("Mother") && memory.getUUID("Mother").equals(mother.getUUID()), "Hatchling lost mother identity");
                            require(memory.hasUUID("Father") && memory.getUUID("Father").equals(father.getUUID()), "Hatchling lost father identity");
                            result.data.put("hatchlingUuid", child.getUUID().toString());
                        }
                        require((boolean) staticCall("HiroNestLifecycle", "eggPresent", mother), "Natural hatch was classified as theft");
                        require(!nestData(mother).hasUUID("Thief"), "Natural hatch created thief memory");
                        complete();
                    }
                }
                case 1 -> {
                    require(egg.isRemoved(), "Shift pickup did not remove the physical egg");
                    require(identityEggCount() == 1, "Pickup did not preserve exactly one egg identity");
                    require((boolean) staticCall("HiroNestLifecycle", "carriesEgg", mother, player), "Parent cannot identify its egg in inventory");
                    if (ticks >= 40) complete();
                }
                case 2 -> {
                    result.maximumHeight = Math.max(result.maximumHeight, player.getY());
                    result.sawTarget |= mother.getTarget() == player || father.getTarget() == player;
                    if (ticks >= 85) {
                        CompoundTag memory = nestData(mother);
                        result.data.put("walkDistance", walkingStart.distanceTo(player.position()));
                        result.data.put("jumpHeight", result.maximumHeight - walkingStart.y);
                        result.data.put("parentActuallyTargetedThief", result.sawTarget);
                        require(walkingStart.distanceTo(player.position()) > 2, "Normal forward input did not move the real player");
                        require(result.maximumHeight > walkingStart.y + 0.25, "Normal jump input produced no jump");
                        require(trail(memory).distanceTo(walkingStart) > 2 && !memory.getBoolean("AbandonedTrail"), "Walking/jump broke or failed to update local trail");
                        require((boolean) staticCall("HiroNestLifecycle", "isKnownThief", mother, player), "Ordinary walk lost thief identity");
                        require(result.sawTarget, "Active parent AI never targeted the witnessed thief");
                        complete();
                    }
                }
                case 3 -> {
                    CompoundTag memory = nestData(mother);
                    if (memory.getBoolean("AbandonedTrail")) {
                        observedAbandonment = true;
                        require(!(boolean) staticCall("HiroNestLifecycle", "isKnownThief", mother, player), "Broken trail still identifies distant thief");
                        require(mother.getTarget() != player && father.getTarget() != player, "Parents retained target after broken trail");
                        if (memory.contains("TrailX")) require(trail(memory).distanceTo(trailBeforeTeleport) < 0.01, "Trail teleported to the thief destination");
                    }
                    if (ticks >= 280) {
                        require(observedAbandonment, "Jump over32 blocks never abandoned the trail");
                        require(!memory.hasUUID("Thief"), "Abandoned trail did not expire");
                        require(mother.getTarget() != player && father.getTarget() != player, "Parents reacquired thief at teleport destination");
                        result.data.put("abandonedAndExpired", observedAbandonment && !memory.hasUUID("Thief"));
                        complete();
                    }
                }
                case 4 -> {
                    require(valuableCount() == 8, "Real treasure deleted or duplicated during transport");
                    result.maximumMove = Math.max(result.maximumMove, carrier.position().distanceTo(carrierStart));
                    boolean carrying = (boolean) staticCall("HiroTreasureCarry", "hasTreasure", carrier);
                    if (carrying) {
                        Vec3 mouth = (Vec3) call(carrier, "getHeadPosition");
                        for (UUID uuid : carriedItems) if (level.getEntity(uuid) instanceof ItemEntity item) {
                            double distance = item.position().distanceTo(mouth);
                            if (distance > result.maximumAttachmentDistance) {
                                result.maximumAttachmentDistance = distance;
                                result.data.put("maximumAttachmentDistance", distance);
                                result.data.put("attachmentMaximumTick", ticks);
                                result.data.put("attachmentMaximumDragonAge", carrier.tickCount);
                                result.data.put("attachmentMaximumItemAge", item.tickCount);
                                result.data.put("attachmentMaximumMouth", mouth.toString());
                                result.data.put("attachmentMaximumItemPosition", item.position().toString());
                                result.data.put("attachmentMaximumItemVelocity", item.getDeltaMovement().toString());
                                result.data.put("attachmentMaximumFlying", call(carrier, "isFlying"));
                                result.data.put("attachmentMaximumHovering", call(carrier, "isHovering"));
                                result.data.put("attachmentMaximumDragonPitch", call(carrier, "getDragonPitch"));
                                result.data.put("attachmentMaximumRenderSize", call(carrier, "getRenderSize"));
                            }
                            if (distance >= 3 && !result.data.containsKey("firstDetachedTick")) {
                                result.data.put("firstDetachedTick", ticks);
                                LOGGER.error("AVB_DRAGON_CARRY_ATTACHMENT: {}", result.data);
                            }
                            require(distance < 3, "Real carried item detached from moving dragon");
                        }
                        if (ticks >= 40) result.captureReady = true;
                    } else {
                        require(result.maximumMove > 3, "Treasure carrier did not move through real flight AI");
                        for (UUID uuid : carriedItems) {
                            Entity item = level.getEntity(uuid);
                            require(item instanceof ItemEntity, "Delivered item UUID was replaced or lost");
                            if (item != null) require(item.position().distanceTo(Vec3.atCenterOf(stashPos)) < 18, "Treasure was released far from destination");
                        }
                        result.data.put("carrierTravel", result.maximumMove);
                        result.data.put("remainingValuables", valuableCount());
                        complete();
                    }
                    if (ticks > 850) throw new IllegalStateException("Carrier never delivered physical treasure");
                }
                case 5 -> {
                    if (ticks >= 30) {
                        for (Mob dead : stressDragons) {
                            require((boolean) call(dead, "isModelDead"), "Lethal damage did not create dragon corpse");
                            for (int roll = 0; roll < 64; roll++) require(!isEgg((ItemStack) call(dead, "getItemFromLootTable")), "Female corpse generated an egg loot stack");
                            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                            for (int harvest = 0; harvest < 20 && !dead.isRemoved(); harvest++) player.interactOn(dead, InteractionHand.MAIN_HAND);
                        }
                        require(level.getEntitiesOfClass(ItemEntity.class, ARENA, item -> isEgg(item.getItem())).isEmpty(), "Killing/harvesting dropped an egg ItemEntity");
                        require(player.getInventory().items.stream().noneMatch(DragonEcologySmoke::isEgg), "Harvesting inserted an egg into inventory");
                        result.data.put("femaleSpecies", List.of("fire", "ice", "lightning"));
                        result.data.put("actualLootRolls", 192);
                        complete();
                    }
                }
                case 6 -> {
                    if (ticks > 40 && stressClientWarmupTicks > 40 && tickStarted != 0) msptSamples.add((System.nanoTime() - tickStarted) / 1_000_000.0);
                    for (Mob mob : stressDragons) require(!mob.isRemoved() && !mob.isNoAi() && finite(mob.position()) && finite(mob.getDeltaMovement()), "Active stress dragon removed or has non-finite movement");
                    if (msptSamples.size() >= 220) {
                        List<Double> sorted = msptSamples.stream().sorted().toList();
                        require(sorted.size() >= 200, "Not enough real server tick samples");
                        result.data.put("samples", sorted.size());
                        result.data.put("medianMspt", percentile(sorted, 0.5));
                        result.data.put("p95Mspt", percentile(sorted, 0.95));
                        result.data.put("maximumMspt", sorted.getLast());
                        result.data.put("baselineComparison", "none; no percentage improvement claimed");
                        complete();
                    }
                }
            }
        } catch (Throwable error) { LOGGER.error("AVB_DRAGON_ECOLOGY_SERVER_EXCEPTION", error); fail(error.toString()); done = true; }
    }

    private void complete() { active.completed = true; active.captureReady = true; LOGGER.info("AVB_DRAGON_ECOLOGY_CASE_DONE: {} {}", active.name, active.data); }
    private CompoundTag nestData(Mob dragon) throws Exception { CompoundTag tag = new CompoundTag(); staticCall("HiroNestLifecycle", "write", dragon, tag); return tag.getCompound("HiroNestLifecycle"); }
    private static Vec3 trail(CompoundTag data) { return new Vec3(data.getDouble("TrailX"), data.getDouble("TrailY"), data.getDouble("TrailZ")); }
    private int identityEggCount() {
        int count = 0;
        for (ItemStack stack : player.getInventory().items) {
            var component = stack.get(DataComponents.CUSTOM_DATA);
            if (component != null) { CompoundTag tag = component.copyTag(); if (tag.hasUUID("HiroNestEggId") && tag.getUUID("HiroNestEggId").equals(eggId)) count += stack.getCount(); }
        }
        return count;
    }
    private int valuableCount() {
        int count = level.getEntitiesOfClass(ItemEntity.class, ARENA, item -> item.getItem().is(Items.NETHERITE_BLOCK)).stream().mapToInt(item -> item.getItem().getCount()).sum();
        if (chestPos != null && level.getBlockEntity(chestPos) instanceof ChestBlockEntity chest) for (int i = 0; i < chest.getContainerSize(); i++) if (chest.getItem(i).is(Items.NETHERITE_BLOCK)) count += chest.getItem(i).getCount();
        for (ItemStack stack : player.getInventory().items) if (stack.is(Items.NETHERITE_BLOCK)) count += stack.getCount();
        return count;
    }
    private void cleanupFixtures() {
        for (Entity entity : fixtures) entity.discard();
        fixtures.clear();
        stressDragons.clear();
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, ARENA)) item.discard();
        player.getInventory().clearContent();
        if (chestPos != null) level.setBlock(chestPos, Blocks.AIR.defaultBlockState(), 3);
        chestPos = null;
    }
    private void camera(Vec3 position, Vec3 target) {
        Vec3 look = target.subtract(position.add(0, player.getEyeHeight(), 0));
        float yaw = (float) Math.toDegrees(Math.atan2(-look.x, look.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(look.y, Math.sqrt(look.x * look.x + look.z * look.z)));
        player.teleportTo(level, position.x, position.y, position.z, yaw, pitch);
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
    }
    private void rendered(RenderLevelStageEvent event) {
        if (finished || event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        Observation result = active;
        if (result == null || !result.captureReady || result.captureRequested) return;
        result.captureRequested = true;
        Minecraft mc = Minecraft.getInstance();
        String name = "dragon-ecology-" + result.name + ".png";
        screenshots.incrementAndGet();
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), message -> {
            try { Path image = directory.resolve("screenshots").resolve(name); if (Files.isRegularFile(image) && Files.size(image) > 1000) result.screenshot = "screenshots/" + name; else fail("Missing screenshot " + name); }
            catch (Exception error) { fail(error.toString()); }
            finally { screenshots.decrementAndGet(); }
        });
    }
    private static Object staticCall(String type, String name, Object... values) throws Exception { return invoke(Class.forName(AI + type), null, name, values); }
    private static Object call(Object target, String name, Object... values) throws Exception { return invoke(target.getClass(), target, name, values); }
    private static Object invoke(Class<?> type, Object target, String name, Object[] values) throws Exception {
        for (Method method : type.getMethods()) {
            if (!method.getName().equals(name) || method.getParameterCount() != values.length || target == null && !Modifier.isStatic(method.getModifiers())) continue;
            Class<?>[] parameters = method.getParameterTypes();
            boolean matches = true;
            for (int i = 0; i < values.length; i++) if (values[i] != null && !box(parameters[i]).isInstance(values[i])) matches = false;
            if (matches) return method.invoke(target, values);
        }
        throw new NoSuchMethodException(type.getName() + "." + name);
    }
    private static Class<?> box(Class<?> type) { if (type == boolean.class) return Boolean.class; if (type == int.class) return Integer.class; if (type == double.class) return Double.class; if (type == float.class) return Float.class; return type; }
    private static void setField(Object target, String name, Object value) throws Exception { Field field = target.getClass().getField(name); field.set(target, value); }
    @SuppressWarnings({"rawtypes", "unchecked"}) private static void setEnum(Object target, String name, String value) throws Exception { Field field = target.getClass().getField(name); field.set(target, Enum.valueOf((Class) field.getType(), value)); }
    private static boolean isEgg(ItemStack stack) { return !stack.isEmpty() && stack.getItem().getClass().getName().endsWith("DragonEggItem"); }
    private static boolean finite(Vec3 vector) { return Double.isFinite(vector.x) && Double.isFinite(vector.y) && Double.isFinite(vector.z); }
    private static double percentile(List<Double> sorted, double fraction) { return sorted.get(Math.max(0, (int) Math.ceil(sorted.size() * fraction) - 1)); }
    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("iceandfire", path); }
    private void require(boolean condition, String message) { if (!condition) fail(message); }
    private void fail(String message) { if (!failures.contains(message)) failures.add(message); LOGGER.error("AVB_DRAGON_ECOLOGY_FAIL: {}", message); }
    private void finish(Minecraft mc) {
        if (finished) return;
        finished = true;
        mc.options.keyUp.setDown(false);
        mc.options.keyJump.setDown(false);
        try {
            if (safeDirectory) {
                Map<String, Object> report = new LinkedHashMap<>();
                report.put("result", failures.isEmpty() && cases.size() == 7 && cases.stream().allMatch(result -> result.completed) ? "PASS" : "FAIL");
                report.put("time", Instant.now().toString()); report.put("world", worldName); report.put("cases", cases); report.put("failures", failures);
                Files.writeString(directory.resolve("dragon-ecology-smoke-report.json"), new GsonBuilder().setPrettyPrinting().create().toJson(report));
                LOGGER.info("AVB_DRAGON_ECOLOGY_RESULT: {}", report.get("result"));
            }
        } catch (Exception error) { LOGGER.error("AVB_DRAGON_ECOLOGY_REPORT_EXCEPTION", error); }
        mc.stop();
    }
    private static final class Observation {
        final String name;
        final Map<String, Object> data = new LinkedHashMap<>();
        int maximumCount;
        double maximumHeight, maximumMove, maximumAttachmentDistance;
        boolean sawTarget;
        volatile boolean completed, captureReady, captureRequested;
        volatile String screenshot;
        Observation(String name) { this.name = name; }
    }
}
