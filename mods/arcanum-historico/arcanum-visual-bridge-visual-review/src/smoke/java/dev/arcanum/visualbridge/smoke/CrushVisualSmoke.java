package dev.arcanum.visualbridge.smoke;

import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import dev.arcanum.visualbridge.client.BridgeConfig;
import dev.arcanum.visualbridge.client.FlightVisuals;
import dev.arcanum.visualbridge.client.TornadoVisuals;
import dev.arcanum.visualbridge.network.CrushMarkPayload;
import dev.arcanum.visualbridge.network.TornadoStatePayload;
import dev.arcanum.visualbridge.visual.ElementalStyle;
import io.redspace.ironsspellbooks.entity.spells.spectral_hammer.SpectralHammer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.client.Screenshot;
import org.slf4j.Logger;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/** Real Minecraft client smoke for the visual Crush payload; sends no damage-bearing action. */
public final class CrushVisualSmoke {
    private static final Logger LOGGER = LogUtils.getLogger();
    private final String worldName = "arcanum-crush-smoke-" + UUID.randomUUID();
    private final long deadline = System.nanoTime() + 180_000_000_000L;
    private final long sequenceId = Math.max(1, System.currentTimeMillis());
    private final AtomicInteger pendingScreenshots = new AtomicInteger();
    private boolean worldRequested, setupRequested, safeDirectory, finished,
            markScreenshotRequested, fallScreenshotRequested, impactScreenshotRequested,
            hurricaneScreenshotRequested, hurricaneFieldStarted, hurricaneCameraMoved,
            hurricaneNormalScreenshotRequested, hurricaneEarlyScreenshotRequested, hurricaneCloseCameraMoved,
            glyphScreenOpened, glyphScreenCaptured;
    private Path gameDirectory;
    private ServerPlayer player;
    private Husk target;
    private ServerLevel level;
    private int ticks;
    private int hurricaneClientTicks;
    private int hurricaneCameraSettleTicks;
    private int hurricaneCloseCameraSettleTicks;
    private int glyphScreenFrames;
    private volatile int phase = -1, fallTicks;
    private int postImpactTicks;
    private float healthBefore;
    private long renderStart, impactStart, familyImpactStart, hurricaneRenderStart, hurricaneParticleStart;
    private volatile boolean serverReady, serverFinished;
    private volatile String failure;

    public CrushVisualSmoke() {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(this::clientTick);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(this::rendered);
        LOGGER.info("AVB_CRUSH_VISUAL_SMOKE_START: isolated Minecraft client; synthetic visual payload only");
    }

