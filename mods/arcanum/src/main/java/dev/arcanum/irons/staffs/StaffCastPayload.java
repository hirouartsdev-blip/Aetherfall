package dev.arcanum.irons.staffs;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Servidor → clientes: "esta criatura acabou de lançar uma magia" (acende os cajados que ela segura). */
public record StaffCastPayload(int entity) implements CustomPacketPayload {
    public static final Type<StaffCastPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("arcanum", "staff_cast"));
    public static final StreamCodec<ByteBuf, StaffCastPayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, StaffCastPayload::entity, StaffCastPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
