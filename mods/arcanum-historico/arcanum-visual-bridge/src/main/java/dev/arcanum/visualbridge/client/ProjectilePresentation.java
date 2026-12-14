package dev.arcanum.visualbridge.client;

import com.hollingsworth.arsnouveau.common.entity.EntityProjectileSpell;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Shoulder presentation smoothly meets the original Ars ray. Never moves the entity or its hitbox. */
public final class ProjectilePresentation {
    public static Vec3 offset(EntityProjectileSpell projectile, float age) {
        if (!BridgeConfig.SHOULDER_ORIGIN.get() || !(projectile.getOwner() instanceof Player owner)) return Vec3.ZERO;
        Vec3 velocity = projectile.getDeltaMovement();
        Vec3 right;
        if (velocity.horizontalDistanceSqr() < 1.0e-8) {
            float yaw = owner.getYRot() * Mth.DEG_TO_RAD;
            right = new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw));
        } else {
            right = new Vec3(-velocity.z, 0, velocity.x).normalize();
        }
        float hand = owner.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        double convergence = Math.pow(1 - Mth.clamp(age / 12.0f, 0, 1), 2);
        return right.scale(0.22 * hand).add(0, -0.48, 0).scale(convergence);
    }
    private ProjectilePresentation() {}
}
