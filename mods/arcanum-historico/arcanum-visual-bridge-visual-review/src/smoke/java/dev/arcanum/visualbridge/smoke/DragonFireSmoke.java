package dev.arcanum.visualbridge.smoke;

import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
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
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/** Development-only Ice & Fire test. Reflection keeps the production addon independent. */
public final class DragonFireSmoke {
    private static final Logger LOGGER = LogUtils.getLogger();
    private final String worldName = "arcanum-dragon-fire-smoke-" + UUID.randomUUID();
    private final long deadline = System.nanoTime() + 360_000_000_000L;
    private final List<String> failures = new CopyOnWriteArrayList<>();
    private final List<Observation> cases = new ArrayList<>();
    private final AtomicInteger screenshots = new AtomicInteger();
    private Path directory;
    private ServerPlayer player;
    private ServerLevel level;
    private Mob dragon;
    private Husk target;
    private volatile Observation active;
    private volatile boolean prepared, done, clientReady;
    private int warmupFrames;
    private long firstDragonFrame;
    private boolean worldRequested, setupRequested, finished, safeDirectory;
    private volatile int stage = -1, ticks;
    private double range;
    private final List<BlockPos> wall = new ArrayList<>();

    public DragonFireSmoke() {
        NeoForge.EVENT_BUS.addListener(this::clientTick);
        NeoForge.EVENT_BUS.addListener(this::serverTick);
        NeoForge.EVENT_BUS.addListener(this::rendered);
        LOGGER.info("AVB_DRAGON_FIRE_SMOKE_START: bounded stream, real damage/cover, automatic hover");
    }

