package com.iafenvoy.iceandfire.neoforge;

import com.iafenvoy.iceandfire.IceAndFire;
import com.iafenvoy.iceandfire.render.HiroFlightHud;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * Hiro immersive flight: the rider's camera rolls with the dragon (barrel rolls, inverted flight).
 */
@EventBusSubscriber(modid = IceAndFire.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.GAME)
public final class HiroFlightCameraNeoForge {
    private HiroFlightCameraNeoForge() {
    }

    @SubscribeEvent
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        float roll = HiroFlightHud.cameraRoll((float) event.getPartialTick());
        if (HiroFlightHud.camAim) {
            // Third person: aim in the dragon's own frame, tilted down toward the rider. The roll follows the dragon
            // unless the player disabled camera roll (then roll is 0 and only yaw/pitch are used).
            HiroFlightHud.camAim = false;
            event.setYaw(HiroFlightHud.camYaw);
            event.setPitch(HiroFlightHud.camPitch);
            if (roll != 0) event.setRoll(event.getRoll() + HiroFlightHud.camRoll);
            return;
        }
        // Same sense as the orientation. (The earlier "-" only hid a mirrored model roll, fixed in
        // DragonBaseEntityRenderer.ROLL_SIGN after measuring drawn-vs-orientation up axes in flight test round 10.)
        if (roll != 0) event.setRoll(event.getRoll() + roll);
    }

    @SubscribeEvent
    public static void onFov(ViewportEvent.ComputeFov event) {
        if (!event.usedConfiguredFov()) return; // leave item zoom (spyglass, bow) alone
        float extra = HiroFlightHud.speedFov();
        if (extra > 0.01F) event.setFOV(event.getFOV() + extra);
    }
}
