package dev.arcanum.visualbridge.network;

import dev.arcanum.visualbridge.ArcanumVisualBridge;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Cosmetic data only, with no client-to-server channel or mechanical state. */
public record ImpactVisualPayload(ResourceLocation dimension, Vec3 position, float intensity,
                                  float radius, int durationTicks, int projectileCount, String visualKey) implements CustomPacketPayload {
    public ImpactVisualPayload(ResourceLocation dimension, Vec3 position, float intensity,
                               float radius, int durationTicks, int projectileCount) {
        this(dimension, position, intensity, radius, durationTicks, projectileCount,
                dev.arcanum.visualbridge.visual.VisualProfile.FIRE_PROJECTILE);
    }
    public static final Type<ImpactVisualPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ArcanumVisualBridge.MOD_ID, "fire_impact"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ImpactVisualPayload> CODEC = StreamCodec.of(
            (buf, value) -> {
                buf.writeResourceLocation(value.dimension());
                buf.writeDouble(value.position().x); buf.writeDouble(value.position().y); buf.writeDouble(value.position().z);
                buf.writeFloat(value.intensity()); buf.writeFloat(value.radius());
                buf.writeVarInt(value.durationTicks()); buf.writeVarInt(value.projectileCount());
                buf.writeUtf(value.visualKey(), 96);
            }, buf -> new ImpactVisualPayload(buf.readResourceLocation(),
                    new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()),
                    buf.readFloat(), buf.readFloat(), buf.readVarInt(), buf.readVarInt(), buf.readUtf(96)));
    @Override public Type<ImpactVisualPayload> type() { return TYPE; }
}
