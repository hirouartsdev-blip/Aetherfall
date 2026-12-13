package dev.aetherfall.lwe.gather;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.embodiment.EmbodimentManager;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.entity.NpcBobber;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** O pescador vai até a beira do lago, lança a linha, a boia cai na água e o peixe vai para o estoque da vila. */
@GameTestHolder(LivingWorld.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FishingGameTests {
    private static final int FLOOR = 2;

    private FishingGameTests() {}

    private static String probe(GameTestHelper h, int x, int z) {
        BlockPos a = h.absolutePos(new BlockPos(x, FLOOR, z));
        var l = h.getLevel();
        int ws = l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, a.getX(), a.getZ());
        int mb = l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, a.getX(), a.getZ());
        BlockPos top = new BlockPos(a.getX(), ws - 1, a.getZ());
        return "(" + x + "," + z + ") chão rel " + (FLOOR - 1) + " abs " + (a.getY() - 1) + " ws " + ws + " mb " + mb + " topo " + l.getBlockState(top)
                + " fonte " + l.getFluidState(top).isSource() + " chunk " + l.hasChunk(a.getX() >> 4, a.getZ() >> 4);
    }

    @GameTest(template = "empty", timeoutTicks = 1200, batch = "fishing")
    public static void aFisherCastsIntoTheLakeAndBringsFishHome(GameTestHelper h) {
        h.getLevel().setDayTime(3000);
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElseThrow();
        EmbodimentManager bodies = LweServer.get().flatMap(LweServer::embodiment).orElseThrow();
        int biteMin = Fisher.biteMin, biteMax = Fisher.biteMax;
        Fisher.biteMin = 20;
        Fisher.biteMax = 40;
        // Margem de grama (x 0..3) e um lago (x 4..9), tudo no mesmo nível.
        for (int x = 0; x < 10; x++)
            for (int z = 0; z < 9; z++) {
                h.setBlock(new BlockPos(x, FLOOR - 2, z), Blocks.STONE);
                h.setBlock(new BlockPos(x, FLOOR - 1, z), x < 4 ? Blocks.GRASS_BLOCK : Blocks.WATER);
            }
        Vec3 c = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1, FLOOR, 4)));
        Settlement s = new Settlement(UUID.randomUUID(), "Vila do lago", Optional.of(Key.lwe("merchant_guild")),
                DimensionKeys.location(h.getLevel(), c), 8, List.of(), Optional.empty());
        sim.communities().addSettlement(s);
        Vec3 at = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1, FLOOR, 2)));
        Persona p = sim.createPersona("Pescador", Key.lwe("villager"), s.faction(), DimensionKeys.location(h.getLevel(), at),
                h.getLevel().getGameTime()).orElseThrow();
        if (!sim.assignProfession(p, Key.lwe("fisher"))) throw new AssertionError("profissão recusada");
        sim.moveIn(s, p);
        @SuppressWarnings("removal")
        ServerPlayer watcher = h.makeMockServerPlayerInLevel();
        Vec3 w = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(0, FLOOR, 8)));
        watcher.moveTo(w.x, w.y, w.z);
        CivilianBody body = (CivilianBody) bodies.embody(h.getLevel(), p).orElseThrow();
        boolean[] sawBobberInWater = {false}, sawRod = {false};
        h.onEachTick(() -> {
            AABB box = new AABB(h.absolutePos(BlockPos.ZERO)).inflate(16);
            for (NpcBobber b : h.getLevel().getEntitiesOfClass(NpcBobber.class, box))
                if (b.owner() == body && b.inWater()) sawBobberInWater[0] = true;
            if (body.getMainHandItem().is(Items.FISHING_ROD) && body.hands() == CivilianBody.HANDS_FISH) sawRod[0] = true;
        });
        h.succeedWhen(() -> {
            int fish = s.stockpile().count(new Key("minecraft", "cod")) + s.stockpile().count(new Key("minecraft", "salmon"))
                    + s.stockpile().count(new Key("minecraft", "tropical_fish")) + s.stockpile().count(new Key("minecraft", "pufferfish"));
            int anything = s.stockpile().total();
            h.assertTrue(sawRod[0], "o pescador não segurou a vara na pose de pesca · em " + h.relativePos(body.blockPosition())
                    + " · atividade " + body.activity().orElse(null) + " · trabalho " + sim.workNow(p, h.getLevel().getGameTime()).orElse(null)
                    + " · pesca " + (body.fishing == null ? "-" : "fase " + body.fishing.phase + " em " + h.relativePos(body.fishing.spot.stand()))
                    + " · lugares " + Fisher.search(h.getLevel(), BlockPos.containing(c), 32).size() + " · " + probe(h, 5, 4) + " · " + probe(h, 3, 4));
            h.assertTrue(sawBobberInWater[0], "a boia não caiu na água");
            h.assertTrue(anything > 0, "nada foi pescado para o estoque");
            Fisher.biteMin = biteMin;
            Fisher.biteMax = biteMax;
            Fisher.stop(body);
            body.discard();
            sim.killPersona(p, 0);
            sim.personas().remove(p.id());
            sim.abandonSettlement(s);
            h.getLevel().removePlayerImmediately(watcher, Entity.RemovalReason.DISCARDED);
        });
    }
}
