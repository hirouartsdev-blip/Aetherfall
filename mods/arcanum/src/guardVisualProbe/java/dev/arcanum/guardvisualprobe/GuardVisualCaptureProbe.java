package dev.arcanum.guardvisualprobe;

import com.mojang.logging.LogUtils;
import dev.arcanum.irons.armedguard.ArmedGuardStatePayload;
import dev.arcanum.irons.client.armedguard.ArmedGuardClient;
import dev.arcanum.irons.client.armedguard.ArmedGuardPose;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.gui.screens.PauseScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

/** Exports the actual modpack render target in the isolated QA world; no synthetic body, input, or GUI automation. */
@EventBusSubscriber(modid = GuardVisualProbe.MOD_ID, value = Dist.CLIENT)
public final class GuardVisualCaptureProbe {
    private static final String TEST_WORLD = "Arcanum-Guarda-Teste-0.4.14";
    private static final Path WORKSPACE = Path.of("D:\\ALTERAÇÕES DE MODS\\mine magic").toAbsolutePath().normalize();
    private static final Path QA_GAME_DIRECTORY = WORKSPACE.resolve("arcanum-irons-next-integration/runs/guard-visual-profile-0.4.14").normalize();
    private static final CameraType[] CAMERAS = {
        CameraType.FIRST_PERSON, CameraType.THIRD_PERSON_FRONT, CameraType.THIRD_PERSON_BACK
    };
    private static final String[] FILES = {
        "guard-first-person.png", "guard-third-person-front.png", "guard-third-person-back.png"
    };
    private static CameraType original;
    private static Integer originalFov;
    private static Phase phase = Phase.NOT_STARTED;
    private static int view;
    private static int frames;
    private static int pendingConfirmed;
    private static int baselineClientSerial = -1;
    private static int lastObservedConfirmed;
    private static int lastCapturedClientSerial = -1;
    private static int lastCapturedConfirmed;
    private static int blockImages;
    private static int viewImages;
    private static boolean baselineSaved;
    private static long waitingSince;
    private static long overallSince;
    private static long finishSince;
    private static boolean done;
    private enum Phase { NOT_STARTED, BASELINE, WAIT_GUARD, VIEWS, WAIT_BLOCKS, BLOCK_SETTLE, FINISH_WAIT }

