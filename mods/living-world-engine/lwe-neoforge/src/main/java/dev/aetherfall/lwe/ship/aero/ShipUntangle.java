package dev.aetherfall.lwe.ship.aero;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.life.Sight;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Nave presa em árvore (pedido do dono, 2026-12-16): a tripulação corta a árvore para se soltar.
 *
 * <p>A nave conta como presa quando quer andar ou subir e fica parada (menos de 0,05 m/s) por 10 s com blocos de
 * árvore encostados no casco. Só árvore: folhas ({@code minecraft:leaves}, {@code dynamictrees:leaves}), galhos do
 * Dynamic Trees ({@code dynamictrees:branches}) e troncos ({@code minecraft:logs}) com folha a até 3 blocos
 * (tronco de casa não tem folha em volta). As tags foram conferidas nos jars do pack.
 *
 * <ul>
 *   <li>Ninguém vendo ({@link Sight#mayHop()}): os galhos somem de uma vez (a madeira cai no chão).</li>
 *   <li>Jogador vendo: um tripulante pega um machado e corta um bloco por vez, no tempo que um jogador levaria, com
 *   a rachadura aparecendo. O que alcança do convés corta dali; o resto, desce pelo lado do casco até ficar ao
 *   alcance. No fim volta para o convés.</li>
 * </ul>
 */
final class ShipUntangle {
    /** Tempo parada (ticks) até a tripulação ir cortar. */
    static final int STUCK_TICKS = 200;
    /** Alcance do braço com o machado (blocos, do olho ao centro do bloco), como o de um jogador. */
    static final double REACH = 4.5;
    /** No máximo tantos blocos por vez (o resto é visto na próxima procura). */
    static final int MAX_SNAGS = 256;

    /**
     * Algum jogador está vendo a nave? O próprio casco esconde o capitão atrás da amurada, então olhar só para ele
     * dava "ninguém vendo" com o jogador do lado. Vale qualquer jogador a até 64 blocos cujo olhar chega na nave
     * (o raio bate em algo a menos de 12 blocos do centro dela, ou não bate em nada).
     */
    static boolean shipSeen(ServerLevel level, Vec3 center) {
        for (var p : level.players()) {
            if (p.isSpectator() || p.distanceToSqr(center) > 64 * 64) continue;
            Vec3 eye = p.getEyePosition();
            var hit = level.clip(new net.minecraft.world.level.ClipContext(eye, center, net.minecraft.world.level.ClipContext.Block.VISUAL,
                    net.minecraft.world.level.ClipContext.Fluid.NONE, p));
            if (hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS || hit.getLocation().distanceToSqr(center) < 12 * 12) return true;
        }
        return false;
    }

    private static final TagKey<Block> DT_BRANCHES = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("dynamictrees", "branches"));
    private static final TagKey<Block> DT_LEAVES = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("dynamictrees", "leaves"));

    private static final class Job {
        long stillSince = -1;
        @Nullable Vec3 stillAt;
        final Set<BlockPos> snags = new LinkedHashSet<>();
        @Nullable UUID cutter;
        @Nullable BlockPos target;
        int progress, need;
        @Nullable Vec3 perch; // lugar fora do convés de onde corta (desceu pelo casco)
        @Nullable Vec3 goal;  // para onde está indo pendurado, para o bloco da vez
        int walkT;
        boolean returning, climbed;
        int cut;
        long noted;
    }

    private static final Map<Integer, Job> JOBS = new HashMap<>();

    private ShipUntangle() {}

    /** Quem está cortando (para a tripulação deixar ele trabalhar). */
    @Nullable
    static UUID cutter(AeroShip ship) {
        Job j = JOBS.get(ship.id);
        return j == null ? null : j.cutter;
    }

    /**
     * Uma vez por vez da tripulação (a cada 5 ticks). Vê se a nave está presa e escolhe quem corta entre
     * {@code candidates} (tripulação de folga, nunca o capitão nem passageiros).
     */
    static void tick(ServerLevel level, AeroShip ship, SubLevelAccess body, @Nullable CivilianBody captain,
                     List<CivilianBody> candidates, List<UUID> candidateIds, long now) {
        Job j = JOBS.computeIfAbsent(ship.id, k -> new Job());
        Vec3 v = AeroShips.velocity(body);
        double y = body.logicalPose().position().y();
        boolean wants = ship.target != null || ship.climb > 0 || !Double.isNaN(ship.holdY) && Math.abs(ship.holdY - y) > 2;
        boolean ropeBusy = ShipRope.phase(ship) != ShipRope.Phase.STOWED;
        if (j.cutter == null) {
            // Parada = andou menos de 1,5 bloco em 10 s (encostada nas folhas ela treme um pouco, 0,02 a 0,07 m/s).
            var p3 = body.logicalPose().position();
            Vec3 here = new Vec3(p3.x(), p3.y(), p3.z());
            if (!wants || ropeBusy || v.length() > 0.3 || j.stillAt != null && j.stillAt.distanceTo(here) > 1.5) {
                j.stillSince = -1; j.stillAt = null; return;
            }
            if (j.stillSince < 0) { j.stillSince = now; j.stillAt = here; return; }
            if (now - j.stillSince < STUCK_TICKS) return;
            j.stillSince = now; // próxima procura daqui a 10 s, se esta não achar nada
            j.stillAt = here;
            j.snags.clear();
            Vec3 way = Vec3.ZERO;
            if (!Double.isNaN(ship.holdY) && Math.abs(ship.holdY - y) > 2) way = way.add(0, Math.signum(ship.holdY - y), 0);
            if (ship.climb > 0) way = new Vec3(way.x, 1, way.z);
            if (ship.target != null) {
                Vec3 h = new Vec3(ship.target.x - here.x, 0, ship.target.z - here.z);
                if (h.lengthSqr() > 1) way = way.add(h.normalize());
            }
            j.snags.addAll(snags(level, ship, body, way));
            if (j.snags.isEmpty()) {
                LivingWorld.LOG.info("Living World: nave {}: parada há 10 s querendo andar (altura {} → {}), sem árvore encostada", ship.id,
                        String.format(java.util.Locale.ROOT, "%.1f", y), String.format(java.util.Locale.ROOT, "%.1f", ship.holdY));
                return;
            }
            Sight sight = captain != null ? Sight.of(captain) : Sight.SEEN;
            if (sight.mayHop() && !shipSeen(level, here)) {
                for (BlockPos p : j.snags) level.destroyBlock(p, true);
                LivingWorld.LOG.info("Living World: nave {}: presa na árvore; a tripulação cortou {} blocos (ninguém vendo)", ship.id, j.snags.size());
                j.snags.clear();
                return;
            }
            if (candidates.isEmpty()) {
                if (now - j.noted > 600) {
                    j.noted = now;
                    LivingWorld.LOG.info("Living World: nave {}: presa na árvore ({} blocos), mas só o capitão está a bordo para cortar", ship.id, j.snags.size());
                }
                return;
            }
            j.cutter = candidateIds.get(candidates.size() - 1);
            j.target = null;
            j.perch = null;
            j.returning = false;
            j.climbed = false;
            j.cut = 0;
            LivingWorld.LOG.info("Living World: nave {}: presa na árvore ({} blocos encostados); {} pega o machado e vai cortar",
                    ship.id, j.snags.size(), candidates.get(candidates.size() - 1).getName().getString());
        }
        int at = candidateIds.indexOf(j.cutter);
        if (at < 0) { finish(level, j); return; } // virou capitão, caiu, entrou em combate...
        work(level, ship, body, j, candidates.get(at), now);
    }

    private static void work(ServerLevel level, AeroShip ship, SubLevelAccess body, Job j, CivilianBody b, long now) {
        ShipCrew.hold(b, new ItemStack(Items.IRON_AXE));
        ship.status = String.format(java.util.Locale.ROOT, "%s cortando a árvore que prendeu a nave (%d blocos)", b.getName().getString(), j.snags.size());
        if (j.returning) {
            Vec3 in = ShipLife.insideNear(level, ship, ship.post);
            if (in == null || b.position().distanceToSqr(in) < 0.1 || b.climbing() && b.distanceToClimbSqr() < 0.1) {
                b.setClimb(null);
                LivingWorld.LOG.info("Living World: nave {}: {} cortou {} blocos (subiu pelo casco para alcançar) e voltou para o convés", ship.id, b.getName().getString(), j.cut);
                finish(level, j);
                ShipCrew.hold(b, null);
                return;
            }
            b.setClimb(in);
            return;
        }
        // Bloco da vez: o que ainda é árvore, mais perto de quem corta.
        j.snags.removeIf(p -> !tree(level, p));
        if (j.target != null && !j.snags.contains(j.target)) { level.destroyBlockProgress(b.getId(), j.target, -1); j.target = null; }
        if (j.target == null) {
            if (j.snags.isEmpty()) {
                j.returning = j.climbed;
                if (!j.returning) {
                    LivingWorld.LOG.info("Living World: nave {}: {} cortou {} blocos do convés; nave solta", ship.id, b.getName().getString(), j.cut);
                    ShipCrew.hold(b, null);
                    finish(level, j);
                }
                return;
            }
            Vec3 eye = b.getEyePosition();
            j.target = j.snags.stream().min(Comparator.comparingDouble(p -> Vec3.atCenterOf(p).distanceToSqr(eye))).orElseThrow();
            j.progress = 0;
            j.need = breakTicks(level, j.target, b.getMainHandItem());
            j.walkT = 0;
            j.goal = null; // pendurado, continua pendurado (j.perch) até achar outro lugar ao alcance
        }
        Vec3 c = Vec3.atCenterOf(j.target);
        if (c.distanceTo(b.getEyePosition()) > REACH) {
            // Longe: primeiro anda até um lugar do convés ao alcance (até 10 s); se não há, sobe ou desce pelo lado
            // do casco até perto do bloco (fora do casco e do balão).
            if (!j.climbed && j.walkT < 200) {
                Vec3 deck = deckNear(level, ship, c);
                if (deck != null) {
                    j.walkT += 5;
                    b.setDuty(deck, c);
                    return;
                }
            }
            if (j.goal == null) {
                j.goal = perch(level, body, j.target);
                if (j.goal == null) { j.snags.remove(j.target); j.target = null; return; } // não há onde ficar: desiste dele
                j.climbed = true;
            }
            j.perch = j.goal;
            b.setClimb(j.perch);
            return;
        }
        if (j.climbed && j.perch != null) b.setClimb(j.perch); // pendurado no casco: fica ali enquanto corta
        b.getLookControl().setLookAt(c.x, c.y, c.z);
        if ((now & 7) == 0) b.swing(InteractionHand.MAIN_HAND);
        j.progress += 5;
        level.destroyBlockProgress(b.getId(), j.target, Math.min(9, j.progress * 10 / Math.max(1, j.need)));
        if (j.progress < j.need) return;
        level.destroyBlockProgress(b.getId(), j.target, -1);
        level.destroyBlock(j.target, true, b);
        j.snags.remove(j.target);
        j.target = null;
        j.cut++;
    }

    private static void finish(ServerLevel level, Job j) {
        j.cutter = null;
        j.target = null;
        j.perch = null;
        j.goal = null;
        j.returning = false;
        j.climbed = false;
        j.cut = 0;
        j.snags.clear();
        j.stillSince = -1;
    }

    /** Ticks para quebrar como um jogador: 30 × dureza ÷ velocidade da ferramenta (100 × se a ferramenta não serve). */
    static int breakTicks(ServerLevel level, BlockPos p, ItemStack tool) {
        BlockState st = level.getBlockState(p);
        float hard = st.getDestroySpeed(level, p);
        if (hard <= 0) return 1;
        float speed = Math.max(1f, tool.getDestroySpeed(st));
        boolean right = !st.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(st);
        return Math.max(1, (int) Math.ceil((right ? 30f : 100f) * hard / speed));
    }

    /** É árvore (folha, galho do Dynamic Trees, ou tronco com folha perto)? */
    static boolean tree(ServerLevel level, BlockPos p) {
        if (!level.isLoaded(p)) return false;
        BlockState st = level.getBlockState(p);
        if (st.is(BlockTags.LEAVES) || st.is(DT_LEAVES) || st.is(DT_BRANCHES)) return true;
        if (!st.is(BlockTags.LOGS)) return false;
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-3, -1, -3), p.offset(3, 3, 3)))
            if (level.getBlockState(q).is(BlockTags.LEAVES) || level.getBlockState(q).is(DT_LEAVES)) return true;
        return false;
    }

    /** Blocos de árvore do mundo encostados no casco (no bloco do casco ou ao lado dele). */
    static List<BlockPos> snags(ServerLevel level, AeroShip ship, SubLevelAccess body, Vec3 way) {
        Set<BlockPos> out = new LinkedHashSet<>();
        var pose = body.logicalPose();
        // Todos os blocos da nave no plot (o balão é de lã, que o projeto de reparo deixa de fora).
        if (ship.designPos.isEmpty()) return List.of();
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (BlockPos d : ship.designPos) {
            x0 = Math.min(x0, d.getX()); y0 = Math.min(y0, d.getY()); z0 = Math.min(z0, d.getZ());
            x1 = Math.max(x1, d.getX()); y1 = Math.max(y1, d.getY()); z1 = Math.max(z1, d.getZ());
        }
        for (BlockPos d : BlockPos.betweenClosed(x0 - 3, y0 - 3, z0 - 3, x1 + 3, y1 + 6, z1 + 3)) {
            if (level.getBlockState(d).isAir()) continue;
            BlockPos w = BlockPos.containing(pose.transformPosition(Vec3.atCenterOf(d)));
            // Encostado (os 26 vizinhos) e no caminho para onde a nave quer ir (até 3 blocos): cortar só o que
            // encosta não bastava, a nave subia meio bloco e encostava de novo na mesma copa.
            for (BlockPos n : BlockPos.betweenClosed(w.offset(-1, -1, -1), w.offset(1, 1, 1)))
                if (tree(level, n)) out.add(n.immutable());
            for (int k = 2; k <= 3; k++) {
                BlockPos n = BlockPos.containing(Vec3.atCenterOf(w).add(way.scale(k)));
                if (tree(level, n)) out.add(n);
            }
            if (out.size() >= MAX_SNAGS) break;
        }
        return new ArrayList<>(out);
    }

    /** Um lugar do convés (no mundo) de onde o bloco fica ao alcance do braço, se houver. */
    @Nullable
    private static Vec3 deckNear(ServerLevel level, AeroShip ship, Vec3 c) {
        Vec3 best = null;
        double bd = Double.MAX_VALUE;
        for (BlockPos d : ship.deck) {
            Vec3 at = ShipCrew.at(level, ship, d);
            if (at == null) continue;
            double dist = at.add(0, 1.6, 0).distanceTo(c);
            if (dist <= REACH - 0.3 && dist < bd) { bd = dist; best = at; }
        }
        return best;
    }

    private static boolean insideShip(ServerLevel level, SubLevelAccess body, Vec3 world) {
        BlockPos p = BlockPos.containing(body.logicalPose().transformPositionInverse(world));
        return !level.getBlockState(p).isAir();
    }

    /** Onde ficar pendurado para cortar: um lugar livre (2 de altura) ao lado do bloco, no mundo. */
    @Nullable
    private static Vec3 perch(ServerLevel level, SubLevelAccess body, BlockPos target) {
        for (int r = 1; r <= 2; r++)
            for (BlockPos q : BlockPos.betweenClosed(target.offset(-r, -2, -r), target.offset(r, 1, r))) {
                if (!level.getBlockState(q).getCollisionShape(level, q).isEmpty()
                        || !level.getBlockState(q.above()).getCollisionShape(level, q.above()).isEmpty()) continue;
                Vec3 feet = Vec3.atBottomCenterOf(q);
                // Nem dentro do casco nem do balão: os blocos da nave ficam no plot, não no mundo.
                if (insideShip(level, body, feet.add(0, 0.5, 0)) || insideShip(level, body, feet.add(0, 1.5, 0))) continue;
                if (feet.add(0, 1.6, 0).distanceTo(Vec3.atCenterOf(target)) <= REACH - 0.5) return feet;
            }
        return null;
    }
}
