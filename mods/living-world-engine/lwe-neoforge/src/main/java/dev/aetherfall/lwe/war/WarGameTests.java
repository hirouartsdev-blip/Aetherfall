package dev.aetherfall.lwe.war;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.embodiment.EmbodimentManager;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.entity.PersonaBody;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.war.Warband;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Guerra em terra com corpos no mundo: a tropa Pillager chega na vila e as entidades lutam de verdade. */
@GameTestHolder(LivingWorld.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WarGameTests {
    private static final Key LEGION = Key.lwe("pillager_legion"), GUILD = Key.lwe("merchant_guild");
    private static final int FLOOR = 2;

    private WarGameTests() {}

    private static WorldSim sim() {
        return LweServer.get().flatMap(LweServer::sim).orElseThrow();
    }

    private static EmbodimentManager bodies() {
        return LweServer.get().flatMap(LweServer::embodiment).orElseThrow();
    }

    private static Settlement settlement(GameTestHelper h, String name, Key faction, BlockPos at) {
        Vec3 c = Vec3.atBottomCenterOf(h.absolutePos(at));
        Settlement s = new Settlement(UUID.randomUUID(), name, Optional.of(faction), DimensionKeys.location(h.getLevel(), c),
                8, List.of(), Optional.empty());
        sim().communities().addSettlement(s);
        return s;
    }

    private static Persona resident(GameTestHelper h, Settlement s, Key species, Key job, BlockPos at) {
        Vec3 pos = Vec3.atBottomCenterOf(h.absolutePos(at));
        Persona p = sim().createPersona(species.path(), species, s.faction(), DimensionKeys.location(h.getLevel(), pos),
                h.getLevel().getGameTime()).orElseThrow();
        if (!sim().assignProfession(p, job)) throw new AssertionError("profissão recusada: " + job);
        sim().moveIn(s, p);
        return p;
    }

    @SuppressWarnings("removal")
    private static ServerPlayer observer(GameTestHelper h) {
        ServerPlayer pl = h.makeMockServerPlayerInLevel();
        Vec3 at = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(0, FLOOR, 4)));
        pl.moveTo(at.x, at.y, at.z);
        return pl;
    }

    @GameTest(template = "empty", timeoutTicks = 900)
    public static void raidersFightTheGuardsAndTakeTheVillage(GameTestHelper h) {
        h.getLevel().setDayTime(6000);
        WorldSim sim = sim();
        Settlement camp = settlement(h, "Acampamento de teste", LEGION, new BlockPos(1, FLOOR, 1));
        Settlement village = settlement(h, "Vila de teste", GUILD, new BlockPos(7, FLOOR, 7));
        List<Persona> all = new ArrayList<>();
        for (int i = 0; i < 3; i++) all.add(resident(h, camp, Key.lwe("illager"), Key.lwe("soldier"), new BlockPos(1 + i, FLOOR, 1)));
        Persona guard = resident(h, village, Key.lwe("villager"), Key.lwe("guard"), new BlockPos(7, FLOOR, 7));
        all.add(guard);
        ServerPlayer watcher = observer(h);
        List<CivilianBody> raiders = new ArrayList<>();
        for (Persona p : all.subList(0, 3)) {
            PersonaBody b = bodies().embody(h.getLevel(), p).orElseThrow(() -> new AssertionError("não materializou"));
            raiders.add((CivilianBody) b);
        }
        CivilianBody guardBody = (CivilianBody) bodies().embody(h.getLevel(), guard).orElseThrow();
        long t0 = h.getLevel().getGameTime();
        // Todos os 3 soldados saem: sem guarnição para o teste ficar previsível.
        var cfg = sim.war().config();
        sim.war().setConfig(new dev.aetherfall.lwe.sim.war.WarConfig(true, cfg.scoutRange(), 1, 0f, cfg.attackRatio(),
                cfg.retreatRatio(), cfg.minReserveDays(), cfg.marchPerHour(), cfg.raidCooldownDays(), cfg.maxBands(),
                cfg.battleTimeoutTicks(), cfg.carryPerFighter()));
        Warband band = sim.war().launch(camp, village, t0).orElseThrow(() -> new AssertionError("a tropa não saiu"));
        sim.war().setConfig(cfg);
        h.assertTrue(band.members().size() == 3, "3 soldados na tropa, veio " + band.members().size());
        h.assertTrue(sim.diplomacy().get(Key.lwe("illager_empire"), Key.lwe("villager_league"), sim.definitions()).status()
                == dev.aetherfall.lwe.sim.civ.DiplomaticStatus.WAR, "a Legião e a Liga entraram em guerra");
        h.succeedWhen(() -> {
            sim.war().advance(h.getLevel().getGameTime());
            h.assertTrue(guardBody.getLastHurtByMob() instanceof CivilianBody c && raiders.contains(c),
                    "nenhum Pillager feriu o guarda ainda (fase " + band.phase() + ")");
            h.assertTrue(band.phase() == Warband.Phase.RETURN, "a batalha ainda não acabou: fase " + band.phase()
                    + ", guarda vivo=" + guard.alive());
            h.assertTrue(band.won(), "os atacantes deveriam ter vencido 3 contra 1");
            for (CivilianBody r : raiders) r.discard();
            guardBody.discard();
            for (Persona p : all) {
                sim.killPersona(p, 0);
                sim.personas().remove(p.id());
            }
            sim.war().book().remove(band);
            sim.abandonSettlement(camp);
            sim.abandonSettlement(village);
            h.getLevel().removePlayerImmediately(watcher, Entity.RemovalReason.DISCARDED);
        });
    }
}
