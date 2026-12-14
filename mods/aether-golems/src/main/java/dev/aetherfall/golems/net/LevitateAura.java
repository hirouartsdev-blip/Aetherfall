package dev.aetherfall.golems.net;

import dev.aetherfall.golems.AetherGolems;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/**
 * A aura da levitação vista pelo cliente: a cada tick o servidor manda a caixa da coisa erguida (centro, rotação e
 * meia-medida) e quem a ergue; o cliente desenha os arcos elétricos azuis em volta e o fio até a mão
 * (ver {@code client.LevitateClient}). Uma caixa de tamanho zero é "soltou".
 */
public final class LevitateAura {
    private LevitateAura() {}

    public record Payload(int caster, float x, float y, float z, float qx, float qy, float qz, float qw,
                          float hx, float hy, float hz, boolean rotating) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(AetherGolems.MODID, "levitate_aura"));
        public static final StreamCodec<ByteBuf, Payload> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeInt(p.caster);
            buf.writeFloat(p.x); buf.writeFloat(p.y); buf.writeFloat(p.z);
            buf.writeFloat(p.qx); buf.writeFloat(p.qy); buf.writeFloat(p.qz); buf.writeFloat(p.qw);
            buf.writeFloat(p.hx); buf.writeFloat(p.hy); buf.writeFloat(p.hz);
            buf.writeBoolean(p.rotating);
        }, buf -> new Payload(buf.readInt(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readBoolean()));

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Estado de uma aura no cliente (posição anterior e atual, para desenhar suave entre os ticks). */
    public static final class Aura {
        public final Vector3f prev = new Vector3f(), pos = new Vector3f(), half = new Vector3f();
        public final Quaternionf prevRot = new Quaternionf(), rot = new Quaternionf();
        public boolean rotating, released;
        public long seen = -1;      // tick do cliente do último pacote (o cliente preenche)
        public float fade = 0;      // 0..1: acende ao pegar, apaga ao soltar
    }

    /** Auras no cliente, por id da entidade que segura (lidas pelo desenho). */
    public static final Map<Integer, Aura> ACTIVE = new HashMap<>();

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(Payload.TYPE, Payload.CODEC, (p, ctx) -> {
            synchronized (ACTIVE) {
                Aura a = ACTIVE.get(p.caster);
                boolean stop = p.hx <= 0;
                if (a == null) {
                    if (stop) return;
                    a = new Aura();
                    a.pos.set(p.x, p.y, p.z);
                    a.rot.set(p.qx, p.qy, p.qz, p.qw);
                    ACTIVE.put(p.caster, a);
                }
                if (stop) { a.released = true; return; }
                a.prev.set(a.pos);
                a.prevRot.set(a.rot);
                a.pos.set(p.x, p.y, p.z);
                a.rot.set(p.qx, p.qy, p.qz, p.qw);
                a.half.set(p.hx, p.hy, p.hz);
                a.rotating = p.rotating;
                a.released = false;
                a.seen = -1;
            }
        });
    }

    public static void send(ServerLevel level, LivingEntity caster, Vec3 center, Quaterniond rot, Vector3d half, boolean rotating) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(caster, new Payload(caster.getId(),
                (float) center.x, (float) center.y, (float) center.z,
                (float) rot.x, (float) rot.y, (float) rot.z, (float) rot.w,
                (float) half.x, (float) half.y, (float) half.z, rotating));
    }

    public static void stop(ServerLevel level, LivingEntity caster) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(caster, new Payload(caster.getId(), 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, false));
    }
}