    @SubscribeEvent
    public static void rendered(RenderFrameEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        var server = minecraft.getSingleplayerServer();
        if (done || minecraft.level == null || minecraft.player == null || server == null || server.isDedicatedServer()
                || !TEST_WORLD.equals(server.getWorldData().getLevelName())) return;
        Path gameDirectory = minecraft.gameDirectory.toPath().toAbsolutePath().normalize();
        if (!gameDirectory.equals(QA_GAME_DIRECTORY)) {
            done = true;
            LogUtils.getLogger().error("ARCANUM_GUARD_VISUAL_CAPTURE REFUSED: gameDirectory must equal the separate D: QA profile {}; production profile is never captured or stopped: {}", QA_GAME_DIRECTORY, gameDirectory);
            return;
        }
        try {
            minecraft.options.pauseOnLostFocus = false;
            if (minecraft.screen instanceof PauseScreen && !minecraft.isWindowActive()) {
                minecraft.setScreen(null);
                LogUtils.getLogger().info("ARCANUM_GUARD_VISUAL_CAPTURE backgroundPauseClosed=true worldGate=true exactQaDirectory=true nativeFocusRequested=false");
            }
            if (overallSince != 0 && System.nanoTime() - overallSince >= 45_000_000_000L) {
                finish(minecraft, "TIMEOUT_GENERAL_AFTER_BASELINE");
                return;
            }
            if ((phase == Phase.WAIT_BLOCKS || phase == Phase.BLOCK_SETTLE)
                    && System.nanoTime() - waitingSince >= 30_000_000_000L) {
                finish(minecraft, "TIMEOUT_WAITING_FOR_CONFIRMED_BLOCKS");
                return;
            }
            if (minecraft.screen != null || minecraft.getOverlay() != null || minecraft.player.tickCount < 160) return;
            var motion = ArmedGuardClient.motion(minecraft.player, 1);
            boolean ready = motion != null && motion.blend() > .95F;
            switch (phase) {
                case NOT_STARTED -> {
                    original = minecraft.options.getCameraType();
                    originalFov = minecraft.options.fov().get();
                    minecraft.gui.getChat().clearMessages(false);
                    minecraft.options.setCameraType(CameraType.FIRST_PERSON);
                    minecraft.options.fov().set(originalFov);
                    phase = Phase.BASELINE;
                    frames = 0;
                    LogUtils.getLogger().info("ARCANUM_GUARD_VISUAL_CAPTURE START baselineBeforeGuard=true directory={} originalCamera={} originalFov={} liveModpack=true worldGate=true afterCompleteFrame=true",
                        gameDirectory, original, originalFov);
                }
                case BASELINE -> {
                    if (++frames < 10) return;
                    capture(minecraft, gameDirectory, "guard-fp-baseline.png");
                    baselineSaved = true;
                    baselineClientSerial = clientBlockSerial(minecraft);
                    lastCapturedClientSerial = baselineClientSerial;
                    overallSince = System.nanoTime();
                    var owner = minecraft.player.getUUID();
                    server.execute(() -> GuardVisualProbe.startGuard(owner));
                    phase = Phase.WAIT_GUARD;
                    frames = 0;
                    LogUtils.getLogger().info("ARCANUM_GUARD_VISUAL_CAPTURE baselineSaved=true guardRequestedOnServerThread=true");
                }
                case WAIT_GUARD -> {
                    if (!ready) return;
                    if (baselineClientSerial < 0) {
                        int observed = GuardVisualProbe.confirmedBlocks(server, minecraft.player.getUUID());
                        int serial = clientBlockSerial(minecraft);
                        if (serial < 0 || observed != 0) return;
                        baselineClientSerial = lastCapturedClientSerial = serial;
                    }
                    view = 0;
                    frames = 0;
                    phase = Phase.VIEWS;
                    minecraft.options.setCameraType(CAMERAS[view]);
                    minecraft.options.fov().set(originalFov);
                }
                case VIEWS -> {
                    if (!ready || ++frames < 10) return;
                    capture(minecraft, gameDirectory, FILES[view]);
                    viewImages++;
                    view++;
                    frames = 0;
                    if (view < CAMERAS.length) {
                        minecraft.options.setCameraType(CAMERAS[view]);
                        minecraft.options.fov().set(50);
                    } else {
                        minecraft.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                        minecraft.options.fov().set(50);
                        phase = Phase.WAIT_BLOCKS;
                        waitingSince = System.nanoTime();
                        LogUtils.getLogger().info("ARCANUM_GUARD_VISUAL_CAPTURE waitingForConfirmedBlocks=true timeoutSeconds=30 camera=THIRD_PERSON_FRONT");
                    }
                }
                case WAIT_BLOCKS -> {
                    int confirmed = GuardVisualProbe.confirmedBlocks(server, minecraft.player.getUUID());
                    if (confirmed <= lastObservedConfirmed) return;
                    pendingConfirmed = confirmed;
                    lastObservedConfirmed = confirmed;
                    frames = 0;
                    phase = Phase.BLOCK_SETTLE;
                }
                case BLOCK_SETTLE -> {
                    int confirmed = GuardVisualProbe.confirmedBlocks(server, minecraft.player.getUUID());
                    // Never label a newer hit's pose as an earlier hit when the client stalls.
                    if (confirmed > pendingConfirmed) {
                        LogUtils.getLogger().warn("ARCANUM_GUARD_VISUAL_CAPTURE MISSED_BLOCK hit={} reason=supersededBeforeClientCapture newerConfirmed={}", pendingConfirmed, confirmed);
                        pendingConfirmed = confirmed;
                        lastObservedConfirmed = confirmed;
                        frames = 0;
                    }
                    frames++;
                    int serial = clientBlockSerial(minecraft);
                    int expected = serialAfter(baselineClientSerial, pendingConfirmed);
                    boolean matchingFreshClientSnapshot = serial == expected && serial != lastCapturedClientSerial;
                    boolean visibleRecoil = ready && motion.recoil() > .1F;
                    if (frames < 2) return;
                    if (!matchingFreshClientSnapshot || !visibleRecoil) {
                        if (frames < 6 && !(matchingFreshClientSnapshot && ready && motion.recoil() <= .1F)) return;
                        LogUtils.getLogger().warn("ARCANUM_GUARD_VISUAL_CAPTURE MISSED_BLOCK hit={} frames={} clientSerial={} expectedSerial={} lastCapturedSerial={} recoil={} reason=noFreshClientRecoilWindow",
                            pendingConfirmed, frames, serial, expected, lastCapturedClientSerial, motion == null ? null : motion.recoil());
                        phase = Phase.WAIT_BLOCKS;
                        frames = 0;
                        return;
                    }
                    capture(minecraft, gameDirectory, "guard-block-" + pendingConfirmed + ".png");
                    lastCapturedConfirmed = pendingConfirmed;
                    lastCapturedClientSerial = serial;
                    blockImages++;
                    LogUtils.getLogger().info("ARCANUM_GUARD_VISUAL_CAPTURE VALID_BLOCK_IMAGE hit={} frames={} clientSerial={} expectedSerial={} recoil={} validBlockImages={}",
                        pendingConfirmed, frames, serial, expected, motion.recoil(), blockImages);
                    frames = 0;
                    if (confirmed >= 3) {
                        finishSince = System.nanoTime();
                        phase = Phase.FINISH_WAIT;
                    } else phase = Phase.WAIT_BLOCKS;
                }
                case FINISH_WAIT -> {
                    if (System.nanoTime() - finishSince < 1_000_000_000L) return;
                    finish(minecraft, baselineSaved && viewImages == 3 && blockImages >= 2 ? "PASS" : "INCOMPLETE_BLOCK_IMAGES");
                }
            }
        } catch (Throwable failure) {
            if (original != null) minecraft.options.setCameraType(original);
            if (originalFov != null) minecraft.options.fov().set(originalFov);
            done = true;
            LogUtils.getLogger().error("ARCANUM_GUARD_VISUAL_CAPTURE FAIL; camera restored, QA client left open for inspection", failure);
        }
    }