    private void clientTick(ClientTickEvent.Post event) {
        if (finished) return;
        try {
            Minecraft mc = Minecraft.getInstance();
            if (System.nanoTime() > deadline) throw new IllegalStateException("Timed out waiting for Crush render frames");
            if (glyphScreenOpened) {
                // Same native screen/capture approach as ProgressionSmoke;
                // client ticks continue even while this screen pauses the world.
                if (!glyphScreenCaptured && ++glyphScreenFrames >= 12
                        && mc.screen instanceof daripher.skilltree.client.screen.SkillTreeSelectionScreen)
                    glyphScreenCaptured = capture(mc, "glyph-trees-runtime.png");
                if (glyphScreenCaptured && pendingScreenshots.get() == 0) finish(mc);
                return;
            }
            if (!worldRequested && mc.screen instanceof AccessibilityOnboardingScreen onboarding) {
                requireSafeDirectory(mc); onboarding.onClose(); return;
            }
            if (!worldRequested && mc.screen instanceof TitleScreen) {
                requireSafeDirectory(mc);
                safeDirectory = true;
                mc.options.pauseOnLostFocus = false;
                mc.options.hideGui = true;
                mc.options.renderDistance().set(5);
                mc.options.simulationDistance().set(5);
                mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
                mc.options.toggleModelPart(PlayerModelPart.CAPE, false);
                GameRules rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                rules.getRule(GameRules.RULE_DOFIRETICK).set(false, null);
                worldRequested = true;
                mc.createWorldOpenFlows().createFreshLevel(worldName,
                        new LevelSettings(worldName, GameType.CREATIVE, false, Difficulty.NORMAL,
                                true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(4386913L, false, false),
                        registry -> registry.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
            }
            if (!setupRequested && mc.player != null && mc.level != null && mc.getSingleplayerServer() != null) {
                setupRequested = true;
                renderStart = FlightVisuals.crushMassRenderFrames();
                impactStart = FlightVisuals.impactCount();
                familyImpactStart = FlightVisuals.familyImpacts(ElementalStyle.EARTH);
                hurricaneRenderStart = TornadoVisuals.renderedFrames();
                hurricaneParticleStart = TornadoVisuals.emittedParticles();
                mc.getSingleplayerServer().execute(() -> prepare(mc.getSingleplayerServer(), mc.player.getUUID()));
            }
            if (failure != null) throw new IllegalStateException(failure);
            if (hurricaneCameraMoved && !hurricaneFieldStarted && mc.level != null) {
                // Synthetic visual state exercises the exact client field and Iron's particle paths
                // without creating a second gameplay cast or changing the server mechanics.
                TornadoVisuals.receive(new TornadoStatePayload(94001, mc.level.dimension().location(),
                        50.5, 81, 10.5, 2.5F, 6, 1, ElementalStyle.WIND | ElementalStyle.FIRE, 2400, true));
                hurricaneFieldStarted = true;
            }
            if (hurricaneFieldStarted) hurricaneClientTicks++;
            if (serverReady && !serverFinished) advanceVisualPhases(mc);
            if (serverFinished && FlightVisuals.impactCount() > impactStart) {
                postImpactTicks++;
                if (!hurricaneCameraMoved && pendingScreenshots.get() == 0
                        && markScreenshotRequested && fallScreenshotRequested && impactScreenshotRequested) {
                    moveCameraToHurricane(mc);
                }
                if (hurricaneCameraMoved) hurricaneCameraSettleTicks++;
                if (hurricaneNormalScreenshotRequested && !hurricaneCloseCameraMoved
                        && pendingScreenshots.get() == 0 && hurricaneClientTicks >= 75) {
                    hurricaneCloseCameraMoved = true;
                    mc.getSingleplayerServer().execute(() -> {
                        player.teleportTo(50.5, 81, 4.5);
                        player.setYRot(0); player.setXRot(-18);
                        player.connection.teleport(50.5, 81, 4.5, 0, -18);
                    });
                }
                if (hurricaneCloseCameraMoved) hurricaneCloseCameraSettleTicks++;
                if (postImpactTicks >= 160 && !allScreenshotsRequested())
                    failure = "Timed out waiting for all phase screenshots";
                if (pendingScreenshots.get() == 0
                        && allScreenshotsRequested()) {
                    mc.setScreen(new daripher.skilltree.client.screen.SkillTreeSelectionScreen());
                    glyphScreenOpened = true;
                } else if (pendingScreenshots.get() == 0 && postImpactTicks >= 160) finish(mc);
            }
        } catch (Throwable throwable) {
            failure = throwable.toString();
            finish(Minecraft.getInstance());
        }
    }

    private void requireSafeDirectory(Minecraft mc) {
        Path directory = mc.gameDirectory.toPath().toAbsolutePath().normalize();
        if (!directory.endsWith(Path.of("runs", "visual-smoke")))
            throw new IllegalStateException("Unsafe smoke game directory: " + directory);
        gameDirectory = directory;
    }

    private void prepare(MinecraftServer server, UUID playerId) {
        try {
            player = server.getPlayerList().getPlayer(playerId);
            if (player == null) throw new IllegalStateException("Integrated test player not available");
            level = player.serverLevel();
            level.setDayTime(6000);
            level.setWeatherParameters(6000, 0, false, false);
            for (int x = -4; x <= 55; x++) for (int z = -6; z <= 20; z++)
                level.setBlock(new BlockPos(x, 80, z), Blocks.SMOOTH_STONE.defaultBlockState(), 3);
            player.setGameMode(GameType.CREATIVE);
            player.teleportTo(.5, 81, 1.5);
            // Start close enough to read the target mark and the falling mass
            // without using a zoom or changing the user's graphics settings.
            player.setYRot(0); player.setXRot(-18);
            player.connection.teleport(.5, 81, 1.5, 0, -18);
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            target = EntityType.HUSK.create(level);
            if (target == null) throw new IllegalStateException("Unable to create target fixture");
            target.setPos(.5, 81, 10.5);
            target.setNoAi(true);
            target.setPersistenceRequired();
            level.addFreshEntity(target);
            healthBefore = target.getHealth();
            send(CrushMarkPayload.MARK, 20);
            phase = CrushMarkPayload.MARK;
            ticks = 0;
            serverReady = true;
            LOGGER.info("AVB_CRUSH_VISUAL_TARGET_READY");
        } catch (Throwable throwable) {
            failure = "Fixture setup failed: " + throwable;
            serverFinished = true;
        }
    }

    private void advanceVisualPhases(Minecraft mc) {
        if (phase == CrushMarkPayload.MARK) {
            ticks++;
            // World entry can take longer than the mark's visual charge window.
            // Refresh only the synthetic payload so the screenshot has a stable tell.
            if (ticks % 15 == 0) queueServerPhase(mc, CrushMarkPayload.MARK, 20);
            if (ticks >= 36 && markScreenshotRequested) {
                phase = CrushMarkPayload.FALL;
                fallTicks = 0;
                queueServerPhase(mc, CrushMarkPayload.FALL, 20);
            }
        } else if (phase == CrushMarkPayload.FALL) {
            fallTicks++;
            // Hold the visual-only fall until a rendered mass frame is
            // confirmed; cap the wait so failures still produce a report.
            if (fallTicks >= 20 && (FlightVisuals.crushMassRenderFrames() > renderStart || fallTicks >= 100)) {
                phase = CrushMarkPayload.IMPACT;
                queueServerPhase(mc, CrushMarkPayload.IMPACT, 6);
            }
        }
    }

    private void queueServerPhase(Minecraft mc, int nextPhase, int remaining) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null) { failure = "Integrated server disappeared before visual phase"; return; }
        server.execute(() -> {
            try {
                send(nextPhase, remaining);
                if (nextPhase == CrushMarkPayload.IMPACT) {
                    require(Math.abs(target.getHealth() - healthBefore) < .0001F,
                            "Visual payload changed target health");
                    require(level.getEntitiesOfClass(SpectralHammer.class, target.getBoundingBox().inflate(12)).isEmpty(),
                            "Visual test spawned a gameplay SpectralHammer entity");
                    serverFinished = true;
                }
            } catch (Throwable throwable) {
                failure = "Server fixture failed: " + throwable;
                serverFinished = true;
            }
        });
    }

