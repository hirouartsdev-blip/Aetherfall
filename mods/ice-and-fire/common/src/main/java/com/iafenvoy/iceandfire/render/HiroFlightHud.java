package com.iafenvoy.iceandfire.render;

import com.iafenvoy.iceandfire.config.IafClientConfig;
import com.iafenvoy.iceandfire.entity.DragonBaseEntity;
import com.iafenvoy.iceandfire.entity.util.dragon.HiroDragonFlight;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import com.iafenvoy.iceandfire.mixin.CameraAccessor;

/**
 * Hiro immersive flight HUD: stamina bar and airspeed above the hotbar while steering a flying dragon.
 */
@Environment(EnvType.CLIENT)
public final class HiroFlightHud {
    /** Smoothed 0..1 speed effect for the local rider (FOV stretch, pull-back, wind shake). */
    public static float speedFx;
    /** Third-person flight camera aim (yaw, pitch, roll) for this frame; camAim false = use the plain view. */
    public static float camYaw, camPitch, camRoll;
    public static boolean camAim;

    private HiroFlightHud() {
    }

    /** Extra FOV in degrees for the speed stretch (0 when not flying a dragon). */
    public static float speedFov() {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientPlayerEntity player = client.player;
        if (player == null || !HiroDragonFlight.isEnabled()) return 0;
        if (!(player.getVehicle() instanceof DragonBaseEntity dragon) || dragon.getControllingPassenger() != player || !dragon.isFlying()) {
            speedFx *= 0.9F;
            return 0;
        }
        float k = speedFx * speedFx * (3 - 2 * speedFx);   // smoothstep: gentle start, strong near top speed
        return (float) (IafClientConfig.INSTANCE.dragonSpeedFov.getValue() * k);
    }

    /**
     * Before the camera is positioned each frame: point the rider (and the dragon) along the dragon's interpolated
     * orientation, so first and third person cameras follow rolls, dives and loops smoothly.
     */
    public static void preRender(float tickDelta) {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientPlayerEntity player = client.player;
        if (player == null || !HiroDragonFlight.isEnabled()) return;
        if (!(player.getVehicle() instanceof DragonBaseEntity dragon) || dragon.getControllingPassenger() != player || !dragon.isFlying()
                || !dragon.hiroFlight.orientValid) {
            if (player.getVehicle() instanceof DragonBaseEntity d) d.hiroFlight.renderValid = false;
            return;
        }
        float[] e = dragon.hiroFlight.renderEuler(tickDelta, player.getYaw());
        // Speed effect amount 0..1 (smoothed per frame) from airspeed relative to the server's top speed.
        double max = Math.max(0.5D, com.iafenvoy.iceandfire.config.IafCommonConfig.INSTANCE.dragon.immersiveFlightMaxSpeed.getValue());
        float target = (float) MathHelper.clamp((dragon.getVelocity().length() - max * 0.35D) / (max * 0.65D), 0.0D, 1.0D);
        speedFx += (target - speedFx) * 0.06F;
        float pitch = MathHelper.clamp(e[1], -90, 90);
        player.setYaw(e[0]);
        player.prevYaw = e[0];
        player.setPitch(pitch);
        player.prevPitch = pitch;
        player.setHeadYaw(e[0]);
        player.prevHeadYaw = e[0];
        player.setBodyYaw(e[0]);
        player.prevBodyYaw = e[0];
        dragon.setYaw(e[0]);
        dragon.prevYaw = e[0];
        dragon.setBodyYaw(e[0]);
        dragon.prevBodyYaw = e[0];
        dragon.setHeadYaw(e[0]);
        dragon.prevHeadYaw = e[0];
    }