    private static void capture(Minecraft minecraft, Path gameDirectory, String name) throws Exception {
        Path output = gameDirectory.resolve("guard-visual-results");
        Files.createDirectories(output);
        Path image = output.resolve(name);
        debug(minecraft);
        try (var screenshot = Screenshot.takeScreenshot(minecraft.getMainRenderTarget())) { screenshot.writeToFile(image); }
        var motion = ArmedGuardClient.motion(minecraft.player, 1);
        LogUtils.getLogger().info("ARCANUM_GUARD_VISUAL_CAPTURE image={} camera={} playerTicks={} blend={} side={} recoil={} confirmedBlocks={} clientBlockSerial={} actualRenderTarget=true",
            image, minecraft.options.getCameraType(), minecraft.player.tickCount, motion == null ? null : motion.blend(),
            motion == null ? null : motion.side(), motion == null ? null : motion.recoil(),
            GuardVisualProbe.confirmedBlocks(minecraft.getSingleplayerServer(), minecraft.player.getUUID()), clientBlockSerial(minecraft));
    }

    private static void finish(Minecraft minecraft, String result) {
        minecraft.options.setCameraType(original);
        minecraft.options.fov().set(originalFov);
        done = true;
        LogUtils.getLogger().info("ARCANUM_GUARD_VISUAL_CAPTURE {} baselineImages={} guardViews={} validBlockImages={} confirmedBlocks={} lastCapturedConfirmed={} lastCapturedClientSerial={} cameraRestored={} fovRestored={} stoppingIsolatedQaClient=true",
            result, baselineSaved ? 1 : 0, viewImages, blockImages, GuardVisualProbe.confirmedBlocks(minecraft.getSingleplayerServer(), minecraft.player.getUUID()), lastCapturedConfirmed, lastCapturedClientSerial, original, originalFov);
        minecraft.execute(minecraft::stop);
    }

    private static int clientBlockSerial(Minecraft minecraft) {
        Object states = field(null, ArmedGuardClient.class, "STATES");
        Object snapshot = states instanceof Map<?, ?> map ? map.get(minecraft.player.getUUID()) : null;
        if (snapshot == null) return -1;
        Object payload = field(snapshot, snapshot.getClass(), "payload");
        return payload instanceof ArmedGuardStatePayload state ? state.blockSerial() : -1;
    }

