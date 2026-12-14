package dev.aetherfall.lwe.ship.aero;

import dev.ryanhcode.sable.companion.SubLevelAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Aproximação para pousar (parar baixo em cima de uma vila, de uma parada de carga): o capitão planeja a descida.
 * <ul>
 *   <li>Escolhe, perto do destino, um lugar com o casco inteiro livre embaixo (sem casa, árvore ou morro),
 *       em vez de descer em cima do centro da vila.</li>
 *   <li>Vai descendo enquanto anda, numa rampa (um bloco para baixo a cada dois para a frente), em vez de chegar
 *       alto e despencar.</li>
 *   <li>Antes de cada trecho da descida, olha o caminho com a largura do casco (à frente e na linha até o destino,
 *       o que cobre a curva). Se vai bater em algo, sobe de novo, passa por cima e só depois volta a descer.</li>
 * </ul>
 * Só olha chunks já carregados: nunca carrega chunk para olhar o chão.
 */
final class ShipApproach {
    /** Folga entre o fundo do casco e o que está embaixo. */
    static final double MARGIN = 3;
    /** Rampa da descida: blocos para baixo por bloco andado. */
    static final double GLIDE = 0.5;
    /** A esta distância do destino o capitão escolhe onde parar. */
    static final double PLAN_RANGE = 140;

    private ShipApproach() {}

    /** Raio do casco (no plano) e quanto ele desce abaixo do centro da nave. Calculado uma vez por carga. */
    static void hull(AeroShip ship, SubLevelAccess body) {
        if (!Double.isNaN(ship.hullR) || ship.designPos.isEmpty()) return;
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (BlockPos p : ship.designPos) {
            x0 = Math.min(x0, p.getX()); y0 = Math.min(y0, p.getY()); z0 = Math.min(z0, p.getZ());
            x1 = Math.max(x1, p.getX()); y1 = Math.max(y1, p.getY()); z1 = Math.max(z1, p.getZ());
        }
        var pose = body.logicalPose();
        var c = pose.position();
        double r = 0, low = Double.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            Vec3 w = pose.transformPosition(new Vec3((i & 1) == 0 ? x0 : x1 + 1, (i & 2) == 0 ? y0 : y1 + 1, (i & 4) == 0 ? z0 : z1 + 1));
            r = Math.max(r, Math.hypot(w.x - c.x(), w.z - c.z()));
            low = Math.min(low, w.y);
        }
        // O canto da caixa é mais longe que o casco de verdade (a nave é comprida, não quadrada): um pouco menos.
        ship.hullR = Math.min(20, r * 0.8);
        ship.hullBelow = Math.max(0, c.y() - low);
    }

    /** O ponto mais alto (árvore, casa, morro) embaixo de um disco de raio {@code r}. */
    static int lastTopX, lastTopZ;

    static double footTop(ServerLevel level, double x, double z, double r) {
        double top = Double.NEGATIVE_INFINITY;
        int ri = (int) Math.ceil(r);
        for (int dx = -ri; dx <= ri; dx += 3) {
            for (int dz = -ri; dz <= ri; dz += 3) {
                if (dx * dx + dz * dz > r * r) continue;
                int bx = (int) Math.floor(x + dx), bz = (int) Math.floor(z + dz);
                if (!level.hasChunk(bx >> 4, bz >> 4)) continue;
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
                // O mapa de alturas pode ficar velho (a nave é montada no mundo e sai para o plot do Sable): só vale
                // bloco que existe de verdade.
                int floor = Math.max(level.getMinBuildHeight(), y - 160);
                while (y > floor) {
                    BlockPos q = new BlockPos(bx, y - 1, bz);
                    var st = level.getBlockState(q);
                    if (!st.getFluidState().isEmpty() || !st.getCollisionShape(level, q).isEmpty()) break;
                    y--;
                }
                if (y > top) { top = y; lastTopX = bx; lastTopZ = bz; }
            }
        }
        return top;
    }

    /** A altura mais baixa (do centro da nave) em que o casco inteiro passa livre sobre o ponto. */
    static double safeY(ServerLevel level, AeroShip ship, SubLevelAccess body, double x, double z) {
        hull(ship, body);
        double top = footTop(level, x, z, ship.hullR + 1);
        return top == Double.NEGATIVE_INFINITY ? Double.NEGATIVE_INFINITY : top + ship.hullBelow + MARGIN;
    }

    /**
     * A altura mínima para o caminho daqui até o destino: à frente da proa (por onde a nave ainda vai passar
     * enquanto vira) e na linha reta até o destino.
     */
    static double pathSafe(ServerLevel level, AeroShip ship, SubLevelAccess body, double x, double z, double headingDeg, Vec3 to) {
        double rad = Math.toRadians(headingDeg), fx = -Math.sin(rad), fz = Math.cos(rad);
        double safe = Double.NEGATIVE_INFINITY;
        for (int d = 0; d <= 24; d += 6) safe = Math.max(safe, safeY(level, ship, body, x + fx * d, z + fz * d));
        double dx = to.x - x, dz = to.z - z, len = Math.hypot(dx, dz);
        if (len > 1) {
            for (double d = 6; d < Math.min(len, 96); d += 6) safe = Math.max(safe, safeY(level, ship, body, x + dx / len * d, z + dz / len * d));
            safe = Math.max(safe, safeY(level, ship, body, to.x, to.z));
        }
        return safe;
    }

    /**
     * Onde parar perto de ({@code cx}, {@code cz}): o lugar, até {@code radius} blocos, em que a nave fica mais baixa
     * com o casco livre (um campo ao lado da vila, não em cima das casas). Prefere o mais perto entre os parecidos.
     * Nulo se nada em volta está carregado.
     */
    @Nullable
    static Vec3 landingSpot(ServerLevel level, AeroShip ship, SubLevelAccess body, double cx, double cz, double radius) {
        Vec3 best = null;
        double bestScore = Double.MAX_VALUE;
        for (double dx = -radius; dx <= radius; dx += 6) {
            for (double dz = -radius; dz <= radius; dz += 6) {
                double d = Math.hypot(dx, dz);
                if (d > radius) continue;
                double y = safeY(level, ship, body, cx + dx, cz + dz);
                if (y == Double.NEGATIVE_INFINITY) continue;
                double ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(cx + dx), (int) Math.floor(cz + dz));
                // Mais baixo em relação ao chão de lá (o que importa para a corda), e perto do centro.
                double score = (y - ground) + d * 0.15;
                if (score < bestScore) {
                    bestScore = score;
                    best = new Vec3(cx + dx, y, cz + dz);
                }
            }
        }
        return best;
    }
}
