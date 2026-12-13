package dev.aetherfall.lwe.entity.ai;

import com.mojang.datafixers.util.Pair;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.life.Activity;
import dev.aetherfall.lwe.sim.life.ProfessionDef;
import dev.aetherfall.lwe.sim.life.WorkKind;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.tslat.smartbrainlib.api.core.behaviour.ExtendedBehaviour;
import net.tslat.smartbrainlib.util.BrainUtils;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Um passo da rotina: pergunta à simulação o que a Persona deve fazer agora e escolhe para onde
 * andar. Roda de tempos em tempos (não a cada tick) e só define o destino; quem anda é o
 * MoveToWalkTarget.
 *
 * <p>No trabalho, o coletor que recebeu uma árvore ({@link CivilianBody#treeTarget()}) vai até ela,
 * trabalha uns segundos e a derruba (com replantio, ver {@code WoodCutter}). Os outros ofícios vão até
 * o seu posto e fazem a animação de trabalho; o que produzem é contado pela simulação.
 */
public class RoutineStep extends ExtendedBehaviour<CivilianBody> {
    private static final List<Pair<MemoryModuleType<?>, MemoryStatus>> MEMORIES =
            List.of(Pair.of(MemoryModuleType.WALK_TARGET, MemoryStatus.REGISTERED));

    public RoutineStep() {
        cooldownForBetween(40, 80);
    }

    @Override
    protected List<Pair<MemoryModuleType<?>, MemoryStatus>> getMemoryRequirements() {
        return MEMORIES;
    }

    @Override
    protected boolean checkExtraStartConditions(ServerLevel level, CivilianBody body) {
        return body.persona().isPresent();
    }

    @Override
    protected void start(ServerLevel level, CivilianBody body, long gameTime) {
        WorldSim sim = body.sim().orElse(null);
        Persona p = body.persona().orElse(null);
        if (sim == null || p == null) return;
        // Numa tropa de guerra, a rotina é marchar até o alvo (ou voltar para casa); quem luta é o alvo da IA.
        var band = sim.war().bandOf(p.id());
        if (band.isPresent()) {
            body.setActivity(Activity.WORK);
            if (body.getTarget() != null) return;
            sim.war().objective(band.get()).ifPresent(dest -> {
                Vec3 to = new Vec3(dest.x(), dest.y(), dest.z());
                if (band.get().phase() == dev.aetherfall.lwe.sim.war.Warband.Phase.BATTLE) {
                    walk(body, level, random(body, to, 10), 0.9f); // espalha-se pela vila procurando inimigos
                } else {
                    // Anda em etapas de até 24 blocos para o caminho caber no alcance do pathfinding.
                    Vec3 d = to.subtract(body.position());
                    double len = Math.sqrt(d.x * d.x + d.z * d.z);
                    Vec3 step = len <= 24 ? to : body.position().add(d.x / len * 24, 0, d.z / len * 24);
                    walk(body, level, step, 0.85f);
                }
            });
            return;
        }
        Activity activity = sim.activityOf(p, gameTime);
        body.setActivity(activity);

        Optional<Settlement> home = sim.homeOf(p);
        Vec3 anchor = home.map(s -> new Vec3(s.center().x(), s.center().y(), s.center().z())).orElse(body.position());
        double radius = home.map(Settlement::radius).orElse(12);
        if (activity == Activity.WORK && body.treeTarget() != null) {
            chop(body, level, gameTime);
            return;
        }
        if (anchor.distanceToSqr(body.position()) > radius * radius * 1.5) {
            walk(body, level, anchor, 0.9f); // longe de casa: volta
            return;
        }
        switch (activity) {
            case SLEEP -> goTo(body, level, spot(p.id(), anchor, radius * 0.35, 1), 0.6f);
            case EAT -> {
                if (!body.isEating() && p.needs().hunger() > 0.1f && sim.eat(p, gameTime) > 0) {
                    body.getNavigation().stop();
                    body.startEating(80);
                }
            }
            case WORK -> {
                WorkKind kind = body.profession().map(ProfessionDef::work).orElse(WorkKind.HAUL);
                if (kind == WorkKind.PATROL) walk(body, level, random(body, anchor, radius), 0.6f);
                else goTo(body, level, spot(p.id(), anchor, radius * 0.6, 2), 0.7f);
            }
            case LEISURE -> {
                if (body.getRandom().nextBoolean()) walk(body, level, random(body, anchor, radius * 0.5), 0.5f);
            }
        }
    }

    /** Segundos de machado antes de a árvore cair (2 passos de rotina, no mínimo). */
    static final long CHOP_TICKS = 60;

    private static void chop(CivilianBody body, ServerLevel level, long now) {
        BlockPos t = body.treeTarget();
        double dx = t.getX() + 0.5 - body.getX(), dz = t.getZ() + 0.5 - body.getZ();
        if (dx * dx + dz * dz > 9) {
            walk(body, level, Vec3.atBottomCenterOf(t), 0.75f);
            return;
        }
        body.getNavigation().stop();
        body.getLookControl().setLookAt(Vec3.atCenterOf(t.above()));
        if (body.choppingSince() < 0) {
            body.startChopping(now);
            body.triggerAnim("action", "attack");
            return;
        }
        body.triggerAnim("action", "attack");
        if (now - body.choppingSince() >= CHOP_TICKS) {
            dev.aetherfall.lwe.core.LweServer.get().flatMap(dev.aetherfall.lwe.core.LweServer::woodCutter)
                    .ifPresentOrElse(w -> w.fellBy(body, t), body::clearTreeTarget);
        }
    }

    /** Vai até o ponto, se ainda não estiver perto dele. */
    private static void goTo(CivilianBody body, ServerLevel level, Vec3 target, float speed) {
        if (target.distanceToSqr(body.position()) > 4) walk(body, level, target, speed);
        else body.getNavigation().stop();
    }

    private static void walk(CivilianBody body, ServerLevel level, Vec3 target, float speed) {
        BlockPos column = BlockPos.containing(target);
        // Nunca consultar a altura de um chunk descarregado: isso o carregaria (regra 16).
        if (!level.hasChunk(column.getX() >> 4, column.getZ() >> 4)) return;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
        BrainUtils.setMemory(body, MemoryModuleType.WALK_TARGET, new WalkTarget(new Vec3(target.x, y, target.z), speed, 1));
    }

    /** Ponto fixo de cada Persona no assentamento (onde dorme, onde trabalha). */
    static Vec3 spot(UUID persona, Vec3 anchor, double radius, int salt) {
        long h = persona.getMostSignificantBits() * 31 + persona.getLeastSignificantBits() + salt * 0x9E3779B97F4A7C15L;
        double angle = (h & 0xFFFF) / 65536.0 * Math.PI * 2;
        double dist = 3 + ((h >>> 16) & 0xFFFF) / 65536.0 * Math.max(1, radius - 3);
        return anchor.add(Math.cos(angle) * dist, 0, Math.sin(angle) * dist);
    }

    private static Vec3 random(CivilianBody body, Vec3 anchor, double radius) {
        double angle = body.getRandom().nextDouble() * Math.PI * 2;
        double dist = body.getRandom().nextDouble() * radius;
        return anchor.add(Math.cos(angle) * dist, 0, Math.sin(angle) * dist);
    }
}