    private static int serialAfter(int initial, int increments) {
        long value = (long) initial + increments;
        return value <= Integer.MAX_VALUE ? (int) value : (int) ((value - 1) % Integer.MAX_VALUE + 1);
    }

    private static void debug(Minecraft minecraft) {
        var camera = minecraft.gameRenderer.getMainCamera();
        Object states = field(null, ArmedGuardClient.class, "STATES");
        Object snapshot = states instanceof Map<?, ?> map ? map.get(minecraft.player.getUUID()) : "<unavailable>";
        LogUtils.getLogger().info("ARCANUM_GUARD_VISUAL_CAPTURE_DEBUG camera={} actualDetached={} cameraEntityIsPlayer={} cameraEntity={} hideGui={} gameRendererRenderHand={} fov={} firstPersonPass={} nativeArmsMask={} guardSnapshot={} punchyEnabled={} punchyFirstPersonHide={} punchyHideAboveInterface={} firstPersonModHideHands={}",
            minecraft.options.getCameraType(), camera.isDetached(), camera.getEntity() == minecraft.player,
            camera.getEntity() == null ? "<null>" : camera.getEntity().getClass().getName(), minecraft.options.hideGui,
            field(minecraft.gameRenderer, minecraft.gameRenderer.getClass(), "renderHand"), minecraft.options.fov().get(),
            ArmedGuardPose.firstPersonPass(), field(null, ArmedGuardPose.class, "renderedArms"), snapshot,
            query("punchy.config.PunchyConfig", "isModEnabled"), staticField("punchy.client.render.PunchyArmRenderer", "FIRSTPERSON_HIDE"),
            query("punchy.client.render.PunchyArmRenderer", "shouldHideAboveInterface", Minecraft.class, minecraft),
            query("punchy.compat.FirstPersonModelCompat", "shouldHideHands"));
        if (minecraft.getEntityRenderDispatcher().getRenderer(minecraft.player) instanceof PlayerRenderer renderer) {
            var model = renderer.getModel();
            LogUtils.getLogger().info("ARCANUM_GUARD_VISUAL_CAPTURE_MODEL camera={} model={} rightArm={} leftArm={} rightSleeve={} leftSleeve={} afterCompleteFrame=true",
                minecraft.options.getCameraType(), model.getClass().getName(), part(model.rightArm), part(model.leftArm),
                part(model.rightSleeve), part(model.leftSleeve));
        }
    }

    private static String part(ModelPart part) {
        Object children = field(part, part.getClass(), "children");
        return part.getClass().getName() + " rot=" + part.xRot + "," + part.yRot + "," + part.zRot
            + " pivot=" + part.x + "," + part.y + "," + part.z
            + " visible=" + part.visible + " skipDraw=" + part.skipDraw
            + " children=" + (children instanceof Map<?, ?> map ? map.keySet() : children);
    }

    private static Object field(Object target, Class<?> type, String name) {
        for (Class<?> at = type; at != null; at = at.getSuperclass()) {
            try {
                Field field = at.getDeclaredField(name);
                return field.trySetAccessible() ? field.get(java.lang.reflect.Modifier.isStatic(field.getModifiers()) ? null : target) : "<inaccessible>";
            } catch (NoSuchFieldException ignored) { }
            catch (ReflectiveOperationException | LinkageError | RuntimeException failure) { return "<unavailable:" + failure.getClass().getSimpleName() + ">"; }
        }
        return "<absent>";
    }

    private static Object staticField(String className, String name) {
        try { return field(null, Class.forName(className), name); }
        catch (ClassNotFoundException | LinkageError | RuntimeException failure) { return "<absent>"; }
    }

    private static Object query(String className, String name) {
        try { return Class.forName(className).getMethod(name).invoke(null); }
        catch (ReflectiveOperationException | LinkageError | RuntimeException failure) { return "<unavailable:" + failure.getClass().getSimpleName() + ">"; }
    }

    private static Object query(String className, String name, Class<?> argumentType, Object argument) {
        try { return Class.forName(className).getMethod(name, argumentType).invoke(null, argument); }
        catch (ReflectiveOperationException | LinkageError | RuntimeException failure) { return "<unavailable:" + failure.getClass().getSimpleName() + ">"; }
    }

    private GuardVisualCaptureProbe() {}
}
