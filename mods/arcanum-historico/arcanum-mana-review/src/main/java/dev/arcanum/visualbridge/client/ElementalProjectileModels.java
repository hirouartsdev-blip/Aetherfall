package dev.arcanum.visualbridge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.arcanum.visualbridge.visual.ElementalStyle;
import dev.arcanum.visualbridge.visual.VisualProfile;
import io.redspace.ironsspellbooks.entity.spells.icicle.IcicleRenderer;
import io.redspace.ironsspellbooks.entity.spells.lightning_lance.LightningLanceRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Adapts an Iron model; other geometry is original and has no simulated entity. */
public final class ElementalProjectileModels {
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png");
    private static final ResourceLocation VOID_TEXTURE = ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "textures/entity/black_hole/black_hole.png");
    private static final ResourceLocation WIND_TEXTURE = ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "textures/entity/trident_riptide.png");
    private static final ResourceLocation LIGHTNING_TEXTURE = ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "textures/entity/lightning_lance/lightning_lance.png");
    private final ModelPart icicle;
    private static long renderCalls;
    public static long renderCalls() { return renderCalls; }
    public ElementalProjectileModels(EntityRendererProvider.Context context) {
        icicle = context.bakeLayer(IcicleRenderer.MODEL_LAYER_LOCATION).getChild("model");
    }
    public static ResourceLocation texture(ElementalStyle style) {
        if (style.has(ElementalStyle.ICE)) return IcicleRenderer.TEXTURE;
        if (style.has(ElementalStyle.LIGHTNING)) return LIGHTNING_TEXTURE;
        if (style.has(ElementalStyle.WIND)) return WIND_TEXTURE;
        return style.has(ElementalStyle.VOID) ? VOID_TEXTURE : WHITE;
    }
    public void render(ElementalStyle style, VisualProfile profile, Vec3 movement, float age,
                       PoseStack poses, MultiBufferSource buffers) {
        renderCalls++;
        poses.pushPose();
        float scale = BridgeConfig.SIZE_MULTIPLIER.get().floatValue() * Mth.clamp(profile.radius() / .55f, .65f, 1.65f);
        poses.scale(scale, scale, scale);
        // Motion is read from Ars. The pose rotation never writes to the projectile.
        float yaw = (float)(Mth.atan2(movement.x, movement.z) * Mth.RAD_TO_DEG);
        float pitch = (float)(-Mth.atan2(movement.y, movement.horizontalDistance()) * Mth.RAD_TO_DEG);
        poses.mulPose(Axis.YP.rotationDegrees(yaw));
        poses.mulPose(Axis.XP.rotationDegrees(pitch));
        VertexConsumer solid = buffers.getBuffer(RenderType.entityTranslucent(WHITE));
        if (style.has(ElementalStyle.ICE)) {
            poses.pushPose();
            poses.scale(2.8f, -2.8f, 2.8f);
            // Iron's stepped crystal has its point on -Z; Ars motion faces +Z here.
            poses.mulPose(Axis.YP.rotationDegrees(180));
            icicle.render(poses, buffers.getBuffer(RenderType.entityCutoutNoCull(IcicleRenderer.TEXTURE)),
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            poses.popPose();
            // Tiny trailing chips belong to the same Ars projectile; they are
            // geometry only and do not imply extra collision or damage.
            for (int chip = 0; chip < 3; chip++) {
                poses.pushPose();
                poses.mulPose(Axis.ZP.rotationDegrees(chip * 120 + age * 4));
                poses.translate(.17, 0, -.45 - chip * .09);
                diamond(poses, solid, .038f, .085f, 0xb9c9f5ff);
                poses.popPose();
            }
        }
        if (style.has(ElementalStyle.NATURE)) {
            poses.pushPose();
            poses.mulPose(Axis.ZP.rotationDegrees(age * 9));
            diamond(poses, solid, .16f, .72f, 0xff65983d);
            for (int n = 0; n < 3; n++) {
                poses.pushPose();
                poses.mulPose(Axis.ZP.rotationDegrees(120 * n));
                quad(poses, solid, new Vec3(.07, 0, -.16), new Vec3(.42, .10, -.38),
                        new Vec3(.52, 0, -.1), new Vec3(.15, -.07, .2), 0xd89bd654);
                poses.popPose();
            }
            poses.popPose();
        }
        if (style.has(ElementalStyle.HOLY)) {
            poses.pushPose();
            poses.mulPose(Axis.ZP.rotationDegrees(age * 4));
            float halo = .37f + Mth.sin(age * .24f) * .025f;
            ring(poses, solid, halo, .026f, 0xeaffd97b);
            // Restoration carries a rounded halo and orbiting lights rather
            // than the damaging spear silhouette formerly shared by Heal.
            poses.pushPose();
            poses.mulPose(Axis.YP.rotationDegrees(65));
            ring(poses, solid, .25f, .018f, 0xc9fff1bd);
            poses.popPose();
            for (int mote = 0; mote < 3; mote++) {
                poses.pushPose();
                poses.mulPose(Axis.ZP.rotationDegrees(mote * 120 - age * 7));
                poses.translate(.13, 0, 0);
                diamond(poses, solid, .045f, .045f, 0xffffedb0);
                poses.popPose();
            }
            for (int n = 0; n < 6; n++) {
                poses.pushPose();
                poses.mulPose(Axis.ZP.rotationDegrees(n * 60));
                quad(poses, solid, new Vec3(.46, -.025, 0), new Vec3(.65, -.005, 0),
                        new Vec3(.65, .005, 0), new Vec3(.46, .025, 0), 0xcaffd36a);
                poses.popPose();
            }
            poses.popPose();
        }
        if (style.has(ElementalStyle.VOID)) {
            poses.pushPose();
            poses.mulPose(Axis.ZP.rotationDegrees(-age * 5));
            ring(poses, solid, .37f, .034f, 0xd9a053ee);
            poses.mulPose(Axis.YP.rotationDegrees(63));
            ring(poses, solid, .46f, .018f, 0xc96131a8);
            poses.popPose();
            poses.pushPose();
            // Undo motion orientation before applying the actual camera orientation.
            poses.mulPose(Axis.XP.rotationDegrees(-pitch));
            poses.mulPose(Axis.YP.rotationDegrees(-yaw));
            poses.mulPose(Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation());
            var hole = buffers.getBuffer(RenderType.entityTranslucent(VOID_TEXTURE));
            quad(poses, hole, new Vec3(-.3, -.3, 0), new Vec3(.3, -.3, 0),
                    new Vec3(.3, .3, 0), new Vec3(-.3, .3, 0), 0xffdfb5ff);
            poses.popPose();
        }
        if (style.has(ElementalStyle.TIME)) {
            poses.pushPose();
            poses.mulPose(Axis.ZP.rotationDegrees(age * -7));
            ring(poses, solid, .4f, .025f, 0xe8d4b5fa);
            diamond(poses, solid, .085f, .65f, 0xffeee2ff);
            if (net.neoforged.fml.ModList.get().isLoaded("chronomancy")) {
                var needle = buffers.getBuffer(RenderType.entityTranslucent(ResourceLocation.fromNamespaceAndPath(
                        "chronomancy", "textures/entity/temporal_needle_tip.png")));
                quad(poses, needle, new Vec3(-.11, -.11, .66), new Vec3(.11, -.11, .66),
                        new Vec3(.11, .11, .66), new Vec3(-.11, .11, .66), 0xffe5caff);
            }
            poses.popPose();
        }
        if (style.has(ElementalStyle.WIND)) {
            poses.pushPose();
            var air = buffers.getBuffer(RenderType.entityTranslucent(WIND_TEXTURE));
            // A travelling pressure spiral with open gaps. This is not a
            // hurricane field and adds no pull radius or elemental infusion.
            for (int ribbon = 0; ribbon < 3; ribbon++) {
                windRibbon(poses, air, age * .22f + ribbon * (float)Math.PI * 2 / 3,
                        0xc2d7ffff);
            }
            poses.popPose();
        }
        if (style.has(ElementalStyle.WATER)) {
            poses.pushPose();
            poses.mulPose(Axis.ZP.rotationDegrees(age * -6));
            ring(poses, solid, .35f, .04f, 0xb044d9ef);
            poses.mulPose(Axis.YP.rotationDegrees(68));
            ring(poses, solid, .29f, .025f, 0x9944b9e5);
            diamond(poses, solid, .09f, .32f, 0xd866dff5);
            poses.popPose();
        }
        if (style.has(ElementalStyle.LIGHTNING)) {
            poses.pushPose();
            // Iron's seven-frame electric lance is rendered directly, without
            // spawning its projectile or importing lightning damage rules.
            poses.scale(.38f, .38f, .75f);
            LightningLanceRenderer.renderModel(poses, buffers, (int)age);
            poses.popPose();
        }
        if (style.has(ElementalStyle.EARTH)) {
            poses.pushPose();
            poses.mulPose(Axis.ZP.rotationDegrees(age * 4));
            diamond(poses, solid, .14f, .43f, 0xd9a78b62);
            poses.mulPose(Axis.ZP.rotationDegrees(120));
            diamond(poses, solid, .105f, .33f, 0xc58b795c);
            poses.mulPose(Axis.ZP.rotationDegrees(120));
            diamond(poses, solid, .09f, .29f, 0xd6c1aa83);
            poses.popPose();
        }
        if (style.has(ElementalStyle.GRAVITY)) {
            poses.pushPose();
            poses.mulPose(Axis.ZP.rotationDegrees(age * 8));
            ring(poses, solid, .38f, .025f, 0xd045176e);
            poses.mulPose(Axis.YP.rotationDegrees(58));
            ring(poses, solid, .29f, .02f, 0xb8643db0);
            diamond(poses, solid, .075f, .36f, 0xe231164c);
            poses.popPose();
        }
        if (style.has(ElementalStyle.SUMMONING)) {
            poses.pushPose();
            poses.mulPose(Axis.ZP.rotationDegrees(age * -5));
            ring(poses, solid, .39f, .017f, 0xcda5f3ff);
            ring(poses, solid, .25f, .012f, 0x99b8eaff);
            for (int n = 0; n < 6; n++) {
                poses.pushPose();
                poses.mulPose(Axis.ZP.rotationDegrees(n * 60));
                poses.translate(.32, 0, 0);
                diamond(poses, solid, .035f, .09f, 0xffd9f4ff);
                poses.popPose();
            }
            poses.popPose();
        }
        if (style.has(ElementalStyle.NECROMANCY)) {
            poses.pushPose();
            poses.mulPose(Axis.ZP.rotationDegrees(age * 7));
            ring(poses, solid, .34f, .03f, 0xd2448864);
            diamond(poses, solid, .10f, .34f, 0xe849bd78);
            poses.mulPose(Axis.YP.rotationDegrees(90));
            ring(poses, solid, .4f, .014f, 0x8895c58d);
            poses.popPose();
        }
        if (style.has(ElementalStyle.ARCANE)) {
            poses.pushPose();
            poses.mulPose(Axis.ZP.rotationDegrees(age * -11));
            ring(poses, solid, .37f, .021f, 0xd67d60e9);
            poses.mulPose(Axis.YP.rotationDegrees(60));
            ring(poses, solid, .29f, .018f, 0xbca68aff);
            diamond(poses, solid, .105f, .47f, 0xeabdb0ff);
            poses.popPose();
        }
        if (style.has(ElementalStyle.BLOOD)) {
            poses.pushPose();
            poses.mulPose(Axis.ZP.rotationDegrees(age * 12));
            ring(poses, solid, .34f, .038f, 0xeac72a35);
            ring(poses, solid, .21f, .018f, 0xc0f07179);
            diamond(poses, solid, .085f, .3f, 0xffe43543);
            poses.popPose();
        }
        if (style.has(ElementalStyle.POISON)) {
            poses.pushPose();
            poses.mulPose(Axis.ZP.rotationDegrees(age * -9));
            ring(poses, solid, .36f, .033f, 0xd74bb94b);
            diamond(poses, solid, .1f, .35f, 0xe87de35e);
            for (int n = 0; n < 3; n++) {
                poses.pushPose();
                poses.mulPose(Axis.ZP.rotationDegrees(n * 120));
                poses.translate(.28, 0, .08);
                ring(poses, solid, .055f, .012f, 0xb1c6ff66);
                poses.popPose();
            }
            poses.popPose();
        }
        poses.popPose();
    }
    private static void windRibbon(PoseStack poses, VertexConsumer buffer, float phase, int color) {
        for (int section = 0; section < 20; section++) {
            double t = section / 20.0, next = (section + 1) / 20.0;
            double a = phase + t * Math.PI * 2.3, b = phase + next * Math.PI * 2.3;
            double r = .38 - t * .19, s = .38 - next * .19;
            double z = -.55 + t * .92, w = -.55 + next * .92;
            double half = .036;
            quad(poses, buffer,
                    new Vec3(Math.cos(a) * (r - half), Math.sin(a) * (r - half), z),
                    new Vec3(Math.cos(a) * (r + half), Math.sin(a) * (r + half), z),
                    new Vec3(Math.cos(b) * (s + half), Math.sin(b) * (s + half), w),
                    new Vec3(Math.cos(b) * (s - half), Math.sin(b) * (s - half), w), color);
        }
    }
    private static void bolt(PoseStack poses, VertexConsumer buffer, float width, int color) {
        Vec3 a = new Vec3(-.14, -.31, 0), b = new Vec3(.01, -.1, .015),
                c = new Vec3(-.11, .04, .03), d = new Vec3(.13, .32, .05);
        stroke(poses, buffer, a, b, width, color);
        stroke(poses, buffer, b, c, width, color);
        stroke(poses, buffer, c, d, width, color);
    }
    private static void stroke(PoseStack poses, VertexConsumer buffer, Vec3 from, Vec3 to, float width, int color) {
        Vec3 delta = to.subtract(from);
        Vec3 side = new Vec3(-delta.y, delta.x, 0).normalize().scale(width);
        quad(poses, buffer, from.add(side), from.subtract(side), to.subtract(side), to.add(side), color);
    }
    private static void diamond(PoseStack poses, VertexConsumer buffer, float radius, float length, int color) {
        for (int side = 0; side < 4; side++) {
            double a = side * Math.PI / 2, b = (side + 1) * Math.PI / 2;
            Vec3 p = new Vec3(Math.cos(a) * radius, Math.sin(a) * radius, -.1);
            Vec3 q = new Vec3(Math.cos(b) * radius, Math.sin(b) * radius, -.1);
            quad(poses, buffer, p, q, new Vec3(0, 0, length), new Vec3(0, 0, length), color);
            quad(poses, buffer, q, p, new Vec3(0, 0, -length * .65), new Vec3(0, 0, -length * .65), color);
        }
    }
    private static void ring(PoseStack poses, VertexConsumer buffer, float radius, float width, int color) {
        for (int n = 0; n < 24; n++) {
            double a = n * Math.PI / 12, b = (n + 1) * Math.PI / 12;
            quad(poses, buffer, radial(a, radius - width), radial(b, radius - width),
                    radial(b, radius + width), radial(a, radius + width), color);
        }
    }
    private static Vec3 radial(double a, double r) { return new Vec3(Math.cos(a) * r, Math.sin(a) * r, 0); }
    private static void quad(PoseStack poses, VertexConsumer buffer, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color) {
        vertex(poses, buffer, a, 0, 1, color); vertex(poses, buffer, b, 1, 1, color);
        vertex(poses, buffer, c, 1, 0, color); vertex(poses, buffer, d, 0, 0, color);
    }
    private static void vertex(PoseStack poses, VertexConsumer buffer, Vec3 p, float u, float v, int color) {
        buffer.addVertex(poses.last().pose(), (float)p.x, (float)p.y, (float)p.z).setColor(color)
                .setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(poses.last(), 0, 0, 1);
    }
}
