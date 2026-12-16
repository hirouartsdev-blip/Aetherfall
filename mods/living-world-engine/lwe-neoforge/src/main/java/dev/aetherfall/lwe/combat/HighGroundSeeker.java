package dev.aetherfall.lwe.combat;

import dev.aetherfall.lwe.combat.site.DefenseSites;
import dev.aetherfall.lwe.core.LweConfig;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.magic.MageCombat;
import dev.aetherfall.lwe.sim.combat.HighGround;
import dev.aetherfall.lwe.sim.combat.HighSpot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Atirador e mago procuram lugar alto na luta (pedido do dono): passarela do muro, topo da torre ou morro perto, mais
 * alto que o inimigo, de onde o alvo fica à vista e ao alcance. Sobem pelo caminho normal (escadas e rampas; o
 * Minecraft não planeja caminho por escada de mão) e atiram de lá. Descem se um inimigo de perto chega no lugar, ou se
 * o mago fica sem mana. Cada lugar é de um atirador só.
 */
public final class HighGroundSeeker {
    /** Até quantos blocos (na horizontal) procura lugar alto. */
    static final int RADIUS = 14;
    /** De quanto em quanto tempo procura (ticks). */
    static final int EVERY = 40;
    /** Até quantos blocos acima da altura mínima procura andares. */
    static final int SCAN_UP = 14;
    /** Lugar tomado por inimigo fica proibido por este tempo (ticks). */
    static final int TABOO = 200;

    private record Claim(UUID who, long until) {}

    private static final Map<ServerLevel, Map<BlockPos, Claim>> CLAIMS = new WeakHashMap<>();

    private HighGroundSeeker() {}

    /** Resumo da última procura (para os testes e o diagnóstico). */
    static volatile String lastSearch = "nenhuma";

    /** Quem procura lugar alto: besteiro/arqueiro do grupo e mago (o vigia já tem o posto dele; a bordo, não). */
    static boolean eligible(CivilianBody b) {
        return (CombatRoles.ranged(b) || MageCombat.isMage(b)) && !b.isLookout() && !b.retreating()
                && dev.aetherfall.lwe.magic.ShipLine.shipOf(b) == null;
    }

    static void tick(CivilianBody b, CombatState st, ServerLevel level) {
        LivingEntity t = b.getTarget();
        if (!eligible(b) || t == null || !t.isAlive()) {
            release(b, st, level);
            return;
        }
        long now = level.getGameTime();
        if (st.highSpot != null) {
            if (b.tickCount % 10 != 0) return;
            BlockPos spot = BlockPos.containing(st.highSpot);
            boolean outOfMana = MageCombat.isMage(b) && b.mageState().mana.exhausted();
            if (HighSpot.leave(nearestMelee(level, b, st.highSpot), outOfMana) || !standable(level, spot)) {
                claims(level).put(spot, new Claim(new UUID(0, 0), now + TABOO)); // tomado: ninguém sobe lá por um tempo
                st.highSpot = null;
                st.nextHighSearch = now + 100;
                return;
            }
            claims(level).put(spot, new Claim(b.getUUID(), now + 60));
            return;
        }
        if (now < st.nextHighSearch) return;
        st.nextHighSearch = now + EVERY + b.getRandom().nextInt(10);
        if (b.getY() - t.getY() >= HighSpot.MIN_GAIN) return; // já está no alto
        BlockPos best = search(b, t, level, now);
        if (best != null) {
            st.highSpot = Vec3.atBottomCenterOf(best);
            claims(level).put(best, new Claim(b.getUUID(), now + 60));
            dev.aetherfall.lwe.LivingWorld.LOG.debug("Living World: {} sobe para atirar do alto em {} ({} acima do alvo)",
                    b.getName().getString(), best.toShortString(), (int) (best.getY() - t.getY()));
        }
    }

    static void release(CivilianBody b, CombatState st, ServerLevel level) {
        if (st.highSpot == null) return;
        BlockPos spot = BlockPos.containing(st.highSpot);
        Claim c = claims(level).get(spot);
        if (c != null && c.who().equals(b.getUUID())) claims(level).remove(spot);
        st.highSpot = null;
    }

    private static Map<BlockPos, Claim> claims(ServerLevel level) {
        return CLAIMS.computeIfAbsent(level, l -> new HashMap<>());
    }

    /** Alcance base de quem atira: besteiro/arqueiro 32, mago 20. */
    static double baseRange(CivilianBody b) {
        return MageCombat.isMage(b) ? MageCombat.CAST_RANGE : SquadArcher.RANGE;
    }