    /**
     * Flight camera, applied right after vanilla Camera#update. Locked to the dragon's own axes:
     * first person = the rider's eyes along the dragon's up axis; third person (both modes) = behind the rider's back
     * and a little above, i.e. eye - forward * distance + up * height, aimed along the dragon's nose.
     * The roll is added by HiroFlightCameraNeoForge with the same render orientation.
     *
     * @return true when the flight camera was applied (the old dragon camera distance must then be skipped)
     */
    public static boolean applyFlightCamera(net.minecraft.client.render.Camera camera, float tickDelta) {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientPlayerEntity player = client.player;
        if (player == null || client.world == null || !HiroDragonFlight.isEnabled()) return false;
        if (!(player.getVehicle() instanceof DragonBaseEntity dragon) || dragon.getControllingPassenger() != player || !dragon.isFlying()) return false;
        HiroDragonFlight flight = dragon.hiroFlight;
        if (!flight.renderValid) return false;
        org.joml.Quaternionf q = HiroDragonFlight.fromEuler(flight.renderYaw, flight.renderPitch, flight.renderRoll);
        net.minecraft.util.math.Vec3d forward = HiroDragonFlight.forward(q);
        net.minecraft.util.math.Vec3d up = HiroDragonFlight.up(q);
        // The rider stands on the saddle along the dragon's up axis, so the eyes are along that axis too.
        // Anchor on the rider that is actually drawn on the dragon's neck (captured last frame by the rider feature);
        // fall back to the logical passenger position only before the first capture.
        net.minecraft.util.math.Vec3d eye;
        if (flight.riderEyeOffset != null && dragon.age - flight.riderEyeFrame <= 3)
            eye = dragon.getLerpedPos(tickDelta).add(flight.riderEyeOffset);
        else
            eye = player.getLerpedPos(tickDelta).add(up.multiply(player.getStandingEyeHeight()));
        // Light wind shake near top speed, in the dragon's own plane (never moves the camera off the rider's back).
        if (IafClientConfig.INSTANCE.dragonSpeedShake.getValue() && speedFx > 0.75F) {
            double t = (System.nanoTime() / 1.0E9D);
            double amp = 0.035D * (speedFx - 0.75F) / 0.25F;
            org.joml.Vector3f r = q.transform(new org.joml.Vector3f(-1, 0, 0));
            eye = eye.add(r.x * Math.sin(t * 37.0D) * amp, r.y * Math.sin(t * 37.0D) * amp, r.z * Math.sin(t * 37.0D) * amp)
                    .add(up.multiply(Math.sin(t * 29.0D + 1.3D) * amp));
        }
        net.minecraft.util.math.Vec3d pos = eye;
        if (!client.options.getPerspective().isFirstPerson()) {
            // Scale with the dragon so big dragons stay in view and young ones are not tiny (12.5 = stage-4 render size).
            double size = MathHelper.clamp(dragon.getRenderSize() / 12.5D, 0.45D, 2.6D);
            double distance = IafClientConfig.INSTANCE.dragonCameraDistance.getValue() * size
                    + IafClientConfig.INSTANCE.dragonSpeedPullBack.getValue() * size * speedFx * speedFx;
            double height = IafClientConfig.INSTANCE.dragonCameraHeight.getValue() * size;
            net.minecraft.util.math.Vec3d wanted = eye.subtract(forward.multiply(distance)).add(up.multiply(height));
            // Keep the camera out of blocks: stop a little before the first block between the eyes and the wanted spot.
            var hit = client.world.raycast(new net.minecraft.world.RaycastContext(eye, wanted,
                    net.minecraft.world.RaycastContext.ShapeType.VISUAL, net.minecraft.world.RaycastContext.FluidHandling.NONE, player));
            if (hit.getType() != net.minecraft.util.hit.HitResult.Type.MISS) {
                net.minecraft.util.math.Vec3d dir = wanted.subtract(eye);
                double len = dir.length();
                double free = Math.max(0.0D, hit.getPos().distanceTo(eye) - 0.3D);
                wanted = len > 1.0E-4D ? eye.add(dir.multiply(free / len)) : eye;
            }
            pos = wanted;
            // Aim slightly down at a point ahead of the rider so the dragon's back stays in the frame: a pitch-down tilt
            // in the dragon's own frame (keeps the roll locked). Applied by HiroFlightCameraNeoForge.
            double ahead = 6.0D * size;
            float tilt = (float) Math.toDegrees(Math.atan2(height, distance + ahead));
            float[] aim = HiroDragonFlight.toEuler(new org.joml.Quaternionf(q).rotateX((float) Math.toRadians(tilt)), flight.renderYaw);
            camYaw = aim[0];
            camPitch = MathHelper.clamp(aim[1], -90, 90);
            camRoll = aim[2];
            camAim = true;
        } else {
            camAim = false;
        }
        // Only the position: the direction already comes from preRender (player yaw/pitch = dragon orientation), and
        // NeoForge applies the roll inside Camera#update; calling setRotation(yaw, pitch) here would reset that roll to 0
        // (flight test round 7: the dragon looked tilted on screen in banks).
        ((CameraAccessor) camera).iaf$setPos(pos);
        return true;
    }

    /**
     * Camera roll for the local rider, in degrees (0 when not steering a dragon or disabled).
     */
    public static float cameraRoll(float partialTicks) {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientPlayerEntity player = client.player;
        if (player == null || !HiroDragonFlight.isEnabled() || !IafClientConfig.INSTANCE.dragonCameraRoll.getValue()) return 0;
        if (!(player.getVehicle() instanceof DragonBaseEntity dragon) || dragon.getControllingPassenger() != player) return 0;
        if (dragon.isFlying() && dragon.hiroFlight.renderValid) return dragon.hiroFlight.renderRoll;
        return dragon.getHiroRenderRoll(partialTicks);
    }

    public static void render(DrawContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientPlayerEntity player = client.player;
        if (player == null || client.options.hudHidden || !HiroDragonFlight.isEnabled() || !IafClientConfig.INSTANCE.dragonStaminaHud.getValue())
            return;
        if (!(player.getVehicle() instanceof DragonBaseEntity dragon) || dragon.getControllingPassenger() != player) return;
        if (!dragon.isFlying() && !dragon.isHovering() && dragon.hiroFlight.stamina >= 0.999F) return;

        HiroDragonFlight flight = dragon.hiroFlight;
        int width = 92, height = 5;
        int x = context.getScaledWindowWidth() / 2 - width / 2;
        int y = context.getScaledWindowHeight() - 62;
        float stamina = MathHelper.clamp(flight.stamina, 0, 1);
        int fill = Math.round((width - 2) * stamina);
        int color = stamina > 0.5F ? 0xFF58C8F0 : stamina > 0.2F ? 0xFFF0C050 : 0xFFE05040;
        context.fill(x, y, x + width, y + height, 0xAA000000);
        context.fill(x + 1, y + 1, x + 1 + fill, y + height - 1, color);

        double blocksPerTick = dragon.getVelocity().length();
        int kmh = (int) Math.round(blocksPerTick * 20 * 3.6);
        String label = kmh + " km/h";
        if (flight.stalled) label += "  ▼";
        if (Math.abs(flight.roll) > 120) label += "  ⟲";
        context.drawCenteredTextWithShadow(client.textRenderer, Text.literal(label), x + width / 2, y - 10, flight.stalled ? 0xFFE05040 : 0xFFFFFFFF);
    }
}
