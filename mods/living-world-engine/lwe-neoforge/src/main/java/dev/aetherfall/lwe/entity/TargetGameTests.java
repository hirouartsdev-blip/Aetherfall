package dev.aetherfall.lwe.entity;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.embodiment.EmbodimentManager;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;

/**
 * Vilarejo de teste 9: dois mineiros (que não lutam) ganharam um zumbi como alvo pelo aviso de um aliado e
 * ficaram parados dias olhando para ele. Quem não luta esquece o alvo.
 */
@GameTestHolder(LivingWorld.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TargetGameTests {
    private TargetGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void aWorkerDoesNotKeepAFightTarget(GameTestHelper h) {
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElseThrow();
        EmbodimentManager bodies = LweServer.get().flatMap(LweServer::embodiment).orElseThrow();
        Vec3 at = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, 2, 2)));
        Persona p = sim.createPersona("Mineiro", Key.lwe("villager"), Optional.of(Key.lwe("merchant_guild")),
                DimensionKeys.location(h.getLevel(), at), h.getLevel().getGameTime()).orElseThrow();
        if (!sim.assignProfession(p, Key.lwe("gatherer"))) throw new AssertionError("profissão recusada");
        // Um jogador perto, para o corpo não ser recolhido (sem ninguém olhando, o corpo volta à simulação).
        net.minecraft.server.level.ServerPlayer pl = h.makeMockServerPlayerInLevel();
        pl.moveTo(at.x + 1, at.y, at.z + 1);
        CivilianBody body = (CivilianBody) bodies.embody(h.getLevel(), p).orElseThrow();
        Zombie z = h.spawn(EntityType.ZOMBIE, new BlockPos(7, 2, 7));
        z.setNoAi(true);
        body.setTarget(z);
        body.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, z);
        h.succeedWhen(() -> {
            h.assertTrue(!body.isFighter(), "o coletor não luta");
            h.assertTrue(body.getTarget() == null, "o coletor ainda olha para o zumbi (removido " + body.isRemoved() + " ticks " + body.tickCount + " ai " + !body.isNoAi() + " atividade " + body.activity() + ")");
            h.assertTrue(body.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).isEmpty(), "o alvo ficou na memória");
            body.discard();
            z.discard();
            h.getLevel().removePlayerImmediately(pl, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
            sim.killPersona(p, 0);
            sim.personas().remove(p.id());
        });
    }
}
