package dev.aetherfall.fairy.clientcheck;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonParser;
import com.iafenvoy.iceandfire.render.model.PixieModel;
import com.iafenvoy.uranus.client.model.AdvancedModelBox;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/** Isolated client loader/resource check. Never packaged in the released addon. */
@Mod(value = "aetherfall_fairy_clientcheck", dist = Dist.CLIENT)
public final class FairyClientCheck {
    private final long started = System.nanoTime();
    private boolean hidden, done;
    private int readyTicks;

    public FairyClientCheck() { NeoForge.EVENT_BUS.addListener(this::tick); }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        Minecraft client = Minecraft.getInstance();
        try {
            if (!hidden) {
                GLFW.glfwHideWindow(client.getWindow().getWindow());
                client.options.pauseOnLostFocus = false;
                hidden = true;
            }
            if (System.nanoTime() - started > 240_000_000_000L) throw new AssertionError("Client startup timed out");
            if (!(client.screen instanceof TitleScreen) || client.getOverlay() != null) return;
            if (++readyTicks < 10) return;
            done = true;
            Map<String, Object> result = run(client);
            Files.writeString(client.gameDirectory.toPath().resolve("clientcheck-result.json"),
                    new GsonBuilder().setPrettyPrinting().create().toJson(result), StandardCharsets.UTF_8);
            Files.writeString(client.gameDirectory.toPath().resolve("CLIENT-PASS.txt"),
                    "PASS: client loaded, native shared PixieModel has replacement geometry, five textures and UV registration available. No world, server, AI or gameplay checks.\n",
                    StandardCharsets.UTF_8);
            LogUtils.getLogger().info("[FAIRY_CLIENT_CHECK] PASS");
            client.stop();
        } catch (Throwable failure) {
            done = true;
            LogUtils.getLogger().error("[FAIRY_CLIENT_CHECK] FAIL", failure);
            try {
                StringWriter trace = new StringWriter();
                failure.printStackTrace(new PrintWriter(trace));
                Files.writeString(client.gameDirectory.toPath().resolve("CLIENT-FAIL.txt"), trace.toString(), StandardCharsets.UTF_8);
            } catch (Exception writingFailure) { failure.addSuppressed(writingFailure); }
            client.stop();
        }
    }

    private Map<String, Object> run(Minecraft client) throws Exception {
        PixieModel model = new PixieModel();
        check(model.Body.scaleX == .5F && model.Body.scaleY == .5F && model.Body.scaleZ == .5F,
                "Constructor Mixin did not install the remastered model");
        check(model.Body.scaleChildren, "Body must scale children");
        check(model.texWidth == 128 && model.texHeight == 64, "Unexpected logical atlas size");
        check(hairBoxes(model.Head) >= 3, "Sculpted 3D hair pieces missing");
        check(!model.Left_Wing.cubeList.isEmpty() && !model.Right_Wing.cubeList.isEmpty(),
                "Complete wing geometry missing");
        check(model.Left_Wing2.cubeList.isEmpty() && model.Right_Wing2.cubeList.isEmpty(),
                "Partial extra wings still duplicate the complete bilobed artwork");
        model.animateInHouse(null);
        model.animateInJar(true, null, 0);
        model.animateInJar(false, null, 0);
        check(model.Dress.rotateAngleX == model.Dress.defaultRotationX, "Native jar reset did not restore dress pose");
        check(Math.abs(model.Right_Wing.rotateAngleX) < 1e-6 && model.Right_Wing.rotateAngleY >= .1F,
                "Native pose tail did not apply the backward wing fold");
        check(Math.abs(model.Left_Wing.rotateAngleX) < 1e-6 && model.Left_Wing.rotateAngleY <= -.1F,
                "Native pose tail did not apply the mirrored backward wing fold");
        var animatedJar = new com.iafenvoy.iceandfire.item.block.entity.JarBlockEntity(
                net.minecraft.core.BlockPos.ZERO,
                net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath(
                        "iceandfire", "pixie_jar_0")).defaultBlockState());
        float lowestFold = Float.POSITIVE_INFINITY, highestFold = Float.NEGATIVE_INFINITY;
        for (int tick : new int[]{0, 4, 8, 12}) {
            animatedJar.ticksExisted = tick;
            model.animateInJar(false, animatedJar, 0);
            check(Math.abs(model.Right_Wing.rotateAngleX) < 1e-6 && Math.abs(model.Left_Wing.rotateAngleX) < 1e-6,
                    "Animated jar did not pass through the installed wing-pose tail");
            check(model.Right_Wing.rotateAngleY >= .1F - 1e-6 && model.Right_Wing.rotateAngleY <= .7F + 1e-6,
                    "Animated jar wing escaped the backward fold range");
            lowestFold = Math.min(lowestFold, model.Right_Wing.rotateAngleY);
            highestFold = Math.max(highestFold, model.Right_Wing.rotateAngleY);
        }
        check(highestFold - lowestFold > .1F, "Wing fold no longer preserves native flap timing");

        var uvResource = client.getResourceManager().getResource(ResourceLocation.fromNamespaceAndPath(
                "aetherfall_fairy_remaster", "models/pixie_face_uv.json")).orElseThrow();
        var uv = JsonParser.parseReader(uvResource.openAsReader()).getAsJsonObject();
        check(uv.getAsJsonObject("parts").has("backPanel") && uv.getAsJsonObject("parts").has("backBelt"),
                "Dedicated back garment registration missing");
        var size = uv.getAsJsonArray(uv.has("sourceSize") ? "sourceSize" : "textureSize");
        int width = size.get(0).getAsInt(), height = size.get(1).getAsInt();
        List<Map<String, Object>> textures = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            var id = ResourceLocation.fromNamespaceAndPath("iceandfire", "textures/entity/pixie/pixie_" + i + ".png");
            var resource = client.getResourceManager().getResource(id).orElseThrow();
            try (var stream = resource.open(); var image = NativeImage.read(stream)) {
                check(image.getWidth() == width && image.getHeight() == height, "Texture does not match UV registration: " + id);
                textures.add(Map.of("id", id.toString(), "width", width, "height", height, "sourcePack", resource.sourcePackId()));
            }
        }
        // Verify the patched typed feature class can be linked on the real client loader.
        Class.forName("com.iafenvoy.iceandfire.render.entity.feature.PixieItemFeatureRenderer");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "PASS");
        result.put("addonVersion", ModList.get().getModContainerById("aetherfall_fairy_remaster")
                .orElseThrow().getModInfo().getVersion().toString());
        result.put("checkedAtUtc", java.time.Instant.now().toString());
        result.put("scope", "Isolated client startup, actual Mixin constructor application, complete-wing and dedicated-back registration, native jar/house pose reset, five resource textures, held-layer linkage.");
        result.put("worldOpened", false);
        result.put("gameplayTest", false);
        result.put("nativeAnimatedJarFoldRange", List.of(lowestFold, highestFold));
        result.put("textures", textures);
        return result;
    }

    private static int hairBoxes(AdvancedModelBox head) {
        int boxes = 0;
        if (head.childModels == null) return 0;
        for (var child : head.childModels) {
            check(child instanceof AdvancedModelBox, "Unexpected hair part type");
            AdvancedModelBox hair = (AdvancedModelBox) child;
            check(hair.getParent() == head, "Hair is detached from the animated head");
            boxes += hair.cubeList.size() + hairBoxes(hair);
        }
        return boxes;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
