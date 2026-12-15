package dev.aetherfall.lwe.build;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.beast.BeastWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.threat.ThreatBook;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** A vila repõe os blocos que a fera (ou a explosão) estragou, pagando do estoque, e nunca mexe no que é de outro. */
@GameTestHolder(LivingWorld.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RebuildGameTests {
    private static final int FLOOR = 2;
    private static final Key PLANKS = Key.of("minecraft", "oak_planks");

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void villageRebuildsBurnedWalls(GameTestHelper h) {
        var sim = LweServer.get().flatMap(LweServer::sim).orElseThrow();
        var beasts = BeastWorld.get().orElseThrow(() -> new AssertionError("módulo das feras não iniciou"));
        Blueprint bp = BuildGameTests.hut();
        int steps = bp.blocks().size();
        Building b = BuildGameTests.building(h, bp, 0, steps, 0);
        b = new Building(b.id(), Key.lwe("test_hut_rebuild"), b.x(), h.absolutePos(new BlockPos(0, FLOOR - 1, 0)).getY(), b.z(), 0, 5, 5,
                steps, steps, Map.of(), Map.of(), Building.Stage.DONE, 0, 0, "");
        BuildPlacer.place(h.getLevel(), b, bp, 10_000, Budget.unlimited());
        h.assertTrue(b.placed() == steps, "a cabana não ficou pronta");
        Vec3 home = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1, FLOOR, 1)));
        Settlement s = new Settlement(UUID.randomUUID(), "Vila queimada", Optional.of(Key.lwe("merchant_guild")),
                DimensionKeys.location(h.getLevel(), home), 16, List.of(), Optional.empty());
        s.buildings().add(b);
        sim.communities().addSettlement(s);
        sim.stockIn(s, PLANKS, 2, StockReason.ADMIN, 0);
        final Building hut = b;
        Rebuilder.blueprints = k -> k.equals(hut.plan()) ? Optional.of(bp) : Optional.empty();
        // A fera passou: três tábuas da parede sumiram, uma pegou fogo, e alguém pôs um baú no lugar de outra.
        // Paredes da cabana: x = 2 e x = 6 (oeste e leste), alturas FLOOR e FLOOR + 1.
        BlockPos w1 = new BlockPos(2, FLOOR, 3), w2 = new BlockPos(2, FLOOR, 4), w3 = new BlockPos(2, FLOOR, 5);
        BlockPos burning = new BlockPos(2, FLOOR + 1, 4), chest = new BlockPos(6, FLOOR, 4);
        for (BlockPos p : List.of(w1, w2, w3)) h.setBlock(p, Blocks.AIR);
        h.setBlock(burning, Blocks.FIRE);
        h.setBlock(chest, Blocks.CHEST);
        beasts.damaged(h.getLevel(), h.absolutePos(w2));
        var scar = beasts.threats().book().scars().stream().filter(x -> x.building().equals(hut.id())).findFirst()
                .orElseThrow(() -> new AssertionError("o estrago não marcou a construção"));
        long t0 = h.getLevel().getGameTime() / 20 * 20;
        for (int i = 0; i < 10; i++) beasts.rebuilder().step(scar, t0 + 20L * i);
        for (BlockPos p : List.of(w1, w2, w3, burning)) h.assertBlockPresent(Blocks.OAK_PLANKS, p);
        h.assertBlockPresent(Blocks.CHEST, chest); // o que é de outro fica
        h.assertTrue(s.stockpile().count(PLANKS) == 0, "as 2 tábuas do estoque foram usadas: " + s.stockpile().count(PLANKS));
        int owed = beasts.threats().repairsOf(s).stream().mapToInt(ThreatBook.Repair::itemsLeft).sum();
        h.assertTrue(owed == 2, "as outras 2 tábuas ficaram de dívida: " + owed);
        h.assertTrue(beasts.threats().book().scars().stream().noneMatch(x -> x.building().equals(hut.id())), "a marca não saiu depois do conserto");
        // A dívida é paga quando a tábua chega.
        sim.stockIn(s, PLANKS, 10, StockReason.ADMIN, 0);
        beasts.threats().repairDay(s, t0);
        h.assertTrue(beasts.threats().repairsOf(s).isEmpty() && s.stockpile().count(PLANKS) == 8, "dívida não foi paga");
        sim.communities().removeSettlement(s.id());
        Rebuilder.blueprints = k -> LweServer.get().flatMap(x -> x.blueprintBlocks(k));
        h.succeed();
    }
}
