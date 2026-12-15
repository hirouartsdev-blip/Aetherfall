package dev.aetherfall.lwe.life;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.CivilianBody;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Cemitério e crianças (item 2.2), num servidor de verdade. */
@GameTestHolder(LivingWorld.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FamilyGameTests {
    private static final Key GOBLIN = Key.lwe("goblin");
    private static final Key CLAN = Key.lwe("mossfang_clan");

    private FamilyGameTests() {}

    private static WorldSim sim() {
        return LweServer.get().flatMap(LweServer::sim).orElseThrow();
    }

    /** Um morador morre: a lápide aparece no chão natural da beira da vila, com a placa com o nome dele. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "family_grave")
    public static void aDeadResidentGetsAGravestoneWithHisName(GameTestHelper h) {
        // Chão de grama em volta (o modelo vazio é de pedra; o cemitério só usa chão natural de terra).
        for (int x = -24; x <= 32; x++) for (int z = -24; z <= 32; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.GRASS_BLOCK);
        Vec3 c = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, 2, 4)));
        Settlement s = new Settlement(UUID.randomUUID(), "Vale", Optional.of(CLAN), DimensionKeys.location(h.getLevel(), c),
                20, List.of(), Optional.empty());
        sim().communities().addSettlement(s);
        Persona p = sim().createPersona("Velho Bor", GOBLIN, Optional.of(CLAN), DimensionKeys.location(h.getLevel(), c),
                h.getLevel().getGameTime()).orElseThrow();
        sim().moveIn(s, p);
        sim().killPersona(p, h.getLevel().getGameTime());
        var grave = sim().life().book().gravesOf(s.id()).get(0);
        var placer = new GravePlacer(h.getLevel().getServer(), sim(), new dev.aetherfall.lwe.sim.time.BudgetScheduler());
        var at = placer.place(h.getLevel(), s, grave, h.getLevel().getGameTime());
        h.assertTrue(at.isPresent(), "a lápide não achou lugar");
        BlockPos stone = at.get();
        h.assertTrue(h.getLevel().getBlockState(stone).is(Blocks.MOSSY_COBBLESTONE), "pedra de Goblin");
        h.assertTrue(h.getLevel().getBlockState(stone.above()).is(Blocks.CANDLE), "vela em cima");
        boolean named = false;
        for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL)
            if (h.getLevel().getBlockEntity(stone.relative(d)) instanceof SignBlockEntity sign)
                named |= sign.getFrontText().getMessage(1, false).getString().equals("Velho Bor");
        h.assertTrue(named, "a placa tem o nome");
        sim().abandonSettlement(s);
        sim().personas().remove(p.id());
        h.succeed();
    }

    /** Criança nascida na vila: o corpo é marcado como criança (aparece menor) e não trabalha. */
    @SuppressWarnings("removal")
    @GameTest(template = "empty", timeoutTicks = 300, batch = "family_child")
    public static void aChildBodyIsSmallAndPlays(GameTestHelper h) {
        h.getLevel().setDayTime(3000); // 9h: hora de trabalho
        Vec3 c = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, 2, 4)));
        Settlement s = new Settlement(UUID.randomUUID(), "Ninho", Optional.of(CLAN), DimensionKeys.location(h.getLevel(), c),
                8, List.of(), Optional.empty());
        sim().communities().addSettlement(s);
        long now = h.getLevel().getGameTime();
        Persona mom = sim().createPersona("Mãe", GOBLIN, Optional.of(CLAN), DimensionKeys.location(h.getLevel(), c), now).orElseThrow();
        Persona kid = sim().createPersona("Filho", GOBLIN, Optional.of(CLAN), DimensionKeys.location(h.getLevel(), c), now).orElseThrow();
        kid.setProfession(Optional.empty());
        sim().moveIn(s, mom);
        sim().moveIn(s, kid);
        sim().life().book().addChild(kid.id(), mom.id(), mom.id());
        ServerPlayer pl = h.makeMockServerPlayerInLevel();
        pl.moveTo(c.x, c.y, c.z);
        CivilianBody body = (CivilianBody) LweServer.get().flatMap(LweServer::embodiment).orElseThrow().embody(h.getLevel(), kid).orElseThrow();
        h.assertTrue(sim().activityOf(kid, h.getLevel().getGameTime()) == dev.aetherfall.lwe.sim.life.Activity.LEISURE,
                "criança não trabalha");
        h.succeedWhen(() -> {
            h.assertTrue(body.isChild(), "o corpo não virou criança");
            body.discard();
            sim().abandonSettlement(s);
            sim().personas().remove(mom.id());
            sim().personas().remove(kid.id());
            h.getLevel().removePlayerImmediately(pl, Entity.RemovalReason.DISCARDED);
        });
    }
}
