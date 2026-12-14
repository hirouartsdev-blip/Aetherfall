package dev.arcanum.visualbridge.client;

import dev.arcanum.visualbridge.common.entity.BastionPlateEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Mineral finishing only. The entity and its synchronized phase own all geometry and lifetime. */
public final class BastionVisuals {
    private record Seen(int phase, float health, long tick) { }
    private static final Map<UUID, Seen> SEEN = new LinkedHashMap<>();
    private static ClientLevel observedLevel;
    private static final int PARTICLES_PER_TICK = 32;
    private static final int MAX_OBSERVATIONS = 256;

    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (observedLevel != mc.level) {
            SEEN.clear();
            observedLevel = mc.level;
        }
        if (mc.level == null || mc.player == null || !BridgeConfig.ENABLED.get()) {
            SEEN.clear();
            return;
        }
        long now = mc.level.getGameTime();
        SEEN.values().removeIf(seen -> now - seen.tick() > 20 || now < seen.tick());
        int budget = PARTICLES_PER_TICK;
        var plates = mc.level.getEntitiesOfClass(BastionPlateEntity.class,
                mc.player.getBoundingBox().inflate(64), plate -> !plate.isRemoved());
        for (BastionPlateEntity plate : plates) {
            if (!valid(plate)) continue;
            Seen previous = SEEN.get(plate.getUUID());
            // A paused integrated world can still run client ticks. Do not emit twice for its same tick.
            if (previous != null && previous.tick() == now) continue;
            if (SEEN.size() >= MAX_OBSERVATIONS && previous == null)
                SEEN.remove(SEEN.keySet().iterator().next());
            SEEN.put(plate.getUUID(), new Seen(plate.phase(), plate.healthFraction(), now));
            if (budget <= 0) continue;
            boolean changed = previous == null || previous.phase() != plate.phase();
            boolean damaged = previous != null && plate.healthFraction() < previous.health() - .005F;
            if (plate.phase() == BastionPlateEntity.GROWING
                    && (changed || (plate.tickCount + plate.getId()) % 4 == 0)) {
                budget -= dust(mc.level, plate, Math.min(budget, changed ? 3 : 2), false);
            } else if (plate.phase() == BastionPlateEntity.CRUMBLE
                    && (changed || (plate.tickCount + plate.getId()) % 3 == 0)) {
                budget -= dust(mc.level, plate, Math.min(budget, changed ? 4 : 2), true);
            } else if (plate.solid() && damaged) {
                budget -= dust(mc.level, plate, Math.min(budget, 2), true);
            }
        }
    }

    private static boolean valid(BastionPlateEntity plate) {
        return Double.isFinite(plate.position().lengthSqr())
                && Float.isFinite(plate.collisionWidth()) && plate.collisionWidth() > 0 && plate.collisionWidth() <= 8
                && Float.isFinite(plate.collisionHeight()) && plate.collisionHeight() >= 0 && plate.collisionHeight() <= 8
                && Float.isFinite(plate.healthFraction());
    }

    private static int dust(ClientLevel level, BastionPlateEntity plate, int count, boolean fragment) {
        for (int n = 0; n < count; n++) {
            double x = plate.getX() + (level.random.nextDouble() - .5) * plate.collisionWidth();
            double z = plate.getZ() + (level.random.nextDouble() - .5) * plate.collisionWidth();
            double y = plate.getY() + .08 + level.random.nextDouble()
                    * (fragment ? Math.min(plate.collisionHeight(), 1.2) : .12);
            Vec3 motion = new Vec3((level.random.nextDouble() - .5) * .055,
                    fragment ? .07 : .025, (level.random.nextDouble() - .5) * .055);
            ParticleOptions particle = fragment && n % 2 == 0
                    ? IronVisualResources.fallingBlock(Blocks.POLISHED_BASALT.defaultBlockState(), motion)
                    : IronVisualResources.fog(.54F, .51F, .46F, fragment ? .58F : .45F);
            // Particle amount may reduce finishing dust; the opaque entity and warning geometry remain visible.
            level.addParticle(particle, x, y, z, motion.x, motion.y, motion.z);
        }
        return count;
    }

    private BastionVisuals() { }
}
