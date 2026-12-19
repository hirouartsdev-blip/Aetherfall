package dev.arcanum.visualbridge.server;

import com.hollingsworth.arsnouveau.api.particle.ParticleEmitter;
import com.hollingsworth.arsnouveau.common.entity.EntityProjectileSpell;
import com.hollingsworth.arsnouveau.common.network.TickEmitterPacket;
import dev.arcanum.visualbridge.network.OriginalResolvePayload;
import dev.arcanum.visualbridge.visual.VisualProfile;
import dev.arcanum.visualbridge.visual.ElementalStyle;
import dev.arcanum.visualbridge.visual.SpellVisualKey;
import dev.arcanum.visualbridge.visual.VisualProfiles;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * Scopes a cosmetic packet envelope to exactly one projectile's resolve emitter invocation.
 * The original emitter tick, bookkeeping, packet recipients, and resolve sounds still run.
 */
public final class ResolveVisualRouting {
    private static final ThreadLocal<ResolveContext> CURRENT = new ThreadLocal<>();

    private ResolveVisualRouting() {
    }

    public static void withFire(EntityProjectileSpell projectile, ParticleEmitter emitter, Runnable originalTick) {
        if (!(projectile.level() instanceof ServerLevel level)
                || VisualProfiles.forProjectile(projectile)
                .filter(profile -> SpellVisualKey.supported(profile.visualKey())).isEmpty()) {
            originalTick.run();
            return;
        }
        ResolveContext previous = CURRENT.get();
        CURRENT.set(new ResolveContext(emitter, level, level.dimension().location()));
        try {
            originalTick.run();
        } finally {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
        }
    }

    public static CustomPacketPayload wrapIfFire(ParticleEmitter emitter, Level level, BlockPos position,
                                                CustomPacketPayload original) {
        ResolveContext context = CURRENT.get();
        if (context == null || context.emitter() != emitter || context.level() != level
                || !(original instanceof TickEmitterPacket packet)) {
            return original;
        }
        return new OriginalResolvePayload(context.dimension(), packet);
    }

    private record ResolveContext(ParticleEmitter emitter, Level level, ResourceLocation dimension) {
    }
}
