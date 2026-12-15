package dev.aetherfall.lwe.world;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Vila antiga entrando no sistema: o villager do jogo vira morador sem ganhar corpo duplicado. */
@GameTestHolder(LivingWorld.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AdoptionGameTests {
    private AdoptionGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 200, batch = "adoption")
    public static void anOldVillagerBecomesAResidentWithoutADuplicateBody(GameTestHelper h) {
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElseThrow();
        Vec3 c = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, 2, 4)));
        Settlement s = new Settlement(UUID.randomUUID(), "Vila Velha", Optional.of(Key.lwe("merchant_guild")),
                DimensionKeys.location(h.getLevel(), c), 16, List.of(), Optional.empty());
        sim.communities().addSettlement(s);
        Villager v = h.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos(3, 2, 3));
        v.setVillagerData(new VillagerData(VillagerType.PLAINS, VillagerProfession.FARMER, 2));
        var adopter = new VillageAdopter(h.getLevel().getServer(), sim, new dev.aetherfall.lwe.sim.time.BudgetScheduler());
        h.assertTrue(adopter.adoptVillager(s, v, h.getLevel().getGameTime()), "não adotou");
        h.assertFalse(adopter.adoptVillager(s, v, h.getLevel().getGameTime()), "adotou duas vezes");
        UUID pid = v.getPersistentData().getUUID(VillageAdopter.TAG);
        Persona p = sim.personas().get(pid).orElseThrow();
        h.assertTrue(s.residentList().contains(pid), "não virou morador");
        h.assertTrue(p.profession().equals(Optional.of(Key.lwe("farmer"))), "profissão: " + p.profession());
        h.assertTrue(sim.life().book().isNative(pid), "não ficou ligado ao villager");
        // Morreu o villager: morre a Persona (e vira túmulo da vila).
        v.die(h.getLevel().damageSources().generic());
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.living.LivingDeathEvent(v,
                h.getLevel().damageSources().generic()));
        h.assertFalse(p.alive(), "a Persona não morreu com o villager");
        h.assertTrue(sim.life().book().gravesOf(s.id()).size() == 1, "sem túmulo");
        sim.abandonSettlement(s);
        sim.personas().remove(pid);
        h.succeed();
    }
}
