package dev.arcanum.visualbridge.smoke;

import com.google.gson.GsonBuilder;
import com.hollingsworth.arsnouveau.api.event.ManaRegenCalcEvent;
import com.hollingsworth.arsnouveau.api.registry.SpellCasterRegistry;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.api.spell.SpellContext;
import com.hollingsworth.arsnouveau.api.spell.SpellResolver;
import com.hollingsworth.arsnouveau.common.entity.EntityProjectileSpell;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectKnockback;
import com.hollingsworth.arsnouveau.common.spell.method.MethodTouch;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import com.hollingsworth.arsnouveau.setup.registry.ItemsRegistry;
import com.mojang.logging.LogUtils;
import dev.arcanum.visualbridge.client.BridgeConfig;
import dev.arcanum.visualbridge.client.CastGesture;
import dev.arcanum.visualbridge.client.WindVisuals;
import dev.arcanum.visualbridge.physics.MagicPhysics;
import dev.arcanum.visualbridge.physics.SableSupport;
import dev.arcanum.visualbridge.physics.SableWindAdapter;
import dev.arcanum.visualbridge.server.WindChannelController;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.mixinterface.entity.entities_stick_sublevels.EntityStickExtension;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.LivingEntityMovementExtension;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.platform.SableEventPlatform;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3d;
import org.joml.Quaterniond;
import org.slf4j.Logger;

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

/** Isolated development mod. All wind goes through the production key, packets and controller. */
public final class WindBridgeSmoke {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int CHANNEL_TICKS = 20;
    private static final int PURSUIT_TICKS = 120;
    private static final AABB ARENA = new AABB(-32, 75, -16, 38, 100, 40);
    private final String worldName = "arcanum-wind-smoke-" + UUID.randomUUID();
    private final long deadline = System.nanoTime() + 300_000_000_000L;
    private final List<String> failures = new CopyOnWriteArrayList<>();
    private final List<Observation> cases = new ArrayList<>();
    private final List<Fixture> fixtures = new CopyOnWriteArrayList<>();
    private final AtomicInteger pendingScreenshots = new AtomicInteger();
    private final boolean exhaustionEnabled = Boolean.getBoolean("arcanum.windExhaustSmoke");
    private final boolean tiltEnabled = Boolean.getBoolean("arcanum.windTiltSmoke");
    private boolean initialTiltApplied;
    private volatile Observation active;
    private volatile Exhaustion exhaustion;
    private volatile boolean prepared, serverDone;
    private volatile boolean cleanupRequested, cleanupComplete;
    private int cleanupTicks;
    private boolean worldRequested, setupRequested, finished, safeDirectory;
    private boolean originalVisualEnabled;
    private Path directory;
    private ServerPlayer player;
    private ServerLevel level;
    private int caseIndex = -1, stageTick, stage;
    private Observation clientCase;

    public WindBridgeSmoke() {
        NeoForge.EVENT_BUS.addListener(this::clientTick);
        NeoForge.EVENT_BUS.addListener(this::serverTick);
        NeoForge.EVENT_BUS.addListener(this::rendered);
        NeoForge.EVENT_BUS.addListener(this::projectileJoined);
        NeoForge.EVENT_BUS.addListener(this::fixtureManaRegen);
        SableEventPlatform.INSTANCE.onPhysicsTick(this::counterGravity);
        SableEventPlatform.INSTANCE.onPostPhysicsTick(this::sampleBodies);
        LOGGER.info("AVB_WIND_SMOKE_START: real key, Ars book/mana, packets, Sable rigid bodies");
    }

