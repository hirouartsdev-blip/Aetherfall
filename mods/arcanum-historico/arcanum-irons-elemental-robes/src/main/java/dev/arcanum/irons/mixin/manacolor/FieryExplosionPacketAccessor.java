package dev.arcanum.irons.mixin.manacolor;

import io.redspace.ironsspellbooks.network.particles.FieryExplosionParticlesPacket;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Reads the exact native event geometry; does not alter Iron's packet or wire format. */
@Mixin(value = FieryExplosionParticlesPacket.class, remap = false)
public interface FieryExplosionPacketAccessor {
    @Accessor("pos1") Vec3 arcanum$position();
    @Accessor("radius") float arcanum$radius();
}
