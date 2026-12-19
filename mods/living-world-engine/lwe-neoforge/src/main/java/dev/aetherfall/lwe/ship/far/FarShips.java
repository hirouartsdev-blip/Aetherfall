package dev.aetherfall.lwe.ship.far;

import dev.aetherfall.lwe.LivingWorld;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Naves longe do jogador (as que estão "no papel") mandadas ao cliente: número, modelo, posição e rumo, a cada 2 s.
 * O cliente com Distant Horizons desenha cada uma como caixas grandes no passe do DH (ver FarShipsDh). Cliente sem
 * o mod não recebe nada (o canal é opcional).
 */
@EventBusSubscriber(modid = LivingWorld.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class FarShips {
    public record Far(int id, String template, float x, float y, float z, float yaw) {}

    public record Payload(List<Far> ships) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(LivingWorld.MOD_ID, "far_ships"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Payload> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeVarInt(p.ships.size());
            for (Far f : p.ships) {
                buf.writeVarInt(f.id); buf.writeUtf(f.template);
                buf.writeFloat(f.x); buf.writeFloat(f.y); buf.writeFloat(f.z); buf.writeFloat(f.yaw);
            }
        }, buf -> {
            int n = buf.readVarInt();
            List<Far> l = new ArrayList<>(n);
            for (int i = 0; i < n; i++) l.add(new Far(buf.readVarInt(), buf.readUtf(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat()));
            return new Payload(l);
        });

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Quem recebe no cliente (posto pelo código de cliente; no servidor dedicado não faz nada). */
    public static Consumer<Payload> clientSink = p -> {};

    private FarShips() {}

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        var r = event.registrar("1").optional();
        r.playToClient(Payload.TYPE, Payload.CODEC, (p, ctx) -> ctx.enqueueWork(() -> clientSink.accept(p)));
        r.playToClient(FarShapes.Shape.TYPE, FarShapes.Shape.CODEC, (s, ctx) -> ctx.enqueueWork(() -> FarShapes.clientSink.accept(s)));
    }

    /** Alcance em que a nave distante aparece (blocos, na horizontal). */
    public static final double RANGE = 4096;

    public static void send(ServerPlayer player, List<Far> ships) {
        if (player.connection.hasChannel(Payload.TYPE)) PacketDistributor.sendToPlayer(player, new Payload(ships));
    }
}
