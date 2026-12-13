package dev.aetherfall.lwe.build;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Estrada da porta até o centro da vila, num chão que sobe dois blocos, desviando de uma obra de jogador. */
@GameTestHolder(LivingWorld.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RoadGameTests {
    private static final int FLOOR = 2;
    private static final Key COBBLE = new Key("minecraft", "cobblestone");

    private RoadGameTests() {}

    @GameTest(template = "empty", batch = "roads")
    public static void aRoadClimbsWithStairsFromTheDoorToTheVillage(GameTestHelper h) {
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElseThrow();
        // Chão: perto da casa (z 3..8) na altura do piso; z=2 um bloco acima; z 0..1 dois acima.
        for (int x = 0; x < 9; x++) for (int z = 0; z < 9; z++) {
            int top = z >= 3 ? FLOOR - 1 : z == 2 ? FLOOR : FLOOR + 1;
            for (int y = 1; y < top; y++) h.setBlock(new BlockPos(x, y, z), Blocks.DIRT);
            h.setBlock(new BlockPos(x, top, z), Blocks.GRASS_BLOCK);
            h.setBlock(new BlockPos(x, top + 1, z), Blocks.SHORT_GRASS);
        }
        // Obra de jogador bem no meio do caminho reto: a estrada desvia e não toca nela.
        h.setBlock(new BlockPos(4, FLOOR + 2, 1), Blocks.OAK_PLANKS);

        Blueprint bp = BuildGameTests.hut();
        BlockPos o = h.absolutePos(new BlockPos(2, 0, 4));
        Building b = new Building(UUID.randomUUID(), Key.lwe("test_hut"), o.getX(), Building.UNSITED, o.getZ(), 0, 5, 5,
                bp.blocks().size(), bp.blocks().size(), Map.of(), Map.of(), Building.Stage.DONE, 0, 0, "");
        b.site(h.absolutePos(new BlockPos(0, FLOOR - 1, 0)).getY());
        BuildPlacer.prepare(h.getLevel(), bp, b);
        BuildPlacer.place(h.getLevel(), b, bp, 10_000, Budget.unlimited());
        h.assertBlockPresent(Blocks.OAK_DOOR, new BlockPos(4, FLOOR, 4));

        Vec3 c = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, FLOOR + 2, 0)));
        Settlement s = new Settlement(UUID.randomUUID(), "Vila da estrada", Optional.of(Key.lwe("merchant_guild")),
                DimensionKeys.location(h.getLevel(), c), 8, List.of(), Optional.empty());
        s.buildings().add(b);
        sim.communities().addSettlement(s);
        sim.stockIn(s, COBBLE, 5, StockReason.GATHERED, 0);

        RoadBuilder roads = new RoadBuilder(sim, k -> Optional.of(bp));
        for (int i = 0; i < 5 && !s.roaded().contains(b.id()); i++) roads.work(h.getLevel(), s, 100, 0);
        try {
            h.assertTrue(s.roaded().contains(b.id()), "a casa não ganhou caminho");
            h.assertTrue(s.roads().size() >= 4, "caminho curto demais: " + s.roads().size());
            int stairs = 0, paths = 0;
            for (long p : s.roads()) {
                BlockPos at = BlockPos.of(p);
                if (h.getLevel().getBlockState(at).is(Blocks.DIRT_PATH)) paths++;
                if (h.getLevel().getBlockState(at.above()).getBlock() instanceof StairBlock) stairs++;
                h.assertTrue(h.getLevel().getBlockState(at.above(2)).isAir(), "mato ou bloco em cima da estrada em " + h.relativePos(at));
            }
            h.assertTrue(paths >= 3, "pouca terra virou caminho: " + paths);
            h.assertTrue(stairs >= 1, "o chão sobe e não há escada");
            h.assertTrue(s.stockpile().count(COBBLE) == 5 - stairs, "cada escada gasta um pedregulho: " + s.stockpile().count(COBBLE));
            h.assertBlockPresent(Blocks.OAK_PLANKS, new BlockPos(4, FLOOR + 2, 1));
            h.assertBlockPresent(Blocks.OAK_DOOR, new BlockPos(4, FLOOR, 4));
            // Nenhum degrau maior que um bloco entre colunas vizinhas da estrada.
            for (long p : s.roads()) for (long q : s.roads()) {
                BlockPos a = BlockPos.of(p), d = BlockPos.of(q);
                if (Math.abs(a.getX() - d.getX()) + Math.abs(a.getZ() - d.getZ()) == 1)
                    h.assertTrue(Math.abs(a.getY() - d.getY()) <= 1, "degrau alto entre " + h.relativePos(a) + " e " + h.relativePos(d));
            }
            h.succeed();
        } finally {
            sim.abandonSettlement(s);
        }
    }
}