    private void clientTick(ClientTickEvent.Post event) {
        if (finished) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (System.nanoTime() > deadline) throw new IllegalStateException("Dragon fire smoke timeout");
            if (!worldRequested && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) {
                directory = mc.gameDirectory.toPath().toAbsolutePath().normalize();
                if (!directory.endsWith(Path.of("runs", "visual-smoke"))) throw new IllegalStateException("Unsafe game directory " + directory);
                safeDirectory = true;
                if (mc.screen instanceof AccessibilityOnboardingScreen onboarding) { onboarding.onClose(); return; }
                mc.options.pauseOnLostFocus = false;
                mc.options.hideGui = true;
                mc.options.bobView().set(false);
                mc.options.renderDistance().set(6);
                mc.options.simulationDistance().set(6);
                mc.options.framerateLimit().set(60);
                mc.options.fov().set(95);
                mc.options.gamma().set(1.0);
                mc.options.toggleModelPart(PlayerModelPart.CAPE, false);
                mc.options.setCameraType(CameraType.FIRST_PERSON);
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
                        new WorldOptions(814392L, false, false),
                        registry -> registry.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
            }
            if (!setupRequested && mc.player != null && mc.level != null && mc.getSingleplayerServer() != null) {
                setupRequested = true;
                MinecraftServer server = mc.getSingleplayerServer();
                UUID id = mc.player.getUUID();
                server.execute(() -> prepare(server, id));
            }
            if (prepared && mc.player != null) {
                mc.setCameraEntity(mc.player);
                sampleParticles(mc);
            }
            if (done && screenshots.get() == 0) finish(mc);
        } catch (Throwable exception) {
            LOGGER.error("AVB_DRAGON_FIRE_SMOKE_CLIENT_EXCEPTION", exception);
            fail(exception.toString());
            finish(mc);
        }
    }

    private void prepare(MinecraftServer server, UUID id) {
        try {
            if (!safeDirectory) throw new IllegalStateException("Unsafe smoke setup");
            player = server.getPlayerList().getPlayer(id);
            if (player == null) throw new IllegalStateException("No integrated player");
            level = player.serverLevel();
            level.setDayTime(6000);
            level.setWeatherParameters(6000, 0, false, false);
            for (int x = -32; x <= 44; x++) for (int z = -28; z <= 64; z++)
                level.setBlock(new BlockPos(x, 80, z), Blocks.STONE.defaultBlockState(), 3);
            EntityType<?> dragonType = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.fromNamespaceAndPath("iceandfire", "fire_dragon"));
            Entity candidate = dragonType.create(level);
            if (!(candidate instanceof Mob mob) || !candidate.getClass().getName().endsWith("FireDragonEntity"))
                throw new IllegalStateException("Candidate fire dragon mod is absent: " + candidate);
            dragon = mob;
            call(dragon, "setAgeInDays", new Class<?>[]{int.class}, 90);
            call(dragon, "setVariant", new Class<?>[]{String.class}, "red");
            call(dragon, "setGender", new Class<?>[]{boolean.class}, true);
            call(dragon, "setHunger", new Class<?>[]{int.class}, 100);
            range = ((Number) call(dragon, "getFireBreathRange", new Class<?>[]{})).doubleValue();
            require(Math.abs(range - 24) < 0.001, "Expected default 24-block range, found " + range);
            dragon.setPersistenceRequired();
            level.addFreshEntity(dragon);
            player.getAbilities().flying = true;
            player.getAbilities().mayfly = true;
            player.onUpdateAbilities();
            nextCase();
            prepared = true;
            LOGGER.info("AVB_DRAGON_FIRE_SMOKE_PREPARED: {} range={}", dragon.getUUID(), range);
        } catch (Throwable exception) {
            LOGGER.error("AVB_DRAGON_FIRE_SMOKE_PREPARE_EXCEPTION", exception);
            fail(exception.toString());
            done = true;
        }
    }

    private void nextCase() throws Exception {
        if (target != null) target.discard();
        for (BlockPos pos : wall) level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        wall.clear();
        stage++;
        if (stage >= 4) { done = true; return; }
        ticks = 0;
        call(dragon, "setAgeInDays", new Class<?>[]{int.class}, stage == 1 ? 45 : stage == 2 ? 125 : 90);
        call(dragon, "setGender", new Class<?>[]{boolean.class}, stage == 0 || stage == 3);
        dragon.setNoAi(stage < 3);
        dragon.setTarget(null);
        dragon.setPos(0, 84, 0);
        dragon.setYRot(0);
        dragon.yBodyRot = 0;
        dragon.yHeadRot = 0;
        dragon.setDeltaMovement(Vec3.ZERO);
        call(dragon, "setFlying", new Class<?>[]{boolean.class}, stage == 3);
        call(dragon, "setHovering", new Class<?>[]{boolean.class}, stage < 3);
        call(dragon, "setBreathingFire", new Class<?>[]{boolean.class}, false);
        setField(dragon, "usingGroundAttack", false);
        setField(dragon, "burnProgress", 0);
        Vec3 mouth = mouth();
        target = EntityType.HUSK.create(level);
        if (target == null) throw new IllegalStateException("No target entity");
        target.setNoAi(true);
        target.setNoGravity(true);
        target.setPersistenceRequired();
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        target.setHealth(1000);
        double ahead = stage == 0 ? 40 : stage == 1 ? 12 : stage == 2 ? 18 : 38;
        target.setPos(mouth.x, mouth.y, mouth.z + ahead);
        level.addFreshEntity(target);
        String name = switch (stage) { case 0 -> "bounded_cone"; case 1 -> "near_damage"; case 2 -> "wall_cover"; default -> "automatic_hover"; };
        Observation result = new Observation(name, stage < 3 ? "controlled stream fixture; authored jaw pose" : "unforced flight AI with real prey");
        result.dragonAge = stage == 1 ? 45 : stage == 2 ? 125 : 90;
        result.male = stage == 0 || stage == 3;
        result.healthBefore = target.getHealth();
        result.initialDistance = mouth.distanceTo(target.position());
        result.dragonUuid = dragon.getUUID().toString();
        result.targetUuid = target.getUUID().toString();
        cases.add(result);
        active = result;
        if (stage == 2) {
            int wallZ = (int) Math.floor(mouth.z + 9);
            for (int x = -5; x <= 5; x++) for (int y = (int) Math.floor(mouth.y) - 6; y <= Math.ceil(mouth.y) + 6; y++) {
                BlockPos pos = new BlockPos(x, y, wallZ);
                level.setBlock(pos, Blocks.BEDROCK.defaultBlockState(), 3);
                wall.add(pos);
            }
        }
        if (stage == 3) {
            setEnum(dragon, "airAttack", "HOVER_BLAST");
            dragon.setTarget(target);
            result.initialPosition = dragon.position().toString();
        }
        // A side camera owned by the real player; no alternate camera entity or pose override.
        Vec3 centre = stage == 3 ? target.position().add(0, 2, -12) : mouth.add(0, 1, 11);
        // Default server particle packets reach players within 32 blocks of the mouth.
        // Keep the actual observer inside that radius rather than forcing global packets.
        Vec3 camera = centre.add(24, 6, 0);
        float yaw = 90;
        float pitch = (float) Math.toDegrees(Math.atan2(camera.y + player.getEyeHeight() - centre.y, 24));
        player.teleportTo(level, camera.x, camera.y, camera.z, yaw, pitch);
        LOGGER.info("AVB_DRAGON_FIRE_SMOKE_CASE: {} mode={}", name, result.mode);
    }

    private void serverTick(ServerTickEvent.Post event) {
        if (!prepared || !clientReady || done || finished || player.getServer() != event.getServer()) return;
        try {
            ticks++;
            Observation result = active;
            if (stage == 3 && ticks % 10 == 0) {
                // Move only the real observer. The dragon retains its own flight/attack motion.
                Vec3 centre = mouth().add(target.position()).scale(0.5);
                Vec3 camera = centre.add(24, 6, 0);
                float pitch = (float) Math.toDegrees(Math.atan2(camera.y + player.getEyeHeight() - centre.y, 24));
                player.teleportTo(level, camera.x, camera.y, camera.z, 90, pitch);
            }
            if (stage < 3) {
                // Immobilization belongs only to the explicitly labelled visual fixture.
                dragon.setPos(0, 84, 0);
                dragon.setDeltaMovement(Vec3.ZERO);
                call(dragon, "setHovering", new Class<?>[]{boolean.class}, true);
                call(dragon, "setBreathingFire", new Class<?>[]{boolean.class}, true);
                call(dragon, "breathAttack", new Class<?>[]{double.class, double.class, double.class, boolean.class},
                        target.getX(), target.getY(), target.getZ(), false);
            }
            Vec3 mouth = mouth();
            result.minimumDistance = Math.min(result.minimumDistance, mouth.distanceTo(target.position()));
            Vec3 end = (Vec3) call(dragon, "getFireBreathTarget", new Class<?>[]{Vec3.class}, target.position());
            result.maximumEndpointDistance = Math.max(result.maximumEndpointDistance, mouth.distanceTo(end));
            result.minimumEndpointDistance = Math.min(result.minimumEndpointDistance, mouth.distanceTo(end));
            result.maximumHoverProgress = Math.max(result.maximumHoverProgress, ((Number) field(dragon, "hoverProgress")).doubleValue());
            result.maximumBreathProgress = Math.max(result.maximumBreathProgress, ((Number) field(dragon, "fireBreathProgress")).doubleValue());
            result.healthAfter = target.getHealth();
            result.aiMoved |= stage == 3 && dragon.position().distanceTo(new Vec3(0, 84, 0)) > 1;
            result.aiBreathing |= stage == 3 && (boolean) call(dragon, "isBreathingFire", new Class<?>[]{});
            if (ticks >= 80 && (stage < 3 || result.aiBreathing && result.maximumHoverProgress >= 5
                    && ((Number) field(dragon, "burnProgress")).intValue() >= 36)) result.captureReady = true;
            int duration = stage < 3 ? 130 : 500;
            if (ticks >= duration || stage == 3 && ticks > 110 && result.captureRequested && result.aiBreathing && result.maximumHoverProgress >= 10) {
                require(result.captureRequested, result.name + ": no rendered screenshot requested");
                require(result.captureModelInFrustum, result.name + ": screenshot did not include the rendered mouth/model");
                require(result.captureVisibleParticles >= 12, result.name + ": screenshot lacked grown visible flame particles");
                require(result.peakBoundedParticles > 0, result.name + ": no bounded flame reached the client renderer");
                require(result.anchoredParticleSamples > 0 && result.maximumOriginError <= 0.0001,
                        result.name + ": flames did not start between actual rendered lip surfaces");
                require(result.maximumJawOpeningRadians >= 0.55,
                        result.name + ": authored fire-breath jaw pose was not open");
                require(result.maximumEndpointDistance <= range + 0.001, result.name + ": endpoint exceeded range");
                if (stage == 0) require(result.healthAfter == result.healthBefore, "Distant target was damaged by bounded stream");
                if (stage == 1) require(result.healthAfter < result.healthBefore, "Exposed near target received no original fire damage");
                if (stage == 2) {
                    require(result.healthAfter == result.healthBefore, "Target behind bedrock was damaged");
                    require(result.maximumEndpointDistance < result.initialDistance - 2, "Wall did not clip endpoint");
                    for (BlockPos pos : wall) require(level.getBlockState(pos).is(Blocks.BEDROCK), "Cover block changed");
                }
                if (stage == 3) {
                    require(result.aiMoved, "Automatic hover dragon did not approach without fixture movement");
                    require(result.minimumDistance <= range, "Automatic hover did not reach mouth range");
                    require(result.aiBreathing && result.maximumHoverProgress >= 10, "Automatic hover did not blend original hover and breath poses");
                }
                result.completed = true;
                result.finalPosition = dragon.position().toString();
                LOGGER.info("AVB_DRAGON_FIRE_SMOKE_CASE_DONE: {} health={} particles={} hover={} minDistance={}",
                        result.name, result.healthAfter, result.peakBoundedParticles, result.maximumHoverProgress, result.minimumDistance);
                nextCase();
            }
        } catch (Throwable exception) {
            LOGGER.error("AVB_DRAGON_FIRE_SMOKE_SERVER_EXCEPTION", exception);
            fail(exception.toString());
            done = true;
        }
    }

    private void sampleParticles(Minecraft mc) throws Exception {
        Observation result = active;
        if (result == null) return;
        result.currentBoundedParticles = 0;
        // The same dragon is reused; all prior-case flames expire within 35 ticks at this 24-block range.
        // Do not let remaining wall flames establish evidence for the later autonomous hover case.
        if (ticks < 35) return;
        Object groups = field(mc.particleEngine, "particles");
        if (!(groups instanceof Map<?, ?> map)) throw new IllegalStateException("Unexpected particle engine storage");
        int count = 0;
        for (Object group : map.values()) if (group instanceof Iterable<?> particles) for (Object particle : particles) {
            if (!particle.getClass().getName().endsWith("DragonFlameParticle")) continue;
            if (!(particle instanceof Particle flame) || !flame.isAlive()) continue;
            float limit = ((Number) field(particle, "maxTravelDistance")).floatValue();
            if (!(limit > 0)) continue;
            count++;
            Vec3 origin = (Vec3) field(particle, "mouth");
            Vec3 upper = (Vec3) field(particle, "anchorUpperLip");
            Vec3 lower = (Vec3) field(particle, "anchorLowerLip");
            require(upper != null && lower != null, "Bounded flame used approximate origin without lip geometry");
            if (upper != null && lower != null) {
                result.anchoredParticleSamples++;
                result.maximumOriginError = Math.max(result.maximumOriginError, origin.distanceTo(upper.add(lower).scale(0.5)));
                result.maximumJawOpeningRadians = Math.max(result.maximumJawOpeningRadians,
                        ((Number) field(particle, "anchorJawAngle")).doubleValue());
                result.maximumLipGap = Math.max(result.maximumLipGap, upper.distanceTo(lower));
                require(((Number) field(particle, "dragonId")).intValue() == dragon.getId(), "Bounded flame attached to wrong dragon");
            }
            Vec3 position = new Vec3(((Number) field(particle, "x")).doubleValue(),
                    ((Number) field(particle, "y")).doubleValue(), ((Number) field(particle, "z")).doubleValue());
            double distance = origin.distanceTo(position);
            result.maximumParticleTravel = Math.max(result.maximumParticleTravel, distance);
            require(distance <= limit + 0.02 && limit <= range + 0.01, "Rendered flame exceeded packet travel bound");
        }
        result.currentBoundedParticles = count;
        result.peakBoundedParticles = Math.max(result.peakBoundedParticles, count);
    }

    private void rendered(RenderLevelStageEvent event) {
        if (finished || event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        Minecraft mc = Minecraft.getInstance();
        if (prepared && !clientReady && mc.level != null && mc.player != null
                && mc.level.getEntity(dragon.getId()) != null) {
            if (firstDragonFrame == 0) firstDragonFrame = System.nanoTime();
            warmupFrames++;
            if (warmupFrames >= 30 && System.nanoTime() - firstDragonFrame >= 3_000_000_000L) {
                clientReady = true;
                LOGGER.info("AVB_DRAGON_FIRE_SMOKE_CLIENT_READY: {} actual level frames and synchronized dragon", warmupFrames);
            }
        }
        Observation result = active;
        if (result == null || !result.captureReady || result.captureRequested || result.currentBoundedParticles == 0
                || mc.level == null) return;
        Entity clientDragon = mc.level.getEntity(dragon.getId());
        if (clientDragon == null || !event.getFrustum().isVisible(clientDragon.getBoundingBox())) return;
        try {
            int visible = 0, grownVisible = 0;
            List<String> examples = new ArrayList<>();
            float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
            Object groups = field(mc.particleEngine, "particles");
            if (groups instanceof Map<?, ?> map) for (Object group : map.values())
                if (group instanceof Iterable<?> particles) for (Object particle : particles) {
                    if (!(particle instanceof SingleQuadParticle flame) || !flame.isAlive()
                            || !particle.getClass().getName().endsWith("DragonFlameParticle")
                            || ((Number) field(particle, "maxTravelDistance")).floatValue() <= 0
                            || ((Number) field(particle, "dragonId")).intValue() != dragon.getId()
                            || flame.getQuadSize(partialTick) < 0.12F
                            || !event.getFrustum().isVisible(flame.getRenderBoundingBox(partialTick))) continue;
                    visible++;
                    if (((Number) field(particle, "age")).intValue() >= 8) grownVisible++;
                    if (examples.size() < 5) examples.add(flame.getPos() + " age=" + field(particle, "age")
                            + " sprite=" + flame.getQuadSize(partialTick));
                }
            result.maximumVisibleParticles = Math.max(result.maximumVisibleParticles, visible);
            if (visible < 12 || stage == 3 && grownVisible < 8) return;
            Class<?> feature = Class.forName("com.iafenvoy.iceandfire.render.entity.feature.FireDragonMouthFeatureRenderer");
            Object attachment = feature.getMethod("attachmentFor", clientDragon.getClass()).invoke(null, clientDragon);
            if (attachment == null || ((Number) call(attachment, "tick", new Class<?>[]{})).longValue() != mc.level.getGameTime()) return;
            Vec3 capturedMouth = (Vec3) call(attachment, "mouth", new Class<?>[]{});
            if (!event.getFrustum().isVisible(AABB.ofSize(capturedMouth, 1, 1, 1))) return;
            result.captureMouth = capturedMouth.toString();
            result.captureJawOpeningRadians = ((Number) call(attachment, "jawAngle", new Class<?>[]{})).doubleValue();
            result.captureModelInFrustum = true;
            result.captureVisibleParticles = visible;
            result.captureParticleExamples = examples;
        } catch (Exception exception) { fail("Cannot validate screenshot mouth: " + exception); return; }
        result.captureRequested = true;
        String name = "dragon-fire-" + result.name + ".png";
        screenshots.incrementAndGet();
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), message -> {
            try {
                Path image = directory.resolve("screenshots").resolve(name);
                if (!Files.isRegularFile(image) || Files.size(image) < 1000) fail("Screenshot absent: " + name);
                else result.screenshot = "screenshots/" + name;
            } catch (Exception exception) { fail(exception.toString()); }
            finally { screenshots.decrementAndGet(); }
        });
    }

    private Vec3 mouth() throws Exception { return (Vec3) call(dragon, "getHeadPosition", new Class<?>[]{}); }

    private static Object call(Object instance, String name, Class<?>[] types, Object... values) throws Exception {
        return instance.getClass().getMethod(name, types).invoke(instance, values);
    }

    private static Field findField(Object instance, String name) throws NoSuchFieldException {
        for (Class<?> type = instance.getClass(); type != null; type = type.getSuperclass()) {
            try { Field field = type.getDeclaredField(name); field.setAccessible(true); return field; }
            catch (NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(instance.getClass().getName() + "." + name);
    }

    private static Object field(Object instance, String name) throws Exception { return findField(instance, name).get(instance); }
    private static void setField(Object instance, String name, Object value) throws Exception { findField(instance, name).set(instance, value); }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void setEnum(Object instance, String name, String value) throws Exception {
        Field field = findField(instance, name);
        field.set(instance, Enum.valueOf((Class) field.getType(), value));
    }

    private void require(boolean condition, String message) { if (!condition) fail(message); }
    private void fail(String message) { if (!failures.contains(message)) failures.add(message); LOGGER.error("AVB_DRAGON_FIRE_SMOKE_FAIL: {}", message); }

    private void finish(Minecraft mc) {
        if (finished) return;
        finished = true;
        try {
            if (safeDirectory) {
                Map<String, Object> report = new LinkedHashMap<>();
                report.put("result", failures.isEmpty() && cases.size() == 4 && cases.stream().allMatch(o -> o.completed) ? "PASS" : "FAIL");
                report.put("time", Instant.now().toString());
                report.put("world", worldName);
                report.put("fireBreathRange", range);
                report.put("cases", cases);
                report.put("failures", failures);
                Files.writeString(directory.resolve("dragon-fire-smoke-report.json"), new GsonBuilder().setPrettyPrinting().create().toJson(report));
                LOGGER.info("AVB_DRAGON_FIRE_SMOKE_RESULT: {}", report.get("result"));
            }
        } catch (Exception exception) { LOGGER.error("AVB_DRAGON_FIRE_SMOKE_REPORT_EXCEPTION", exception); }
        mc.stop();
    }

    private static final class Observation {
        final String name, mode;
        String dragonUuid, targetUuid, initialPosition, finalPosition, screenshot, captureMouth;
        float healthBefore, healthAfter;
        int dragonAge;
        boolean male;
        volatile long anchoredParticleSamples;
        volatile double maximumOriginError, maximumJawOpeningRadians, maximumLipGap, captureJawOpeningRadians;
        double initialDistance, minimumDistance = Double.MAX_VALUE, maximumEndpointDistance;
        double minimumEndpointDistance = Double.MAX_VALUE, maximumHoverProgress, maximumBreathProgress, maximumParticleTravel;
        volatile int peakBoundedParticles, currentBoundedParticles, maximumVisibleParticles, captureVisibleParticles;
        List<String> captureParticleExamples;
        volatile boolean captureReady, captureRequested, captureModelInFrustum, completed;
        boolean aiMoved, aiBreathing;
        Observation(String name, String mode) { this.name = name; this.mode = mode; }
    }
}
