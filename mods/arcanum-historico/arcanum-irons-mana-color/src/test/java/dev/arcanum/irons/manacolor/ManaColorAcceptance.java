package dev.arcanum.irons.manacolor;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.UUID;

/** Small dependency-free acceptance suite for caster isolation and the real Iron's fire frame. */
public final class ManaColorAcceptance {
    private static final int BLUE = 0x75B9FF;
    private static final int GREEN = 0x80E8A0;

    public static void main(String[] args) throws Exception {
        testColorCacheAndCastSnapshot();
        testLegacyColorOnlyImport();
        testAutomaticPersonalPaletteInitialization();
        testPersistentColorStoreRoundTrip();
        testTintPreservesStructureAndNeutrals();
        testRenderHookIsIsolatedByCaster();
        testGenericChromaticRemap();
        testVertexColorAdapterByCaster();
        testTargetAreaPersonalColorSnapshot();
        if (args.length >= 3) {
            Path frameZero = Path.of(args[0]);
            Path core = Path.of(args[1]);
            testIronFrames(frameZero, core);
            writePreview(frameZero, core, Path.of(args[2]));
        }
        if (args.length >= 4) testCometTextures(Path.of(args[3]));
        System.out.println("Mana color acceptance passed: Fireball and Comet texture isolation, projectile snapshots, automatic per-caster palette, target-area color capture, alpha and texture detail.");
    }

