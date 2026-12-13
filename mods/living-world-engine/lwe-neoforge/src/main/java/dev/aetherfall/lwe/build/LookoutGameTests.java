package dev.aetherfall.lwe.build;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** O guarda sobe na torre e de lá vê o que voa alto e longe. */
@GameTestHolder(LivingWorld.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LookoutGameTests {
    private static final int FLOOR = 2;

    private LookoutGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 600, batch = "lookout")
    public static void theGuardClimbsTheTowerAndSpotsAFlyer(GameTestHelper h) {
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElseThrow();
        var bodies = LweServer.get().flatMap(LweServer::embodiment).orElseThrow();
        // Torre 3×3 de pedregulho, 6 blocos de altura.
        for (int x = 4; x <= 6; x++) for (int z = 4; z <= 6; z++) for (int y = FLOOR - 1; y <= FLOOR + 5; y++)
            h.setBlock(new BlockPos(x, y, z), Blocks.COBBLESTONE);
        BlockPos o = h.absolutePos(new BlockPos(4, FLOOR - 1, 4));
        Building b = new Building(UUID.randomUUID(), Key.lwe("pillager_watchtower"), o.getX(), o.getY(), o.getZ(), 0, 3, 3,
                1, 1, Map.of(), Map.of(), Building.Stage.DONE, 0, 1, "");
        var t = Lookout.top(h.getLevel(), b, 7).orElseThrow(() -> new AssertionError("não achou o topo da torre"));
        Vec3 top = t[0], base = t[1];
        h.assertTrue(Math.abs(top.y - h.absolutePos(new BlockPos(0, FLOOR + 6, 0)).getY()) < 0.01, "topo na altura errada: " + top);

        Vec3 home = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1, FLOOR, 1)));
        Settlement s = new Settlement(UUID.randomUUID(), "Vila da torre", Optional.of(Key.lwe("merchant_guild")),
                DimensionKeys.location(h.getLevel(), home), 16, List.of(), Optional.empty());
        sim.communities().addSettlement(s);
        Persona p = sim.createPersona("Vigia", Key.lwe("villager"), s.faction(), DimensionKeys.location(h.getLevel(), home),
                h.getLevel().getGameTime()).orElseThrow();
        if (!sim.assignProfession(p, Key.lwe("guard"))) throw new AssertionError("profissão de guarda recusada");
        sim.moveIn(s, p);
        @SuppressWarnings("removal")
        ServerPlayer watcher = h.makeMockServerPlayerInLevel();
        watcher.moveTo(home.x, home.y, home.z);
        CivilianBody guard = (CivilianBody) bodies.embody(h.getLevel(), p).orElseThrow();
        Lookout l = new Lookout(sim);
        Mob[] flyer = new Mob[1];
        h.onEachTick(() -> {
            if (guard.isAlive()) l.step(guard, top, base, s, h.getLevel().getGameTime());
        });
        h.succeedWhen(() -> {
            h.assertTrue(guard.isFighter(), "o vigia não é guarda");
            h.assertTrue(guard.position().distanceToSqr(top) < 0.5, "o vigia não chegou no alto: " + h.relativeVec(guard.position()) + " → "
                    + h.relativeVec(top) + " · pé da torre " + h.relativeVec(base) + " · posto " + guard.onDuty() + " · corda " + guard.onRope()
                    + " · sem gravidade " + guard.isNoGravity());
            h.assertTrue(guard.getMainHandItem().is(net.minecraft.world.item.Items.SPYGLASS), "no alto sem luneta na mão");
            if (flyer[0] == null) {
                flyer[0] = EntityType.PHANTOM.create(h.getLevel());
                flyer[0].moveTo(top.x + 30, top.y + 25, top.z);
                flyer[0].setNoAi(true);
                h.getLevel().addFreshEntity(flyer[0]);
            }
            l.scan(h.getLevel(), s, guard, top, h.getLevel().getGameTime());
            h.assertTrue(l.alertOf(s, h.getLevel().getGameTime()).isPresent(), "o vigia não viu o phantom a 39 blocos (vivo " + flyer[0].isAlive() + ", no mundo " + flyer[0].isAddedToLevel() + ")");
            flyer[0].discard();
            Lookout.spyglass(guard, false);
            h.assertTrue(!guard.getMainHandItem().is(net.minecraft.world.item.Items.SPYGLASS), "não devolveu a arma");
            guard.setClimb(null);
            guard.setDuty(null, null);
            guard.discard();
            sim.killPersona(p, 0);
            sim.personas().remove(p.id());
            sim.abandonSettlement(s);
            h.getLevel().removePlayerImmediately(watcher, Entity.RemovalReason.DISCARDED);
        });
    }
}