    private void send(int phase, int remaining) {
        Vec3 center = new Vec3(target.getX(), target.getBoundingBox().minY, target.getZ());
        PacketDistributor.sendToPlayer(player, new CrushMarkPayload(level.dimension().location(), target.getId(), center,
                2.5F, phase, remaining, ElementalStyle.EARTH, sequenceId));
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    private void rendered(RenderLevelStageEvent event) {
        // Screenshot.grab must run after the full level frame is drawn. Taking
        // it at AFTER_ENTITIES captured only the sky before block rendering.
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        if (finished || !serverReady) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || gameDirectory == null || mc.screen != null) return;
        if (!markScreenshotRequested && phase == CrushMarkPayload.MARK && ticks >= 5) {
            markScreenshotRequested = capture(mc, "crush-mark-synthetic.png");
        }
        if (!fallScreenshotRequested && phase == CrushMarkPayload.FALL && fallTicks >= 10 && fallTicks < 19
                && FlightVisuals.crushMassRenderFrames() > renderStart) {
            fallScreenshotRequested = capture(mc, "crush-fall-mass-synthetic.png");
        }
        if (!impactScreenshotRequested && FlightVisuals.impactCount() > impactStart) {
            impactScreenshotRequested = capture(mc, "crush-impact-synthetic.png");
        }
        if (!hurricaneEarlyScreenshotRequested && hurricaneCameraMoved && hurricaneCameraSettleTicks >= 10
                && hurricaneClientTicks >= 15
                && TornadoVisuals.renderedFrames() > hurricaneRenderStart) {
            hurricaneEarlyScreenshotRequested = capture(mc, "fire-hurricane-early-synthetic.png");
        }
        if (!hurricaneNormalScreenshotRequested && hurricaneCameraMoved && hurricaneClientTicks >= 65
                && TornadoVisuals.renderedFrames() > hurricaneRenderStart) {
            hurricaneNormalScreenshotRequested = capture(mc, "fire-hurricane-normal-synthetic.png");
        }
        if (!hurricaneScreenshotRequested && hurricaneCloseCameraMoved && hurricaneCloseCameraSettleTicks >= 10
                && pendingScreenshots.get() == 0 && hurricaneClientTicks >= 85) {
            hurricaneScreenshotRequested = capture(mc, "fire-hurricane-close-synthetic.png");
        }
    }

