package dev.aetherfall.lwe.combat;

import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.combat.CombatStyle;
import dev.aetherfall.lwe.sim.combat.Formation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.phys.Vec3;
import net.tslat.smartbrainlib.util.BrainUtils;
import org.jetbrains.annotations.Nullable;

/**
 * Entrada do combate tático no corpo: o corpo chama {@link #tick} uma vez por tick e pergunta {@link #movesOnItsOwn}
 * antes de correr atrás do alvo (quem está em formação, o besteiro e o Goblin no enxame andam pelo combate tático).
 */
public final class CombatBrain {
    private CombatBrain() {}

    public static void tick(CivilianBody b) {
        if (!(b.level() instanceof ServerLevel level)) return;
        CombatState st = b.combat;
        // Em luta ou segurando posição: levanta na hora (o "sentado" do lazer da vila ficava ligado até 5 segundos e o
        // guarda aparecia sentado na formação, no portão e na masmorra).
        if (b.hands() == CivilianBody.HANDS_SIT && (b.getTarget() != null || holdsPosition(b))) {
            dev.aetherfall.lwe.life.VillageLeisure.leave(b);
            b.releaseHands(CivilianBody.HANDS_SIT);
        }
        // Em batalha ninguém está "dormindo": sem isso, o lutador parado na formação aparece sentado no chão (a pose
        // de dormir sentado) e levanta toda vez que ergue o escudo.
        if (fighting(b) && b.activity().orElse(null) == dev.aetherfall.lwe.sim.life.Activity.SLEEP)
            b.setActivity(dev.aetherfall.lwe.sim.life.Activity.WORK);
        if (!dev.aetherfall.lwe.core.LweConfig.COMBAT_TACTICS.get()) {
            st.clearOrder();
            ShieldReflex.tick(b, st);
            return;
        }
        ShieldReflex.tick(b, st);
        SquadArcher.tick(b, st, level);
        HighGroundSeeker.tick(b, st, level);
        long now = level.getGameTime();
        if (b.getTarget() != null && b.getTarget().isAlive()) st.battleUntil = now + 400;
        else if (b.tickCount % 20 == 11 && b.isFighter() && !b.retreating() && !b.onDuty()) {
            if (now < st.battleUntil) mopUp(b, level);
            else spotArmy(b, level);
        }
        if (now >= st.battleUntil) st.flankDone = false;
        var style = CombatRoles.style(b);
        if (style == CombatStyle.SWARM) Brawlers.goblin(b, st, level);
        else if (style == CombatStyle.BRUTE) Brawlers.ogre(b, st, level);
        if (b.tickCount % 10 == 3 && b.getTarget() != null) dev.aetherfall.lwe.compat.SimplySwordsCompat.tick(b, level);
        if (st.slot != null && !st.inFormation(level.getGameTime())) st.clearOrder();
    }

