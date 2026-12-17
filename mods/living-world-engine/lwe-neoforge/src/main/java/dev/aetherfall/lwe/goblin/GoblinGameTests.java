package dev.aetherfall.lwe.goblin;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.goblin.GoblinParty;
import dev.aetherfall.lwe.sim.goblin.HomeClues;
import dev.aetherfall.lwe.sim.goblin.PrankService;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Festa Goblin dentro de um servidor de verdade: uma casinha de tábua com porta de madeira e cama, uma vila Goblin do
 * outro lado da arena e um jogador falso. Os Goblins vão a pé, um fica de porteiro, os outros entram pela porta, e a
 * casa termina igual (nenhum bloco a menos).
 */
@GameTestHolder(LivingWorld.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GoblinGameTests {
    private static final Key GOBLIN = Key.lwe("goblin");
    private static final int Y = 2;

    private GoblinGameTests() {}

    private static WorldSim sim() { return LweServer.get().flatMap(LweServer::sim).orElseThrow(); }

    private static PrankService svc() { return Goblins.service().orElseThrow(); }

    /** Casa 7x7 (de 20 a 26), porta no lado oeste em (20, 23), cama em (24, 23). Devolve as posições dos blocos da casa. */
    static List<BlockPos> house(GameTestHelper h) {
        List<BlockPos> blocks = new ArrayList<>();
        for (int x = 20; x <= 26; x++) for (int z = 20; z <= 26; z++) {
            boolean wall = x == 20 || x == 26 || z == 20 || z == 26;
            for (int y = Y; y <= Y + 2; y++) {
                if (!wall && y < Y + 2) continue;
                if (x == 20 && z == 23 && y < Y + 2) continue; // vão da porta
                BlockPos p = new BlockPos(x, y, z);
                h.setBlock(p, Blocks.OAK_PLANKS);
                blocks.add(h.absolutePos(p));
            }
        }
        BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.WEST);
        h.setBlock(new BlockPos(20, Y, 23), door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        h.setBlock(new BlockPos(20, Y + 1, 23), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        BlockState bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST);
        h.setBlock(new BlockPos(24, Y, 23), bed.setValue(BedBlock.PART, BedPart.FOOT));
        h.setBlock(new BlockPos(25, Y, 23), bed.setValue(BedBlock.PART, BedPart.HEAD));
        return blocks;
    }

    private static Settlement camp(GameTestHelper h) {
        Key faction = sim().definitions().allFactions().stream().filter(f -> f.accepts(GOBLIN)).map(f -> f.id()).findFirst().orElseThrow();
        Vec3 c = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, Y, 5)));
        Settlement s = new Settlement(UUID.randomUUID(), "Toca do Teste", Optional.of(faction), DimensionKeys.location(h.getLevel(), c),
                6, List.of(), Optional.empty());
        sim().communities().addSettlement(s);
        return s;
    }

    @GameTest(template = "arena", timeoutTicks = 2400, batch = "goblins_party")
    public static void goblinPartyWalksInThroughTheDoorAndLeavesTheHouseIntact(GameTestHelper h) {
        List<BlockPos> walls = house(h);
        Settlement s = camp(h);
        List<Persona> gobs = new ArrayList<>();
        long now = h.getLevel().getGameTime();
        for (int i = 0; i < 4; i++) {
            Persona p = sim().createPersona("Goblin Festeiro " + i, GOBLIN, s.faction(), s.center(), now).orElseThrow();
            sim().assignProfession(p, Key.lwe("gatherer"));
            sim().moveIn(s, p);
            gobs.add(p);
        }
        sim().stockIn(s, Key.of("minecraft", "bread"), 10, StockReason.ADMIN, now);
        @SuppressWarnings("removal") ServerPlayer pl = h.makeMockServerPlayerInLevel();
        Vec3 at = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(12, Y, 12)));
        pl.moveTo(at.x, at.y, at.z);
        // Pistas da casa: a cama (duas noites) e um baú.
        var bed = DimensionKeys.location(h.getLevel(), Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(24, Y, 23))));
        svc().clue(pl.getUUID(), bed, HomeClues.Kind.BED, now);
        svc().clue(pl.getUUID(), bed, HomeClues.Kind.BED, now);
        svc().clue(pl.getUUID(), bed, HomeClues.Kind.CHEST, now);
        var r = svc().start(pl.getUUID(), "Tester", true, GoblinParty.Kind.PARTY, true, now);
        if (!r.ok()) { cleanup(h, pl, s, gobs); h.fail(r.message()); return; }
        BlockPos doorAbs = h.absolutePos(new BlockPos(20, Y, 23));
        boolean[] partied = {false};
        h.onEachTick(() -> {
            GoblinParty p = svc().party().orElse(null);
            if (p != null && h.getTick() % 100 == 0) {
                StringBuilder sb = new StringBuilder();
                for (UUID id : p.members()) {
                    var b = LweServer.get().flatMap(LweServer::embodiment).flatMap(m -> m.body(id)).orElse(null);
                    var dd = Goblins.doorOf(p).orElse(null);
                    sb.append(b == null ? " sem-corpo" : " " + b.blockPosition().toShortString() + (dd != null && dd.floor().contains(b.blockPosition()) ? "[dentro]" : "")
                            + (p.doorman().filter(id::equals).isPresent() ? "[porteiro]" : ""));
                    if (dd != null && sb.length() < 200) sb.append(" (porta ").append(dd.door().toShortString()).append(" fora ").append(dd.outside().toShortString())
                            .append(" dentro ").append(dd.inside().toShortString()).append(")");
                }
                LivingWorld.LOG.info("Teste Goblin t={} fase {} porteiro {} corpos:{}", h.getTick(), p.phase(), p.doorman().isPresent(), sb);
            }
            if (p == null || partied[0] || p.phase() != GoblinParty.Phase.PARTY) return;
            var door = Goblins.doorOf(p).orElse(null);
            if (door == null) return;
            int inside = 0;
            boolean doormanAtDoor = false;
            for (UUID id : p.members()) {
                var b = LweServer.get().flatMap(LweServer::embodiment).flatMap(m -> m.body(id)).orElse(null);
                if (!(b instanceof CivilianBody cb)) continue;
                if (p.doorman().filter(id::equals).isPresent()) doormanAtDoor = cb.blockPosition().distSqr(door.outside()) <= 2;
                else if (door.floor().contains(cb.blockPosition())) inside++;
            }
            if (inside >= 2 && doormanAtDoor) {
                partied[0] = true;
                LivingWorld.LOG.info("Teste Goblin: {} Goblins dentro, porteiro na porta {}; encerrando a festa", inside, door.door().toShortString());
                svc().stop(h.getLevel().getGameTime());
            }
        });
        h.succeedWhen(() -> {
            if (!partied[0]) throw new net.minecraft.gametest.framework.GameTestAssertException("a festa ainda não começou de verdade");
            GoblinParty p = svc().party().orElse(null);
            // Todos saíram da casa.
            if (p != null) for (UUID id : p.members()) {
                var b = LweServer.get().flatMap(LweServer::embodiment).flatMap(m -> m.body(id)).orElse(null);
                if (b != null && b.getX() > h.absolutePos(new BlockPos(20, Y, 20)).getX())
                    throw new net.minecraft.gametest.framework.GameTestAssertException("ainda tem Goblin dentro da casa");
            }
            for (BlockPos w : walls)
                if (!h.getLevel().getBlockState(w).is(Blocks.OAK_PLANKS)) throw new net.minecraft.gametest.framework.GameTestAssertException("bloco da casa sumiu em " + w);
            if (!(h.getLevel().getBlockState(doorAbs).getBlock() instanceof DoorBlock))
                throw new net.minecraft.gametest.framework.GameTestAssertException("a porta sumiu");
            if (h.getLevel().getBlockState(doorAbs).getValue(DoorBlock.OPEN))
                throw new net.minecraft.gametest.framework.GameTestAssertException("a porta ficou aberta");
            cleanup(h, pl, s, gobs);
        });
    }

    static void cleanup(GameTestHelper h, ServerPlayer pl, Settlement s, List<Persona> gobs) {
        svc().forget();
        PartyBody.tidyAll();
        for (Persona p : gobs) {
            LweServer.get().flatMap(LweServer::embodiment).flatMap(m -> m.body(p.id())).ifPresent(Entity::discard);
            sim().killPersona(p, 0);
            sim().personas().remove(p.id());
        }
        sim().abandonSettlement(s);
        h.getLevel().removePlayerImmediately(pl, Entity.RemovalReason.DISCARDED);
    }
}
