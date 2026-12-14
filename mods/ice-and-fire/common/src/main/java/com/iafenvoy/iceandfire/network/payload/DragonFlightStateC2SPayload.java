package com.iafenvoy.iceandfire.network.payload;

import com.iafenvoy.iceandfire.IceAndFire;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/**
 * Hiro immersive flight: the rider's client reports attitude (roll/pitch), wing state (flap/tuck) and the
 * flying/hovering decision. Flags: bit 0 = flying, bit 1 = hovering.
 */
public record DragonFlightStateC2SPayload(int dragonId, float roll, float pitch, float flap, float tuck, byte flags) implements CustomPayload {
    public static final Id<DragonFlightStateC2SPayload> ID = new Id<>(Identifier.of(IceAndFire.MOD_ID, "dragon_flight_state"));
    public static final PacketCodec<ByteBuf, DragonFlightStateC2SPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.VAR_INT, DragonFlightStateC2SPayload::dragonId,
            PacketCodecs.FLOAT, DragonFlightStateC2SPayload::roll,
            PacketCodecs.FLOAT, DragonFlightStateC2SPayload::pitch,
            PacketCodecs.FLOAT, DragonFlightStateC2SPayload::flap,
            PacketCodecs.FLOAT, DragonFlightStateC2SPayload::tuck,
            PacketCodecs.BYTE, DragonFlightStateC2SPayload::flags,
            DragonFlightStateC2SPayload::new);

    public boolean flying() {
        return (this.flags & 1) != 0;
    }

    public boolean hovering() {
        return (this.flags & 2) != 0;
    }

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
