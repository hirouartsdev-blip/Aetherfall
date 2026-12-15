package com.iafenvoy.iceandfire.mixin;

import net.minecraft.client.render.Camera;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Hiro immersive flight: lets the flight camera place and aim the vanilla camera after {@link Camera#update}.
 */
@Mixin(Camera.class)
public interface CameraAccessor {
    @Invoker("setPos")
    void iaf$setPos(Vec3d pos);

    @Invoker("setRotation")
    void iaf$setRotation(float yaw, float pitch);
}