    /**
     * Acabou o inimigo da frente, mas a batalha não: vai atrás do inimigo mais perto que ainda está de pé (até 40
     * blocos), como os arqueiros no morro. Ninguém vai embora com inimigo à vista.
     */
    static void mopUp(CivilianBody b, ServerLevel level) {
        LivingEntity best = null;
        double bestD = SIGHT * SIGHT;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, b.getBoundingBox().inflate(SIGHT, 16, SIGHT),
                e -> e != b && e.isAlive() && b.isThreat(e) && !GolemSupport.meleeSkips(b, e))) {
            double d = e.distanceToSqr(b);
            if (d < bestD && (d < 24 * 24 || b.hasLineOfSight(e))) {
                bestD = d;
                best = e;
            }
        }
        if (best != null) b.engage(best);
    }

    /** Até onde um lutador enxerga um exército inimigo em campo aberto (pedido do dono: 70 blocos). */
    public static final double SIGHT = 70;

    /**
     * Olho de soldado: um exército de facção inimiga (NPCs, não monstros) à vista em campo aberto, até {@link #SIGHT}
     * blocos, é notado mesmo longe; os olhos comuns do corpo só vão até 16. Monstros continuam com os olhos comuns
     * (senão o guarda largaria a vila atrás de zumbi longe).
     */
    static void spotArmy(CivilianBody b, ServerLevel level) {
        if (b.tickCount % 40 != 11) return;
        CivilianBody best = null;
        double bestD = SIGHT * SIGHT;
        for (CivilianBody e : level.getEntitiesOfClass(CivilianBody.class, b.getBoundingBox().inflate(SIGHT, 16, SIGHT),
                e -> e.isAlive() && e.isFighter() && b.hostileTo(e))) {
            double d = e.distanceToSqr(b);
            if (d < bestD && b.hasLineOfSight(e)) {
                bestD = d;
                best = e;
            }
        }
        if (best != null) b.engage(best);
    }

    /** Lutou há pouco: o alvo vale até 40 blocos (não larga o arqueiro no morro). */
    /** Lutando agora: com alvo vivo, em formação ou numa batalha há pouco. */
    public static boolean fighting(CivilianBody b) {
        var t = b.getTarget();
        return t != null && t.isAlive() || inBattle(b) || b.combat.inFormation(b.level().getGameTime());
    }

    public static boolean inBattle(CivilianBody b) {
        return b.level().getGameTime() < b.combat.battleUntil;
    }

    /**
     * O corpo está parado de propósito pelo combate (segurando o portão, atacando o portão, em formação, no alto atirando
     * ou no meio de uma batalha): outros sistemas (por exemplo "se soltar quando preso") devem deixá-lo em paz.
     */
    public static boolean holdsPosition(CivilianBody b) {
        long now = b.level().getGameTime();
        CombatState st = b.combat;
        return st.gateUntil > now || st.inFormation(now) || st.highSpot != null || now < st.battleUntil;
    }

    /** O combate tático decide para onde este corpo anda agora (não corre direto para o alvo). */
    public static boolean movesOnItsOwn(CivilianBody b) {
        return goal(b) != null;
    }

    /** Para onde andar e com que pressa ({@code [x, y, z, velocidade]}), ou nulo para a luta comum. */
    @Nullable
    static double[] goal(CivilianBody b) {
        if (!dev.aetherfall.lwe.core.LweConfig.COMBAT_TACTICS.get()) return null;
        CombatState st = b.combat;
        long now = b.level().getGameTime();
        LivingEntity t = b.getTarget();
        // Magia de área do nosso mago vai cair aqui: sai da zona, para o lado de onde veio (busca cobertura).
        MagicZones.Zone zone = MagicZones.inside(b);
        if (zone != null && !dev.aetherfall.lwe.magic.MageCombat.isMage(b)) {
            Vec3 out = b.position().subtract(zone.center()).multiply(1, 0, 1);
            if (out.lengthSqr() < 1e-3) out = new Vec3(1, 0, 0);
            Vec3 safe = zone.center().add(out.normalize().scale(zone.radius() + 2.5));
            return new double[] {safe.x, b.getY(), safe.z, 1.35};
        }
        // Ninguém fica embaixo do golem aliado: sai do espaço dele primeiro.
        Vec3 clear = GolemSupport.awayFromFriendly(b);
        if (clear != null) return new double[] {clear.x, clear.y, clear.z, 1.2};
        // Achou lugar alto (passarela do muro, torre, morro): sobe e fica lá atirando.
        if (st.highSpot != null && t != null && t.isAlive()) {
            Vec3 h = st.highSpot;
            if (b.distanceToSqr(h) < 0.7 * 0.7 || Math.abs(b.getY() - h.y) < 0.6 && sq(b.getX() - h.x) + sq(b.getZ() - h.z) < 0.6)
                return new double[] {b.getX(), b.getY(), b.getZ(), 0};
            return new double[] {h.x, h.y, h.z, 1.25};
        }
        // Atirador no alto (morro, muro) com o alvo ao alcance: fica lá em cima atirando, não desce para a formação.
        if (CombatRoles.ranged(b) && t != null && t.isAlive() && dev.aetherfall.lwe.sim.combat.HighGround.above(b.getY() - t.getY())
                && b.distanceToSqr(t) < sq(SquadArcher.range(b, t) + 2))
            return new double[] {b.getX(), b.getY(), b.getZ(), 0};
        if (st.inFormation(now) && st.flank) {
            // Indo pelo flanco: corre até o ponto de lado; chegou (ou o inimigo está colado), luta solto.
            if (b.distanceToSqr(st.slot) < 2.5 * 2.5 || t != null && t.isAlive() && b.distanceToSqr(t) < 3.5 * 3.5) {
                st.flankDone = true;
                st.clearOrder();
                return null;
            }
            return new double[] {st.slot.x, st.slot.y, st.slot.z, 1.3};
        }
        if (st.inFormation(now)) {
            Vec3 s = st.slot;
            // O lugar dele na formação é lá embaixo, mas ele já está no alto: fica e atira de cima.
            if (st.role == Formation.Role.RANGED && b.getY() - s.y >= 1.5) return new double[] {b.getX(), b.getY(), b.getZ(), 0};
            double d = Math.sqrt(b.distanceToSqr(s));
            // Na parede/roda, inimigo chegando perto do lugar (3 blocos): dá um passo, bate e volta. Mais longe que isso,
            // não sai correndo atrás dele: segura a formação.
            boolean fightingHere = t != null && t.isAlive() && t.distanceToSqr(s) < 3.2 * 3.2 && d < 2.5;
            if (fightingHere && st.role != Formation.Role.RANGED) return null;
            if (d < 0.6 && st.shape != Formation.WEDGE) return new double[] {s.x, s.y, s.z, 0}; // parado no lugar
            float speed = st.shape == Formation.RETREAT ? 0.8f : d > 5 ? 1.25f : 1.0f;
            return new double[] {s.x, s.y, s.z, speed};
        }
        if (t == null || !t.isAlive()) return null;
        if (CombatRoles.ranged(b)) {
            Vec3 keep = SquadArcher.keepDistance(b, t);
            return keep == null ? new double[] {b.getX(), b.getY(), b.getZ(), 0} : new double[] {keep.x, keep.y, keep.z, 1.1};
        }
        if (CombatRoles.style(b) == CombatStyle.SWARM) {
            Vec3 g = Brawlers.swarmGoal(b, t);
            if (g != null) return new double[] {g.x, g.y, g.z, 1.25};
        }
        return null;
    }

    private static double sq(double v) {
        return v * v;
    }

    /** Põe o destino na memória do cérebro (usado pelo comportamento {@code TacticalMove}). */
    public static void applyGoal(CivilianBody b) {
        double[] g = goal(b);
        if (g == null) return;
        if (g[3] <= 0) {
            BrainUtils.clearMemory(b, MemoryModuleType.WALK_TARGET);
            b.getNavigation().stop();
            // Parado no lugar: olha para onde a formação manda.
            if (b.getTarget() == null && b.combat.inFormation(b.level().getGameTime())) {
                b.setYHeadRot(b.combat.slotFace);
                b.setYBodyRot(b.combat.slotFace);
            }
            return;
        }
        BrainUtils.setMemory(b, MemoryModuleType.WALK_TARGET, new WalkTarget(new Vec3(g[0], g[1], g[2]), (float) g[3], 0));
    }
}
