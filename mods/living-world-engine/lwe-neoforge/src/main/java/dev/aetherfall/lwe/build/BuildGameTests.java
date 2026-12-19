package dev.aetherfall.lwe.build;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.time.Budget;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Obras saindo do papel para o mundo: posição, rotação, ordem, e respeito às árvores e às construções. */
@GameTestHolder(LivingWorld.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BuildGameTests {
    /** Primeiro bloco livre acima do chão do modelo "empty". */
    private static final int FLOOR = 2;

    /** Cabana 5×3×5: piso de pedregulho, paredes de tábua, porta virada para o norte e uma tocha. */
    static Blueprint hut() {
        List<Blueprint.Block> solid = new ArrayList<>(), attached = new ArrayList<>();
        List<BlockPos> clear = new ArrayList<>();
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) solid.add(new Blueprint.Block(new BlockPos(x, 0, z), Blocks.COBBLESTONE.defaultBlockState(), null));
        BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
        for (int y = 1; y <= 2; y++) for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            boolean wall = x == 0 || z == 0 || x == 4 || z == 4;
            BlockPos p = new BlockPos(x, y, z);
            if (!wall) { clear.add(p); continue; }
            if (x == 2 && z == 0) {
                attached.add(new Blueprint.Block(p, door.setValue(DoorBlock.HALF, y == 1 ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER), null));
                continue;
            }
            solid.add(new Blueprint.Block(p, Blocks.OAK_PLANKS.defaultBlockState(), null));
        }
        attached.add(new Blueprint.Block(new BlockPos(2, 1, 2), Blocks.TORCH.defaultBlockState(), null));
        List<Blueprint.Block> all = new ArrayList<>(solid);
        all.addAll(attached);
        return new Blueprint(new Vec3i(5, 3, 5), all, clear);
    }

    /** O chão do modelo de teste é pedra lisa (bloco fabricado, a obra não troca): vira grama, como um campo. */
    static void meadow(GameTestHelper h) {
        for (int x = 0; x < 9; x++) for (int z = 0; z < 9; z++) h.setBlock(new BlockPos(x, FLOOR - 1, z), Blocks.GRASS_BLOCK);
    }

    static Building building(GameTestHelper h, Blueprint bp, int rotation, int done, int placed) {
        meadow(h);
        BlockPos o = h.absolutePos(new BlockPos(2, 0, 2));
        return new Building(UUID.randomUUID(), Key.lwe("test_hut"), o.getX(), Building.UNSITED, o.getZ(), rotation, 5, 5,
                bp.blocks().size(), done, Map.of(), Map.of(), Building.Stage.BUILDING, 0, placed, "");
    }

    @GameTest(template = "empty")
    public static void buildingRisesOnlyAsFarAsThePaperWork(GameTestHelper h) {
        Blueprint bp = hut();
        int steps = bp.blocks().size();
        // mato no lote: a obra limpa
        h.setBlock(new BlockPos(4, FLOOR, 4), Blocks.SHORT_GRASS);
        Building b = building(h, bp, 1, steps / 2, 0);
        var site = BuildPlacer.evaluate(h.getLevel(), bp, b.x(), b.z(), b.rotation());
        h.assertTrue(site.ok(), "lote plano e limpo serve: " + site.why());
        h.assertTrue(site.y() == h.absolutePos(new BlockPos(0, FLOOR - 1, 0)).getY(), "o piso fica no nível do chão: " + site.y());
        b.site(site.y());
        BuildPlacer.prepare(h.getLevel(), bp, b);
        int n = BuildPlacer.place(h.getLevel(), b, bp, 10_000, Budget.unlimited());
        h.assertTrue(n == steps / 2 && b.placed() == steps / 2, "pôs só o que a obra fez no papel: " + n);
        h.assertBlockPresent(Blocks.AIR, new BlockPos(4, FLOOR, 4)); // o mato saiu de dentro da casa
        // o resto da obra no papel: sobe até o fim
        b = new Building(b.id(), b.plan(), b.x(), b.y(), b.z(), b.rotation(), 5, 5, steps, steps, Map.of(), Map.of(),
                Building.Stage.DONE, 0, b.placed(), "");
        BuildPlacer.place(h.getLevel(), b, bp, 10_000, Budget.unlimited());
        h.assertTrue(b.placed() == steps, "terminou: " + b.placed() + "/" + steps);
        for (int x = 2; x <= 6; x++) for (int z = 2; z <= 6; z++) h.assertBlockPresent(Blocks.COBBLESTONE, new BlockPos(x, FLOOR - 1, z));
        // girada 90° no sentido horário: a porta (norte, no meio da parede de z=0) vai para leste, na parede de x=4
        BlockPos doorAt = new BuildPlacer.Placement(bp.size(), b).world(new BlockPos(2, 1, 0));
        BlockState door = h.getLevel().getBlockState(doorAt);
        h.assertTrue(door.is(Blocks.OAK_DOOR) && door.getValue(DoorBlock.FACING) == Direction.EAST
                && door.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER, "porta girada junto com a casa: " + door);
        h.assertTrue(h.getLevel().getBlockState(doorAt.above()).is(Blocks.OAK_DOOR), "as duas metades da porta");
        h.assertBlockPresent(Blocks.TORCH, new BlockPos(4, FLOOR, 4));
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void buildingNeverEatsTreesOrPlayerWork(GameTestHelper h) {
        Blueprint bp = hut();
        Building b = building(h, bp, 0, bp.blocks().size(), 0);
        // Árvore de verdade: tronco com copa (tronco solto sem folhas é pilar de alguém, não árvore).
        h.setBlock(new BlockPos(4, FLOOR, 4), Blocks.OAK_LOG);
        h.setBlock(new BlockPos(4, FLOOR + 1, 4), Blocks.OAK_LEAVES);
        var site = BuildPlacer.evaluate(h.getLevel(), bp, b.x(), b.z(), 0);
        h.assertTrue(!site.ok() && site.why().contains("árvore"), "árvore no lote: muda de lote — " + site.why());
        h.setBlock(new BlockPos(4, FLOOR, 4), Blocks.AIR);
        h.setBlock(new BlockPos(4, FLOOR + 1, 4), Blocks.AIR);
        h.setBlock(new BlockPos(2, FLOOR, 2), Blocks.CHEST);
        site = BuildPlacer.evaluate(h.getLevel(), bp, b.x(), b.z(), 0);
        h.assertTrue(!site.ok() && site.why().contains("construção"), "baú de alguém no lote: muda de lote — " + site.why());
        // Se a construção aparece depois do lote escolhido, a obra para antes dela e não a destrói.
        b.site(h.absolutePos(new BlockPos(0, FLOOR - 1, 0)).getY());
        BuildPlacer.place(h.getLevel(), b, bp, 10_000, Budget.unlimited());
        h.assertBlockPresent(Blocks.CHEST, new BlockPos(2, FLOOR, 2));
        h.assertTrue(!b.blocked().isEmpty() && b.placed() < b.done(), "obra parada com o motivo: " + b.blocked());
        h.succeed();
    }

    /**
     * Terreno desnivelado: um barranco de 2 blocos em 3 das 5 colunas do lote. A obra põe o piso na
     * altura do barranco, enche o vão embaixo do piso no lado baixo (nada flutuando) e cava o barranco
     * de dentro da casa. Depois disso o plano do terreno fica vazio (não fica mexendo para sempre).
     */
    @GameTest(template = "empty")
    public static void terrainIsLeveledSoNothingFloats(GameTestHelper h) {
        Blueprint bp = hut();
        Building b = building(h, bp, 0, bp.blocks().size(), 0);
        for (int x = 2; x <= 4; x++) for (int z = 0; z < 9; z++) {
            h.setBlock(new BlockPos(x, FLOOR, z), Blocks.DIRT);
            h.setBlock(new BlockPos(x, FLOOR + 1, z), Blocks.GRASS_BLOCK);
        }
        var site = BuildPlacer.evaluate(h.getLevel(), bp, b.x(), b.z(), 0);
        h.assertTrue(site.ok(), "barranco de 2 blocos serve: " + site.why());
        int floorY = h.absolutePos(new BlockPos(0, FLOOR + 1, 0)).getY();
        h.assertTrue(site.y() == floorY, "o piso fica na altura da maioria do chão (o barranco): " + site.y() + " ≠ " + floorY);
        b.site(site.y());
        BuildPlacer.prepare(h.getLevel(), bp, b);
        h.assertTrue(Terrain.plan(h.getLevel(), bp, b, 1000).isEmpty(), "terreno pronto: nada mais a mexer");
        BuildPlacer.place(h.getLevel(), b, bp, 10_000, Budget.unlimited());
        for (int x = 2; x <= 6; x++) for (int z = 2; z <= 6; z++) {
            h.assertBlockPresent(Blocks.COBBLESTONE, new BlockPos(x, FLOOR + 1, z));
            BlockState under = h.getLevel().getBlockState(h.absolutePos(new BlockPos(x, FLOOR, z)));
            h.assertTrue(!under.isAir() && !Terrain.open(under), "vão embaixo do piso em " + x + "," + z + ": " + under);
        }
        // Dentro da casa não sobra terra do barranco.
        h.assertBlockPresent(Blocks.AIR, new BlockPos(3, FLOOR + 2, 3));
        h.succeed();
    }

    /** Numa floresta de abeto, a cabana de carvalho sai de abeto: tábuas e porta trocadas, porta virada certa. */
    @GameTest(template = "empty")
    public static void regionalWoodSwapsOakForSpruce(GameTestHelper h) {
        Blueprint bp = hut();
        int steps = bp.blocks().size();
        meadow(h);
        BlockPos o = h.absolutePos(new BlockPos(2, 0, 2));
        Building b = new Building(UUID.randomUUID(), Key.lwe("test_hut"), o.getX(), Building.UNSITED, o.getZ(), 0, 5, 5,
                steps, steps, Map.of(), Map.of(), Building.Stage.DONE, 0, 0, "", java.util.Optional.of(new Key("minecraft", "spruce_log")));
        var site = BuildPlacer.evaluate(h.getLevel(), bp, b.x(), b.z(), b.rotation());
        h.assertTrue(site.ok(), "lote serve: " + site.why());
        b.site(site.y());
        BuildPlacer.prepare(h.getLevel(), bp, b);
        var woods = dev.aetherfall.lwe.core.LweServer.get().map(dev.aetherfall.lwe.core.LweServer::woodPalettes).orElseThrow();
        h.assertTrue(woods.items().containsKey(new Key("minecraft", "spruce_log")), "há paleta de abeto: " + woods.items().keySet());
        BuildPlacer.place(h.getLevel(), b, bp, 10_000, Budget.unlimited());
        h.assertTrue(b.placed() == steps, "terminou: " + b.placed() + "/" + steps);
        int spruce = 0;
        for (int x = 2; x <= 6; x++) for (int z = 2; z <= 6; z++) for (int y = FLOOR; y <= FLOOR + 1; y++) {
            BlockState st = h.getBlockState(new BlockPos(x, y, z));
            h.assertFalse(st.is(Blocks.OAK_PLANKS) || st.is(Blocks.OAK_DOOR), "sobrou carvalho em " + x + "," + y + "," + z + ": " + st);
            if (st.is(Blocks.SPRUCE_PLANKS)) spruce++;
        }
        h.assertTrue(spruce > 20, "paredes de abeto: " + spruce);
        BlockState door = h.getLevel().getBlockState(new BuildPlacer.Placement(bp.size(), b).world(new BlockPos(2, 1, 0)));
        h.assertTrue(door.is(Blocks.SPRUCE_DOOR) && door.getValue(DoorBlock.FACING) == Direction.NORTH, "porta de abeto virada certa: " + door);
        h.succeed();
    }

    /** Com um jogador olhando, só o construtor põe os blocos, um de cada vez, e só perto dele. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void watchedSiteNeedsABuilderNearby(GameTestHelper h) {
        Blueprint bp = hut();
        int steps = bp.blocks().size();
        meadow(h);
        BlockPos o = h.absolutePos(new BlockPos(2, 0, 2));
        Building b = new Building(UUID.randomUUID(), Key.lwe("test_hut"), o.getX(), Building.UNSITED, o.getZ(), 0, 5, 5,
                steps, steps, Map.of(), Map.of(), Building.Stage.DONE, 0, 0, "");
        var site = BuildPlacer.evaluate(h.getLevel(), bp, b.x(), b.z(), b.rotation());
        b.site(site.y());
        BuildPlacer.prepare(h.getLevel(), bp, b);
        var body = h.spawn(dev.aetherfall.lwe.entity.LweEntities.VILLAGER.get(), new BlockPos(0, FLOOR, 0));
        int n = BuildPlacer.placeByCrew(h.getLevel(), b, bp, List.of(body), Budget.unlimited());
        h.assertTrue(n == 1, "um construtor põe um bloco por passada: " + n);
        body.teleportTo(body.getX() + 40, body.getY(), body.getZ());
        int before = b.placed();
        int m = BuildPlacer.placeByCrew(h.getLevel(), b, bp, List.of(body), Budget.unlimited());
        h.assertTrue(m == 0 && b.placed() == before, "longe do bloco, não põe nada: " + m);
        h.succeed();
    }

    /** De noite cada um vai para uma cama: a cama só conta depois de estar no mundo (e na rotação certa). */
    @GameTest(template = "empty")
    public static void bedsCountOnlyOnceTheyAreInTheWorld(GameTestHelper h) {
        Blueprint base = hut();
        List<Blueprint.Block> blocks = new ArrayList<>(base.blocks());
        BlockState bed = Blocks.RED_BED.defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.FACING, Direction.SOUTH);
        blocks.add(new Blueprint.Block(new BlockPos(1, 1, 3), bed.setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD), null));
        blocks.add(new Blueprint.Block(new BlockPos(1, 1, 2), bed.setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.FOOT), null));
        Blueprint bp = new Blueprint(base.size(), blocks, base.clear());
        int steps = bp.blocks().size();
        Building b = building(h, bp, 2, steps - 2, 0);
        b.site(BuildPlacer.evaluate(h.getLevel(), bp, b.x(), b.z(), b.rotation()).y());
        BuildPlacer.prepare(h.getLevel(), bp, b);
        BuildPlacer.place(h.getLevel(), b, bp, 10_000, Budget.unlimited());
        h.assertTrue(BuildPlacer.beds(h.getLevel(), b, bp).isEmpty(), "cama ainda não colocada não conta");
        b = new Building(b.id(), b.plan(), b.x(), b.y(), b.z(), b.rotation(), 5, 5, steps, steps, Map.of(), Map.of(),
                Building.Stage.DONE, 0, b.placed(), "");
        BuildPlacer.place(h.getLevel(), b, bp, 10_000, Budget.unlimited());
        List<BlockPos> beds = BuildPlacer.beds(h.getLevel(), b, bp);
        h.assertTrue(beds.size() == 1, "uma cama na casa: " + beds);
        h.assertTrue(h.getLevel().getBlockState(beds.get(0)).getBlock() instanceof net.minecraft.world.level.block.BedBlock, "aponta para a cama de verdade");
        h.getLevel().removeBlock(beds.get(0), false);
        h.assertTrue(BuildPlacer.beds(h.getLevel(), b, bp).isEmpty(), "cama quebrada não conta");
        h.succeed();
    }

    /** Toca 5×4×5: piso, paredes e teto de pedregulho; vão de dentro e a passagem da porta no meio da frente (z = 0). */
    static Blueprint dugout() {
        List<Blueprint.Block> all = new ArrayList<>();
        List<BlockPos> clear = new ArrayList<>();
        for (int y = 0; y < 4; y++) for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            BlockPos p = new BlockPos(x, y, z);
            boolean inside = y >= 1 && y <= 2 && x >= 1 && x <= 3 && z >= 1 && z <= 3;
            boolean door = y >= 1 && y <= 2 && x == 2 && z == 0;
            if (inside || door) clear.add(p);
            else all.add(new Blueprint.Block(p, Blocks.COBBLESTONE.defaultBlockState(), null));
        }
        clear.sort(java.util.Comparator.<BlockPos>comparingInt(BlockPos::getY).reversed());
        return new Blueprint(new Vec3i(5, 4, 5), all, clear);
    }

    @GameTest(template = "empty")
    public static void caveHomeIsDugIntoARockFaceNotIntoAField(GameTestHelper h) {
        meadow(h);
        Blueprint bp = dugout();
        BlockPos o = h.absolutePos(new BlockPos(2, 0, 2));
        var flat = BuildPlacer.evaluateDugout(h.getLevel(), bp, o.getX(), o.getZ(), 0);
        h.assertFalse(flat.ok(), "campo aberto não é encosta");
        // Encosta de pedra de z = 2 para trás; na frente (z = 0 e 1) o campo continua.
        for (int x = 0; x < 9; x++) for (int z = 2; z < 9; z++) for (int y = FLOOR - 1; y <= FLOOR + 4; y++)
            h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        var site = BuildPlacer.evaluateDugout(h.getLevel(), bp, o.getX(), o.getZ(), 0);
        h.assertTrue(site.ok(), "porta para o campo e o resto na pedra serve: " + site.why());
        h.assertTrue(site.y() == h.absolutePos(new BlockPos(0, FLOOR - 1, 0)).getY(), "piso no nível do chão da frente: " + site.y());
        var backwards = BuildPlacer.evaluateDugout(h.getLevel(), bp, o.getX(), o.getZ(), 2);
        h.assertFalse(backwards.ok(), "porta virada para dentro da pedra não serve");
        Building b = new Building(UUID.randomUUID(), Key.lwe("test_dugout"), o.getX(), Building.UNSITED, o.getZ(), 0, 5, 5,
                bp.blocks().size(), bp.blocks().size(), Map.of(), Map.of(), Building.Stage.BUILDING, 0, 0, "");
        b.site(site.y());
        int carved = BuildPlacer.carve(h.getLevel(), bp, b, 10_000);
        h.assertTrue(carved == bp.clear().size(), "cavou o vão e a passagem da porta: " + carved);
        BuildPlacer.place(h.getLevel(), b, bp, 10_000, Budget.unlimited());
        h.assertTrue(b.placed() == bp.blocks().size(), "terminou: " + b.placed());
        h.assertBlockPresent(Blocks.AIR, new BlockPos(4, FLOOR, 4));
        h.assertBlockPresent(Blocks.AIR, new BlockPos(4, FLOOR + 1, 2)); // passagem da porta
        h.assertBlockPresent(Blocks.COBBLESTONE, new BlockPos(2, FLOOR, 4)); // parede
        h.assertBlockPresent(Blocks.COBBLESTONE, new BlockPos(4, FLOOR + 2, 4)); // teto
        h.assertBlockPresent(Blocks.STONE, new BlockPos(4, FLOOR + 3, 4)); // a rocha por cima ficou
        h.assertBlockPresent(Blocks.GRASS_BLOCK, new BlockPos(4, FLOOR - 1, 1)); // a frente não foi mexida
        h.succeed();
    }
}
