package dev.aetherfall.lwe.gather;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.embodiment.EmbodimentManager;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.economy.MineSite;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.work.Expedition;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Mineração com corpo: perto de um jogador, o grupo cava blocos de verdade e leva na carga. */
@GameTestHolder(LivingWorld.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MiningGameTests {
    private static final Key GUILD = Key.lwe("merchant_guild");
    private static final int FLOOR = 2;

    private MiningGameTests() {}

    private static WorldSim sim() {
        return LweServer.get().flatMap(LweServer::sim).orElseThrow();
    }

    private static EmbodimentManager bodies() {
        return LweServer.get().flatMap(LweServer::embodiment).orElseThrow();
    }

    // Lote próprio: sem outros testes ao lado (a vila de outro teste cobriria a mina, e um zumbi de lá assustaria os mineiros).
    @GameTest(template = "empty", timeoutTicks = 1600, batch = "mining")
    public static void minersDigRealStoneAndOreNextToTheSite(GameTestHelper h) {
        h.getLevel().setDayTime(18000); // meia-noite: mineram mesmo assim
        WorldSim sim = sim();
        for (int x = 0; x < 9; x++) for (int z = 0; z < 9; z++) h.setBlock(new BlockPos(x, FLOOR - 1, z), Blocks.STONE);
        // Paredão de pedra com um carvão exposto; o resto do lugar é ar.
        for (int x = 6; x <= 7; x++) for (int y = FLOOR; y <= FLOOR + 1; y++) for (int z = 2; z <= 6; z++) {
            h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
        }
        h.setBlock(new BlockPos(6, FLOOR, 4), Blocks.COAL_ORE);
        // Uma construção de jogador encostada na pedra: esse canto nunca é cavado.
        h.setBlock(new BlockPos(5, FLOOR, 6), Blocks.OAK_PLANKS);

        Vec3 home = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(-40, FLOOR, -40)));
        Settlement s = new Settlement(UUID.randomUUID(), "Vila mineira de teste", Optional.of(GUILD),
                DimensionKeys.location(h.getLevel(), home), 8, List.of(), Optional.empty());
        sim.communities().addSettlement(s);
        List<Persona> people = new ArrayList<>();
        List<CivilianBody> bodies = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            Vec3 at = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, FLOOR, 3 + i)));
            Persona p = sim.createPersona("Mineiro " + i, Key.lwe("villager"), s.faction(), DimensionKeys.location(h.getLevel(), at),
                    h.getLevel().getGameTime()).orElseThrow();
            if (!sim.assignProfession(p, Key.lwe("gatherer"))) throw new AssertionError("profissão recusada");
            sim.moveIn(s, p);
            people.add(p);
        }
        @SuppressWarnings("removal")
        ServerPlayer watcher = h.makeMockServerPlayerInLevel();
        Vec3 w = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1, FLOOR, 7)));
        watcher.moveTo(w.x, w.y, w.z);
        for (Persona p : people) bodies.add((CivilianBody) bodies().embody(h.getLevel(), p).orElseThrow());

        Vec3 at = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, FLOOR, 4)));
        MineSite site = new MineSite(DimensionKeys.location(h.getLevel(), at), 10, Map.of(Key.lwe("coal"), 1));
        Expedition e = sim.mining().send(s, site, h.getLevel().getGameTime()).orElseThrow(() -> new AssertionError("o grupo não saiu"));
        h.succeedWhen(() -> {
            sim.mining().advance(h.getLevel().getGameTime());
            h.assertTrue(e.phase() != Expedition.Phase.GO, "ainda indo para a mina");
            if (h.getBlockState(new BlockPos(6, FLOOR, 4)).is(Blocks.COAL_ORE)) {
                StringBuilder why = new StringBuilder("o carvão ainda está lá · fase " + e.phase() + " · carga " + e.haul());
                for (CivilianBody b : bodies) why.append(" · corpo em ").append(h.relativePos(b.blockPosition()))
                        .append(" alvo ").append(b.mineTarget() == null ? "-" : h.relativePos(b.mineTarget()))
                        .append(b.isAlive() ? "" : " (morto)").append(" nav ").append(b.getNavigation().isDone() ? "parado" : "andando");
                h.fail(why.toString());
            }
            h.assertTrue(e.haul().getOrDefault(Key.lwe("coal"), 0) >= 1, "o carvão não entrou na carga: " + e.haul());
            h.assertTrue(e.haul().getOrDefault(Key.lwe("stone"), 0) >= 1, "nenhuma pedra na carga: " + e.haul());
            h.assertBlockPresent(Blocks.OAK_PLANKS, new BlockPos(5, FLOOR, 6));
            h.assertBlockPresent(Blocks.STONE, new BlockPos(6, FLOOR, 6)); // encostada na tábua: fica
            for (CivilianBody b : bodies) b.discard();
            sim.mining().book().remove(e);
            for (Persona p : people) {
                sim.killPersona(p, 0);
                sim.personas().remove(p.id());
            }
            sim.abandonSettlement(s);
            h.getLevel().removePlayerImmediately(watcher, Entity.RemovalReason.DISCARDED);
        });
    }
}
