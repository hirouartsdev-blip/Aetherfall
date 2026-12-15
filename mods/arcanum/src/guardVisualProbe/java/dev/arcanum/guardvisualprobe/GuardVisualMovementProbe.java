package dev.arcanum.guardvisualprobe;

import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import dev.arcanum.irons.client.armedguard.ArmedGuardClient;
import dev.arcanum.irons.client.armedguard.ArmedGuardMovement;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Temporary one-callback input-event proof. Does not move the player or send operating-system input. */
@EventBusSubscriber(modid = GuardVisualProbe.MOD_ID, value = Dist.CLIENT)
public final class GuardVisualMovementProbe {
    private static final String TEST_WORLD = "Arcanum-Guarda-Teste-0.4.14";
    private static final Path QA_GAME_DIRECTORY = Path.of(
            "D:\\ALTERAÇÕES DE MODS\\mine magic\\arcanum-irons-next-integration\\runs\\guard-visual-profile-0.4.14")
            .toAbsolutePath().normalize();
    private static boolean attempted;

    @SubscribeEvent
    public static void rendered(RenderFrameEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        var server = minecraft.getSingleplayerServer();
        if (attempted || minecraft.level == null || minecraft.player == null || server == null || server.isDedicatedServer()
                || !TEST_WORLD.equals(server.getWorldData().getLevelName())) return;
        Path gameDirectory = minecraft.gameDirectory.toPath().toAbsolutePath().normalize();
        if (!QA_GAME_DIRECTORY.equals(gameDirectory)) {
            attempted = true;
            LogUtils.getLogger().error("ARCANUM_GUARD_MOVEMENT_RUNTIME REFUSED exactQaDirectory=false expected={} actual={} productionUntouched=true",
                    QA_GAME_DIRECTORY, gameDirectory);
            return;
        }
        var motion = ArmedGuardClient.motion(minecraft.player, 1);
        if (minecraft.screen != null || minecraft.getOverlay() != null || motion == null || motion.blend() <= .95F) return;
        attempted = true;

        var player = minecraft.player;
        boolean originalUse = minecraft.options.keyUse.isDown();
        boolean originalFocus = minecraft.isWindowActive();
        boolean originalSprint = player.isSprinting();
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("world", TEST_WORLD);
        report.put("gameDirectory", gameDirectory.toString());
        report.put("temporaryAddon", GuardVisualProbe.MOD_ID);
        report.put("realActiveGuardMotion", true);
        report.put("motionBlend", motion.blend());
        report.put("nativeMovementInputEvent", true);
        report.put("operatingSystemInput", false);
        report.put("operatingSystemFocusChanged", false);
        report.put("physicalDisplacementTested", false);
        report.put("syntheticInputAssignedToPlayer", false);
        report.put("internalFocusSimulated", true);
        report.put("originalUse", originalUse);
        report.put("originalFocus", originalFocus);
        report.put("originalSprint", originalSprint);
        boolean passed = false;
        try {
            // These are Minecraft fields only: never grabMouse, focus the window, or inject native mouse/keyboard input.
            minecraft.setWindowActive(true);
            minecraft.options.keyUse.setDown(true);
            player.setSprinting(true);
            report.put("guardActiveWhileHeld", ArmedGuardMovement.isSlowed(player));
            report.put("positiveSprintBeforeEvent", player.isSprinting());
            Input held = new Input();
            held.forwardImpulse = 1;
            held.leftImpulse = .5F;
            NeoForge.EVENT_BUS.post(new MovementInputUpdateEvent(player, held));
            report.put("heldForward", held.forwardImpulse);
            report.put("heldStrafe", held.leftImpulse);
            report.put("heldSprint", player.isSprinting());
            require(ArmedGuardMovement.isSlowed(player), "real confirmed guard and held RMB did not activate movement policy");
            require(near(held.forwardImpulse, .2F) && near(held.leftImpulse, .1F),
                    "real movement event did not apply the native shield multiplier");
            require(!player.isSprinting(), "real movement event did not stop sprinting");

            // Releasing RMB must restore ordinary input immediately, even before another server snapshot.
            minecraft.options.keyUse.setDown(false);
            Input released = new Input();
            released.forwardImpulse = 1;
            released.leftImpulse = .5F;
            NeoForge.EVENT_BUS.post(new MovementInputUpdateEvent(player, released));
            report.put("releasedForward", released.forwardImpulse);
            report.put("releasedStrafe", released.leftImpulse);
            report.put("guardActiveAfterRelease", ArmedGuardMovement.isSlowed(player));
            require(released.forwardImpulse == 1 && released.leftImpulse == .5F,
                    "releasing RMB did not preserve ordinary movement input");
            require(!ArmedGuardMovement.isSlowed(player), "movement remained limited after RMB release");
            passed = true;
        } catch (Throwable failure) {
            report.put("failure", failure.toString());
            LogUtils.getLogger().error("ARCANUM_GUARD_MOVEMENT_RUNTIME event proof failed", failure);
        } finally {
            minecraft.options.keyUse.setDown(originalUse);
            minecraft.setWindowActive(originalFocus);
            player.setSprinting(originalSprint);
            boolean restored = minecraft.options.keyUse.isDown() == originalUse
                    && minecraft.isWindowActive() == originalFocus && player.isSprinting() == originalSprint;
            report.put("useRestored", minecraft.options.keyUse.isDown() == originalUse);
            report.put("focusRestored", minecraft.isWindowActive() == originalFocus);
            report.put("sprintRestored", player.isSprinting() == originalSprint);
            report.put("stateRestoredInSameCallback", restored);
            passed &= restored;
        }
        report.put("status", passed ? "PASS" : "FAIL");
        try {
            Path output = gameDirectory.resolve("guard-visual-results/guard-movement-runtime.json");
            Files.createDirectories(output.getParent());
            Files.writeString(output, new GsonBuilder().setPrettyPrinting().create().toJson(report), StandardCharsets.UTF_8);
            LogUtils.getLogger().info("ARCANUM_GUARD_MOVEMENT_RUNTIME {} report={} heldForward={} heldStrafe={} heldSprint={} releasedForward={} releasedStrafe={} restored={} physicalDisplacement=false operatingSystemInput=false",
                    passed ? "PASS" : "FAIL", output, report.get("heldForward"), report.get("heldStrafe"),
                    report.get("heldSprint"), report.get("releasedForward"), report.get("releasedStrafe"),
                    report.get("stateRestoredInSameCallback"));
        } catch (Exception failure) {
            LogUtils.getLogger().error("ARCANUM_GUARD_MOVEMENT_RUNTIME FAIL could not write gated QA report", failure);
        }
    }

    private static boolean near(float first, float second) { return Math.abs(first - second) < .000001F; }
    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
    private GuardVisualMovementProbe() {}
}
