package dev.aetherfall.lwe.combat;

import com.mojang.datafixers.util.Pair;
import dev.aetherfall.lwe.entity.CivilianBody;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.tslat.smartbrainlib.api.core.behaviour.ExtendedBehaviour;

import java.util.List;

/**
 * Comportamento de luta (no lugar de "correr até o alvo") para quem o combate tático guia: posição na formação,
 * distância do besteiro, ângulo no enxame Goblin. Só anda (navegação normal), nada de teleporte.
 */
public class TacticalMove extends ExtendedBehaviour<CivilianBody> {
    private static final List<Pair<MemoryModuleType<?>, MemoryStatus>> MEMORIES =
            List.of(Pair.of(MemoryModuleType.WALK_TARGET, MemoryStatus.REGISTERED));

    @Override
    protected List<Pair<MemoryModuleType<?>, MemoryStatus>> getMemoryRequirements() {
        return MEMORIES;
    }

    @Override
    protected boolean checkExtraStartConditions(ServerLevel level, CivilianBody body) {
        return CombatBrain.movesOnItsOwn(body);
    }

    @Override
    protected void start(CivilianBody body) {
        CombatBrain.applyGoal(body);
    }
}
