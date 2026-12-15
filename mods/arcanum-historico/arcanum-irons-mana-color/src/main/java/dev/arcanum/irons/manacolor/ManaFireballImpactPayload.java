package dev.arcanum.irons.manacolor;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.Objects;
import java.util.UUID;

/** Atomic server visual event: survives projectile removal and never infers a nearby caster. */
public record ManaFireballImpactPayload(ResourceLocation dimension, UUID projectile, ManaCastColor color,
                                        Vec3 position, float radius) implements CustomPacketPayload {
    public static final Type<ManaFireballImpactPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("arcanum", "mana_fireball_impact"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ManaFireballImpactPayload> STREAM_CODEC =
            StreamCodec.of((buffer, payload) -> payload.write(buffer), ManaFireballImpactPayload::read);

    public ManaFireballImpactPayload {
        Objects.requireNonNull(dimension); Objects.requireNonNull(projectile);
        Objects.requireNonNull(color); Objects.requireNonNull(position);
        if (!Double.isFinite(position.x) || !Double.isFinite(position.y) || !Double.isFinite(position.z)
                || !Float.isFinite(radius) || radius < 0) throw new IllegalArgumentException("Invalid impact geometry");
    }

    public void write(FriendlyByteBuf buffer) {
        buffer.writeResourceLocation(dimension);
        buffer.writeUUID(projectile);
        buffer.writeUUID(color.casterId());
        buffer.writeInt(color.rgb());
        buffer.writeVec3(position);
        buffer.writeFloat(radius);
    }
    public static ManaFireballImpactPayload read(FriendlyByteBuf buffer) {
        return new ManaFireballImpactPayload(buffer.readResourceLocation(), buffer.readUUID(),
                new ManaCastColor(buffer.readUUID(), buffer.readInt()), buffer.readVec3(), buffer.readFloat());
    }
    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
