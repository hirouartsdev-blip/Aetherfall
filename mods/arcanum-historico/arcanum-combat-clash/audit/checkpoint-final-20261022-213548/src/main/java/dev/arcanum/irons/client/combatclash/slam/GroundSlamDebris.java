package dev.arcanum.irons.client.combatclash.slam;

import com.mojang.math.Axis;
import dev.arcanum.irons.combatclash.slam.GroundSlamImpactPayload;
import dev.arcanum.irons.combatclash.slam.GroundSlamImpactKind;
import dev.arcanum.irons.combatclash.slam.GroundSlamModel;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Short-lived block-model fragments. No FallingBlockEntity, setBlock, world writes or item drops. */
final class GroundSlamDebris {
    private static final List<Fragment> FRAGMENTS = new ArrayList<>();
    private static final int LIFETIME = 24, MAX_FRAGMENTS = 144;
    static void clear() { FRAGMENTS.clear(); }
    static void tick() { FRAGMENTS.removeIf(f -> ++f.age > LIFETIME); }

    static void receive(GroundSlamImpactPayload p) {
        Minecraft m = Minecraft.getInstance();
        if (m.level == null || m.player == null || !m.level.dimension().location().equals(p.dimension())
                || !Double.isFinite(p.x()) || !Double.isFinite(p.y()) || !Double.isFinite(p.z())
                || !Float.isFinite(p.radius()) || p.radius() <= 0 || p.radius() > 6
                || p.impactKind() == null || !Float.isFinite(p.attackYaw())
                || m.player.distanceToSqr(p.x(), p.y(), p.z()) > 96 * 96) return;
        if (!p.impactKind().createsDebris()) {
            // Short blades cut through the space in front. Never sample or lift a terrain block for this style.
            double yaw = Math.toRadians(p.attackYaw());
            double x = p.x() - Math.sin(yaw) * Math.min(1, p.radius() * .5);
            double z = p.z() + Math.cos(yaw) * Math.min(1, p.radius() * .5);
            m.level.addParticle(ParticleTypes.SWEEP_ATTACK, x, p.y() + .85, z, 0, 0, 0);
            return;
        }
        Random random = new Random(p.seed());
        int count = switch (m.options.particles().get()) { case MINIMAL -> 6; case DECREASED -> 12; default -> 22; };
        boolean fist = p.impactKind() == GroundSlamImpactKind.GROUND_PUNCH;
        if (fist) count = Math.max(4, count / 2);
        for (int i = 0; i < count; i++) {
            double angle = 2 * Math.PI * (i + random.nextDouble() * .4) / count;
            double distance = .7 + random.nextDouble() * (p.radius() - .5);
            double x = p.x() + Math.cos(angle) * distance, z = p.z() + Math.sin(angle) * distance;
            BlockPos pos = BlockPos.containing(x, p.y() - .06, z);
            if (!m.level.hasChunkAt(pos)) continue;
            BlockState state = m.level.getBlockState(pos);
            if (state.isAir()) { pos = pos.below(); state = m.level.getBlockState(pos); }
            if (state.getRenderShape() != RenderShape.MODEL || state.hasBlockEntity() || !state.getFluidState().isEmpty()
                    || state.getCollisionShape(m.level, pos).isEmpty()) continue;
            double surface = pos.getY() + state.getCollisionShape(m.level, pos).max(net.minecraft.core.Direction.Axis.Y);
            if (Math.abs(surface - p.y()) > 1.1) continue;
            float size = fist ? .25f + random.nextFloat() * .20f : .35f + random.nextFloat() * .35f;
            FRAGMENTS.add(new Fragment(state, new Vec3(x, surface - .14, z), size,
                    (fist ? .15 : .20) + random.nextDouble() * .12, (float) Math.toDegrees(angle), random.nextFloat() * 55 - 27.5f,
                    LevelRenderer.getLightColor(m.level, pos.above())));
            m.level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, state), x, surface + .12, z,
                    Math.cos(angle) * .12, .12 + random.nextDouble() * .10, Math.sin(angle) * .12);
            if (m.options.particles().get() != ParticleStatus.MINIMAL)
                m.level.addParticle(ParticleTypes.CLOUD, x, surface + .08, z, Math.cos(angle) * .13, .015, Math.sin(angle) * .13);
        }
        while (FRAGMENTS.size() > MAX_FRAGMENTS) FRAGMENTS.removeFirst();
        m.level.addParticle(ParticleTypes.SWEEP_ATTACK, p.x(), p.y() + .2, p.z(), 0, 0, 0);
    }

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || FRAGMENTS.isEmpty()) return;
        Minecraft m = Minecraft.getInstance();
        if (m.level == null) return;
        Vec3 camera = event.getCamera().getPosition();
        var pose = event.getPoseStack();
        var buffers = m.renderBuffers().bufferSource();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (Fragment f : FRAGMENTS) {
            if (f.origin.distanceToSqr(camera) > 64 * 64) continue;
            double age = f.age + partial;
            double height = GroundSlamModel.debrisHeight(age, f.velocity);
            float scale = f.size * (float) Math.clamp((LIFETIME - age) / 7., 0, 1);
            if (scale < .01f) continue;
            pose.pushPose();
            pose.translate(f.origin.x - camera.x, f.origin.y + height - camera.y, f.origin.z - camera.z);
            pose.mulPose(Axis.YP.rotationDegrees(f.yaw));
            pose.mulPose(Axis.ZP.rotationDegrees((float) Math.min(1, age / 5) * f.tilt));
            pose.scale(scale, scale * .6f, scale);
            pose.translate(-.5, 0, -.5);
            m.getBlockRenderer().renderSingleBlock(f.state, pose, buffers, f.light, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
    }
    private static final class Fragment {
        final BlockState state;
        final Vec3 origin;
        final float size, yaw, tilt;
        final double velocity;
        final int light;
        int age;
        Fragment(BlockState state, Vec3 origin, float size, double velocity, float yaw, float tilt, int light) {
            this.state = state; this.origin = origin; this.size = size; this.velocity = velocity;
            this.yaw = yaw; this.tilt = tilt; this.light = light;
        }
    }
    private GroundSlamDebris() {}
}
