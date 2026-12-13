package dev.aetherfall.lwe.ship.aero;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.world.DimensionKeys;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Acampamento de abastecimento no meio do caminho: acabando o carvão (ou as balas, ou o material) longe de uma vila
 * amiga, a tripulação não espera chegar numa vila. A nave para ali mesmo, todos descem pela corda e se viram com o que
 * há em volta:
 *
 * <ul>
 *   <li><b>carvão de minério</b> à vista (caverna, encosta);</li>
 *   <li>não havendo, <b>carvão vegetal</b>: cortam árvores e queimam numa fogueira (1 tora vira 1 carvão, e cada tora
 *       de lenha queima 1,5);</li>
 *   <li><b>pedra</b> das paredes de caverna e encostas para as balas (2 pedregulhos por bala);</li>
 *   <li><b>madeira</b> para o reparo (1 tora = 4 de material).</li>
 * </ul>
 *
 * Tudo sai de blocos de verdade em volta da nave: a árvore cortada some, o minério minerado vira buraco. Só árvores
 * naturais (com folhas que não foram postas por alguém) e nunca dentro de um assentamento. O ritmo é o dos coletores
 * das vilas, contado por hora do jogo.
 */
final class ShipCamp {
    /** Raio em volta da nave onde a tripulação procura recursos (no plano) e quanto desce/sobe do chão. */
    static final int RADIUS = 32, DEPTH = 24, UP = 12;
    /** Acampado no máximo 1 dia; depois sobe e segue com o que tiver. */
    static final int CAMP_MAX = 24000;
    /** Ritmo por tripulante por hora (as taxas dos coletores das vilas). */
    static final double ORE_PER_HOUR = 1.5, LOGS_PER_HOUR = 6, STONE_PER_HOUR = 10;

    /** Recursos achados em volta do acampamento (refeito quando acaba). Transitório. */
    static final class Found {
        final Deque<BlockPos> coal = new ArrayDeque<>(), logs = new ArrayDeque<>(), stone = new ArrayDeque<>();
        long scannedAt;

        boolean empty() {
            return coal.isEmpty() && logs.isEmpty() && stone.isEmpty();
        }
    }

    private ShipCamp() {}

    /** Para ali mesmo e baixa a tripulação. Falso se não deu (sem corda, tripulação pequena, nada em volta). */
    static boolean begin(ServerLevel level, AeroShip ship, ShipSupply.State st, SubLevelAccess body, long now, String low) {
        var p = body.logicalPose().position();
        Found f = scan(level, BlockPos.containing(p.x(), p.y(), p.z()), now, true);
        if (f.empty()) {
            st.last = "falta " + low + ", e não há minério, árvore nem pedra por perto";
            return false;
        }
        Vec back = new Vec(ship.target);
        String rope = ShipSupply.lowerCrew(level, ship);
        if (ShipRope.op(ship).phase == ShipRope.Phase.STOWED) {
            st.last = "falta " + low + ", mas ninguém pode descer (" + rope + ")";
            return false;
        }
        ShipShoreWork.open(ship, f, null);
        st.active = st.camp = st.parked = true;
        st.loading = st.recalling = false;
        st.port = null;
        st.goal = null;
        st.back = back.v;
        st.parkedSince = st.lastWork = now;
        st.last = "falta " + low + ": acampando aqui (" + describe(f) + " por perto)";
        LivingWorld.LOG.info("Living World: nave {}: {}; {}", ship.id, st.last, rope);
        AeroShips.dirty();
        return true;
    }

    /** Guarda a rota (pode ser nula). */
    private record Vec(@javax.annotation.Nullable net.minecraft.world.phys.Vec3 v) {}

    static void tick(ServerLevel level, AeroShip ship, ShipSupply.State st, SubLevelAccess body, long now) {
        ShipRope.Op rope = ShipRope.op(ship);
        if (st.recalling) {
            if (rope.phase == ShipRope.Phase.STOWED) {
                st.camp = st.parked = st.recalling = st.active = false;
                long h = (now - st.parkedSince) / ShipSupply.HOUR;
                st.last = "acampamento levantado depois de " + h + " h (" + (ShipSupply.full(ship) ? "carga completa" : "falta " + ShipSupply.needs(ship)) + ")";
                if (st.back != null) ship.target = st.back;
                st.back = null;
                LivingWorld.LOG.info("Living World: nave {}: {}", ship.id, st.last);
                AeroShips.dirty();
            } else {
                st.last = "embarcando a tripulação (" + rope.status + ")";
            }
            return;
        }
        var p = body.logicalPose().position();
        // O trabalho é feito pelos tripulantes em terra (ShipShoreWork, chamado pela corda). Aqui só se acabou o que
        // havia na lista: procura de novo em volta (uma vez por hora no máximo).
        Found cur = ShipShoreWork.found(ship);
        if (rope.phase == ShipRope.Phase.MOORED && (cur == null || cur.empty()) && now - st.lastWork >= ShipSupply.HOUR) {
            st.lastWork = now;
            ShipShoreWork.open(ship, scan(level, BlockPos.containing(p.x(), p.y(), p.z()), now, true), null);
        }
        Found f = ShipShoreWork.found(ship);
        // "Nada" = nada do que ainda falta: só faltando balas e sem pedra por perto, não adianta ficar cortando árvore.
        boolean nothing = f != null && !useful(ship, f);
        boolean done = ShipSupply.full(ship) || ShipSupply.lacking(ship).isEmpty() && nothing;
        if (done || nothing || now - st.parkedSince > CAMP_MAX) {
            if (rope.phase == ShipRope.Phase.MOORED) {
                ShipShoreWork.close(level, ship);
                ShipRope.embark(level, ship);
                st.recalling = true;
                st.last = (ShipSupply.full(ship) ? "carga completa" : nothing ? "acabou o que dava para pegar aqui" : "um dia acampados")
                        + ": chamando a tripulação de volta";
            } else if (rope.phase == ShipRope.Phase.STOWED) {
                st.recalling = true;
            }
            return;
        }
        st.last = "acampada há " + (now - st.parkedSince) / ShipSupply.HOUR + " h, " + rope.ashore.size() + " em terra ("
 + ShipShoreWork.blocks(ship) + " blocos tirados, "
                + (f == null ? "" : describe(f)) + "), falta " + ShipSupply.needs(ship) + " (" + rope.status + ")";
    }

