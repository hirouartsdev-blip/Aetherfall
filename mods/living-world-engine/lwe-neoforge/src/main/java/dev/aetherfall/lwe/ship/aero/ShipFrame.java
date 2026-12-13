package dev.aetherfall.lwe.ship.aero;

import dev.aetherfall.lwe.compat.AeronauticsCompat;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Um ponto preso à nave: guardado nas coordenadas da nave e convertido para o mundo pela posição dela agora.
 * O posto de um tripulante é dado em coordenadas do mundo a cada 5 ticks; com a nave andando rápido (5 blocos/s),
 * nesse meio-tempo a nave anda mais de um bloco, o tripulante voltava andando até o ponto velho e dava um tranco
 * para trás a cada atualização. Quem leva o NPC junto com a nave é o Sable (como faz com o jogador); isto só
 * acompanha o alvo para onde ele anda.
 */
public final class ShipFrame {
    private ShipFrame() {}

    /** O ponto {@code world} preso à nave em que {@code e} está (ou à nave que contém o ponto); nulo se não há nave. */
    @Nullable
    public static Object capture(Entity e, Vec3 world) {
        if (!AeronauticsCompat.present() || !(e.level() instanceof ServerLevel level)) return null;
        return Impl.capture(level, e, world);
    }

    /** Onde o ponto preso está agora, no mundo; nulo se a nave sumiu. */
    @Nullable
    public static Vec3 world(Object frame) {
        return frame instanceof Impl.Frame f ? Impl.world(f) : null;
    }

    /** Só carregada com o Sable instalado. */
    private static final class Impl {
        record Frame(SubLevelAccess sub, Vec3 local) {}

        @Nullable
        static Frame capture(ServerLevel level, Entity e, Vec3 world) {
            SubLevelAccess sub = SableCompanion.INSTANCE.getTrackingOrVehicleSubLevel(e);
            if (sub == null) {
                for (SubLevelAccess s : SableCompanion.INSTANCE.getAllIntersecting(level, new BoundingBox3d(new AABB(world, world).inflate(0.5)))) {
                    sub = s;
                    break;
                }
            }
            if (sub == null) return null;
            return new Frame(sub, sub.logicalPose().transformPositionInverse(world));
        }

        @Nullable
        static Vec3 world(Frame f) {
            return f.sub().logicalPose().transformPosition(f.local());
        }
    }
}
