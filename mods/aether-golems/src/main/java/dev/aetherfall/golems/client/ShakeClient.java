package dev.aetherfall.golems.client;

import dev.aetherfall.golems.AetherGolems;
import dev.aetherfall.golems.net.CameraShake;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ViewportEvent;

/** Faz a câmera tremer com as pisadas e os golpes do golem. */
@EventBusSubscriber(modid = AetherGolems.MODID, value = Dist.CLIENT)
public final class ShakeClient {
    private ShakeClient() {}

    private static float trauma;
    private static long last = System.nanoTime();

    @SubscribeEvent
    public static void onCamera(ViewportEvent.ComputeCameraAngles event) {
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (now - last) / 1e9f);
        last = now;
        float in;
        double x, y, z;
        float r;
        synchronized (CameraShake.class) {
            in = CameraShake.pending;
            x = CameraShake.px; y = CameraShake.py; z = CameraShake.pz;
            r = CameraShake.pradius;
            CameraShake.pending = 0;
        }
        if (in > 0 && r > 0) {
            Vec3 cam = event.getCamera().getPosition();
            double d = cam.distanceTo(new Vec3(x, y, z));
            float k = (float) Math.max(0, 1 - d / r);
            trauma = Math.min(1.5f, Math.max(trauma, in * k * k + trauma * 0.3f));
        }
        if (trauma <= 0.001f) { trauma = 0; return; }
        trauma = Math.max(0, trauma - dt * 1.6f);
        float amp = trauma * trauma * 4.0f; // graus
        double t = now / 1e9;
        event.setPitch(event.getPitch() + (float) (amp * Math.sin(t * 47.0)));
        event.setYaw(event.getYaw() + (float) (amp * 0.6 * Math.sin(t * 39.0 + 1.3)));
        event.setRoll(event.getRoll() + (float) (amp * 0.8 * Math.sin(t * 31.0 + 2.1)));
        if (Minecraft.getInstance().isPaused()) trauma = 0;
    }
}