    // ------------------------------------------------------------------ trabalho

    /** Há em volta algo que ainda serve (carvão: minério ou árvore; balas: pedra; reparo: árvore)? */
    private static boolean useful(AeroShip ship, Found f) {
        boolean coal = ship.coal < ShipSupply.COAL_CAP && (!f.coal.isEmpty() || !f.logs.isEmpty());
        boolean balls = !ship.cannons.isEmpty() && ship.ammo < ShipSupply.AMMO_CAP && !f.stone.isEmpty();
        boolean wood = ship.repairStock < ShipSupply.REPAIR_CAP && !f.logs.isEmpty();
        return coal || balls || wood;
    }

    // ------------------------------------------------------------------ procura

    /** Procura minério, árvores e pedra em volta; {@code skipTowns}: não mexe dentro de assentamentos. */
    static Found scan(ServerLevel level, BlockPos center, long now, boolean skipTowns) {
        Found f = new Found();
        f.scannedAt = now;
        int gx = center.getX(), gz = center.getZ();
        int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, gx, gz);
        List<Settlement> towns = skipTowns ? towns(level) : List.of();
        List<BlockPos> coal = new ArrayList<>(), logs = new ArrayList<>(), stone = new ArrayList<>();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                if (dx * dx + dz * dz > RADIUS * RADIUS) continue;
                int x = gx + dx, z = gz + dz;
                if (!level.hasChunk(x >> 4, z >> 4)) continue;
                if (inTown(towns, x, z)) continue;
                for (int y = ground - DEPTH; y <= ground + UP; y++) {
                    m.set(x, y, z);
                    BlockState s = level.getBlockState(m);
                    if (s.isAir()) continue;
                    if (s.is(BlockTags.COAL_ORES)) {
                        if (exposed(level, m)) coal.add(m.immutable());
                    } else if (s.is(BlockTags.LOGS) && naturalTree(level, m)) {
                        logs.add(m.immutable());
                    } else if ((s.is(Blocks.STONE) || s.is(Blocks.DEEPSLATE) || s.is(Blocks.ANDESITE) || s.is(Blocks.DIORITE) || s.is(Blocks.GRANITE))
                            && exposed(level, m)) {
                        stone.add(m.immutable());
                    }
                }
            }
        }
        // Mais perto primeiro; madeira de cima para baixo (a árvore some pela copa, não fica tronco flutuando).
        Comparator<BlockPos> near = Comparator.comparingDouble(b -> b.distSqr(center.atY(b.getY())));
        coal.sort(near);
        stone.sort(near);
        logs.sort(Comparator.<BlockPos>comparingDouble(b -> Math.floor(Math.sqrt(b.distSqr(center.atY(b.getY()))) / 4)).thenComparing(b -> -b.getY()));
        f.coal.addAll(coal);
        f.logs.addAll(logs);
        // Pedra: no máximo o que as balas pedem, para não esburacar a região à toa.
        for (int i = 0; i < Math.min(stone.size(), ShipSupply.AMMO_CAP * 2 + 8); i++) f.stone.add(stone.get(i));
        return f;
    }

    /** Encostado em ar (parede de caverna, encosta): dá para alcançar sem cavar túnel. */
    private static boolean exposed(ServerLevel level, BlockPos p) {
        for (Direction d : Direction.values()) if (level.getBlockState(p.relative(d)).isAir()) return true;
        return false;
    }

    /** Tronco com folhas naturais por perto (não um tronco de casa). */
    private static boolean naturalTree(ServerLevel level, BlockPos p) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dy = 0; dy <= 6; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    m.set(p.getX() + dx, p.getY() + dy, p.getZ() + dz);
                    BlockState s = level.getBlockState(m);
                    if (s.getBlock() instanceof LeavesBlock && !s.getValue(LeavesBlock.PERSISTENT)) return true;
                }
            }
        }
        return false;
    }

    private static List<Settlement> towns(ServerLevel level) {
        var dim = DimensionKeys.dimension(level);
        return LweServer.get().flatMap(LweServer::sim).map(sim -> sim.communities().settlements().stream()
                .filter(s -> s.center().dimension().equals(dim)).toList()).orElse(List.of());
    }

    private static boolean inTown(List<Settlement> towns, int x, int z) {
        for (Settlement s : towns) {
            double dx = s.center().x() - x, dz = s.center().z() - z;
            if (dx * dx + dz * dz <= (double) s.radius() * s.radius()) return true;
        }
        return false;
    }

    private static String describe(Found f) {
        List<String> out = new ArrayList<>();
        if (!f.coal.isEmpty()) out.add(f.coal.size() + " minério de carvão");
        if (!f.logs.isEmpty()) out.add(f.logs.size() + " troncos");
        if (!f.stone.isEmpty()) out.add(f.stone.size() + " pedra");
        return out.isEmpty() ? "nada" : String.join(", ", out);
    }
}
