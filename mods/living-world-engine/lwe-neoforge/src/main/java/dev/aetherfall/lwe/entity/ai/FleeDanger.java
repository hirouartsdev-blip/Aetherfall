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
        if (body.isFighter()) return false;
        danger = BrainUtils.getMemory(body, MemoryModuleType.HURT_BY_ENTITY);
        if (danger != null && danger.isAlive()) return true;
        NearestVisibleLivingEntities seen = BrainUtils.getMemory(body, MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES);
        if (seen == null) return false;
        danger = seen.findClosest(e -> body.isThreat(e) && e.distanceToSqr(body) < DANGER_RADIUS_SQR).orElse(null);
        return danger != null;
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
        Vec3 away = DefaultRandomPos.getPosAway(body, 12, 6, danger.position());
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
        return danger != null && danger.isAlive() && danger.distanceToSqr(body) < DANGER_RADIUS_SQR * 2;
    }

    @Override
    protected void stop(CivilianBody body) {
        danger = null;
        BrainUtils.clearMemory(body, MemoryModuleType.HURT_BY_ENTITY);
    }
}
