package dev.aetherfall.golems.net;

import dev.aetherfall.golems.AetherGolems;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * Tremor de câmera: o servidor avisa os jogadores perto de uma pisada ou de um golpe pesado, e a câmera de cada um
 * treme conforme a distância (mais forte perto, nada a partir do raio).
 */
public final class CameraShake {
    private CameraShake() {}

    public record Payload(double x, double y, double z, float strength, float radius) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(AetherGolems.MODID, "shake"));
        public static final StreamCodec<ByteBuf, Payload> CODEC = StreamCodec.composite(
                ByteBufCodecs.DOUBLE, Payload::x, ByteBufCodecs.DOUBLE, Payload::y, ByteBufCodecs.DOUBLE, Payload::z,
                ByteBufCodecs.FLOAT, Payload::strength, ByteBufCodecs.FLOAT, Payload::radius, Payload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Força atual do tremor no cliente (o lado do cliente lê e decai). */
    public static volatile float pending;
    public static volatile double px, py, pz;
    public static volatile float pradius;

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(Payload.TYPE, Payload.CODEC, (p, ctx) -> {
            // guardado aqui; o cliente transforma em tremor conforme a distância da câmera
            synchronized (CameraShake.class) {
                if (p.strength() >= pending) {
                    px = p.x(); py = p.y(); pz = p.z();
                    pradius = p.radius();
                    pending = p.strength();
                }
            }
        });
    }

    public static void send(ServerLevel level, double x, double y, double z, float strength, float radius) {
        PacketDistributor.sendToPlayersNear(level, null, x, y, z, radius, new Payload(x, y, z, strength, radius));
    }
}
