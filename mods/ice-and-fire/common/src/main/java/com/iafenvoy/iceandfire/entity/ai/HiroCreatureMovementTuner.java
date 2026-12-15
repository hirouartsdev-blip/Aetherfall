package com.iafenvoy.iceandfire.entity.ai;

import net.minecraft.entity.Entity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Hiro/Nina creature movement polish.
 *
 * This helper is intentionally conservative: it does not replace the original navigators,
 * goals or mount controls. It only damps the worst vertical oscillation/infinite-climb
 * cases seen on wild flying creatures and smooths idle aquatic movement.
 */
public final class HiroCreatureMovementTuner {
    private HiroCreatureMovementTuner() {}

    public static void stabilizeAerial(Entity entity, boolean flying, boolean riderControlled, boolean hasTarget, double softMaxY, double hardMaxY, double maxClimb, double maxFall) {
        if (entity == null || entity.getWorld().isClient || !flying || riderControlled) return;
        Vec3d velocity = entity.getVelocity();
        double vy = velocity.y;
        double y = entity.getY();

        // Absolute safety: wild flyers should not keep climbing forever because their target
        // was repeatedly placed above them. Push them back down gently before it becomes silly.
        if (y > hardMaxY) {
            vy = Math.min(vy, -0.18D - Math.min(0.35D, (y - hardMaxY) * 0.012D));
        } else if (y > softMaxY && vy > 0.0D) {
            vy = vy * 0.35D;
            if (!hasTarget) vy -= 0.025D;
        }

        // Idle birds should glide/orbit; combat flyers may climb a little harder.
        double climb = hasTarget ? Math.max(maxClimb, 0.42D) : maxClimb;
        double fall = hasTarget ? Math.max(maxFall, 0.55D) : maxFall;
        vy = MathHelper.clamp(vy, -fall, climb);

        // Remove tiny up/down elevator jitter when the mob is basically hovering with no target.
        if (!hasTarget && Math.abs(vy) < 0.018D && y > softMaxY - 8.0D) {
            vy = -0.018D;
        }

        if (Math.abs(vy - velocity.y) > 1.0E-5D) {
            entity.setVelocity(velocity.x, vy, velocity.z);
        }
    }

    public static void stabilizeAquatic(Entity entity, boolean inWater, boolean hasTarget) {
        if (entity == null || entity.getWorld().isClient) return;
        Vec3d velocity = entity.getVelocity();
        double vy = velocity.y;

        if (inWater) {
            double limit = hasTarget ? 0.28D : 0.16D;
            vy = MathHelper.clamp(vy, -limit, limit);
            if (!hasTarget && Math.abs(vy) < 0.012D) vy = 0.0D;
        } else if (!entity.isOnGround() && vy > 0.05D) {
            // Aquatic mobs sometimes keep rising after breaching. Let them arc down again.
            vy = 0.05D;
        }

        if (Math.abs(vy - velocity.y) > 1.0E-5D) {
            entity.setVelocity(velocity.x, vy, velocity.z);
        }
    }
}
