package dev.arcanum.irons.mixin.manacolor;

import dev.arcanum.irons.manacolor.ManaCastColorCarrier;
import dev.arcanum.irons.manacolor.ManaFireballImpactPayload;
import io.redspace.ironsspellbooks.entity.spells.fireball.MagicFireball;
import io.redspace.ironsspellbooks.network.particles.FieryExplosionParticlesPacket;
import io.redspace.ironsspellbooks.registries.EntityRegistry;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Replace exactly the native visual event, leaving damage, blocks, sound and one send call intact. */
@Mixin(value = MagicFireball.class, remap = false)
public abstract class MagicFireballManaImpactMixin {
    @ModifyArg(method = "onHit(Lnet/minecraft/world/phys/HitResult;)V", index = 1, remap = false,
            at = @At(value = "INVOKE", target = "Lnet/neoforged/neoforge/network/PacketDistributor;sendToPlayersTrackingEntity(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;[Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;)V"))
    private CustomPacketPayload arcanum$carryImpactColor(CustomPacketPayload original) {
        MagicFireball fireball = (MagicFireball) (Object) this;
        if (fireball.level().isClientSide || fireball.getType() != EntityRegistry.MAGIC_FIREBALL.get()
                || !(original instanceof FieryExplosionParticlesPacket)
                || !(this instanceof ManaCastColorCarrier carrier)) return original;
        var color = carrier.arcanum$getManaCastColor().orElse(null);
        var owner = fireball.getOwner();
        if (color == null || owner != null && !owner.getUUID().equals(color.casterId())) return original;
        var geometry = (FieryExplosionPacketAccessor) original;
        var position = geometry.arcanum$position();
        if (!Float.isFinite(geometry.arcanum$radius()) || geometry.arcanum$radius() < 0
                || !Double.isFinite(position.x) || !Double.isFinite(position.y) || !Double.isFinite(position.z)) return original;
        return new ManaFireballImpactPayload(fireball.level().dimension().location(), fireball.getUUID(), color,
                position, geometry.arcanum$radius());
    }
}