    private void clientTick(ClientTickEvent.Post event) {
        if (finished) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (System.nanoTime() > deadline) {
                fail("Timeout while waiting for world, physics, channel or screenshots");
                finish(mc);
                return;
            }
            if (!worldRequested && (mc.screen instanceof AccessibilityOnboardingScreen
                    || mc.screen instanceof TitleScreen)) {
                directory = mc.gameDirectory.toPath().toAbsolutePath().normalize();
                if (!directory.endsWith(Path.of("runs", "visual-smoke"))) {
                    throw new IllegalStateException("Unsafe wind smoke directory: " + directory);
                }
                safeDirectory = true;
                if (mc.screen instanceof AccessibilityOnboardingScreen onboarding) {
                    onboarding.onClose();
                    return;
                }
                originalVisualEnabled = BridgeConfig.ENABLED.get();
                BridgeConfig.ENABLED.set(true);
                mc.options.pauseOnLostFocus = false;
                mc.options.hideGui = true;
                mc.options.bobView().set(false);
                mc.options.renderDistance().set(5);
                mc.options.simulationDistance().set(5);
                mc.options.framerateLimit().set(60);
                mc.options.fov().set(70);
                mc.options.gamma().set(1.0);
                // Essential's offline dev cape hook can pass a null texture to vanilla.
                // This only changes the isolated smoke instance's cosmetic preference.
                mc.options.toggleModelPart(PlayerModelPart.CAPE, false);
                GameRules rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                rules.getRule(GameRules.RULE_DOFIRETICK).set(false, null);
                rules.getRule(GameRules.RULE_SPAWN_CHUNK_RADIUS).set(0, null);
                worldRequested = true;
                mc.createWorldOpenFlows().createFreshLevel(worldName,
                        new LevelSettings(worldName, GameType.CREATIVE, false, Difficulty.NORMAL,
                                true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(814391L, false, false),
                        registry -> registry.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
                LOGGER.info("AVB_WIND_SMOKE_WORLD: {}", worldName);
            }
            if (!setupRequested && mc.player != null && mc.level != null && mc.getSingleplayerServer() != null) {
                setupRequested = true;
                UUID id = mc.player.getUUID();
                MinecraftServer server = mc.getSingleplayerServer();
                server.execute(() -> prepare(server, id));
            }
            Observation result = active;
            // Holding the normal Use action enters Minecraft.startUseItem, then the real
            // Ars SpellBook.use mixin. Never call beginUse/controller.request from this test.
            Exhaustion manaTest = exhaustion;
            mc.options.keyUse.setDown(!serverDone && (result != null && result.channelRequested
                    || manaTest != null && manaTest.useHeld));
            if (manaTest != null && mc.player != null) {
                boolean clientActive = WindVisuals.isActive(mc.player);
                manaTest.clientActiveSeen |= clientActive;
                manaTest.clientStoppedSeen |= manaTest.clientActiveSeen && !clientActive;
            }
            if (result != null && mc.player != null && mc.level != null) {
                if (clientCase != result) {
                    clientCase = result;
                    // This fixture teleports into a new independent situation. Clear Sable's prior
                    // coordinate frame on this side too, without inventing ground contact or support.
                    if (mc.player instanceof EntityMovementExtension movement) {
                        movement.sable$setTrackingSubLevel(null);
                        movement.sable$setLastTrackingSubLevelID(null);
                    }
                    if (mc.player instanceof EntityStickExtension stick) stick.sable$setPlotPosition(null);
                    if (mc.player instanceof LivingEntityMovementExtension movement)
                        movement.sable$getInheritedVelocity().zero();
                    // A new fixture starts from rest; do not carry native player momentum
                    // from the preceding moving deck into an unrelated terrain observation.
                    mc.player.setDeltaMovement(Vec3.ZERO);
                    // LocalPlayer sends movement and ground state only while it owns the camera.
                    // Keep the real player as camera owner throughout falling and deck motion.
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    mc.setCameraEntity(mc.player);
                }
                boolean clientActive = WindVisuals.isActive(mc.player);
                result.clientActiveSeen |= clientActive;
                result.clientGestureSeen |= clientActive && CastGesture.isActive(mc.player);
                result.clientReleasedSeen |= result.clientActiveSeen && !clientActive && !result.channelRequested;
            }
            if (serverDone && pendingScreenshots.get() == 0) {
                cleanupRequested = true;
                if (!cleanupComplete) return;
                for (Observation resultCase : cases) validate(resultCase);
                finish(mc);
            }
        } catch (Throwable exception) {
            LOGGER.error("AVB_WIND_SMOKE_CLIENT_EXCEPTION", exception);
            fail("Client exception: " + exception);
            finish(mc);
        }
    }

    private void prepare(MinecraftServer server, UUID playerId) {
        dev.arcanum.visualbridge.progression.ManaOrigins.get(server).set(playerId,
                new dev.arcanum.visualbridge.progression.ManaOrigin(1000, 0x75B9FF,
                        dev.arcanum.visualbridge.visual.GlyphSemantics.Element.ARCANE, true,
                        dev.arcanum.visualbridge.progression.ManaTier.NORMAL));
        try {
            if (!safeDirectory) throw new IllegalStateException("Unsafe smoke setup");
            player = server.getPlayerList().getPlayer(playerId);
            if (player == null) throw new IllegalStateException("Integrated player absent");
            level = player.serverLevel();
            // Explicit candidate defaults in this isolated process; never write profile configs.
            WindChannelController.MIN_MANA_PER_SECOND.set(5.0);
            WindChannelController.MANA_COST_MULTIPLIER.set(0.25);
            WindChannelController.MOB_FORCE_MULTIPLIER.set(4.0);
            level.setDayTime(6000);
            level.setWeatherParameters(6000, 0, false, false);
            // A clean arena and two independent suspended test decks, confined to the new world.
            for (int x = -24; x <= 30; x++) for (int z = -12; z <= 28; z++) {
                level.setBlock(new BlockPos(x, 80, z), Blocks.STONE.defaultBlockState(), 3);
            }
            fixtures.add(assemble(0, 0));
            ItemStack book = new ItemStack(ItemsRegistry.NOVICE_SPELLBOOK.asItem());
            Spell spell = new Spell(MethodTouch.INSTANCE, EffectKnockback.INSTANCE);
            SpellCasterRegistry.from(book).setSpell(spell).saveToStack(book);
            player.setItemInHand(InteractionHand.MAIN_HAND, book);
            player.inventoryMenu.broadcastChanges();
            var mana = CapabilityRegistry.getMana(player);
            if (mana == null) throw new IllegalStateException("Ars mana attachment absent");
            mana.setMaxMana(1000);
            mana.setMana(1000);
            mana.syncToClient(player);
            player.getAbilities().flying = false;
            player.getAbilities().mayfly = false;
            player.onUpdateAbilities();
            prepared = true;
            stageTick = 0;
            LOGGER.info("AVB_WIND_SMOKE_PREPARED: {} rigid bodies", fixtures.size());
        } catch (Throwable exception) {
            LOGGER.error("AVB_WIND_SMOKE_PREPARE_EXCEPTION", exception);
            fail("Preparation exception: " + exception);
            serverDone = true;
        }
    }

    private Fixture assemble(int centerX, int centerZ) {
        List<BlockPos> blocks = new ArrayList<>();
        for (int x = centerX - 3; x <= centerX + 3; x++) {
            for (int z = centerZ - 2; z <= centerZ + 2; z++) {
                BlockPos pos = new BlockPos(x, 83, z);
                level.setBlock(pos, Blocks.OAK_PLANKS.defaultBlockState(), 3);
                blocks.add(pos);
            }
        }
        ServerSubLevel body = SubLevelAssemblyHelper.assembleBlocks(level,
                new BlockPos(centerX, 83, centerZ), blocks, BoundingBox3i.from(blocks));
        if (body == null) throw new IllegalStateException("Sable assembly returned null");
        return new Fixture(body);
    }

    /** Explicit fixture lift cancels vertical gravity only; all horizontal motion comes from wind. */
    private void counterGravity(SubLevelPhysicsSystem system, double timeStep) {
        if (finished || !(timeStep > 0)) return;
        for (Fixture fixture : fixtures) {
            if (fixture.body.getLevel() != system.getLevel() || fixture.body.isRemoved()) continue;
            var handle = RigidBodyHandle.of(fixture.body);
            if (handle == null || !handle.isValid()) continue;
            double mass = fixture.body.getMassTracker().getMass();
            if (!(mass > 0)) continue;
            Vector3d gravity = new Vector3d(DimensionPhysicsData.getGravity(system.getLevel()));
            gravity.x = 0; gravity.z = 0;
            gravity.mul(-mass * timeStep);
            // The native Rapier bridge rotates local impulse vectors into world space.
            // Convert this vertical world impulse so a tilted deck gets no lateral lift.
            handle.applyLinearImpulse(fixture.body.logicalPose().transformNormalInverse(gravity, new Vector3d()));
            fixture.counterGravitySteps++;
        }
    }

    private void sampleBodies(SubLevelPhysicsSystem system, double timeStep) {
        if (finished) return;
        for (Fixture fixture : fixtures) {
            if (fixture.body.getLevel() != system.getLevel() || fixture.body.isRemoved()) continue;
            var handle = RigidBodyHandle.of(fixture.body);
            if (handle == null || !handle.isValid()) continue;
            Vector3d velocity = handle.getLinearVelocity(new Vector3d());
            Vector3d angular = handle.getAngularVelocity(new Vector3d());
            fixture.velocity = velocity;
            fixture.angularVelocity = angular;
            fixture.backend = system.getPipeline().getClass().getName();
            fixture.physicsSamples++;
            Observation result = active;
            if (result != null && result.fixture == fixture && result.channelRequested) {
                double delta = velocity.z - result.baselineVelocityZ;
                result.minimumVelocityDeltaZ = Math.min(result.minimumVelocityDeltaZ, delta);
                result.maximumVelocityDeltaZ = Math.max(result.maximumVelocityDeltaZ, delta);
                result.physicsSamples++;
                result.maximumAngularSpeed = Math.max(result.maximumAngularSpeed, angular.length());
                result.maximumAngularVelocityDelta = Math.max(result.maximumAngularVelocityDelta,
                        angular.distance(result.baselineAngularVelocity));
                double dot = Math.abs(fixture.body.logicalPose().orientation().dot(result.baselineOrientation));
                result.maximumOrientationChangeRadians = Math.max(result.maximumOrientationChangeRadians,
                        2 * Math.acos(Math.min(1, dot)));
                result.finalTiltRadians = tiltRadians(fixture.body);
            }
        }
    }

    private void serverTick(ServerTickEvent.Post event) {
        if (!prepared || finished || player.getServer() != event.getServer()) return;
        if (serverDone) {
            if (cleanupRequested && !cleanupComplete) cleanupFixtures();
            return;
        }
        try {
            stageTick++;
            if (exhaustion != null) {
                exhaustionTick();
                return;
            }
            if (caseIndex < 0) {
                if (tiltEnabled && !initialTiltApplied && stageTick >= 10 && fixtures.get(0).physicsSamples > 0) {
                    var body = fixtures.get(0).body;
                    // Initial test setup only. No orientation/velocity correction during casting.
                    RigidBodyHandle.of(body).teleport(new Vector3d(body.logicalPose().position()),
                            new Quaterniond(body.logicalPose().orientation()).rotateZ(Math.toRadians(15)));
                    initialTiltApplied = true;
                }
                if (stageTick >= 35 && fixtures.stream().allMatch(f -> f.physicsSamples > 0)) nextCase();
                else if (stageTick > 200) {
                    fail("Sable produced no post-physics velocity samples for assembled decks");
                    serverDone = true;
                }
                return;
            }
            Observation result = active;
            result.serverProjectiles = Math.max(result.serverProjectiles,
                    level.getEntitiesOfClass(EntityProjectileSpell.class, ARENA).size());
            if (stage == 0) {
                boolean ready = result.fixture == null || result.fixture.physicsSamples > 0;
                if (caseIndex == 0) {
                    SableSupport.Contact contact = SableSupport.standingOn(player);
                    ready &= contact != null && contact.body() == result.fixture.body;
                    if (ready) {
                        result.realSupportSeen = true;
                        result.supportUuid = contact.body().getUniqueId().toString();
                    }
                } else ready &= player.onGround() && SableSupport.standingOn(player) == null;
                if (ready && "heavy_native_pursuit".equals(result.name)) {
                    if (!result.golemProvoked && stageTick >= 15) provokeHeavyFixture(result);
                    if (result.golemProvoked) {
                        result.minimumPreWindDistance = Math.min(result.minimumPreWindDistance, horizontalDistance(result.mob, player));
                        if (!result.mob.isNoAi() && result.mob.getTarget() == player && !result.mob.getNavigation().isDone())
                            result.preWindNavigationTicks++;
                        result.nativeAngerSeen |= result.mob instanceof IronGolem golem && golem.isAngryAt(player);
                    }
                    // Observe the neutral mob's actual retaliation/path before any wind is applied.
                    // No moveTo, per-tick target assignment, displacement or motion is fabricated.
                    ready &= result.golemProvoked && result.nativeAngerSeen && result.preWindNavigationTicks >= 5
                            && result.minimumPreWindDistance <= result.preWindDistance - .05;
                }
                if (stageTick >= 15 && ready) startChannel(result);
                else if (stageTick % 40 == 0) {
                    LOGGER.info("AVB_WIND_SMOKE_WAIT: {} player={} grounded={} flying={} physicsSamples={}",
                            result.name, player.position(), player.onGround(), player.getAbilities().flying,
                            result.fixture == null ? 0 : result.fixture.physicsSamples);
                }
                else if (stageTick > 160) {
                    fail(result.name + ": no actual foot contact / ready body or native pre-wind pursuit; navigation="
                            + result.preWindNavigationTicks + ", anger=" + result.nativeAngerSeen);
                    nextCase();
                }
                return;
            }
            if (stage == 1) {
                if (WindChannelController.isActive(player)) {
                    result.serverActiveSeen = true;
                    if (result.nativeAi()) {
                        result.holdStartDistance = horizontalDistance(result.mob, player);
                        result.minimumHoldDistance = result.holdStartDistance;
                        result.maximumHoldDistance = result.holdStartDistance;
                    }
                    stage = 2; stageTick = 0;
                    LOGGER.info("AVB_WIND_SMOKE_CHANNEL: {}", result.name);
                } else if (stageTick > 45) {
                    fail(result.name + ": production key/C2S failed to start controller");
                    result.channelRequested = false;
                    nextCase();
                }
                return;
            }
            if (stage == 2) {
                result.appliedTicks = WindChannelController.appliedTicks() - result.appliedStart;
                result.manaDrained = WindChannelController.totalManaDrained() - result.manaStart;
                result.reactionApplications = SableWindAdapter.reactionApplications() - result.reactionStart;
                result.pressureApplications = SableWindAdapter.pressureApplications() - result.pressureStart;
                result.entityImpulses = MagicPhysics.entityImpulses() - result.entityStart;
                if (result.mob != null) {
                    result.maximumMobVelocityZ = Math.max(result.maximumMobVelocityZ, result.mob.getDeltaMovement().z);
                    result.mobHealthAfter = result.mob.getHealth();
                    if (result.nativeAi()) {
                        double distance = horizontalDistance(result.mob, player);
                        result.minimumHoldDistance = Math.min(result.minimumHoldDistance, distance);
                        result.maximumHoldDistance = Math.max(result.maximumHoldDistance, distance);
                        if (!result.mob.isNoAi() && result.mob.getTarget() == player) result.nativePursuitTicks++;
                        if (!result.mob.getNavigation().isDone()) result.navigationTicks++;
                        result.finiteMobMotion &= finite(result.mob.position()) && finite(result.mob.getDeltaMovement());
                        result.maximumMobHeight = Math.max(result.maximumMobHeight, result.mob.getY() - 81);
                    }
                }
                if (stageTick >= 8) result.captureReady = true;
                if (stageTick >= result.channelTicks) {
                    result.channelRequested = false;
                    stage = 3; stageTick = 0;
                }
                return;
            }
            if (stage == 3) {
                if (!WindChannelController.isActive(player)) {
                    result.releaseAppliedTicks = WindChannelController.appliedTicks();
                    result.releaseManaDrained = WindChannelController.totalManaDrained();
                    result.appliedTicks = result.releaseAppliedTicks - result.appliedStart;
                    result.manaDrained = result.releaseManaDrained - result.manaStart;
                    result.manaAfter = CapabilityRegistry.getMana(player).getCurrentMana();
                    result.floorBlocksAfter = countFloorBlocks();
                    result.reactionApplications = SableWindAdapter.reactionApplications() - result.reactionStart;
                    result.pressureApplications = SableWindAdapter.pressureApplications() - result.pressureStart;
                    result.stopCount = WindChannelController.stopCount() - result.stopStart;
                    if (result.nativeAi()) {
                        result.releaseDistance = horizontalDistance(result.mob, player);
                        result.minimumReleasedDistance = result.releaseDistance;
                    }
                    stage = 4; stageTick = 0;
                } else if (stageTick > 25) {
                    fail(result.name + ": release packet did not stop channel");
                    WindChannelController.stop(player);
                    nextCase();
                }
                return;
            }
            if (result.nativeAi()) {
                result.minimumReleasedDistance = Math.min(result.minimumReleasedDistance, horizontalDistance(result.mob, player));
                result.mobHealthAfter = result.mob.getHealth();
                if (!result.mob.isNoAi() && result.mob.getTarget() == player) result.releasedPursuitTicks++;
                result.finiteMobMotion &= finite(result.mob.position()) && finite(result.mob.getDeltaMovement());
            }
            if (stageTick >= ("native_pursuit".equals(result.name) ? 100 : 12)) {
                result.releaseStoppedTicks = WindChannelController.appliedTicks() == result.releaseAppliedTicks;
                result.releaseStoppedMana = WindChannelController.totalManaDrained() == result.releaseManaDrained;
                result.completed = true;
                LOGGER.info("AVB_WIND_SMOKE_CASE: {} ticks={} mana={} velocityZ=[{},{}] reactions={} pressures={}",
                        result.name, result.appliedTicks, result.manaDrained, result.minimumVelocityDeltaZ,
                        result.maximumVelocityDeltaZ, result.reactionApplications, result.pressureApplications);
                nextCase();
            }
        } catch (Throwable exception) {
            LOGGER.error("AVB_WIND_SMOKE_SERVER_EXCEPTION", exception);
            fail("Server exception: " + exception);
            WindChannelController.stop(player);
            serverDone = true;
        }
    }

    private void nextCase() {
        if (active != null) {
            active.channelRequested = false;
            WindChannelController.stop(player);
            if (active.mob != null) active.mob.discard();
        }
        caseIndex++;
        stage = 0; stageTick = 0;
        if (caseIndex >= 5) {
            active = null;
            if (exhaustionEnabled) {
                var mana = CapabilityRegistry.getMana(player);
                mana.setMana(100);
                mana.syncToClient(player);
                exhaustion = new Exhaustion();
                exhaustion.manaBeforeExhaustion = mana.getCurrentMana();
                ItemStack stack = player.getItemInHand(InteractionHand.MAIN_HAND);
                int cost = new SpellResolver(SpellContext.fromEntity(
                        SpellCasterRegistry.from(stack).getSpell(), player, stack)).getResolveCost();
                exhaustion.manaPerTick = Math.max(WindChannelController.MIN_MANA_PER_SECOND.get(),
                        cost * WindChannelController.MANA_COST_MULTIPLIER.get()) / 20.0;
                exhaustion.channelTickBudget = (int) Math.ceil(exhaustion.manaBeforeExhaustion
                        / exhaustion.manaPerTick) + 80;
                exhaustion.appliedStart = WindChannelController.appliedTicks();
                exhaustion.debitStart = WindChannelController.totalManaDrained();
                exhaustion.useHeld = true;
                LOGGER.info("AVB_WIND_SMOKE_EXHAUST_START: native Use, real Ars attachment, one initial mana load, fixture regen disabled, tick budget={}",
                        exhaustion.channelTickBudget);
            } else serverDone = true;
            return;
        }
        Observation result = new Observation(caseIndex == 0 ? "aboard_recoil"
                : caseIndex == 1 ? "external_pressure" : caseIndex == 2 ? "living_entity"
                : caseIndex == 3 ? "native_pursuit" : "heavy_native_pursuit");
        if (caseIndex == 0) {
            result.fixture = fixtures.get(0);
            // Off-centre support makes a force-at-the-feet regression create measurable torque.
            if (tiltEnabled) {
                var center = result.fixture.body.getMassTracker().getCenterOfMass();
                Vec3 aboveDeck = result.fixture.body.logicalPose().transformPosition(
                        new Vec3(center.x() + 1.25, center.y() + 0.52, center.z() + 0.5)).add(0, 2.5, 0);
                placeFixturePlayer(aboveDeck.x, aboveDeck.y, aboveDeck.z, 0, 0);
            } else placeFixturePlayer(1.75, 86, 1.25, 0, 0);
            result.cameraX = -5.5; result.cameraY = 86.5; result.cameraZ = -4;
        } else if (caseIndex == 1) {
            // Assemble this independent target after recoil has stopped, so that an earlier
            // test cannot displace or unload the hull before external pressure is measured.
            result.fixture = assemble(20, 4);
            fixtures.add(result.fixture);
            placeFixturePlayer(20.5, 82, -6.5, 0, -8.5f);
            result.cameraX = 14.5; result.cameraY = 84.3; result.cameraZ = -10.5;
        } else if (caseIndex == 2) {
            // Aim at the centre of the real grounded mob rather than above its head.
            placeFixturePlayer(-18.5, 82, 12.5, 0, 6.1f);
            Husk mob = EntityType.HUSK.create(level);
            if (mob == null) throw new IllegalStateException("Husk fixture missing");
            mob.setNoAi(true); mob.setPersistenceRequired();
            mob.setPos(-18.5, 81, 18.5);
            level.addFreshEntity(mob);
            result.mob = mob; result.mobHealthBefore = mob.getHealth();
            result.cameraX = -24.5; result.cameraY = 84.3; result.cameraZ = 8.5;
        } else {
            // Prepare on ordinary ground, with a horizontal eye-height jet. Keep default
            // movement, navigation, goals and attributes; wind must oppose actual pursuit.
            player.setGameMode(GameType.CREATIVE);
            placeFixturePlayer(-18.5, 81, 12.5, 0, 0);
            Mob mob = caseIndex == 3 ? EntityType.ZOMBIE.create(level) : EntityType.IRON_GOLEM.create(level);
            if (mob == null) throw new IllegalStateException("Native pursuit fixture missing");
            mob.setPersistenceRequired();
            mob.setPos(-18.5, 81, 18.5);
            // A non-damageable helmet protects only the zombie from vanilla sunlight.
            if (caseIndex == 3) mob.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Blocks.CARVED_PUMPKIN));
            level.addFreshEntity(mob);
            result.mob = mob;
            result.mobHealthBefore = mob.getHealth();
            result.nativeWeight = MagicPhysics.nativeWeight(mob);
            result.nativeResponse = MagicPhysics.nativeResponse(mob, WindChannelController.MOB_FORCE_MULTIPLIER.get());
            result.channelTicks = caseIndex == 3 ? PURSUIT_TICKS : 60;
            result.cameraX = -24.5; result.cameraY = 84.3; result.cameraZ = 8.5;
        }
        player.getAbilities().flying = false;
        player.getAbilities().mayfly = false;
        player.onUpdateAbilities();
        cases.add(result);
        active = result;
        LOGGER.info("AVB_WIND_SMOKE_CASE_START: {}", result.name);
    }

    private void placeFixturePlayer(double x, double y, double z, float yaw, float pitch) {
        // Fixture-only teleport between independent cases: detach the previous Sable coordinate
        // frame and inherited velocity. Real gravity/collision must establish the next support.
        if (player instanceof EntityMovementExtension movement) {
            movement.sable$setTrackingSubLevel(null);
            movement.sable$setLastTrackingSubLevelID(null);
        }
        if (player instanceof EntityStickExtension stick) stick.sable$setPlotPosition(null);
        if (player instanceof LivingEntityMovementExtension movement)
            movement.sable$getInheritedVelocity().zero();
        player.setDeltaMovement(Vec3.ZERO);
        player.teleportTo(level, x, y, z, yaw, pitch);
        // No onGround/support/body state is fabricated; Sable can reacquire tracking from collision.
    }

    private void startChannel(Observation result) {
        if (result.nativeAi()) {
            // Only initial fixture placement; once Use starts there is no teleport,
            // velocity assignment, rotation override or per-tick AI intervention.
            if ("native_pursuit".equals(result.name)) {
                result.mob.setPos(-18.5, 81, 18.5);
                player.setGameMode(GameType.SURVIVAL);
                player.getAbilities().flying = false;
                player.onUpdateAbilities();
                player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 600, 4, false, false));
                result.mob.setTarget(player);
            } else {
                // The golem is already naturally pursuing after its single fixture provocation.
                // Record post-provocation health; wind must preserve this native value.
                result.mobHealthBefore = result.mob.getHealth();
            }
        }
        if (result.fixture != null) {
            result.bodyUuid = result.fixture.body.getUniqueId().toString();
            result.bodyMass = result.fixture.body.getMassTracker().getMass();
            result.backend = result.fixture.backend;
            result.baselineVelocityZ = result.fixture.velocity.z;
            result.baselineAngularVelocity = new Vector3d(result.fixture.angularVelocity);
            result.baselineOrientation = new Quaterniond(result.fixture.body.logicalPose().orientation());
            result.initialTiltRadians = tiltRadians(result.fixture.body);
            result.finalTiltRadians = result.initialTiltRadians;
            result.counterGravitySteps = result.fixture.counterGravitySteps;
        }
        var stack = player.getItemInHand(InteractionHand.MAIN_HAND);
        Spell spell = SpellCasterRegistry.from(stack).getSpell();
        SpellResolver resolver = new SpellResolver(SpellContext.fromEntity(spell, player, stack));
        result.arsResolveCost = resolver.getResolveCost();
        result.expectedManaPerTick = Math.max(WindChannelController.MIN_MANA_PER_SECOND.get(),
                result.arsResolveCost * WindChannelController.MANA_COST_MULTIPLIER.get()) / 20.0;
        result.manaBefore = CapabilityRegistry.getMana(player).getCurrentMana();
        result.floorBlocksBefore = countFloorBlocks();
        result.appliedStart = WindChannelController.appliedTicks();
        result.manaStart = WindChannelController.totalManaDrained();
        result.reactionStart = SableWindAdapter.reactionApplications();
        result.pressureStart = SableWindAdapter.pressureApplications();
        result.entityStart = MagicPhysics.entityImpulses();
        result.stopStart = WindChannelController.stopCount();
        result.channelRequested = true;
        stage = 1; stageTick = 0;
    }

    private void provokeHeavyFixture(Observation result) {
        if (!(result.mob instanceof IronGolem golem)) throw new IllegalStateException("Heavy fixture is not a native IronGolem");
        player.setGameMode(GameType.SURVIVAL);
        player.getAbilities().flying = false; player.onUpdateAbilities();
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 600, 4, false, false));
        golem.setPlayerCreated(false);
        result.preWindDistance = horizontalDistance(golem, player);
        result.minimumPreWindDistance = result.preWindDistance;
        double health = golem.getHealth();
        // One administrative native playerAttack damage event activates HurtByTargetGoal.
        // IronGolem's own NeutralMob logic then owns anger, target selection and navigation.
        if (!golem.hurt(level.damageSources().playerAttack(player), 1))
            throw new IllegalStateException("Native golem rejected the initial fixture provocation");
        result.fixtureProvocationDamage = health - golem.getHealth();
        result.mobHealthBefore = result.mobHealthAfter = golem.getHealth();
        result.golemProvoked = true;
        LOGGER.info("AVB_WIND_SMOKE_GOLEM_PROVOKED: native playerAttack damage={} health={} distance={}",
                result.fixtureProvocationDamage, result.mobHealthBefore, result.preWindDistance);
    }

    private void exhaustionTick() {
        Exhaustion result = exhaustion;
        result.ticks++;
        boolean activeNow = WindChannelController.isActive(player);
        if (result.phase == 0) {
            if (activeNow) {
                result.serverActiveSeen = true;
                result.phase = 1; result.ticks = 0;
            } else if (result.ticks > 45) {
                fail("Mana exhaustion: native Use did not start the channel");
                result.useHeld = false;
                serverDone = true;
            }
            return;
        }
        if (result.phase == 1) {
            // Let the authoritative active packet reach the client. Mana now depletes solely
            // through the production controller; the fixture never overwrites it each tick.
            if (result.ticks >= 5) {
                result.phase = 2; result.ticks = 0;
            }
            return;
        }
        if (result.phase == 2) {
            if (!activeNow) {
                result.serverStopped = true;
                result.appliedAtStop = WindChannelController.appliedTicks();
                result.debitAtStop = WindChannelController.totalManaDrained();
                result.ticksToExhaust = (int) (result.appliedAtStop - result.appliedStart);
                result.debitDuringRun = result.debitAtStop - result.debitStart;
                var mana = CapabilityRegistry.getMana(player);
                result.manaAtStop = mana.getCurrentMana();
                require(Math.abs(result.debitDuringRun - result.ticksToExhaust * result.manaPerTick) < 0.00001,
                        "Mana exhaustion: natural debit did not match the new fractional cost");
                require(result.ticksToExhaust >= 390 && result.manaAtStop < result.manaPerTick,
                        "Mana exhaustion: stopped before naturally draining the initial mana load");
                // Refill makes a restart affordable, proving the hold remains blocked.
                mana.setMana(100);
                mana.syncToClient(player);
                result.phase = 3; result.ticks = 0;
            } else if (result.ticks > result.channelTickBudget) {
                fail("Mana exhaustion: initial Ars mana did not naturally exhaust within the tick budget");
                result.useHeld = false;
                WindChannelController.stop(player);
                serverDone = true;
            }
            return;
        }
        if (result.phase == 3) {
            if (activeNow || WindChannelController.appliedTicks() != result.appliedAtStop
                    || WindChannelController.totalManaDrained() != result.debitAtStop) {
                fail("Mana exhaustion: held Use restarted force or mana debit without release");
                result.useHeld = false;
                WindChannelController.stop(player);
                serverDone = true;
            } else if (result.ticks >= 20) {
                result.blockedWhileHeld = true;
                result.useHeld = false;
                result.phase = 4; result.ticks = 0;
            }
            return;
        }
        if (result.ticks >= 6) {
            result.completed = result.serverStopped && result.blockedWhileHeld
                    && result.clientActiveSeen && result.clientStoppedSeen;
            require(result.completed, "Mana exhaustion: authoritative client stop was not observed");
            LOGGER.info("AVB_WIND_SMOKE_EXHAUST_DONE: serverStop={} clientStop={} heldUseBlocked={}",
                    result.serverStopped, result.clientStoppedSeen, result.blockedWhileHeld);
            serverDone = true;
        }
    }

    private void fixtureManaRegen(ManaRegenCalcEvent event) {
        Exhaustion result = exhaustion;
        // The new 5/s cost can be entirely covered by ordinary Ars regeneration. For this
        // exhaustion case only, use Ars' public event to disable regeneration once the case
        // begins. Other cases retain normal regeneration; no player mana is forced per tick.
        if (safeDirectory && event.getEntity() == player && result != null && result.phase <= 2)
            event.setRegen(0);
    }

    private void rendered(RenderLevelStageEvent event) {
        if (finished || event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        Observation result = active;
        if (result == null || !result.captureReady || result.captureRequested || !result.clientActiveSeen) return;
        result.captureRequested = true;
        Minecraft mc = Minecraft.getInstance();
        String name = "wind-" + result.name + ".png";
        pendingScreenshots.incrementAndGet();
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), message -> {
            try {
                Path image = directory.resolve("screenshots").resolve(name);
                if (!Files.isRegularFile(image) || Files.size(image) < 1000) fail("Screenshot missing: " + name);
                else result.screenshot = "screenshots/" + name;
                LOGGER.info("AVB_WIND_SMOKE_SCREENSHOT: {}", name);
            } catch (Exception exception) { fail("Screenshot error: " + exception); }
            finally { pendingScreenshots.decrementAndGet(); }
        });
    }

    private int countFloorBlocks() {
        int count = 0;
        for (int x = -24; x <= 30; x++) for (int z = -12; z <= 28; z++) {
            if (level.getBlockState(new BlockPos(x, 80, z)).is(Blocks.STONE)) count++;
        }
        return count;
    }

    private void projectileJoined(EntityJoinLevelEvent event) {
        // Count births as well as post-tick entities, including projectiles that hit immediately.
        if (event.getLevel() == level && event.getEntity() instanceof EntityProjectileSpell) {
            Observation result = active;
            if (result != null) result.serverProjectiles++;
        }
    }

    private void validate(Observation result) {
        require(result.completed && result.serverActiveSeen, result.name + ": server channel incomplete");
        require(result.clientActiveSeen && result.clientReleasedSeen && result.clientGestureSeen,
                result.name + ": synchronized wind state/gesture/stop not observed");
        require(result.appliedTicks >= result.channelTicks && result.manaDrained > 0,
                result.name + ": no sustained wind or Ars mana debit");
        require(Math.abs(result.manaDrained - result.appliedTicks * result.expectedManaPerTick) < 0.00001,
                result.name + ": Ars mana differs from selected spell/controller cost");
        require(Double.isFinite(result.manaAfter) && result.manaAfter >= 0,
                result.name + ": actual Ars mana attachment invalid");
        require(result.releaseStoppedTicks && result.releaseStoppedMana && result.stopCount > 0,
                result.name + ": release failed to stop force and mana drain");
        require(result.screenshot != null, result.name + ": rendered framebuffer evidence missing");
        require(result.serverProjectiles == 0, result.name + ": Touch wind emitted an Ars projectile");
        require(result.floorBlocksBefore == 2255 && result.floorBlocksAfter == result.floorBlocksBefore,
                result.name + ": wind removed arena terrain blocks");
        if ("aboard_recoil".equals(result.name)) {
            require(result.backend != null && !result.backend.contains("StaticPhysics"), "Aboard: dynamic Sable backend absent");
            require(result.realSupportSeen && result.bodyUuid.equals(result.supportUuid), "Aboard: no actual deck support");
            require(result.physicsSamples > 0 && result.reactionApplications > 0 && result.minimumVelocityDeltaZ < -0.000001,
                    "Aboard: real Sable backend did not accelerate opposite +Z aim");
            require(result.maximumAngularVelocityDelta <= 0.05,
                    "Aboard: recoil changed angular velocity by " + result.maximumAngularVelocityDelta + " rad/s from off-centre support");
            if (tiltEnabled) {
                require(result.initialTiltRadians >= Math.toRadians(10), "Aboard: inclined fixture did not start tilted");
                require(result.finalTiltRadians >= Math.toRadians(10)
                                && result.maximumOrientationChangeRadians <= 0.02,
                        "Aboard: wind levelled or changed the inclined deck orientation");
            }
        } else if ("external_pressure".equals(result.name)) {
            require(result.backend != null && !result.backend.contains("StaticPhysics"), "External: dynamic Sable backend absent");
            require(result.physicsSamples > 0 && result.pressureApplications > 0 && result.maximumVelocityDeltaZ > 0.000001,
                    "External: real Sable backend did not accelerate away along +Z aim");
            require(result.reactionApplications == 0, "External: unsupported caster received deck reaction");
        } else if ("living_entity".equals(result.name)) {
            require(result.entityImpulses > 0 && result.maximumMobVelocityZ > 0.6,
                    "Living entity: strengthened wind did not exceed 0.6 native velocity with real gravity");
            require(result.mobHealthBefore == result.mobHealthAfter, "Living entity: wind changed health");
        } else {
            require(result.entityImpulses > 0 && result.nativePursuitTicks >= result.channelTicks - 5
                            && result.navigationTicks > 20 && result.finiteMobMotion,
                    result.name + ": default native AI/navigation or bounded wind motion was not observed");
            require(result.mobHealthBefore == result.mobHealthAfter, result.name + ": wind changed target health");
            require(result.maximumMobHeight < 1, result.name + ": horizontal jet lifted the mob more than one block");
            if ("native_pursuit".equals(result.name)) {
                require(result.minimumHoldDistance >= result.holdStartDistance - .35,
                        "Native pursuer approached while horizontal wind was held: start=" + result.holdStartDistance
                                + " minimum=" + result.minimumHoldDistance);
                require(result.minimumHoldDistance >= 2, "Native pursuer entered melee range during wind");
                require(result.releasedPursuitTicks >= 50
                                && result.minimumReleasedDistance <= result.releaseDistance - 2,
                        "Native pursuer did not resume approaching after release: stop=" + result.releaseDistance
                                + " minimum=" + result.minimumReleasedDistance);
            } else {
                require(result.golemProvoked && result.fixtureProvocationDamage > 0 && result.nativeAngerSeen
                                && result.preWindNavigationTicks >= 5
                                && result.minimumPreWindDistance <= result.preWindDistance - .05,
                        "Heavy fixture did not establish genuine native retaliation/path movement before wind");
                Observation light = cases.stream().filter(value -> "native_pursuit".equals(value.name)).findFirst().orElseThrow();
                require(result.nativeWeight > light.nativeWeight * 10
                                && result.nativeResponse < light.nativeResponse * .1,
                        "Heavy golem did not resist more than the ordinary native zombie");
                require(result.maximumMobVelocityZ < light.maximumMobVelocityZ,
                        "Heavy golem's native outward speed exceeded the light pursuer");
            }
        }
    }

    private static double horizontalDistance(Mob mob, ServerPlayer player) {
        return Math.hypot(mob.getX() - player.getX(), mob.getZ() - player.getZ());
    }

    private static boolean finite(Vec3 value) {
        return Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z);
    }

    private void require(boolean condition, String message) { if (!condition) fail(message); }
    private void fail(String message) { failures.add(message); LOGGER.error("AVB_WIND_SMOKE_FAIL: {}", message); }

    /** Remove only the two disposable bodies in this newly created smoke world. */
    private void cleanupFixtures() {
        try {
            if (!safeDirectory) throw new IllegalStateException("Unsafe fixture cleanup");
            cleanupTicks++;
            if (cleanupTicks == 1) {
                WindChannelController.stop(player);
                placeFixturePlayer(29.5, 82, 27.5, 0, 0);
                player.getAbilities().flying = false;
                player.onUpdateAbilities();
            }
            if (cleanupTicks == 6) {
                var container = SubLevelContainer.getContainer(level);
                for (Fixture fixture : fixtures) {
                    if (container.getSubLevel(fixture.body.getUniqueId()) == fixture.body)
                        container.removeSubLevel(fixture.body, SubLevelRemovalReason.REMOVED);
                }
                // The public removal API notifies physics/tracking and queues deletion;
                // markRemoved alone would leave observer state and chunk tickets behind.
                fixtures.clear();
                LOGGER.info("AVB_WIND_SMOKE_FIXTURES_REMOVED: public Sable lifecycle");
            }
            if (cleanupTicks >= 30) {
                cleanupComplete = true;
                LOGGER.info("AVB_WIND_SMOKE_CLEANUP_DONE: waited {} server ticks", cleanupTicks);
            }
        } catch (Throwable exception) {
            LOGGER.error("AVB_WIND_SMOKE_CLEANUP_EXCEPTION", exception);
            fail("Fixture cleanup: " + exception);
            cleanupComplete = true;
        }
    }

    private void finish(Minecraft mc) {
        if (finished) return;
        finished = true;
        mc.options.keyUse.setDown(false);
        boolean passed = failures.isEmpty() && serverDone && cases.size() == 5
                && (!exhaustionEnabled || exhaustion != null && exhaustion.completed);
        if (!safeDirectory) {
            LOGGER.error("AVB_WIND_SMOKE_RESULT: FAIL (unsafe directory; no files written)");
            mc.stop(); return;
        }
        try {
            Map<String, Object> report = new LinkedHashMap<>();
            report.put("status", passed ? "PASS" : "FAIL");
            report.put("time", Instant.now().toString());
            report.put("world", worldName);
            report.put("minecraft", "1.21.1");
            report.put("neoForge", "21.1.257");
            report.put("scope", "Native mouse Use through Minecraft/Ars Touch + Gust, C2S/S2C, real Ars mana, Sable regression, native zombie pursuit held 120 ticks and resumed after release, heavy golem resistance");
            report.put("fixture", "Two separately assembled 35-plank decks. A smoke-only vertical countergravity impulse cancels weight; no horizontal impulse, velocity assignment, body teleport or forced support is used. The heavy native IronGolem receives one initial playerAttack damage provocation before wind; its own HurtByTargetGoal/NeutralMob must establish anger, active navigation and approach. Health baseline is recorded after this provocation. No path/target/motion is forced during that pursuit.");
            report.put("fixtureCleanupComplete", cleanupComplete);
            report.put("initialTiltFixtureEnabled", tiltEnabled);
            report.put("recoilAngularVelocityLimitRadiansPerSecond", 0.05);
            report.put("windForceSablePixelNewtons", WindChannelController.BASE_FORCE.get());
            report.put("mobForceMultiplier", WindChannelController.MOB_FORCE_MULTIPLIER.get());
            report.put("minimumManaPerSecond", WindChannelController.MIN_MANA_PER_SECOND.get());
            report.put("manaCostMultiplier", WindChannelController.MANA_COST_MULTIPLIER.get());
            report.put("manaBalance", "Controller debit is measured from the actual Ars attachment; normal regeneration may offset the visible balance. Exhaustion alone disables regeneration with the public Ars event.");
            report.put("cases", cases);
            if (exhaustionEnabled) report.put("manaExhaustion", exhaustion);
            report.put("failures", List.copyOf(failures));
            Files.writeString(directory.resolve("wind-smoke-report.json"), new GsonBuilder().setPrettyPrinting().create().toJson(report));
            BridgeConfig.ENABLED.set(originalVisualEnabled);
        } catch (Throwable exception) {
            LOGGER.error("AVB_WIND_SMOKE_REPORT_ERROR", exception);
            passed = false;
        }
        LOGGER.info("AVB_WIND_SMOKE_RESULT: {}", passed ? "PASS" : "FAIL");
        mc.stop();
    }

    private static final class Fixture {
        final ServerSubLevel body;
        volatile Vector3d velocity = new Vector3d();
        volatile Vector3d angularVelocity = new Vector3d();
        volatile String backend;
        volatile long physicsSamples, counterGravitySteps;
        Fixture(ServerSubLevel body) { this.body = body; }
    }

    private static double tiltRadians(ServerSubLevel body) {
        Vector3d up = body.logicalPose().orientation().transform(new Vector3d(0, 1, 0));
        return Math.acos(Math.max(-1, Math.min(1, up.y)));
    }

    private static final class Observation {
        final String name;
        transient Fixture fixture;
        transient Mob mob;
        double cameraX, cameraY, cameraZ;
        String bodyUuid, supportUuid, backend;
        double bodyMass, baselineVelocityZ, arsResolveCost, expectedManaPerTick, manaBefore, manaAfter;
        Vector3d baselineAngularVelocity = new Vector3d();
        Quaterniond baselineOrientation = new Quaterniond();
        volatile double initialTiltRadians, finalTiltRadians, maximumOrientationChangeRadians;
        volatile double maximumAngularSpeed, maximumAngularVelocityDelta;
        volatile double minimumVelocityDeltaZ, maximumVelocityDeltaZ, maximumMobVelocityZ;
        double mobHealthBefore, mobHealthAfter;
        double nativeWeight, nativeResponse, holdStartDistance, minimumHoldDistance, maximumHoldDistance;
        double releaseDistance, minimumReleasedDistance, maximumMobHeight;
        double preWindDistance, minimumPreWindDistance, fixtureProvocationDamage;
        int preWindNavigationTicks;
        boolean golemProvoked, nativeAngerSeen;
        int nativePursuitTicks, navigationTicks, releasedPursuitTicks;
        int channelTicks = CHANNEL_TICKS;
        boolean finiteMobMotion = true;
        transient long appliedStart, reactionStart, pressureStart, entityStart, stopStart, releaseAppliedTicks;
        transient double manaStart, releaseManaDrained;
        volatile long appliedTicks, reactionApplications, pressureApplications, entityImpulses, physicsSamples;
        long counterGravitySteps, stopCount;
        int serverProjectiles, floorBlocksBefore, floorBlocksAfter;
        volatile double manaDrained;
        volatile boolean channelRequested, realSupportSeen, serverActiveSeen, clientActiveSeen, clientGestureSeen;
        volatile boolean clientReleasedSeen, captureReady, captureRequested, releaseStoppedTicks, releaseStoppedMana, completed;
        volatile String screenshot;
        Observation(String name) { this.name = name; }
        boolean nativeAi() { return name.equals("native_pursuit") || name.equals("heavy_native_pursuit"); }
    }

    private static final class Exhaustion {
        transient int phase, ticks;
        volatile boolean useHeld, serverActiveSeen, serverStopped, clientActiveSeen, clientStoppedSeen;
        volatile boolean blockedWhileHeld, completed;
        double manaBeforeExhaustion;
        double manaPerTick, manaAtStop, debitDuringRun;
        int channelTickBudget, ticksToExhaust;
        transient long appliedStart;
        transient double debitStart;
        long appliedAtStop;
        double debitAtStop;
    }
}
