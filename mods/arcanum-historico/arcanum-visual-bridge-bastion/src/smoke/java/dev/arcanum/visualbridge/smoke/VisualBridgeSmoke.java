package dev.arcanum.visualbridge.smoke;

import com.google.gson.GsonBuilder;
import com.hollingsworth.arsnouveau.api.event.EffectResolveEvent;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.api.spell.SpellContext;
import com.hollingsworth.arsnouveau.api.spell.SpellResolver;
import com.hollingsworth.arsnouveau.common.entity.EntityProjectileSpell;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentAmplify;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentExtendTime;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentSplit;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentSensitive;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectHarm;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectIgnite;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectFreeze;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectGrow;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectHeal;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectWither;
import com.hollingsworth.arsnouveau.common.spell.method.MethodProjectile;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import com.hollingsworth.arsnouveau.setup.registry.ItemsRegistry;
import com.mojang.logging.LogUtils;
import dev.arcanum.visualbridge.client.ArcanumProjectileRenderer;
import dev.arcanum.visualbridge.client.BridgeConfig;
import dev.arcanum.visualbridge.client.CastGesture;
import dev.arcanum.visualbridge.client.FlightVisuals;
import dev.arcanum.visualbridge.client.ElementalProjectileModels;
import dev.arcanum.visualbridge.client.OriginalResolveVisuals;
import dev.arcanum.visualbridge.client.ProjectilePresentation;
import dev.arcanum.visualbridge.visual.VisualProfiles;
import dev.arcanum.visualbridge.visual.ElementalStyle;
import dev.arcanum.visualbridge.visual.GlyphSemantics;
import dev.arcanum.visualbridge.progression.ManaOrigin;
import dev.arcanum.visualbridge.progression.ManaOrigins;
import dev.arcanum.visualbridge.progression.ManaTier;
import dev.arcanum.visualbridge.progression.ManaProfileController;
import dev.arcanum.visualbridge.common.spell.EffectTemporalStasis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.CameraType;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/** Separate development mod: never packaged in the production addon. */
@Mod(value = "arcanum_visual_bridge_smoke", dist = Dist.CLIENT)
public final class VisualBridgeSmoke {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int CASE_TICKS = 105;
    private static final AABB ARENA = new AABB(-12, 79, -4, 12, 90, 28);
    private final List<Observation> cases = new ArrayList<>();
    private final List<String> failures = new ArrayList<>();
    private final AtomicInteger pendingScreenshots = new AtomicInteger();
    private final long deadline = System.nanoTime() + 600_000_000_000L;
    private final String worldName = "arcanum-smoke-" + UUID.randomUUID();
    private final boolean shaderRequested = Boolean.getBoolean("arcanum.visualShader");
    private final String mode = shaderRequested ? "shader" : "plain";
    private final String capturePrefix = "elements-" + mode + "-" + UUID.randomUUID().toString().substring(0, 8) + "-";
    private final Map<String, Object> environment = new LinkedHashMap<>();
    private volatile Observation active;
    private volatile boolean serverPrepared;
    private volatile boolean serverDone;
    private boolean worldRequested;
    private boolean setupRequested;
    private boolean finished;
    private boolean originalEnabled;
    private int originalTrailBudget, originalImpactBudget;
    private boolean shaderConfigured, shaderVerified, originalShadersEnabled;
    private String originalShaderPack;
    private Object irisConfiguration;
    private boolean safeDirectory;
    private int caseIndex = -1;
    private int caseTick;
    private int clientTicks;
    private int lastImpactClientTick;
    private Observation clientCase;
    private Path gameDirectory;
    private ServerPlayer player;
    private LivingEntity centralTarget;
    private final Map<UUID, Vec3> initialMotion = new LinkedHashMap<>();

    public VisualBridgeSmoke() {
        if (!Boolean.getBoolean("arcanum.smoke")) return;
        if (Boolean.getBoolean("arcanum.hurricaneFireGameplaySmoke")) { new HurricaneFireGameplaySmoke(); return; }
        if (Boolean.getBoolean("arcanum.crushGameplaySmoke")) { new CrushGameplaySmoke(); return; }
        if (Boolean.getBoolean("arcanum.sustainedSmoke")) { new SustainedSmoke(); return; }
        if (Boolean.getBoolean("arcanum.temporalSmoke")) { new TemporalSmoke(); return; }
        if (Boolean.getBoolean("arcanum.progressionSmoke")) { new ProgressionSmoke(); return; }
        if (Boolean.getBoolean("arcanum.tornadoSmoke")) { new TornadoSmoke(); return; }
        if (Boolean.getBoolean("arcanum.windSmoke")) { new WindBridgeSmoke(); return; }
        if (Boolean.getBoolean("arcanum.dragonFireSmoke")) { new DragonFireSmoke(); return; }
        if (Boolean.getBoolean("arcanum.dragonEcologySmoke")) { new DragonEcologySmoke(); return; }
        NeoForge.EVENT_BUS.addListener(this::clientTick);
        NeoForge.EVENT_BUS.addListener(this::serverTick);
        NeoForge.EVENT_BUS.addListener(this::effectResolved);
        NeoForge.EVENT_BUS.addListener(this::rendered);
        LOGGER.info("AVB_SMOKE_START: isolated development runtime, real Ars casts");
    }

