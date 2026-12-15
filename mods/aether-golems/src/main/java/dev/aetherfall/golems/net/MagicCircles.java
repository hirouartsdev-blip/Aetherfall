package dev.aetherfall.golems.net;

import dev.aetherfall.golems.AetherGolems;
import io.netty.buffer.ByteBuf;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.item.weapons.StaffItem;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Círculos mágicos: quando alguém conjura, aparece um círculo na ponta do cajado (ou na frente da mão), virado para
 * onde a magia vai, com o símbolo da escola (fogo, gelo, raio...).
 * <p>
 * Magias de segurar aparecem enquanto o jogador está conjurando (o cliente sabe pelo Iron's). As instantâneas não têm
 * esse estado: o servidor avisa no momento do lançamento e o círculo pisca por meio segundo.
 */
public final class MagicCircles {
    private MagicCircles() {}

    /** Onde a magia sai: a ponta do cajado se estiver segurando um, senão um pouco à frente da mão. */
    public static Vec3 tip(LivingEntity e, float pt) {
        Vec3 eye = e.getEyePosition(pt);
        Vec3 look = e.getViewVector(pt).normalize();
        Vec3 right = look.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1e-4) right = new Vec3(1, 0, 0);
        right = right.normalize();
        Vec3 up = right.cross(look).normalize();
        double side = e.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        return eye.add(look.scale(reach(e))).add(right.scale(0.3 * side)).add(up.scale(-0.22));
    }

    /** Distância da ponta: o cajado é comprido, a mão não. */
    public static double reach(LivingEntity e) {
        return holdingStaff(e) ? 1.75 : 1.05;
    }

    public static boolean holdingStaff(LivingEntity e) {
        return e.getMainHandItem().getItem() instanceof StaffItem || e.getOffhandItem().getItem() instanceof StaffItem;
    }

    // ------------------------------------------------------------ pisca das magias instantâneas

    public record Flash(int entity, String school, String spell) implements CustomPacketPayload {
        public static final Type<Flash> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(AetherGolems.MODID, "magic_circle"));
        public static final StreamCodec<ByteBuf, Flash> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Flash::entity, ByteBufCodecs.STRING_UTF8, Flash::school, ByteBufCodecs.STRING_UTF8, Flash::spell, Flash::new);

        @Override
        public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Piscas recebidos (o cliente lê e marca a hora em que chegaram). */
    public static final List<Flash> PENDING = new ArrayList<>();

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(Flash.TYPE, Flash.CODEC, (p, ctx) -> {
            synchronized (PENDING) {
                if (PENDING.size() < 64) PENDING.add(p);
            }
        });
    }

    /** No servidor: toda magia lançada avisa quem está vendo (e o próprio jogador). */
    public static void onSpellCast(SpellOnCastEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        String school = event.getSchoolType() == null ? "" : event.getSchoolType().getId().getPath();
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(sp, new Flash(sp.getId(), school, event.getSpellId()));
    }
}
