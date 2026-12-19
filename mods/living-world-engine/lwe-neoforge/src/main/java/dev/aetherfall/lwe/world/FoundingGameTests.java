package dev.aetherfall.lwe.world;

import dev.aetherfall.lwe.LivingWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Onde um povoado pode surgir sozinho: só terreno natural, firme e quase plano. */
@GameTestHolder(LivingWorld.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FoundingGameTests {
    private static final int FLOOR = 2;

    /** Um campo de grama de 33×33 em volta do meio do teste (o chão do modelo é pedra lisa, que não é natural). */
    static BlockPos meadow(GameTestHelper h) {
        BlockPos mid = h.absolutePos(new BlockPos(4, FLOOR, 4));
        for (int x = -16; x <= 16; x++) for (int z = -16; z <= 16; z++) {
            BlockPos g = mid.offset(x, -1, z);
            h.getLevel().setBlockAndUpdate(g, Blocks.GRASS_BLOCK.defaultBlockState());
            for (int y = 0; y < 6; y++) h.getLevel().setBlockAndUpdate(g.above(1 + y), Blocks.AIR.defaultBlockState());
        }
        return mid;
    }

    @GameTest(template = "empty", batch = "founding")
    public static void aMeadowServesButPlayerBuildingsDoNot(GameTestHelper h) {
        BlockPos mid = meadow(h);
        var ok = Founder.terrainWhyNot(h.getLevel(), mid);
        h.assertTrue(ok.isEmpty(), "campo de grama serve: " + ok.orElse(""));
        // Flor alta (como a lavanda do Biomes O' Plenty) é mato, não construção.
        h.getLevel().setBlock(mid.offset(6, 0, 6), Blocks.PEONY.defaultBlockState()
                .setValue(net.minecraft.world.level.block.DoublePlantBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER), 2);
        h.getLevel().setBlock(mid.offset(6, 1, 6), Blocks.PEONY.defaultBlockState()
                .setValue(net.minecraft.world.level.block.DoublePlantBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), 2);
        var flower = Founder.terrainWhyNot(h.getLevel(), mid);
        h.assertTrue(flower.isEmpty(), "flor alta no campo: " + flower.orElse(""));
        // Enfeites soltos do mundo (pedrinha, pedregulho musgoso de mod) não são construção.
        h.getLevel().setBlockAndUpdate(mid.offset(9, 0, -9), Blocks.MOSSY_COBBLESTONE.defaultBlockState());
        h.getLevel().setBlockAndUpdate(mid.offset(-9, 0, 9), Blocks.COBBLESTONE.defaultBlockState());
        var rocks = Founder.terrainWhyNot(h.getLevel(), mid);
        h.assertTrue(rocks.isEmpty(), "pedras soltas no campo: " + rocks.orElse(""));
        h.getLevel().setBlockAndUpdate(mid.offset(9, 0, -9), Blocks.AIR.defaultBlockState());
        h.getLevel().setBlockAndUpdate(mid.offset(-9, 0, 9), Blocks.AIR.defaultBlockState());
        // Plantação de trigo é de alguém.
        h.getLevel().setBlockAndUpdate(mid.offset(-10, -1, 0), Blocks.FARMLAND.defaultBlockState());
        h.getLevel().setBlockAndUpdate(mid.offset(-10, 0, 0), Blocks.WHEAT.defaultBlockState());
        var crop = Founder.terrainWhyNot(h.getLevel(), mid);
        h.assertTrue(crop.isPresent() && crop.get().startsWith("construção"), "plantação perto: " + crop.orElse("serviu"));
        h.getLevel().setBlockAndUpdate(mid.offset(-10, 0, 0), Blocks.AIR.defaultBlockState());
        h.getLevel().setBlockAndUpdate(mid.offset(-10, -1, 0), Blocks.GRASS_BLOCK.defaultBlockState());
        // Uma cerca de jogador a 10 blocos: não funda ali.
        h.getLevel().setBlockAndUpdate(mid.offset(10, 0, 0), Blocks.OAK_FENCE.defaultBlockState());
        var fence = Founder.terrainWhyNot(h.getLevel(), mid);
        h.assertTrue(fence.isPresent() && fence.get().startsWith("construção"), "cerca de jogador perto: " + fence.orElse("serviu"));
        h.getLevel().setBlockAndUpdate(mid.offset(10, 0, 0), Blocks.AIR.defaultBlockState());
        // Um morro de 8 blocos no meio: íngreme demais.
        for (int y = 0; y < 8; y++) h.getLevel().setBlockAndUpdate(mid.offset(2, y, 2), Blocks.DIRT.defaultBlockState());
        var steep = Founder.terrainWhyNot(h.getLevel(), mid);
        h.assertTrue(steep.isPresent() && steep.get().contains("íngreme"), "morro no meio: " + steep.orElse("serviu"));
        h.succeed();
    }

    /** Uma ruína carregada e sem jogador perto é ocupada por um grupo novo: a mesma vila, nenhuma vila a mais. */
    @GameTest(template = "empty", batch = "ruins")
    public static void aNewGroupMovesIntoTheRuins(GameTestHelper h) {
        var server = dev.aetherfall.lwe.core.LweServer.get().orElseThrow();
        var sim = server.sim().orElseThrow();
        // Jogadores de teste que outros testes (lotes anteriores) esqueceram no mundo contam como "jogador perto";
        // este lote roda sozinho, então tirá-los não atrapalha ninguém.
        for (var pl : java.util.List.copyOf(h.getLevel().players()))
            if (pl.getGameProfile().getName().startsWith("test-mock-player"))
                h.getLevel().removePlayerImmediately(pl, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
        var at = DimensionKeys.location(h.getLevel(), net.minecraft.world.phys.Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, 2, 4))));
        var ruin = new dev.aetherfall.lwe.sim.settlement.Settlement(java.util.UUID.randomUUID(), "Ruínas de teste", java.util.Optional.empty(),
                at, 32, java.util.List.of(), java.util.Optional.empty());
        ruin.setEmptySince(0);
        sim.communities().addSettlement(ruin);
        int before = sim.communities().settlements().size();
        try {
            var founder = server.founder().orElseThrow();
            long now = Founder.RUIN_MIN_AGE + 1;
            h.assertTrue(founder.ruins(now).contains(ruin), "a ruína não entrou na lista: " + founder.whyNotRuin(ruin, now).orElse("?"));
            var got = founder.occupy(h.getLevel(), ruin, dev.aetherfall.lwe.core.LweServer.foundingDefinitions(), now);
            h.assertTrue(got.isPresent() && got.get() == ruin, "ninguém ocupou a ruína: " + founder.lastReason());
            h.assertTrue(!ruin.abandoned() && ruin.faction().isPresent(), "a ruína não mudou de dono");
            h.assertTrue(!ruin.residentList().isEmpty(), "ninguém mora lá");
            h.assertTrue(sim.communities().settlements().size() == before, "apareceu vila a mais");
            h.succeed();
        } finally {
            for (var id : java.util.List.copyOf(ruin.residentList())) sim.personas().get(id).ifPresent(p -> { sim.killPersona(p, 0); sim.personas().remove(p.id()); });
            sim.abandonSettlement(ruin);
        }
    }
}
