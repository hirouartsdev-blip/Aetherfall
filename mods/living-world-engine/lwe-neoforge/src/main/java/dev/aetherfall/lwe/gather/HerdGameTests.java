package dev.aetherfall.lwe.gather;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.embodiment.EmbodimentManager;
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
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Criador com corpo põe a guia numa vaca selvagem e leva até o estábulo; ela entra no rebanho. */
@GameTestHolder(LivingWorld.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HerdGameTests {
    private static final int FLOOR = 2;
    private static final Key COW = new Key("minecraft", "cow");

    private HerdGameTests() {}

    private static WorldSim sim() {
        return LweServer.get().flatMap(LweServer::sim).orElseThrow();
    }

    private static EmbodimentManager bodies() {
        return LweServer.get().flatMap(LweServer::embodiment).orElseThrow();
    }

    // Lote próprio: roda sem outros testes ao lado (a vila deste teste não pode cobrir a de outro).
    @GameTest(template = "empty", timeoutTicks = 1600, batch = "herd")
    public static void aHerderLeadsAWildCowToThePen(GameTestHelper h) {
        h.getLevel().setDayTime(3000);
        WorldSim sim = sim();
        for (int x = 0; x < 9; x++) for (int z = 0; z < 9; z++) h.setBlock(new BlockPos(x, FLOOR - 1, z), Blocks.GRASS_BLOCK);
        Vec3 c = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, FLOOR, 4)));
        Settlement s = new Settlement(UUID.randomUUID(), "Vila do estábulo", Optional.of(Key.lwe("merchant_guild")),
                DimensionKeys.location(h.getLevel(), c), 16, List.of(), Optional.empty());
        sim.communities().addSettlement(s);
        // Estábulo pronto no canto (7,7): o centro dele é o lugar onde o criador solta o animal.
        BlockPos penAt = h.absolutePos(new BlockPos(7, FLOOR, 7));
        Building pen = new Building(UUID.randomUUID(), Key.lwe("plains_stable"), penAt.getX(), penAt.getY(), penAt.getZ(), 0,
                1, 1, 1, 0, Map.of(), Map.of(), Building.Stage.PLANNED, 0);
        pen.adminComplete();
        s.buildings().add(pen);
        s.farm().herdOrCreate(COW).enlarge(4);
        int before = s.farm().herdOrCreate(COW).adults();

        Vec3 at = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, FLOOR, 5)));
        Persona p = sim.createPersona("Criador", Key.lwe("villager"), s.faction(), DimensionKeys.location(h.getLevel(), at),
                h.getLevel().getGameTime()).orElseThrow();
        if (!sim.assignProfession(p, Key.lwe("herder"))) throw new AssertionError("profissão recusada");
        sim.moveIn(s, p);
        @SuppressWarnings("removal")
        ServerPlayer watcher = h.makeMockServerPlayerInLevel();
        Vec3 w = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(0, FLOOR, 8)));
        watcher.moveTo(w.x, w.y, w.z);
        CivilianBody body = (CivilianBody) bodies().embody(h.getLevel(), p).orElseThrow();
        Cow cow = h.spawn(EntityType.COW, new BlockPos(1, FLOOR, 1));
        h.succeedWhen(() -> {
            h.assertTrue(Herder.ownerOf(cow).filter(s.id()::equals).isPresent(),
                    "a vaca ainda não é da vila · guia " + cow.isLeashed() + " · criador em " + h.relativePos(body.blockPosition())
                            + " · alvo " + (body.captureTarget() == null ? "-" : "vaca"));
            h.assertTrue(!cow.isLeashed(), "o criador soltou a vaca no estábulo");
            h.assertTrue(cow.position().distanceToSqr(Vec3.atBottomCenterOf(penAt)) < 8 * 8, "a vaca está no estábulo");
            h.assertTrue(s.farm().herdOrCreate(COW).adults() == before + 1, "a vaca entrou no rebanho");
            body.discard();
            cow.discard();
            sim.killPersona(p, 0);
            sim.personas().remove(p.id());
            sim.abandonSettlement(s);
            h.getLevel().removePlayerImmediately(watcher, Entity.RemovalReason.DISCARDED);
        });
    }
}
