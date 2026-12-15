package dev.aetherfall.golems.net;

import dev.aetherfall.golems.AetherGolems;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * O disparo do Zoltraak visto pelo cliente: o servidor manda de onde até onde foi o feixe e com quanta carga, e o
 * cliente desenha um feixe de sinalizador apontado na mira (ver {@code client.BeamClient}).
 */
public final class ZoltraakBeam {
    private ZoltraakBeam() {}

    public record Payload(double fx, double fy, double fz, double tx, double ty, double tz, float charge) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(AetherGolems.MODID, "zoltraak_beam"));
        public static final StreamCodec<ByteBuf, Payload> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeDouble(p.fx); buf.writeDouble(p.fy); buf.writeDouble(p.fz);
            buf.writeDouble(p.tx); buf.writeDouble(p.ty); buf.writeDouble(p.tz);
            buf.writeFloat(p.charge);
        }, buf -> new Payload(buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat()));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Um feixe na tela; {@code start} é o tick do cliente em que apareceu (o cliente preenche). */
    public static final class Beam {
        public final Vec3 from, to;
        public final float charge;
        public final long seed;
        public long start = -1;

        Beam(Payload p) {
            from = new Vec3(p.fx, p.fy, p.fz);
            to = new Vec3(p.tx, p.ty, p.tz);
            charge = p.charge;
            seed = Double.doubleToLongBits(p.tx * 31 + p.tz * 17 + p.ty);
        }

        /** Raio do miolo do feixe: um fio no toque, grosso na carga cheia. */
        public float radius() { return 0.07f + 0.33f * charge; }

        /** Quantos ticks o feixe fica na tela, afinando até sumir. */
        public int life() { return (int) (8 + 12 * charge); }
    }

    /** Feixes ativos no cliente (lidos e limpos pelo desenho). */
    public static final List<Beam> ACTIVE = new ArrayList<>();

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(Payload.TYPE, Payload.CODEC, (p, ctx) -> {
            synchronized (ACTIVE) {
                if (ACTIVE.size() < 32) ACTIVE.add(new Beam(p));
            }
        });
    }

    public static void send(ServerLevel level, Vec3 from, Vec3 to, float charge) {
        Vec3 mid = from.add(to).scale(0.5);
        PacketDistributor.sendToPlayersNear(level, null, mid.x, mid.y, mid.z, 128 + from.distanceTo(to) / 2,
                new Payload(from.x, from.y, from.z, to.x, to.y, to.z, charge));
    }
}