    @Nullable
    static BlockPos search(CivilianBody b, LivingEntity t, ServerLevel level, long now) {
        var hg = LweConfig.highGround();
        double base = baseRange(b);
        List<LivingEntity> melee = meleeThreats(level, b);
        Set<BlockPos> spots = new LinkedHashSet<>();
        BlockPos at = b.blockPosition();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (DefenseSites.FiringSpot f : DefenseSites.firingSpotsNear(level, at, RADIUS)) spots.add(f.stand());
        // Defendendo um portão: as ameias perto dele, mesmo um pouco mais longe.
        CombatState cs = b.combat;
        if (cs.gateFocus != null && cs.gateUntil > now)
            for (DefenseSites.FiringSpot f : DefenseSites.firingSpotsNear(level, cs.gateFocus, 16)) spots.add(f.stand());
        for (int dx = -RADIUS; dx <= RADIUS; dx++)
            for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                if (dx * dx + dz * dz > RADIUS * RADIUS) continue;
                int x = at.getX() + dx, z = at.getZ() + dz;
                if (!level.hasChunkAt(new BlockPos(x, at.getY(), z))) continue; // nunca carrega chunk
                // Cada andar onde dá para ficar, de baixo para cima (não só o topo: a passarela coberta do muro e o
                // alto da torre com telhado ficam embaixo de outro bloco).
                int yMin = (int) Math.ceil(t.getY() + HighSpot.MIN_GAIN), yMax = yMin + SCAN_UP;
                m.set(x, yMin - 1, z);
                boolean floor = solid(level, m), air1 = empty(level, m.setY(yMin)), air2;
                for (int y = yMin; y <= yMax; y++) {
                    air2 = empty(level, m.setY(y + 1));
                    if (floor && air1 && air2) spots.add(new BlockPos(x, y, z));
                    floor = !air1 && solid(level, m.setY(y));
                    air1 = air2;
                }
            }
        record Cand(BlockPos pos, double score) {}
        List<Cand> cands = new ArrayList<>();
        Map<BlockPos, Claim> cl = claims(level);
        for (BlockPos p : spots) {
            double gain = p.getY() - t.getY();
            if (gain < HighSpot.MIN_GAIN || !standable(level, p)) continue;
            Vec3 c = Vec3.atBottomCenterOf(p);
            double walk = Math.sqrt(sq(c.x - b.getX()) + sq(c.z - b.getZ()));
            double enemy = Double.MAX_VALUE;
            for (LivingEntity e : melee) enemy = Math.min(enemy, e.position().distanceTo(c));
            Claim claim = cl.get(p);
            boolean claimed = claim != null && claim.until() > now && !claim.who().equals(b.getUUID());
            boolean inRange = c.distanceTo(t.position()) <= HighGround.range(base, gain, hg);
            double s = HighSpot.score(gain, walk, enemy, DefenseSites.isFiringSpot(level, p), claimed, inRange);
            if (s > Double.NEGATIVE_INFINITY) cands.add(new Cand(p, s));
        }
        cands.sort((a, c) -> Double.compare(c.score(), a.score()));
        int tries = 0, blind = 0, noPath = 0;
        String firstBlind = "";
        for (Cand c : cands) {
            if (tries++ >= 30 || noPath >= 3) break; // a vista é barata; o caminho, não
            Vec3 eye = Vec3.atBottomCenterOf(c.pos()).add(0, b.getEyeHeight(), 0);
            var hit = level.clip(new ClipContext(eye, t.getEyePosition(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, b));
            if (hit.getType() != HitResult.Type.MISS) {
                if (blind++ == 0) firstBlind = c.pos().toShortString() + " bate em " + hit.getBlockPos().toShortString() + " "
                        + level.getBlockState(hit.getBlockPos()).getBlock() + " alvo " + t.blockPosition().toShortString();
                continue; // de lá não vê o alvo
            }
            Path path = b.getNavigation().createPath(c.pos(), 0);
            if (path != null && path.canReach()) {
                lastSearch = "achou " + c.pos().toShortString() + " entre " + cands.size() + " (de " + spots.size() + " pontos)";
                return c.pos();
            }
            noPath++;
        }
        lastSearch = spots.size() + " pontos altos, " + cands.size() + " servem, " + blind + " sem vista, " + noPath + " sem caminho · " + firstBlind;
        return null;
    }

    /** Dá para ficar em pé: chão firme embaixo, dois blocos livres, sem água nem lava. */
    static boolean standable(ServerLevel level, BlockPos p) {
        BlockPos below = p.below();
        var floor = level.getBlockState(below);
        // Barreira é bloco de administrador (cerca de arena de teste), não lugar de ficar.
        if (floor.is(net.minecraft.world.level.block.Blocks.BARRIER)) return false;
        if (!floor.isFaceSturdy(level, below, Direction.UP) || !floor.getFluidState().isEmpty()) return false;
        for (int i = 0; i < 2; i++) {
            BlockPos q = p.above(i);
            var s = level.getBlockState(q);
            if (!s.getCollisionShape(level, q).isEmpty() || !s.getFluidState().isEmpty()) return false;
        }
        return true;
    }

    private static boolean solid(ServerLevel level, BlockPos p) {
        var s = level.getBlockState(p);
        return !s.is(net.minecraft.world.level.block.Blocks.BARRIER) && s.isFaceSturdy(level, p, Direction.UP) && s.getFluidState().isEmpty();
    }

    private static boolean empty(ServerLevel level, BlockPos p) {
        var s = level.getBlockState(p);
        return s.getCollisionShape(level, p).isEmpty() && s.getFluidState().isEmpty();
    }

    /** Inimigos de perto (quem não atira de longe) em volta. */
    static List<LivingEntity> meleeThreats(ServerLevel level, CivilianBody b) {
        double r = RADIUS + 16;
        return level.getEntitiesOfClass(LivingEntity.class, b.getBoundingBox().inflate(r, 16, r),
                e -> e != b && e.isAlive() && b.isThreat(e) && !shooter(e));
    }

    static double nearestMelee(ServerLevel level, CivilianBody b, Vec3 spot) {
        double best = Double.MAX_VALUE;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(spot, spot).inflate(6, 3, 6),
                e -> e != b && e.isAlive() && b.isThreat(e) && !shooter(e)))
            best = Math.min(best, e.position().distanceTo(spot));
        return best;
    }

    static boolean shooter(LivingEntity e) {
        var main = e.getMainHandItem();
        return main.is(net.minecraft.world.item.Items.BOW) || main.is(net.minecraft.world.item.Items.CROSSBOW)
                || e instanceof CivilianBody cb && MageCombat.isMage(cb);
    }

    private static double sq(double v) {
        return v * v;
    }
}
