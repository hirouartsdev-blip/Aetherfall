package dev.arcanum.irons.client.color;

import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.ManaFirePalette;
import dev.arcanum.irons.manacolor.ManaFireballImpactPayload;
import dev.arcanum.irons.manacolor.ManaFireballTrailColorContext;
import io.netty.buffer.Unpooled;
import io.redspace.ironsspellbooks.particle.BlastwaveParticleOptions;
import io.redspace.ironsspellbooks.particle.SparkParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import javax.imageio.ImageIO;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.UUID;

/** Headless checks for simultaneous casters, explicit impact context and bounded compact UVs. */
public final class ManaFireballCompleteAcceptance {
    public static void main(String[] args) throws Exception {
        int blue = 0x75B9FF, green = 0x80E8A0;
        int[] dimensions = new int[18]; Arrays.fill(dimensions, 16);
        ManaParticleAtlasLayout layout = new ManaParticleAtlasLayout(dimensions, dimensions);
        require(layout.width() == 324 && layout.height() == 1152, "compact atlas must not inherit global 2048 dimensions");
        require(layout.estimatedBytes() == 3_004_416L, "CPU/GPU/source accounting for all 64 colors");
        int blueSlot = layout.slot(blue), greenSlot = layout.slot(green);
        require(blueSlot != greenSlot && layout.slot(blue) == blueSlot, "simultaneous RGBs retain separate stable rows");
        for (int frame = 0; frame < 18; frame++) {
            float u0 = layout.u(frame, 0), u1 = layout.u(frame, 1);
            require(u0 < u1 && u0 > 0 && u1 < 1, "compact U bounds");
            require(Math.abs((u1 - u0) * layout.width() - 16) < .001f, "frame retains full UV width");
            float nativeU0 = (256 + frame * 16) / 2048f, nativeU1 = nativeU0 + 16 / 2048f;
            require(layout.remapU(frame, nativeU1, nativeU0, nativeU1) == u1
                    && layout.remapU(frame, nativeU0, nativeU0, nativeU1) == u0, "mirrored native U endpoints stay reversed");
            float nativeV0 = 512 / 2048f, nativeV1 = nativeV0 + 16 / 2048f;
            require(layout.remapV(frame, greenSlot, nativeV1, nativeV0, nativeV1) == layout.v(frame, greenSlot, 1),
                    "global V maps into the correct personal-color row");
            require(layout.v(frame, blueSlot, 1) < layout.v(frame, greenSlot, 0), "different RGBs cannot overlap");
        }
        for (int i = 0; layout.size() < layout.capacity(); i++) layout.slot(i);
        require(layout.slot(0x123456) == -1 && layout.slot(blue) == blueSlot, "overflow keeps existing rows and falls back");
        require(new ManaParticleAtlasLayout(dimensions, dimensions).slot(blue) == 0, "reload starts a fresh slot generation");
        int[] large = new int[18]; Arrays.fill(large, 128);
        require(new ManaParticleAtlasLayout(large, large).estimatedBytes() <= ManaParticleAtlasLayout.MAX_BYTES,
                "resource pack dimensions obey byte budget");
        try { new ManaParticleAtlasLayout(new int[]{Integer.MAX_VALUE}, new int[]{16}); throw new AssertionError("oversized accepted"); }
        catch (IllegalArgumentException expected) { }

        var root = Path.of(args[0]);
        long pixelsChecked = 0;
        for (String frame : new String[]{"fiery_smoke_0", "fiery_smoke_9", "dragon_fire_1", "dragon_fire_8",
                "../entity/fireball/fireball_core", "../entity/fireball/fire_0"}) {
            var fixture = root.resolve(frame + ".png").normalize();
            if (!java.nio.file.Files.isRegularFile(fixture)) throw new IllegalStateException("Missing native fixture: " + fixture);
            var image = ImageIO.read(fixture.toFile());
            int[] source = new int[image.getWidth() * image.getHeight()];
            for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
                int argb = image.getRGB(x, y);
                source[y * image.getWidth() + x] = argb & 0xff00ff00 | (argb >>> 16 & 255) | (argb & 255) << 16;
            }
            int[] a = ManaFirePalette.recolorNativePixels(source, blue), b = ManaFirePalette.recolorNativePixels(source, green);
            require(!Arrays.equals(a, b), "two colors must produce different pixels in " + frame);
            for (int i = 0; i < source.length; i++) {
                require(source[i] >>> 24 == a[i] >>> 24 && source[i] >>> 24 == b[i] >>> 24, "alpha is exact");
                require(max(source[i]) == max(a[i]) && max(source[i]) == max(b[i]), "value/contrast is exact");
                if (max(source[i]) - min(source[i]) <= 8) require(source[i] == a[i] && source[i] == b[i], "neutral pixels unchanged");
                pixelsChecked++;
            }
        }
        var dimension = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");
        var a = new ManaFireballImpactPayload(dimension, UUID.randomUUID(), new ManaCastColor(UUID.randomUUID(), blue), new Vec3(1, 2, 3), 4.5f);
        var b = new ManaFireballImpactPayload(dimension, UUID.randomUUID(), new ManaCastColor(UUID.randomUUID(), green), a.position(), a.radius());
        for (var payload : new ManaFireballImpactPayload[]{a, b}) {
            FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
            try { payload.write(buffer); require(payload.equals(ManaFireballImpactPayload.read(buffer)), "wire preserves caster/RGB/geometry atomically"); }
            finally { buffer.release(); }
        }
        require(!a.color().equals(b.color()), "overlapping explosions retain each caster snapshot");
        try { new ManaCastColor(UUID.randomUUID(), 0x1000000); throw new AssertionError("invalid RGB accepted"); }
        catch (IllegalArgumentException expected) { }
        try { new ManaFireballImpactPayload(dimension, UUID.randomUUID(), a.color(), a.position(), Float.NaN);
            throw new AssertionError("invalid radius accepted"); }
        catch (IllegalArgumentException expected) { }
        try (var first = ManaFireballTrailColorContext.push(blue)) {
            try (var second = ManaFireballTrailColorContext.push(green)) {
                require(ManaFireballTrailColorContext.currentRgbOrAbsent() == green, "nested effect uses own RGB");
            }
            require(ManaFireballTrailColorContext.currentRgbOrAbsent() == blue, "nested scope restores parent");
        }
        require(ManaFireballTrailColorContext.currentRgbOrAbsent() == -1, "scope never leaks to unrelated effects");
        var spark = new SparkParticleOptions(1, .6f, .3f);
        var coloredSpark = (SparkParticleOptions) ManaFireballParticleOptions.withColor(spark, blue);
        require(coloredSpark.color.z == 1 && spark.color.z == .3f, "copy native options without mutating shared singleton");
        var wave = new BlastwaveParticleOptions(1, .6f, .3f, 8);
        require(((BlastwaveParticleOptions) ManaFireballParticleOptions.withColor(wave, green)).getScale() == 8, "wave keeps native scale");
        for (int dark : new int[]{0, 0x141416}) {
            var darkSpark = (SparkParticleOptions) ManaFireballParticleOptions.withColor(spark, dark);
            require(darkSpark.color.x > 0 && darkSpark.color.y > 0 && darkSpark.color.z > 0,
                    "Black sparks multiplied by zero and disappeared");
            require(Math.max(darkSpark.color.x, Math.max(darkSpark.color.y, darkSpark.color.z)) < .4f,
                    "Black sparks became white");
            var darkWave = (BlastwaveParticleOptions) ManaFireballParticleOptions.withColor(wave, dark);
            require(darkWave.getScale() == 8 && darkWave.getColor().lengthSquared() > 0, "Black blastwave lost scale/visibility");
            require(spark.color.x == 1 && spark.color.z == .3f, "Dark particle tint mutated native options");
        }
        ParticleOptions debris = () -> null;
        require(ManaFireballParticleOptions.withColor(debris, blue) == debris, "unlisted materials including block debris pass through");
        require(ManaFireballParticleOptions.withColor(spark, -1) == spark, "absent color leaves native options");
        System.out.println("PASS: two RGBs, compact/mirrored UVs, 64 stable slots, 3004416 byte estimate, wire/context/options, " + pixelsChecked + " native pixels");
    }
    private static int max(int p) { return Math.max(p & 255, Math.max(p >>> 8 & 255, p >>> 16 & 255)); }
    private static int min(int p) { return Math.min(p & 255, Math.min(p >>> 8 & 255, p >>> 16 & 255)); }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
