package dev.aetherfall.lwe.entity.ai;

import com.mojang.datafixers.util.Pair;
import dev.aetherfall.lwe.entity.CivilianBody;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.memory.NearestVisibleLivingEntities;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.phys.Vec3;
import net.tslat.smartbrainlib.api.core.behaviour.ExtendedBehaviour;
import net.tslat.smartbrainlib.util.BrainUtils;

import java.util.List;

/**
 * Quem não anda armado foge de monstros por perto e de quem o atacou.
 * O perigo vem dos sensores (varredura a cada segundo), nunca de uma busca por tick.
 */
public class FleeDanger extends ExtendedBehaviour<CivilianBody> {
    private static final List<Pair<MemoryModuleType<?>, MemoryStatus>> MEMORIES = List.of(
            Pair.of(MemoryModuleType.WALK_TARGET, MemoryStatus.REGISTERED),
            Pair.of(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES, MemoryStatus.REGISTERED),
            Pair.of(MemoryModuleType.HURT_BY_ENTITY, MemoryStatus.REGISTERED));
    private static final double DANGER_RADIUS_SQR = 8 * 8;
    private static final double CREEPER_RADIUS_SQR = 12 * 12;

    private LivingEntity danger;

    public FleeDanger() {
        runForBetween(40, 80);
    }

    @Override
    protected List<Pair<MemoryModuleType<?>, MemoryStatus>> getMemoryRequirements() {
        return MEMORIES;
    }

    @Override
    protected boolean checkExtraStartConditions(ServerLevel level, CivilianBody body) {
        NearestVisibleLivingEntities seen = BrainUtils.getMemory(body, MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES);
        // Creeper: todo mundo foge, até o guarda (lutar de perto com ele matava os moradores), e de mais longe.
        if (seen != null) {
            danger = seen.findClosest(e -> e instanceof Creeper c && c.isAlive() && e.distanceToSqr(body) < CREEPER_RADIUS_SQR).orElse(null);
            if (danger != null) return true;
        }
        if (body.isFighter()) return false;
        danger = BrainUtils.getMemory(body, MemoryModuleType.HURT_BY_ENTITY);
        if (danger != null && danger.isAlive()) return true;
        if (seen == null) return false;
        // Fera grande (dragão, ciclope...): foge de mais longe.
        danger = seen.findClosest(e -> body.isThreat(e) && e.distanceToSqr(body) < radiusSqr(e)).orElse(null);
        return danger != null;
    }

    private static final double BEAST_RADIUS_SQR = 24 * 24;

    private static double radiusSqr(LivingEntity e) {
        return e != null && dev.aetherfall.lwe.beast.Beasts.family(e).isPresent() ? BEAST_RADIUS_SQR : DANGER_RADIUS_SQR;
    }

    @Override
    protected void start(CivilianBody body) {
        flee(body);
    }

    @Override
    protected void tick(CivilianBody body) {
        if (!BrainUtils.hasMemory(body, MemoryModuleType.WALK_TARGET)) flee(body);
    }

    private void flee(CivilianBody body) {
        Vec3 away = DefaultRandomPos.getPosAway(body, danger instanceof Creeper ? 16 : radiusSqr(danger) > DANGER_RADIUS_SQR ? 24 : 12, 6, danger.position());
        if (away == null) {
            // Sem ponto aleatório válido (área pequena ou cercada): corre em linha reta para longe.
            Vec3 dir = body.position().subtract(danger.position()).multiply(1, 0, 1);
            if (dir.lengthSqr() < 1e-4) dir = new Vec3(body.getRandom().nextDouble() - 0.5, 0, body.getRandom().nextDouble() - 0.5);
            away = body.position().add(dir.normalize().scale(8));
        }
        BrainUtils.setMemory(body, MemoryModuleType.WALK_TARGET, new WalkTarget(away, 1.3f, 0));
    }

    @Override
    protected boolean shouldKeepRunning(CivilianBody body) {
        double r = danger instanceof Creeper ? CREEPER_RADIUS_SQR : radiusSqr(danger);
        return danger != null && danger.isAlive() && danger.distanceToSqr(body) < r * 2;
    }

    @Override
    protected void stop(CivilianBody body) {
        danger = null;
        BrainUtils.clearMemory(body, MemoryModuleType.HURT_BY_ENTITY);
    }
}
