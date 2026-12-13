package dev.aetherfall.lwe.magic;

import dev.aetherfall.lwe.compat.AeronauticsCompat;
import dev.aetherfall.lwe.ship.aero.ShipDamage;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * Mago a bordo (pedido do dono: "tomar cuidado para esses magos não atingir o próprio barco"). Usa só o que a pasta
 * das naves já deixa público ({@link ShipDamage#shipOf}) e a API do Sable; com o Create Aeronautics ausente, ninguém
 * está a bordo.
 */
public final class ShipLine {
    private ShipLine() {}

    /** A nave em que o mago está, ou null. */
    public static UUID shipOf(Entity e) {
        return AeronauticsCompat.present() ? Sable.shipOf(e) : null;
    }

    /** A linha do mago até o alvo passa por um bloco da própria nave. */
    public static boolean blockedByOwn(ServerLevel level, Vec3 from, Vec3 to, UUID own) {
        return own != null && AeronauticsCompat.present() && Sable.crosses(level, from, to, own);
    }

    /** Só carregada com o Sable instalado. */
    private static final class Sable {
        static UUID shipOf(Entity e) { return ShipDamage.shipOf(e); }

        static boolean crosses(ServerLevel level, Vec3 from, Vec3 to, UUID own) {
            AABB box = new AABB(from, to).inflate(1);
            for (SubLevelAccess sub : SableCompanion.INSTANCE.getAllIntersecting(level, new BoundingBox3d(box))) {
                if (!own.equals(sub.getUniqueId())) continue;
                int steps = Math.max(1, (int) Math.ceil(to.distanceTo(from) / 0.5));
                // O primeiro bloco e meio sai do próprio mago (o convés onde ele pisa).
                for (int i = 3; i <= steps; i++) {
                    Vec3 local = sub.logicalPose().transformPositionInverse(from.lerp(to, (double) i / steps));
                    BlockPos plot = BlockPos.containing(local);
                    BlockState st = level.getBlockState(plot);
                    if (!st.isAir() && !st.getCollisionShape(level, plot).isEmpty()) return true;
                }
            }
            return false;
        }
    }
}
