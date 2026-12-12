package dev.aetherfall.lwe.gather;

import dev.aetherfall.lwe.LivingWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Corte de árvores: só árvore natural, longe de construção, e sempre com replantio. */
@GameTestHolder(LivingWorld.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TreeGameTests {
    private static final int FLOOR = 2;

    /** Campo de grama com um carvalho no meio: tronco de 4 e copa gerada (folhas não persistentes). */
    static BlockPos oak(GameTestHelper h, boolean playerLeaves) {
        for (int x = 0; x < 9; x++) for (int z = 0; z < 9; z++) h.setBlock(new BlockPos(x, FLOOR - 1, z), Blocks.GRASS_BLOCK);
        for (int y = 0; y < 4; y++) h.setBlock(new BlockPos(4, FLOOR + y, 4), Blocks.OAK_LOG);
        for (int x = 3; x <= 5; x++) for (int z = 3; z <= 5; z++) for (int y = 2; y <= 4; y++) {
            if (x == 4 && z == 4 && y < 4) continue;
            h.setBlock(new BlockPos(x, FLOOR + y, z), Blocks.OAK_LEAVES.defaultBlockState()
                    .setValue(LeavesBlock.PERSISTENT, playerLeaves).setValue(LeavesBlock.DISTANCE, 1));
        }
        return h.absolutePos(new BlockPos(4, FLOOR, 4));
    }

    @GameTest(template = "empty")
    public static void naturalTreeIsFelledAndReplanted(GameTestHelper h) {
        BlockPos base = oak(h, false);
        var tree = Trees.at(h.getLevel(), base);
        h.assertTrue(tree.isPresent(), "carvalho natural reconhecido");
        h.assertTrue(tree.get().wood().size() == 4 && tree.get().leaves().size() >= 20, "tronco e copa: " + tree.get().wood().size() + "/" + tree.get().leaves().size());
        h.assertTrue(tree.get().log().path().equals("oak_log"), "dá tronco de carvalho");
        int logs = Trees.fellAndReplant(h.getLevel(), tree.get());
        h.assertTrue(logs == 4, "4 troncos: " + logs);
        h.assertBlockPresent(Blocks.OAK_SAPLING, new BlockPos(4, FLOOR, 4));
        for (int y = 1; y < 4; y++) h.assertBlockPresent(Blocks.AIR, new BlockPos(4, FLOOR + y, 4));
        h.assertBlockPresent(Blocks.AIR, new BlockPos(3, FLOOR + 3, 3)); // a copa foi junto
        h.assertTrue(h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                new net.minecraft.world.phys.AABB(base).inflate(8)).isEmpty(), "nenhum item no chão: a madeira já está no estoque");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void playerTreesAndYardsAreLeftAlone(GameTestHelper h) {
        BlockPos base = oak(h, true);
        h.assertTrue(Trees.at(h.getLevel(), base).isEmpty(), "folhas postas por jogador: não é floresta");
        base = oak(h, false);
        h.setBlock(new BlockPos(6, FLOOR, 7), Blocks.OAK_FENCE);
        h.assertTrue(Trees.at(h.getLevel(), base).isEmpty(), "cerca a 3 blocos: árvore de quintal, protegida");
        h.setBlock(new BlockPos(6, FLOOR, 7), Blocks.AIR);
        h.assertTrue(Trees.at(h.getLevel(), base).isPresent(), "sem a cerca, volta a ser árvore da floresta");
        h.succeed();
    }
}
