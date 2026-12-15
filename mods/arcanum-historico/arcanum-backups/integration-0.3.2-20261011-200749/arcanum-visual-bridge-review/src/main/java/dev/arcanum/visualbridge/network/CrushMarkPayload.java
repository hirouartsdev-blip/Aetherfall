package dev.arcanum.visualbridge.network;

import dev.arcanum.visualbridge.ArcanumVisualBridge;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Server-authored timing and target for the cosmetic tell/fall/impact sequence. */
public record CrushMarkPayload(ResourceLocation dimension, int targetEntityId, Vec3 markCenter,
                               float radius, int phase, int ticksRemaining, int elementMask,
                               long sequenceId) implements CustomPacketPayload {
    public static final int MARK = 0, FALL = 1, CANCEL = 2, IMPACT = 3;
    public static final Type<CrushMarkPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(ArcanumVisualBridge.MOD_ID, "crush_mark"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CrushMarkPayload> CODEC = StreamCodec.of(
            (buf, value) -> {
                buf.writeResourceLocation(value.dimension());
                buf.writeVarInt(value.targetEntityId());
                buf.writeDouble(value.markCenter().x);
                buf.writeDouble(value.markCenter().y);
                buf.writeDouble(value.markCenter().z);
                buf.writeFloat(value.radius());
                buf.writeVarInt(value.phase());
                buf.writeVarInt(value.ticksRemaining());
                buf.writeVarInt(value.elementMask());
                buf.writeLong(value.sequenceId());
            }, buf -> new CrushMarkPayload(buf.readResourceLocation(), buf.readVarInt(),
                    new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()), buf.readFloat(),
                    buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readLong()));

    @Override public Type<CrushMarkPayload> type() { return TYPE; }
}