    private boolean capture(Minecraft mc, String name) {
        try { Files.createDirectories(gameDirectory.resolve("screenshots")); }
        catch (Exception exception) { failure = "Unable to create screenshot directory: " + exception; return false; }
        pendingScreenshots.incrementAndGet();
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), message -> {
            try {
                Path image = gameDirectory.resolve("screenshots").resolve(name);
                if (!Files.isRegularFile(image) || Files.size(image) < 1000)
                    failure = "Missing screenshot " + name + ": " + message.getString();
            } catch (Exception exception) { failure = "Screenshot error for " + name + ": " + exception; }
            finally { pendingScreenshots.decrementAndGet(); }
        });
        return true;
    }

    private void moveCameraToHurricane(Minecraft mc) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null) { failure = "Integrated server disappeared before hurricane capture"; return; }
        hurricaneCameraMoved = true;
        hurricaneCameraSettleTicks = 0;
        server.execute(() -> {
            player.teleportTo(50.5, 81, 1.5);
            player.setYRot(0); player.setXRot(-18);
            player.connection.teleport(50.5, 81, 1.5, 0, -18);
        });
    }

    private boolean allScreenshotsRequested() {
        return markScreenshotRequested && fallScreenshotRequested && impactScreenshotRequested
                && hurricaneScreenshotRequested && hurricaneNormalScreenshotRequested && hurricaneEarlyScreenshotRequested;
    }

    private void finish(Minecraft mc) {
        if (finished) return;
        finished = true;
        boolean fireStyleSeen = mc.level != null && TornadoVisuals.fire(94001, mc.level);
        long fireRenderedFrames = TornadoVisuals.renderedFrames() - hurricaneRenderStart;
        long fireEmittedParticles = TornadoVisuals.emittedParticles() - hurricaneParticleStart;
        boolean passed = failure == null && serverFinished && allScreenshotsRequested() && glyphScreenCaptured
                && FlightVisuals.crushMassRenderFrames() > renderStart
                && FlightVisuals.impactCount() > impactStart
                && FlightVisuals.familyImpacts(ElementalStyle.EARTH) > familyImpactStart
                && FlightVisuals.pendingCrushes() == 0 && fireStyleSeen
                && fireRenderedFrames > 0 && fireEmittedParticles > 0;
        if (!safeDirectory || gameDirectory == null) {
            LOGGER.error("AVB_CRUSH_VISUAL_RESULT: FAIL (unsafe directory; no report written): {}", failure);
            mc.stop(); return;
        }
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("status", passed ? "PASS" : "FAIL");
        report.put("time", Instant.now().toString());
        report.put("world", worldName);
        report.put("minecraft", "1.21.1");
        report.put("neoForge", "21.1.257");
        report.put("scope", "Real Minecraft client. Crush uses synthetic MARK/FALL/IMPACT payload; fire hurricane uses synthetic wind+fire field state. Neither is an Ars cast or damage test.");
        report.put("phaseTicks", Map.of("markClientTicks", 36, "markRefreshTicks", 15,
                "fallMinimumClientTicks", 20,
                "fallRenderWaitCapClientTicks", 100));
        report.put("targetHealthBefore", healthBefore);
        report.put("targetHealthAfter", target == null ? -1 : target.getHealth());
        report.put("renderedMassFrames", FlightVisuals.crushMassRenderFrames() - renderStart);
        report.put("afterEntitiesRenderEvents", FlightVisuals.crushRenderStageFrames());
        report.put("fallRenderCandidates", FlightVisuals.crushFallCandidates());
        report.put("frustumCulls", FlightVisuals.crushFrustumCulls());
        report.put("impactEvents", FlightVisuals.impactCount() - impactStart);
        report.put("screenshots", Map.of("crushMark", "screenshots/crush-mark-synthetic.png",
                "crushFall", "screenshots/crush-fall-mass-synthetic.png",
                "crushImpact", "screenshots/crush-impact-synthetic.png",
                "fireHurricaneEarly", "screenshots/fire-hurricane-early-synthetic.png",
                "fireHurricaneNormal", "screenshots/fire-hurricane-normal-synthetic.png",
                "fireHurricaneClose", "screenshots/fire-hurricane-close-synthetic.png"));
        report.put("glyphScreenScreenshot", "screenshots/glyph-trees-runtime.png");
        report.put("glyphScreenCaptured", glyphScreenCaptured);
        report.put("screenshotRequests", Map.of("crushMark", markScreenshotRequested,
                "crushFall", fallScreenshotRequested, "crushImpact", impactScreenshotRequested,
                "fireHurricaneClose", hurricaneScreenshotRequested,
                "fireHurricaneNormal", hurricaneNormalScreenshotRequested,
                "fireHurricaneEarly", hurricaneEarlyScreenshotRequested,
                "hurricaneClientTicks", hurricaneClientTicks, "hurricaneCameraSettleTicks", hurricaneCameraSettleTicks));
        report.put("fireHurricane", Map.of("fireStyleSeen", fireStyleSeen,
                "windCloudFrames", fireRenderedFrames, "particlesEmitted", fireEmittedParticles));
        report.put("failure", failure == null ? "none" : failure);
        try {
            Files.createDirectories(gameDirectory);
            Files.writeString(gameDirectory.resolve("crush-visual-smoke-report.json"),
                    new GsonBuilder().setPrettyPrinting().create().toJson(report));
        } catch (Exception exception) { passed = false; LOGGER.error("AVB_CRUSH_VISUAL_REPORT_ERROR", exception); }
        LOGGER.info("AVB_CRUSH_VISUAL_RESULT: {}", passed ? "PASS" : "FAIL");
        if (mc.level != null) TornadoVisuals.receive(new TornadoStatePayload(94001,
                mc.level.dimension().location(), 50.5, 81, 10.5, 2.5F, 6, 1,
                ElementalStyle.WIND | ElementalStyle.FIRE, 1, false));
        mc.stop();
    }
}
