package dev.aetherfall.lwe.ship.aero;

import dev.aetherfall.lwe.LivingWorld;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Estrago de bala de canhão em nave: cada bala que acerta uma nave quebra o bloco atingido e até 3 em volta.
 * Só blocos de naves (sub-levels do Sable); construções e terreno nunca são quebrados por aqui.
 * A nave que atirou nunca é atingida pela própria bala.
 * Só é chamada com o Create Aeronautics instalado ({@code AeronauticsCompat.present()}).
 */
public final class ShipDamage {
    private ShipDamage() {}

    /** A nave (sub-level) em que uma entidade está, para a bala não acertar a própria nave. */
    @Nullable
    public static UUID shipOf(Entity e) {
        SubLevelAccess s = SableCompanion.INSTANCE.getTrackingOrVehicleSubLevel(e);
        return s == null ? null : s.getUniqueId();
    }

    /**
     * Procura um bloco de nave (que não seja {@code own}) no trecho que a bala percorreu neste tick.
     * Testa pontos a cada meio bloco, para a bala rápida não atravessar um casco de um bloco.
     */
    @Nullable
    public static Hit probe(ServerLevel level, Vec3 from, Vec3 to, @Nullable UUID own) {
        AABB box = new AABB(from, to).inflate(1);
        for (SubLevelAccess sub : SableCompanion.INSTANCE.getAllIntersecting(level, new BoundingBox3d(box))) {
            if (own != null && own.equals(sub.getUniqueId())) continue;
            double len = to.distanceTo(from);
            int steps = Math.max(1, (int) Math.ceil(len / 0.5));
            for (int i = 1; i <= steps; i++) {
                Vec3 p = from.lerp(to, (double) i / steps);
                Vec3 local = sub.logicalPose().transformPositionInverse(p);
                BlockPos plot = BlockPos.containing(local);
                BlockState st = level.getBlockState(plot);
                if (!st.isAir() && !st.getCollisionShape(level, plot).isEmpty()) return new Hit(sub, plot, p);
            }
        }
        return null;
    }

    /** Quebra o bloco atingido (sem soltar item: a nave perde o bloco, a equipe repara com material). */
    public static void breakBlock(ServerLevel level, Hit hit) {
        BlockState st = level.getBlockState(hit.plot());
        if (st.isAir() || st.getDestroySpeed(level, hit.plot()) < 0) return; // indestrutível (bedrock etc.)
        level.destroyBlock(hit.plot(), false);
        // O estouro leva um pedaço em volta (até 3 blocos a mais): um bloco por bala não decidia a luta nunca.
        int extra = 0;
        for (BlockPos q : BlockPos.betweenClosed(hit.plot().offset(-1, -1, -1), hit.plot().offset(1, 1, 1))) {
            if (extra >= 3) break;
            if (q.equals(hit.plot()) || level.random.nextFloat() > 0.3f) continue;
            BlockState qs = level.getBlockState(q);
            if (qs.isAir() || qs.getDestroySpeed(level, q) < 0) continue;
            level.destroyBlock(q.immutable(), false);
            extra++;
        }
        LivingWorld.LOG.debug("Living World: bala quebrou {} (+{}) da nave {}", st.getBlock(), extra, hit.sub().getName());
    }

    public record Hit(SubLevelAccess sub, BlockPos plot, Vec3 world) {}
}