    private void clientTick(ClientTickEvent.Post event) {
        if (finished) return;
        try {
            Minecraft mc = Minecraft.getInstance();
            clientTicks++;
            if (System.nanoTime() > deadline) {
                fail("Timed out waiting for world, casts or screenshots");
                finish(mc);
                return;
            }
            if (!worldRequested && mc.screen instanceof AccessibilityOnboardingScreen onboarding) {
                Path directory = mc.gameDirectory.toPath().toAbsolutePath().normalize();
                if (!directory.endsWith(Path.of("runs", "visual-smoke"))) {
                    throw new IllegalStateException("Unsafe smoke game directory: " + directory);
                }
                onboarding.onClose();
                return;
            }
            if (!worldRequested && mc.screen instanceof TitleScreen) {
                gameDirectory = mc.gameDirectory.toPath().toAbsolutePath().normalize();
                // This mod must never automate a launcher profile or an existing world.
                if (!gameDirectory.endsWith(Path.of("runs", "visual-smoke"))) {
                    throw new IllegalStateException("Unsafe smoke game directory: " + gameDirectory);
                }
                safeDirectory = true;
                originalEnabled = BridgeConfig.ENABLED.get();
                originalTrailBudget = BridgeConfig.TRAIL_BUDGET.get();
                originalImpactBudget = BridgeConfig.IMPACT_BUDGET.get();
                configureShader();
                mc.options.pauseOnLostFocus = false;
                mc.options.hideGui = true;
                mc.options.bobView().set(false);
                mc.options.renderDistance().set(5);
                mc.options.simulationDistance().set(5);
                mc.options.framerateLimit().set(60);
                mc.options.fov().set(70);
                mc.options.gamma().set(1.0);
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                // Keep Essential's offline dev cape path out of this isolated fixture.
                mc.options.toggleModelPart(PlayerModelPart.CAPE, false);
                GameRules rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                rules.getRule(GameRules.RULE_DOFIRETICK).set(false, null);
                rules.getRule(GameRules.RULE_RANDOMTICKING).set(0, null);
                rules.getRule(GameRules.RULE_SPAWN_CHUNK_RADIUS).set(0, null);
                worldRequested = true;
                mc.createWorldOpenFlows().createFreshLevel(worldName,
                        new LevelSettings(worldName, GameType.CREATIVE, false, Difficulty.NORMAL,
                                true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(4386913L, false, false),
                        registry -> registry.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
                LOGGER.info("AVB_SMOKE_WORLD: {}", worldName);
            }
            if (!setupRequested && mc.player != null && mc.level != null && mc.getSingleplayerServer() != null) {
                setupRequested = true;
                environment.put("selectedResourcePacks", mc.getResourcePackRepository().getSelectedIds());
                mc.getSingleplayerServer().execute(() -> prepare(mc.getSingleplayerServer(), mc.player.getUUID()));
            }
            Observation observation = active;
            if (observation == null || mc.level == null || mc.player == null) return;
            if (!shaderVerified) verifyShader();
            if (clientCase != observation) {
                clientCase = observation;
                BridgeConfig.ENABLED.set(observation.enabled);
                BridgeConfig.TRAIL_BUDGET.set(observation.zeroTrail ? 0 : 96);
                BridgeConfig.IMPACT_BUDGET.set(160);
                observation.flightStart = FlightVisuals.flightTicks();
                observation.impactStart = FlightVisuals.impactCount();
                observation.familyFlightStart = FlightVisuals.familyFlights(observation.mask);
                observation.familyImpactStart = FlightVisuals.familyImpacts(observation.mask);
                observation.modelStart = ElementalProjectileModels.renderCalls();
                observation.suppressedStart = OriginalResolveVisuals.suppressedCount();
                observation.restoredStart = OriginalResolveVisuals.restoredCount();
                observation.gestureStart = CastGesture.triggerCount();
                lastImpactClientTick = -1;
            }
            boolean gestureActive = CastGesture.isActive(mc.player);
            observation.gestureSeen |= gestureActive;
            observation.gestureReleased |= observation.gestureSeen && !gestureActive;
            for (Entity entity : mc.level.entitiesForRendering()) {
                if (!(entity instanceof EntityProjectileSpell projectile) || projectile.resolver() == null
                        || !observation.name.equals(projectile.resolver().spell.name())) continue;
                observation.clientProjectileSeen = true;
                observation.clientProjectileCount = Math.max(observation.clientProjectileCount,
                        mc.level.getEntitiesOfClass(EntityProjectileSpell.class, ARENA,
                                p -> p.resolver() != null && observation.name.equals(p.resolver().spell.name())).size());
                observation.rendererInstalled |= mc.getEntityRenderDispatcher().getRenderer(projectile)
                        instanceof ArcanumProjectileRenderer;
                var profile = VisualProfiles.forProjectile(projectile);
                observation.profileSeen |= profile.isPresent();
                if (profile.isPresent()) {
                    observation.profileProjectiles = profile.get().projectileCount();
                    observation.profileDuration = profile.get().durationTicks();
                    observation.profileIntensity = profile.get().intensity();
                    observation.profileRadius = profile.get().radius();
                    var style = ElementalStyle.fromKey(profile.get().visualKey());
                    observation.profileMask = style == null ? 0 : style.mask();
                }
                if (observation.enabled && observation.supported()) {
                    Vec3 presentation = ProjectilePresentation.offset(projectile, projectile.age);
                    observation.shoulderSeen |= projectile.age < 12 && presentation.y < -0.0001;
                    observation.aimConverged |= projectile.age >= 12 && presentation.lengthSqr() == 0;
                    if ("fire".equals(observation.name) && gestureActive && projectile.age >= 3
                            && projectile.age <= 7 && !observation.gestureRequested) {
                        observation.gestureRequested = true;
                        observation.gestureReady = true;
                        // A client-only observer shows the casting arm from its side.
                        // The real player keeps aiming and casting along the original Ars ray.
                        ArmorStand observer = new ArmorStand(mc.level, mc.player.getX() - 4,
                                mc.player.getY() + 1.7, mc.player.getZ() - 1);
                        observer.setPos(observer.getX(), observer.getY() - observer.getEyeHeight(), observer.getZ());
                        observer.xo = observer.getX(); observer.yo = observer.getY(); observer.zo = observer.getZ();
                        observer.setYRot(-63.4f); observer.yRotO = -63.4f;
                        observer.setXRot(5.1f); observer.xRotO = 5.1f;
                        mc.options.setCameraType(CameraType.FIRST_PERSON);
                        mc.setCameraEntity(observer);
                    }
                }
                if (projectile.age >= 14 && !observation.flightRequested) {
                    observation.flightRequested = true;
                    observation.flightReady = true;
                }
            }
            observation.flightTicks = FlightVisuals.flightTicks() - observation.flightStart;
            observation.impactCount = FlightVisuals.impactCount() - observation.impactStart;
            observation.suppressedCount = OriginalResolveVisuals.suppressedCount() - observation.suppressedStart;
            observation.restoredCount = OriginalResolveVisuals.restoredCount() - observation.restoredStart;
            observation.gestureCount = CastGesture.triggerCount() - observation.gestureStart;
            observation.familyFlights = FlightVisuals.familyFlights(observation.mask) - observation.familyFlightStart;
            observation.familyImpacts = FlightVisuals.familyImpacts(observation.mask) - observation.familyImpactStart;
            observation.modelCalls = ElementalProjectileModels.renderCalls() - observation.modelStart;
            if (observation.resolveEvents > 0 && lastImpactClientTick < 0
                    && (!observation.enabled || observation.impactCount > 0 || !observation.supported())) {
                lastImpactClientTick = clientTicks;
            }
            if (lastImpactClientTick >= 0 && clientTicks - lastImpactClientTick >= 2
                    && !observation.impactRequested) {
                observation.impactRequested = true;
                observation.impactReady = true;
            }
            if (serverDone && pendingScreenshots.get() == 0) {
                for (Observation result : cases) validate(result);
                validateBaseline();
                finish(mc);
            }
        } catch (Throwable throwable) {
            fail("Client exception: " + throwable);
            LOGGER.error("AVB_SMOKE_EXCEPTION", throwable);
            finish(Minecraft.getInstance());
        }
    }

    private void configureShader() throws ReflectiveOperationException {
        try {
            Class<?> iris = Class.forName("net.irisshaders.iris.Iris");
            irisConfiguration = iris.getMethod("getIrisConfig").invoke(null);
            Class<?> configClass = irisConfiguration.getClass();
            originalShadersEnabled = (boolean) configClass.getMethod("areShadersEnabled").invoke(irisConfiguration);
            originalShaderPack = ((java.util.Optional<?>) configClass.getMethod("getShaderPackName")
                    .invoke(irisConfiguration)).map(Object::toString).orElse(null);
            if (shaderRequested) configClass.getMethod("setShaderPackName", String.class)
                    .invoke(irisConfiguration, "BSL_v10.1.1 + Clrwl_1.0.5.zip");
            configClass.getMethod("setShadersEnabled", boolean.class).invoke(irisConfiguration, shaderRequested);
            configClass.getMethod("save").invoke(irisConfiguration);
            iris.getMethod("reload").invoke(null);
            shaderConfigured = true;
            environment.put("irisPresent", true);
        } catch (ClassNotFoundException absent) {
            environment.put("irisPresent", false);
            if (shaderRequested) throw new IllegalStateException("Shader run requires the staged original Iris/BSL runtime", absent);
        }
    }

    private void verifyShader() throws ReflectiveOperationException {
        shaderVerified = true;
        if (irisConfiguration == null) {
            environment.put("shaderActive", false);
            return;
        }
        Class<?> iris = Class.forName("net.irisshaders.iris.Iris");
        String name = (String) iris.getMethod("getCurrentPackName").invoke(null);
        boolean packPresent = ((java.util.Optional<?>) iris.getMethod("getCurrentPack").invoke(null)).isPresent();
        boolean fallback = (boolean) iris.getMethod("isFallback").invoke(null);
        var error = (java.util.Optional<?>) iris.getMethod("getStoredError").invoke(null);
        environment.put("activeShader", name);
        environment.put("shaderActive", packPresent);
        environment.put("shaderFallback", fallback);
        environment.put("shaderError", error.map(Object::toString).orElse("none"));
        if (shaderRequested) {
            boolean compatible = (boolean) Class.forName("dev.djefrey.colorwheel.ClrwlBackend")
                    .getMethod("isUsingCompatibleShaderPack").invoke(null);
            environment.put("colorwheelCompatible", compatible);
            require(packPresent && !fallback && error.isEmpty() && compatible
                            && name.equals("BSL_v10.1.1 + Clrwl_1.0.5.zip"),
                    "Shader run did not activate the real patched BSL/Colorwheel pipeline");
        } else require(!packPresent, "Plain run unexpectedly retained a shaderpack");
    }

    private void prepare(MinecraftServer server, UUID playerId) {
        try {
            player = server.getPlayerList().getPlayer(playerId);
            if (player == null) throw new IllegalStateException("Integrated test player not available");
            // Administrative test funding avoids the progression system's random no-mana birth.
            ManaOrigins.get(server).set(playerId, new ManaOrigin(2500, 0x75B9FF,
                    GlyphSemantics.Element.ARCANE, true, ManaTier.NORMAL));
            ManaProfileController.sync(player);
            ServerLevel level = player.serverLevel();
            level.setDayTime(6000);
            level.setWeatherParameters(6000, 0, false, false);
            for (int x = -11; x <= 11; x++) {
                for (int z = -3; z <= 27; z++) {
                    level.setBlock(new BlockPos(x, 80, z), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
                }
                for (int y = 81; y <= 86; y++) {
                    level.setBlock(new BlockPos(x, y, 21), Blocks.DEEPSLATE_BRICKS.defaultBlockState(), 3);
                }
            }
            player.setGameMode(GameType.CREATIVE);
            player.teleportTo(0.5, 81, 0.5);
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            cases.add(new Observation("baseline_fire", false, true, 1, 60));
            cases.add(new Observation("fire", true, true, 1, 60));
            cases.add(new Observation("split_fire", true, true, 2, 100));
            cases.add(new Observation("fallback_harm", true, false, 1, 0));
            cases.add(new Observation("fire_harm", true, true, 1, 60));
            cases.add(new Observation("fire_block", true, true, 1, 60));
            addPair("ice_freeze", ElementalStyle.ICE, 1, 200);
            addPair("nature_grow", ElementalStyle.NATURE, 1, 0);
            addPair("holy_heal", ElementalStyle.HOLY, 1, 0);
            addPair("void_wither", ElementalStyle.VOID, 1, 200);
            addPair("hybrid_fire_freeze", ElementalStyle.FIRE | ElementalStyle.ICE, 2, 200);
            cases.add(new Observation("ice_zero_trail", true, ElementalStyle.ICE, 1, 200, true));
            addPair("temporal_stasis", ElementalStyle.TIME, 1, 60);
            serverPrepared = true;
            LOGGER.info("AVB_SMOKE_ARENA_READY");
        } catch (Throwable throwable) {
            fail("Server setup exception: " + throwable);
            serverDone = true;
        }
    }

    private void addPair(String name, int mask, int projectiles, int duration) {
        cases.add(new Observation("baseline_" + name, false, mask, projectiles, duration, false));
        cases.add(new Observation(name, true, mask, projectiles, duration, false));
    }

    private void serverTick(ServerTickEvent.Post event) {
        if (!serverPrepared || serverDone || finished) return;
        try {
            if (active == null) {
                if (++caseTick < 60) return; // Let chunks, lighting and player packets settle.
                beginCase();
                return;
            }
            caseTick++;
            if (caseTick == 20) cast();
            if (caseTick > 20) {
                for (EntityProjectileSpell projectile : player.serverLevel().getEntitiesOfClass(
                        EntityProjectileSpell.class, ARENA)) {
                    Vec3 initial = initialMotion.get(projectile.getUUID());
                    if (initial != null) {
                        active.motionSamples++;
                        active.maxMotionDeviation = Math.max(active.maxMotionDeviation,
                                projectile.getDeltaMovement().distanceTo(initial));
                    }
                }
            }
            if (caseTick == 30) {
                // Move the observer after launch; the Ars projectile keeps its original motion.
                player.connection.teleport(-5.5, 81, 11.5, -90f, 0f);
            }
            if (caseTick == 95) {
                active.healthAfter = centralTarget.getHealth();
                active.fireTicksAfter = centralTarget.getRemainingFireTicks();
            }
            if (caseTick >= CASE_TICKS) {
                LOGGER.info("AVB_SMOKE_CASE_DONE: {} mana={} count={} resolves={} fire={}", active.name,
                        active.manaDebit, active.serverProjectileCount, active.resolveEvents, active.fireTicksAtResolve);
                beginCase();
            }
        } catch (Throwable throwable) {
            fail("Server cast exception: " + throwable);
            LOGGER.error("AVB_SMOKE_EXCEPTION", throwable);
            serverDone = true;
        }
    }

    private void beginCase() {
        ServerLevel level = player.serverLevel();
        for (Entity entity : level.getEntities(player, ARENA)) {
            if (entity instanceof EntityProjectileSpell || entity instanceof Mob) entity.discard();
        }
        if (++caseIndex >= cases.size()) {
            serverDone = true;
            return;
        }
        active = cases.get(caseIndex);
        initialMotion.clear();
        caseTick = 0;
        player.connection.teleport(0.5, 81, 0.5, 0f, 0f);
        player.setYRot(0f);
        float pitch = active.mask == ElementalStyle.NATURE ? 4.2f : active.mask == ElementalStyle.HOLY ? 2.6f : 0f;
        player.setXRot(pitch);
        player.connection.teleport(0.5, 81, 0.5, 0f, pitch);
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.setMainArm("fire_harm".equals(active.name) ? HumanoidArm.LEFT : HumanoidArm.RIGHT);
        player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(ItemsRegistry.CREATIVE_SPELLBOOK.get()));
        for (int x = -2; x <= 2; x++) for (int z = 15; z <= 19; z++) {
            level.setBlock(new BlockPos(x, 81, z), Blocks.AIR.defaultBlockState(), 3);
            level.setBlock(new BlockPos(x, 80, z), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
        }
        centralTarget = active.mask == ElementalStyle.HOLY ? healingTarget(level) : target(level, 0.5);
        if (active.blockTarget()) centralTarget.discard();
        if (active.mask == ElementalStyle.NATURE) {
            for (int x = -2; x <= 2; x++) for (int z = 15; z <= 19; z++) {
                level.setBlock(new BlockPos(x, 80, z), Blocks.FARMLAND.defaultBlockState(), 3);
                level.setBlock(new BlockPos(x, 81, z), Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 5), 3);
            }
            active.cropAgeBefore = 5;
        }
        if (active.expectedProjectiles > 1) {
            target(level, -2.5);
            target(level, 3.5);
        }
        active.healthBefore = centralTarget.getHealth();
    }

    private LivingEntity healingTarget(ServerLevel level) {
        var target = EntityType.COW.create(level);
        if (target == null) throw new IllegalStateException("Unable to create healing target");
        target.setPos(.5, 81, 17.5);
        target.setNoAi(true);
        target.setPersistenceRequired();
        target.setHealth(4);
        level.addFreshEntity(target);
        return target;
    }

    private static int cropAge(ServerLevel level, BlockPos position) {
        var state = level.getBlockState(position);
        return state.is(Blocks.WHEAT) ? state.getValue(CropBlock.AGE) : -1;
    }

    private Husk target(ServerLevel level, double x) {
        Husk target = EntityType.HUSK.create(level);
        if (target == null) throw new IllegalStateException("Unable to create damage target");
        target.setPos(x, 81, 17.5);
        target.setNoAi(true);
        target.setPersistenceRequired();
        // A bare, unarmored fixture makes the observed Harm amount directly comparable to Ars stats.
        target.getAttribute(Attributes.ARMOR).setBaseValue(0);
        level.addFreshEntity(target);
        return target;
    }

    private void cast() {
        Observation result = active;
        Spell spell = result.mask == ElementalStyle.ICE ? new Spell(MethodProjectile.INSTANCE, EffectFreeze.INSTANCE)
                : result.mask == ElementalStyle.TIME ? new Spell(MethodProjectile.INSTANCE, EffectTemporalStasis.INSTANCE)
                : result.mask == ElementalStyle.NATURE ? new Spell(MethodProjectile.INSTANCE,
                AugmentSensitive.INSTANCE, EffectGrow.INSTANCE)
                : result.mask == ElementalStyle.HOLY ? new Spell(MethodProjectile.INSTANCE, EffectHeal.INSTANCE)
                : result.mask == ElementalStyle.VOID ? new Spell(MethodProjectile.INSTANCE, EffectWither.INSTANCE)
                : result.mask == (ElementalStyle.FIRE | ElementalStyle.ICE) ? new Spell(MethodProjectile.INSTANCE,
                AugmentSplit.INSTANCE, EffectIgnite.INSTANCE, EffectFreeze.INSTANCE, AugmentAmplify.INSTANCE)
                : switch (result.name) {
            case "split_fire" -> new Spell(MethodProjectile.INSTANCE, AugmentSplit.INSTANCE,
                    EffectIgnite.INSTANCE, AugmentExtendTime.INSTANCE);
            case "fallback_harm" -> new Spell(MethodProjectile.INSTANCE, EffectHarm.INSTANCE);
            case "fire_harm" -> new Spell(MethodProjectile.INSTANCE, EffectIgnite.INSTANCE,
                    EffectHarm.INSTANCE, AugmentAmplify.INSTANCE);
            default -> new Spell(MethodProjectile.INSTANCE, EffectIgnite.INSTANCE);
        };
        spell = spell.withName(result.name);
        result.recipe = spell.serializeRecipe().stream().map(Object::toString).toList();
        var mana = CapabilityRegistry.getMana(player);
        if (mana == null) throw new IllegalStateException("Ars mana capability missing");
        mana.setMaxMana(2500);
        mana.setMana(2500);
        SpellResolver resolver = new SpellResolver(SpellContext.fromEntity(spell, player, ItemStack.EMPTY));
        result.cost = resolver.getExpendedCost();
        result.manaBefore = mana.getCurrentMana();
        result.castSucceeded = resolver.onCast(ItemStack.EMPTY, player.serverLevel());
        result.manaAfter = CapabilityRegistry.getMana(player).getCurrentMana();
        result.manaDebit = result.manaBefore - result.manaAfter;
        List<EntityProjectileSpell> projectiles = player.serverLevel().getEntitiesOfClass(
                EntityProjectileSpell.class, ARENA, p -> p.resolver() != null && result.name.equals(p.resolver().spell.name()));
        result.serverProjectileCount = projectiles.size();
        for (EntityProjectileSpell projectile : projectiles) {
            initialMotion.put(projectile.getUUID(), projectile.getDeltaMovement());
        }
        if (!projectiles.isEmpty()) {
            EntityProjectileSpell projectile = projectiles.getFirst();
            result.speed = projectile.getDeltaMovement().length();
            result.hitboxWidth = projectile.getBbWidth();
            result.hitboxHeight = projectile.getBbHeight();
            result.expirationTicks = projectile.getExpirationTime();
        }
        LOGGER.info("AVB_SMOKE_CAST: {} success={} mana debit={} cost={} projectiles={}", result.name,
                result.castSucceeded, result.manaDebit, result.cost, projectiles.size());
    }

    private void effectResolved(EffectResolveEvent.Post event) {
        Observation result = active;
        if (result == null || event.world.isClientSide || !result.name.equals(event.spell.name())) return;
        result.resolveEvents++;
        if (event.rayTraceResult instanceof BlockHitResult hit) {
            result.blockHits++;
            if (event.resolveEffect == EffectGrow.INSTANCE) {
                result.cropAgeAfter = Math.max(result.cropAgeAfter, cropAge(player.serverLevel(), hit.getBlockPos()));
                result.growthPosition = hit.getBlockPos().toShortString();
            }
        }
        if (event.rayTraceResult instanceof EntityHitResult hit) {
            result.entityHits++;
            if (event.resolveEffect == EffectIgnite.INSTANCE) {
                result.fireTicksAtResolve = hit.getEntity().getRemainingFireTicks();
            }
            if (event.resolveEffect == EffectHarm.INSTANCE) {
                result.harmDamage = EffectHarm.INSTANCE.DAMAGE.get()
                        + EffectHarm.INSTANCE.AMP_VALUE.get() * event.spellStats.getAmpMultiplier()
                        + event.spellStats.getDamageModifier();
                if (hit.getEntity() instanceof LivingEntity living) result.healthAfterHarm = living.getHealth();
            }
            if (hit.getEntity() instanceof LivingEntity living) {
                if (event.resolveEffect == EffectTemporalStasis.INSTANCE) {
                    var stasis = net.minecraft.core.registries.BuiltInRegistries.MOB_EFFECT.getHolder(EffectTemporalStasis.STASIS_EFFECT).orElseThrow();
                    result.stasisApplied = living.hasEffect(stasis);
                }
                if (event.resolveEffect == EffectFreeze.INSTANCE && living.getEffect(MobEffects.MOVEMENT_SLOWDOWN) != null) {
                    var effect = living.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
                    result.freezeTicksAtResolve = effect.getDuration();
                    result.freezeAmplifier = effect.getAmplifier();
                }
                if (event.resolveEffect == EffectWither.INSTANCE && living.getEffect(MobEffects.WITHER) != null) {
                    var effect = living.getEffect(MobEffects.WITHER);
                    result.witherTicksAtResolve = effect.getDuration();
                    result.witherAmplifier = effect.getAmplifier();
                }
                if (event.resolveEffect == EffectHeal.INSTANCE) {
                    result.expectedHealing = EffectHeal.INSTANCE.GENERIC_DOUBLE.get()
                            + EffectHeal.INSTANCE.AMP_VALUE.get() * event.spellStats.getAmpMultiplier();
                    result.healthAfterHeal = living.getHealth();
                }
            }
        }
    }

    private void rendered(RenderLevelStageEvent event) {
        if (finished || event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        Observation result = active;
        if (result == null) return;
        if (result.gestureReady) {
            result.gestureReady = false;
            capture(result, "gesture");
            Minecraft.getInstance().setCameraEntity(Minecraft.getInstance().player);
            Minecraft.getInstance().options.setCameraType(CameraType.FIRST_PERSON);
        }
        if (result.flightReady) {
            result.flightReady = false;
            capture(result, "flight");
        }
        if (result.impactReady) {
            result.impactReady = false;
            capture(result, "impact");
        }
    }

    private void capture(Observation observation, String phase) {
        Minecraft mc = Minecraft.getInstance();
        String name = capturePrefix + observation.name + "-" + phase + ".png";
        pendingScreenshots.incrementAndGet();
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), message -> {
            try {
                Path image = gameDirectory.resolve("screenshots").resolve(name);
                if (!Files.isRegularFile(image) || Files.size(image) < 1000) {
                    fail("Screenshot missing or empty: " + name + " / " + message.getString());
                } else if ("flight".equals(phase)) {
                    observation.flightScreenshot = "screenshots/" + name;
                } else if ("gesture".equals(phase)) {
                    observation.gestureScreenshot = "screenshots/" + name;
                } else {
                    observation.impactScreenshot = "screenshots/" + name;
                }
                LOGGER.info("AVB_SMOKE_SCREENSHOT: {}", name);
            } catch (Exception exception) {
                fail("Screenshot error: " + exception);
            } finally {
                pendingScreenshots.decrementAndGet();
            }
        });
    }

    private void validate(Observation result) {
        require(result.castSucceeded, result.name + ": Ars rejected spell");
        require(Math.abs(result.manaDebit - result.cost) < 0.0001, result.name + ": mana debit differs from Ars cost");
        require(result.serverProjectileCount == result.expectedProjectiles, result.name + ": wrong server projectile count");
        require(result.clientProjectileSeen, result.name + ": no synchronized client projectile observed");
        require(result.rendererInstalled, result.name + ": renderer decorator missing");
        require(result.profileSeen == result.supported(), result.name + ": wrong profile/fallback selection");
        require(result.flightScreenshot != null && result.impactScreenshot != null, result.name + ": screenshots incomplete");
        require(result.resolveEvents > 0 && (result.blockTarget() ? result.blockHits > 0 : result.entityHits > 0),
                result.name + ": real Ars impact/effects missing");
        require(result.motionSamples > 0 && result.maxMotionDeviation < 0.000000001,
                result.name + ": original server projectile movement was altered");
        if (result.supported()) {
            require(result.profileMask == result.mask, result.name + ": wrong elemental composition");
            require(result.profileProjectiles == result.expectedProjectiles, result.name + ": wrong interpreted Split count");
            require(result.profileDuration == result.expectedDuration, result.name + ": wrong cosmetic duration estimate");
            if (result.fire && !result.blockTarget()) {
                int expectedIgnite = "split_fire".equals(result.name) ? 100 : 60;
                require(result.fireTicksAtResolve == expectedIgnite, result.name + ": Ignite server duration changed");
            }
        }
        if (result.enabled && result.supported()) {
            require(result.flightTicks > 0, result.name + ": bridge flight callback never ran");
            require(result.impactCount > 0, result.name + ": bridge impact payload never reached client");
            require(result.familyFlights > 0 && result.familyImpacts > 0, result.name + ": selected elemental family never ran");
            if (result.mask != ElementalStyle.FIRE) require(result.modelCalls > 0,
                    result.name + ": elemental model was not rendered (including zero-trail mode)");
            require(result.suppressedCount > 0 && result.restoredCount == 0,
                    result.name + ": original resolve sphere was not suppressed");
            require(result.gestureCount > 0 && result.gestureSeen && result.gestureReleased,
                    result.name + ": arm gesture did not run and release");
            require(result.shoulderSeen && result.aimConverged,
                    result.name + ": shoulder presentation did not converge to the original aim");
        } else {
            require(result.flightTicks == 0 && result.impactCount == 0, result.name + ": bridge affected disabled/fallback visuals");
            require(result.suppressedCount == 0 && result.gestureCount == 0,
                    result.name + ": bridge replaced disabled/fallback visuals or animation");
            require(result.modelCalls == 0, result.name + ": elemental model ran during disabled/fallback presentation");
            if (result.supported()) require(result.restoredCount > 0, result.name + ": disabled baseline lost original resolve particles");
        }
        if ("fire".equals(result.name)) require(result.gestureScreenshot != null, "fire: gesture screenshot missing");
        if ("fire_harm".equals(result.name)) require(Math.abs(result.profileIntensity - 1) < .0001,
                "fire_harm: Amplify owned by Harm leaked into the Ignite presentation");
        if (result.mask == (ElementalStyle.FIRE | ElementalStyle.ICE)) require(result.profileIntensity > 1.1f,
                result.name + ": hybrid Freeze Amplify was not reflected in visual intensity");
        if (!result.supported() || "fire_harm".equals(result.name)) {
            require(result.harmDamage > 0 && Math.abs((result.healthBefore - result.healthAfterHarm) - result.harmDamage) < 0.0001,
                    result.name + ": actual target damage differs from Ars Harm stats");
        }
        if ((result.mask & ElementalStyle.ICE) != 0)
            require(result.freezeTicksAtResolve > 0, result.name + ": actual Ars Freeze did not slow the target");
        if (result.mask == ElementalStyle.NATURE)
            require(result.cropAgeBefore == 5 && result.cropAgeAfter == 7,
                    result.name + ": real Ars Grow did not mature the crop");
        if (result.mask == ElementalStyle.HOLY)
            require(result.healthAfterHeal > result.healthBefore
                            && Math.abs(result.healthAfterHeal - result.healthBefore - result.expectedHealing) < .0001,
                    result.name + ": real Ars Heal differs from its original healing stats");
        if (result.mask == ElementalStyle.VOID)
            require(result.witherTicksAtResolve > 0, result.name + ": real Ars Wither debuff missing");
        if (result.mask == ElementalStyle.TIME)
            require(result.stasisApplied, result.name + ": Ars did not apply the installed native temporal stasis");
    }

    private void validateBaseline() {
        if (cases.size() < 2) return;
        comparePair(cases.get(0), cases.get(1));
        for (Observation baseline : cases) {
            if (!baseline.name.startsWith("baseline_") || baseline.name.equals("baseline_fire")) continue;
            String counterpart = baseline.name.substring("baseline_".length());
            cases.stream().filter(value -> value.name.equals(counterpart)).findFirst()
                    .ifPresentOrElse(value -> comparePair(baseline, value), () -> fail("Missing baseline counterpart: " + counterpart));
        }
    }

    private void comparePair(Observation baseline, Observation bridge) {
        String prefix = bridge.name + ": ";
        require(baseline.manaDebit == bridge.manaDebit, prefix + "Visual bridge changed mana debit compared with disabled baseline");
        require(baseline.serverProjectileCount == bridge.serverProjectileCount, "Visual bridge changed projectile count");
        // Ars shoot() adds Gaussian inaccuracy to each new projectile, including magnitude.
        // Check the expected launch range and unchanged motion within each real cast.
        require(Math.abs(baseline.speed - 0.75) < 0.03 && Math.abs(bridge.speed - 0.75) < 0.03,
                "Projectile launch speed fell outside Ars' expected inaccuracy range");
        require(baseline.hitboxWidth == bridge.hitboxWidth && baseline.hitboxHeight == bridge.hitboxHeight,
                "Visual bridge changed projectile hitbox");
        require(baseline.expirationTicks == bridge.expirationTicks, "Visual bridge changed projectile lifetime");
        require(baseline.fireTicksAtResolve == bridge.fireTicksAtResolve, "Visual bridge changed Ignite duration");
        require(baseline.healthAfter == bridge.healthAfter, "Visual bridge changed observed burn damage");
        require(baseline.freezeTicksAtResolve == bridge.freezeTicksAtResolve && baseline.freezeAmplifier == bridge.freezeAmplifier,
                prefix + "Visual bridge changed Freeze duration/amplifier");
        require(baseline.witherTicksAtResolve == bridge.witherTicksAtResolve && baseline.witherAmplifier == bridge.witherAmplifier,
                prefix + "Visual bridge changed Wither duration/amplifier");
        require(baseline.healthAfterHeal == bridge.healthAfterHeal && baseline.expectedHealing == bridge.expectedHealing,
                prefix + "Visual bridge changed healing outcome");
        require(baseline.cropAgeAfter == bridge.cropAgeAfter, prefix + "Visual bridge changed Grow outcome");
        require(baseline.stasisApplied == bridge.stasisApplied, prefix + "Visual bridge changed native stasis application");
    }

    private void require(boolean condition, String message) {
        if (!condition) fail(message);
    }

    private synchronized void fail(String message) {
        failures.add(message);
        LOGGER.error("AVB_SMOKE_FAIL: {}", message);
    }

    private void finish(Minecraft mc) {
        if (finished) return;
        finished = true;
        boolean passed = failures.isEmpty() && serverDone && cases.size() == 19 && shaderVerified;
        try {
            if (!safeDirectory) {
                LOGGER.error("AVB_SMOKE_RESULT: FAIL (unsafe directory; no smoke artifacts written)");
                mc.stop();
                return;
            }
            if (gameDirectory == null) gameDirectory = mc.gameDirectory.toPath().toAbsolutePath().normalize();
            Map<String, Object> report = new LinkedHashMap<>();
            report.put("status", passed ? "PASS" : "FAIL");
            report.put("time", Instant.now().toString());
            report.put("world", worldName);
            report.put("minecraft", "1.21.1");
            report.put("neoForge", "21.1.257");
            report.put("scope", "Real Ars casts, paired disabled/enabled fire, ice, nature, holy, void and hybrid outcomes; mana/motion/hitbox/lifetime; render/impact/sphere suppression-restoration; zero-trail independent model; shader pipeline and screenshots");
            report.put("shaderRequested", shaderRequested);
            report.put("environment", environment);
            report.put("capturePrefix", capturePrefix);
            report.put("cases", cases);
            report.put("failures", List.copyOf(failures));
            Files.createDirectories(gameDirectory);
            String json = new GsonBuilder().setPrettyPrinting().create().toJson(report);
            Files.writeString(gameDirectory.resolve("smoke-report.json"), json);
            Files.writeString(gameDirectory.resolve("elemental-smoke-" + mode + "-report.json"), json);
            BridgeConfig.ENABLED.set(originalEnabled);
            BridgeConfig.TRAIL_BUDGET.set(originalTrailBudget);
            BridgeConfig.IMPACT_BUDGET.set(originalImpactBudget);
            if (shaderConfigured && irisConfiguration != null) {
                Class<?> type = irisConfiguration.getClass();
                type.getMethod("setShaderPackName", String.class).invoke(irisConfiguration, originalShaderPack);
                type.getMethod("setShadersEnabled", boolean.class).invoke(irisConfiguration, originalShadersEnabled);
                type.getMethod("save").invoke(irisConfiguration);
            }
        } catch (Exception exception) {
            LOGGER.error("AVB_SMOKE_REPORT_ERROR", exception);
            passed = false;
        }
        LOGGER.info("AVB_SMOKE_RESULT: {}", passed ? "PASS" : "FAIL");
        mc.stop();
    }

    private static final class Observation {
        final String name;
        final boolean enabled;
        final boolean fire;
        final int mask;
        final boolean zeroTrail;
        final int expectedProjectiles;
        final int expectedDuration;
        List<String> recipe;
        volatile boolean castSucceeded, clientProjectileSeen, rendererInstalled, profileSeen;
        volatile boolean flightRequested, impactRequested, flightReady, impactReady;
        volatile boolean gestureRequested, gestureReady, gestureSeen, gestureReleased, shoulderSeen, aimConverged;
        volatile int serverProjectileCount, clientProjectileCount, profileProjectiles, profileDuration;
        volatile int expirationTicks, resolveEvents, entityHits, fireTicksAtResolve, fireTicksAfter;
        volatile int blockHits, motionSamples;
        volatile int profileMask, freezeTicksAtResolve, freezeAmplifier, witherTicksAtResolve, witherAmplifier;
        volatile int cropAgeBefore, cropAgeAfter;
        volatile double cost, manaBefore, manaAfter, manaDebit, speed, harmDamage;
        volatile double expectedHealing;
        volatile boolean stasisApplied;
        volatile double maxMotionDeviation;
        volatile float healthBefore, healthAfter, healthAfterHarm, hitboxWidth, hitboxHeight, profileIntensity, profileRadius;
        volatile float healthAfterHeal;
        volatile long flightStart, impactStart, flightTicks, impactCount;
        volatile long suppressedStart, restoredStart, gestureStart, suppressedCount, restoredCount, gestureCount;
        volatile long familyFlightStart, familyImpactStart, familyFlights, familyImpacts, modelStart, modelCalls;
        volatile String flightScreenshot, impactScreenshot, gestureScreenshot;
        volatile String growthPosition;

        Observation(String name, boolean enabled, boolean fire, int expectedProjectiles, int expectedDuration) {
            this(name, enabled, fire ? ElementalStyle.FIRE : 0, expectedProjectiles, expectedDuration, false);
        }

        Observation(String name, boolean enabled, int mask, int expectedProjectiles, int expectedDuration, boolean zeroTrail) {
            this.name = name;
            this.enabled = enabled;
            this.mask = mask;
            this.fire = (mask & ElementalStyle.FIRE) != 0;
            this.zeroTrail = zeroTrail;
            this.expectedProjectiles = expectedProjectiles;
            this.expectedDuration = expectedDuration;
        }
        boolean supported() { return mask != 0; }
        boolean blockTarget() { return name.equals("fire_block") || mask == ElementalStyle.NATURE; }
    }
}
