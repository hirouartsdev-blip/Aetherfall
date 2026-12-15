package dev.arcanum.visualbridge.physics;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Resolves real deck contact; a nearby plot or a remembered tracking ID is insufficient. */
public final class SableSupport {
    private SableSupport() {}

    public record Contact(ServerSubLevel body, Vec3 worldPoint) {}

    public static Contact standingOn(ServerPlayer player) {
        if (!player.onGround() || player.isPassenger() || player.getAbilities().flying
                || player.isFallFlying() || !player.isAlive()) return null;
        if (!(Sable.HELPER.getTrackingSubLevel(player) instanceof ServerSubLevel body)
                || body.isRemoved()) return null;
        double radius = Math.max(0.05, player.getBbWidth() * 0.4);
        // Five short vertical probes include the edges of the player's supporting footprint.
        double[][] probes = {{0, 0}, {-radius, -radius}, {-radius, radius},
                {radius, -radius}, {radius, radius}};
        for (double[] probe : probes) {
            Vec3 foot = player.position().add(probe[0], 0, probe[1]);
            BlockHitResult hit = clipBody(body, foot.add(0, 0.06, 0), foot.add(0, -0.18, 0));
            if (hit != null) return new Contact(body,
                    body.logicalPose().transformPosition(hit.getLocation()));
        }
        return null;
    }

    /** A vanilla block DDA in plot space, deliberately bypassing Sable's global clip projection. */
    static BlockHitResult clipBody(ServerSubLevel body, Vec3 worldFrom, Vec3 worldTo) {
        Vec3 from = body.logicalPose().transformPositionInverse(worldFrom);
        Vec3 to = body.logicalPose().transformPositionInverse(worldTo);
        return BlockGetter.traverseBlocks(from, to, body, (target, pos) -> {
            if (Sable.HELPER.getContaining(target.getLevel(), pos) != target) return null;
            return target.getLevel().getBlockState(pos).getCollisionShape(target.getLevel(), pos)
                    .clip(from, to, pos);
        }, target -> null);
    }
}