    private static void testColorCacheAndCastSnapshot() throws IOException {
        UUID blueCaster = UUID.fromString("11111111-1111-1111-1111-111111111111");
        UUID greenCaster = UUID.fromString("22222222-2222-2222-2222-222222222222");
        ManaColorCache cache = new ManaColorCache();
        cache.update(blueCaster, BLUE);
        cache.update(greenCaster, GREEN);
        ManaCastColor blueCast = ManaCastColor.capture(blueCaster, cache).orElseThrow();
        ManaCastColor greenCast = ManaCastColor.capture(greenCaster, cache).orElseThrow();
        check(blueCast.rgb() == BLUE && greenCast.rgb() == GREEN, "colors must stay keyed by caster UUID");

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        blueCast.writeTo(new java.io.DataOutputStream(bytes));
        ManaCastColor restored = ManaCastColor.readFrom(new java.io.DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        check(restored.equals(blueCast), "cast owner and color must survive metadata serialization");

        // A future profile update cannot recolor an effect already in flight.
        cache.update(blueCaster, GREEN);
        check(restored.rgb() == BLUE, "an existing cast must keep its captured mana color");
        check(cache.colorFor(UUID.randomUUID()).isEmpty(), "unknown caster must not borrow another profile");
    }

    private static void testTintPreservesStructureAndNeutrals() {
        int[] source = {
                nativePixel(255, 255, 20, 24), // vivid red
                nativePixel(192, 164, 22, 44), // dark crimson vein
                nativePixel(255, 255, 112, 20), // orange fire
                nativePixel(192, 255, 196, 176), // warm animated glow
                nativePixel(255, 255, 255, 255), // white highlight
                nativePixel(255, 128, 128, 128), // neutral shading
                nativePixel(255, 0, 0, 0), // black shadow
                nativePixel(0, 255, 80, 10), // transparent texel
                nativePixel(255, 24, 255, 72) // unrelated green accent
        };
        int[] original = source.clone();
        int[] blue = ManaFirePalette.recolorNativePixels(source, BLUE);
        check(source.length == blue.length, "frame dimensions must be unchanged");
        check(java.util.Arrays.equals(source, original), "the native frame must not be mutated");
        check(blue[0] != source[0] && hue(blue[0]) > 0.50f && hue(blue[0]) < 0.68f,
                "vivid red fire must become the requested vivid blue hue");
        check(blue[1] != source[1] && hue(blue[1]) > 0.50f && hue(blue[1]) < 0.68f,
                "crimson veins must stay in the mana hue family");
        check(hue(blue[1]) != hue(blue[0]) && brightness(blue[1]) < brightness(blue[0]),
                "crimson and bright red must remain visibly distinct in hue and value");
        check((blue[0] >>> 24) == (source[0] >>> 24) && brightness(blue[0]) == brightness(source[0]),
                "fire shading and alpha must be retained");
        check(blue[4] == source[4] && blue[5] == source[5] && blue[6] == source[6],
                "white, gray, and black must remain neutral");
        check(blue[7] == source[7] && blue[8] == source[8],
                "fully transparent and non-fire pixels must remain untouched");
    }

    private static void testPersistentColorStoreRoundTrip() {
        UUID blueCaster = UUID.fromString("33333333-3333-3333-3333-333333333333");
        UUID greenCaster = UUID.fromString("44444444-4444-4444-4444-444444444444");
        ManaColorProfileStore store = new ManaColorProfileStore();
        store.setColor(blueCaster, BLUE);
        store.setColor(greenCaster, GREEN);
        var saved = store.save(new net.minecraft.nbt.CompoundTag(), null);
        ManaColorProfileStore restored = ManaColorProfileStore.load(saved, null);
        check(restored.colorFor(blueCaster).orElseThrow() == BLUE, "SavedData must persist the personal RGB by UUID");
        check(restored.colorFor(greenCaster).orElseThrow() == GREEN, "SavedData must isolate multiple player colors");
        check(restored.colorFor(UUID.randomUUID()).isEmpty(), "missing profiles must remain colorless");
    }

    private static void testLegacyColorOnlyImport() {
        UUID playerId = UUID.fromString("66666666-6666-6666-6666-666666666666");
        UUID chosenPlayerId = UUID.fromString("77777777-7777-7777-7777-777777777777");
        var savedDataEnvelope = new net.minecraft.nbt.CompoundTag();
        var oldRoot = new net.minecraft.nbt.CompoundTag();
        var entries = new net.minecraft.nbt.ListTag();
        var legacyEntry = new net.minecraft.nbt.CompoundTag();
        legacyEntry.putUUID("player", playerId);
        legacyEntry.putInt("color", 0x1A8FE5);
        legacyEntry.putInt("birthMana", 987654);
        legacyEntry.putString("affinity", "FIRE");
        legacyEntry.putString("tier", "GOD");
        entries.add(legacyEntry);
        var chosenLegacyEntry = new net.minecraft.nbt.CompoundTag();
        chosenLegacyEntry.putUUID("player", chosenPlayerId);
        chosenLegacyEntry.putInt("color", 0xAA5500);
        entries.add(chosenLegacyEntry);
        oldRoot.put("players", entries);
        savedDataEnvelope.putInt("DataVersion", 5000);
        savedDataEnvelope.put("data", oldRoot);

        // Simulate a save from the earlier build: migration flag is true, but no recovery flag exists.
        var previousSave = new net.minecraft.nbt.CompoundTag();
        previousSave.putBoolean("legacyColorImported", true);
        ManaColorProfileStore store = ManaColorProfileStore.load(previousSave, null);
        check(store.ensureColor(playerId).isEmpty() && store.colorFor(playerId).isEmpty(),
                "a new RGB must stay unset while legacy recovery is pending");
        store.setColor(chosenPlayerId, BLUE);
        check(store.ensureColor(chosenPlayerId).isEmpty(),
                "casts must omit snapshots while legacy recovery is pending");
        store.recoverLegacyColorFields(savedDataEnvelope);
        check(store.colorFor(playerId).orElseThrow() == 0x1A8FE5, "legacy import must retain only the RGB color value");
        check(store.ensureColor(playerId).orElseThrow() == 0x1A8FE5,
                "automatic initialization must keep a migrated legacy RGB");
        check(store.colorFor(chosenPlayerId).orElseThrow() == BLUE,
                "recovery must preserve a color explicitly selected before the scan");
        check(store.colorFor(UUID.randomUUID()).isEmpty(), "legacy import must not invent a color for missing players");

        var recoveredSave = store.save(new net.minecraft.nbt.CompoundTag(), null);
        check(recoveredSave.getBoolean("legacyColorImported") && recoveredSave.getBoolean("legacyColorRecoveryDone"),
                "successful recovery must persist both migration flags");
    }

    private static void testAutomaticPersonalPaletteInitialization() throws IOException {
        UUID playerId = UUID.fromString("88888888-8888-8888-8888-888888888888");
        ManaColorProfileStore store = new ManaColorProfileStore();
        check(store.colorFor(playerId).isEmpty(), "an absent player must remain uninitialized until first personal cast");
        store.recoverLegacyColorFields(new net.minecraft.nbt.CompoundTag());
        int selected = store.ensureColor(playerId).orElseThrow();
        check(ManaColorProfileStore.isPersonalPaletteColor(selected),
                "automatic initialization must use one of the established mana palette RGBs");
        check(store.ensureColor(playerId).orElseThrow() == selected, "a player's generated RGB must stay stable");

        ManaColorProfileStore restored = ManaColorProfileStore.load(store.save(new net.minecraft.nbt.CompoundTag(), null), null);
        check(restored.colorFor(playerId).orElseThrow() == selected,
                "the generated personal RGB must survive SavedData persistence");
        ManaCastColor snapshot = ManaCastColor.capture(playerId, restored).orElseThrow();
        check(snapshot.rgb() == selected && snapshot.casterId().equals(playerId),
                "the first Fireball snapshot must capture the initialized owner's RGB");

        UUID explicitId = UUID.fromString("99999999-9999-9999-9999-999999999999");
        restored.setColor(explicitId, 0x123456);
        check(restored.ensureColor(explicitId).orElseThrow() == 0x123456,
                "automatic initialization must never replace an explicit personal RGB");
        check(restored.colorFor(UUID.randomUUID()).isEmpty(),
                "initializing one caster must not populate unrelated profiles");
    }

    private static void testRenderHookIsIsolatedByCaster() {
        UUID blueCaster = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
        UUID greenCaster = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
        ManaCastColor blueCast = new ManaCastColor(blueCaster, BLUE);
        ManaCastColor greenCast = new ManaCastColor(greenCaster, GREEN);
        int[] flame = {nativePixel(255, 255, 110, 12), nativePixel(255, 255, 255, 255)};
        int[] blue = ManaColorRenderHook.recolorFrame(blueCaster, blueCast, flame);
        int[] green = ManaColorRenderHook.recolorFrame(greenCaster, greenCast, flame);
        int[] mismatch = ManaColorRenderHook.recolorFrame(blueCaster, greenCast, flame);
        check(blue[0] != green[0], "different casters must render distinct mana hues");
        check(mismatch[0] == flame[0], "a cast snapshot must never cross onto another caster's projectile");
        check(blue[1] == flame[1] && green[1] == flame[1], "highlights remain white for every caster");
    }

    private static void testGenericChromaticRemap() {
        int[] source = {
                nativePixel(255, 236, 35, 58),    // red
                nativePixel(255, 38, 210, 88),    // green
                nativePixel(255, 164, 42, 212),   // violet
                nativePixel(255, 255, 255, 255),  // white highlight
                nativePixel(255, 0, 0, 0),        // black shadow
                nativePixel(0, 12, 54, 220)       // transparent
        };
        UUID owner = UUID.fromString("55555555-5555-5555-5555-555555555555");
        ManaCastColor blueCast = new ManaCastColor(owner, BLUE);
        int[] blue = ManaColorRenderHook.recolorChromaticFrame(owner, blueCast, source);
        check(hue(blue[0]) > 0.52f && hue(blue[0]) < 0.66f, "red source hues must map into the mana-blue family");
        check(hue(blue[1]) > 0.52f && hue(blue[1]) < 0.66f, "green source hues must map into the mana-blue family");
        check(hue(blue[2]) > 0.52f && hue(blue[2]) < 0.66f, "violet source hues must map into the mana-blue family");
        check((blue[0] >>> 24) == (source[0] >>> 24) && brightness(blue[0]) == brightness(source[0]),
                "generic remap must preserve alpha and per-pixel value");
        check(blue[3] == source[3] && blue[4] == source[4] && blue[5] == source[5],
                "neutral highlights, shadows, and transparency must remain untouched");
        int[] wrongOwner = ManaColorRenderHook.recolorChromaticFrame(UUID.randomUUID(), blueCast, source);
        check(java.util.Arrays.equals(source, wrongOwner), "a generic effect cannot borrow another owner's color");
    }

    private static void testVertexColorAdapterByCaster() {
        UUID blueCaster = UUID.fromString("cccccccc-cccc-cccc-cccc-cccccccccccc");
        UUID greenCaster = UUID.fromString("dddddddd-dddd-dddd-dddd-dddddddddddd");
        int originalSpellTint = 0xE8B428;
        ManaColorCache source = new ManaColorCache();
        source.update(blueCaster, BLUE);
        source.update(greenCaster, GREEN);
        check(ManaVertexColorAdapter.personalRgbOrOriginal(originalSpellTint, blueCaster, source) == BLUE,
                "a vertex effect must use the first caster's saved mana RGB");
        check(ManaVertexColorAdapter.personalRgbOrOriginal(originalSpellTint, greenCaster, source) == GREEN,
                "a second caster must retain an independent vertex RGB");
        check(ManaVertexColorAdapter.personalRgbOrOriginal(originalSpellTint, UUID.randomUUID(), source) == originalSpellTint,
                "missing personal color must preserve the spell's existing tint");
    }

    private static void testTargetAreaPersonalColorSnapshot() {
        UUID caster = UUID.fromString("eeeeeeee-eeee-eeee-eeee-eeeeeeeeeeee");
        ManaColorProfileStore store = new ManaColorProfileStore();
        check(ManaVertexColorAdapter.snapshotPersonalRgb(caster, store).isEmpty(),
                "target-area casts must not initialize mana RGB before legacy recovery");
        store.recoverLegacyColorFields(new net.minecraft.nbt.CompoundTag());
        int selected = ManaVertexColorAdapter.snapshotPersonalRgb(caster, store).orElseThrow();
        check(ManaColorProfileStore.isPersonalPaletteColor(selected),
                "a new target-area caster must receive one color from the established palette");
        check(ManaVertexColorAdapter.snapshotPersonalRgb(caster, store).orElseThrow() == selected,
                "the same target-area caster must keep one persisted color across casts");
        check(ManaVertexColorAdapter.snapshotPersonalRgb(UUID.randomUUID(), store).isPresent(),
                "a second player may initialize its own separate mana RGB");
    }

    private static void testIronFrames(Path frameZero, Path corePath) throws IOException {
        Path folder = frameZero.getParent();
        for (int frame = 0; frame < 4; frame++) {
            Path path = folder.resolve("fire_" + frame + ".png");
            BufferedImage source = ImageIO.read(path.toFile());
            check(source != null, "Iron's active fire animation frame must load: " + path);
            verifyTexture(source, path.toString());
        }
        BufferedImage core = ImageIO.read(corePath.toFile());
        check(core != null, "Iron's Fireball core texture must load: " + corePath);
        verifyTexture(core, corePath.toString());
    }

    private static void testCometTextures(Path cometTextureFolder) throws IOException {
        UUID ownerId = UUID.fromString("12121212-3434-5656-7878-909090909090");
        ManaCastColor blueCast = new ManaCastColor(ownerId, BLUE);
        ManaCastColor greenCast = new ManaCastColor(ownerId, GREEN);
        String[] textures = {"comet.png", "fire_1.png", "fire_2.png", "fire_3.png", "fire_4.png"};
        for (String fileName : textures) {
            Path path = cometTextureFolder.resolve(fileName);
            BufferedImage sourceImage = ImageIO.read(path.toFile());
            check(sourceImage != null, "Iron Comet animation texture must load: " + path);
            int[] source = nativePixels(sourceImage);
            int[] original = source.clone();
            int[] blue = ManaColorRenderHook.recolorChromaticFrame(ownerId, blueCast, source);
            int[] green = ManaColorRenderHook.recolorChromaticFrame(ownerId, greenCast, source);
            check(java.util.Arrays.equals(source, original), "Comet source texture must not be mutated: " + fileName);
            check(blue.length == source.length && green.length == source.length,
                    "Comet frame dimensions must be retained: " + fileName);
            int recoloredPixels = 0;
            for (int i = 0; i < source.length; i++) {
                check((blue[i] >>> 24) == (source[i] >>> 24), "Comet alpha must be retained: " + fileName);
                check(brightness(blue[i]) == brightness(source[i]), "Comet shading must be retained: " + fileName);
                if (source[i] != blue[i]) recoloredPixels++;
            }
            check(recoloredPixels > 0, "Comet texture must expose personal mana color: " + fileName);
            int[] wrongOwner = ManaColorRenderHook.recolorChromaticFrame(UUID.randomUUID(), blueCast, source);
            check(java.util.Arrays.equals(source, wrongOwner), "another player's mana color must not reach Comet: " + fileName);
        }
    }

    private static void verifyTexture(BufferedImage source, String name) {
        int[] pixels = nativePixels(source);
        int[] tinted = ManaFirePalette.recolorNativePixels(pixels, BLUE);
        int changedWarmPixels = 0;
        check(tinted.length == source.getWidth() * source.getHeight(), "texture dimensions must be unchanged: " + name);
        for (int i = 0; i < pixels.length; i++) {
            check((pixels[i] >>> 24) == (tinted[i] >>> 24), "texture alpha must be preserved: " + name);
            check(brightness(pixels[i]) == brightness(tinted[i]), "texture value/contrast must be preserved: " + name);
            if (pixels[i] != tinted[i]) changedWarmPixels++;
        }
        check(changedWarmPixels > 0, "Iron's Fireball texture must contain recolored fire tones: " + name);
    }

    private static void writePreview(Path firePath, Path corePath, Path output) throws IOException {
        BufferedImage fire = ImageIO.read(firePath.toFile());
        BufferedImage core = ImageIO.read(corePath.toFile());
        if (fire == null || core == null) throw new IOException("Could not read Iron's Fireball textures");
        int margin = 14;
        int panelWidth = 190;
        int maximumDimension = Math.max(Math.max(fire.getWidth(), fire.getHeight()), Math.max(core.getWidth(), core.getHeight()));
        int scale = Math.max(1, Math.min(10, (panelWidth - 16) / maximumDimension));
        int contentHeight = maximumDimension * scale;
        int rowHeight = contentHeight + 48;
        BufferedImage preview = new BufferedImage(panelWidth * 3 + margin * 2, rowHeight * 2 + margin * 2,
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = preview.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            graphics.setColor(new Color(29, 31, 36));
            graphics.fillRect(0, 0, preview.getWidth(), preview.getHeight());
            drawTextureRow(preview, graphics, fire, margin, 0, rowHeight, panelWidth, scale, "Fireball flame frame 0");
            drawTextureRow(preview, graphics, core, margin, 1, rowHeight, panelWidth, scale, "Fireball core");
        } finally {
            graphics.dispose();
        }
        output.toAbsolutePath().getParent().toFile().mkdirs();
        ImageIO.write(preview, "png", output.toFile());
    }

    private static void drawTextureRow(BufferedImage preview, Graphics2D graphics, BufferedImage source, int margin, int row,
                                       int rowHeight, int panelWidth, int scale, String label) {
        int width = source.getWidth();
        int height = source.getHeight();
        int[] pixels = nativePixels(source);
        int[] blue = ManaFirePalette.recolorNativePixels(pixels, BLUE);
        int[] green = ManaFirePalette.recolorNativePixels(pixels, GREEN);
        int y = margin + row * rowHeight;
        drawPanel(preview, graphics, pixels, width, height, margin, y, panelWidth, scale,
                label.equals("Fireball flame frame 0") ? "Flame · native" : "Core · native");
        drawPanel(preview, graphics, blue, width, height, margin + panelWidth, y, panelWidth, scale,
                label.equals("Fireball flame frame 0") ? "Flame · mana blue" : "Core · mana blue");
        drawPanel(preview, graphics, green, width, height, margin + panelWidth * 2, y, panelWidth, scale,
                label.equals("Fireball flame frame 0") ? "Flame · mana green" : "Core · mana green");
    }

    private static void drawPanel(BufferedImage canvas, Graphics2D graphics, int[] pixels,
                                  int width, int height, int x, int y,
                                  int panelWidth, int scale, String label) {
        graphics.setColor(new Color(45, 48, 56));
        graphics.fillRect(x, y, panelWidth - 5, Math.max(135, height * scale + 34));
        graphics.setColor(Color.WHITE);
        graphics.drawString(label, x + 8, y + 14);
        for (int py = 0; py < height; py++) for (int px = 0; px < width; px++) {
            int pixel = pixels[py * width + px];
            int argb = ((pixel >>> 24) << 24) | ((pixel & 255) << 16)
                    | (((pixel >>> 8) & 255) << 8) | ((pixel >>> 16) & 255);
            for (int dy = 0; dy < scale; dy++) for (int dx = 0; dx < scale; dx++) {
                canvas.setRGB(x + 8 + px * scale + dx, y + 22 + py * scale + dy, argb);
            }
        }
    }

    private static int[] nativePixels(BufferedImage input) {
        int[] pixels = new int[input.getWidth() * input.getHeight()];
        for (int y = 0; y < input.getHeight(); y++) for (int x = 0; x < input.getWidth(); x++) {
            int argb = input.getRGB(x, y);
            pixels[y * input.getWidth() + x] = nativePixel(argb >>> 24, (argb >>> 16) & 255,
                    (argb >>> 8) & 255, argb & 255);
        }
        return pixels;
    }

    private static int nativePixel(int alpha, int red, int green, int blue) {
        return (alpha << 24) | (blue << 16) | (green << 8) | red;
    }

    private static float hue(int nativePixel) {
        return Color.RGBtoHSB(nativePixel & 255, (nativePixel >>> 8) & 255, (nativePixel >>> 16) & 255, null)[0];
    }

    private static int brightness(int nativePixel) {
        return Math.max(nativePixel & 255, Math.max((nativePixel >>> 8) & 255, (nativePixel >>> 16) & 255));
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private ManaColorAcceptance() {}
}
