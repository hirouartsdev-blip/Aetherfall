package dev.aetherfall.lwe.sim;

import com.mojang.serialization.JsonOps;
import dev.aetherfall.lwe.sim.build.BuildingDef;
import dev.aetherfall.lwe.sim.build.BuildingFunction;
import dev.aetherfall.lwe.sim.build.BuildingPlan;
import dev.aetherfall.lwe.sim.build.BuildingSite;
import dev.aetherfall.lwe.sim.build.SettlementPlanner;
import dev.aetherfall.lwe.sim.economy.MineSite;
import dev.aetherfall.lwe.sim.economy.Survey;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.space.Location;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;

import static dev.aetherfall.lwe.sim.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

/** Toca na caverna: a casa improvisada fica onde há pedra exposta perto da vila, com a porta para fora. */
class CaveHomeTest {
    static BuildingPlan caveHome() {
        return new BuildingPlan(new BuildingDef(Key.lwe("goblin_cave_home"), BuildingFunction.HOUSING, Key.lwe("goblin/goblin_cave_home"),
                List.of(GOBLIN), 0, List.of(), false, Optional.empty(), Optional.empty(), BuildingSite.HILLSIDE),
                7, 5, 7, 60, Map.of(Key.of("minecraft", "cobblestone"), 40), Set.of(), 2, 0, Set.of());
    }

    static Settlement withMines(WorldSim w, double... xs) {
        Settlement s = settlement(w, "Toca", MOSSFANG_CLAN, 0, 0);
        List<MineSite> mines = new java.util.ArrayList<>();
        for (double x : xs) mines.add(new MineSite(new Location(Location.OVERWORLD, x, 64, 0.5), 8, Map.of()));
        s.setSurvey(new Survey(0, Map.of(), Map.of(), 25, Map.of(), mines));
        return s;
    }

    @Test
    void theCaveHomeGoesToTheNearestRockFaceAndIntoIt() {
        WorldSim w = Fixtures.world(1);
        Settlement s = withMines(w, 500, 40.5);
        var b = SettlementPlanner.force(s, caveHome(), new SplittableRandom(3), 0).orElseThrow(() -> new AssertionError("não achou lote"));
        // A porta fica no ponto de pedra exposta (x = 40): o lote fica a até um passo dele.
        assertTrue(b.x() <= 41 && b.x() + b.sizeX() >= 40 && b.z() <= 1 && b.z() + b.sizeZ() >= 0,
                "lote perto da pedra exposta: " + b.x() + ", " + b.z() + " gir " + b.rotation());
        // Só uma direção serve neste terreno (a outra que não a primeira): a toca vai inteira para o lado de
        // trás dela, com a porta no ponto de pedra exposta.
        int want = b.rotation() == 2 ? 0 : 2;
        assertTrue(SettlementPlanner.relocate(s, b, caveHome(), new SplittableRandom(4), (ox, oz, wd, d, r) -> r == want));
        assertEquals(want, b.rotation());
        if (want == 2) assertTrue(b.z() + b.sizeZ() <= 1 && b.z() + b.sizeZ() >= -1, "fundo para −z, porta no ponto: z " + b.z());
        else assertTrue(b.z() >= 0 && b.z() <= 2, "fundo para +z, porta no ponto: z " + b.z());
        assertTrue(b.x() <= 40 && b.x() + b.sizeX() > 40, "centrada no ponto: x " + b.x());
    }

    @Test
    void noRockFaceNearMeansNoCaveHome() {
        WorldSim w = Fixtures.world(2);
        Settlement s = withMines(w, 500);
        assertTrue(SettlementPlanner.force(s, caveHome(), new SplittableRandom(1), 0).isEmpty(), "pedra longe demais não serve");
    }

    @Test
    void theSiteIsReadFromJsonAndDefaultsToSurface() {
        var def = BuildingDef.CODEC.parse(JsonOps.INSTANCE, com.google.gson.JsonParser.parseString(
                "{\"id\":\"livingworld:x\",\"function\":\"housing\",\"template\":\"livingworld:goblin/x\",\"builders\":[\"livingworld:goblin\"],\"site\":\"hillside\"}"))
                .getOrThrow();
        assertEquals(BuildingSite.HILLSIDE, def.site());
        var plain = BuildingDef.CODEC.parse(JsonOps.INSTANCE, com.google.gson.JsonParser.parseString(
                "{\"id\":\"livingworld:y\",\"function\":\"housing\",\"template\":\"livingworld:goblin/y\",\"builders\":[\"livingworld:goblin\"]}"))
                .getOrThrow();
        assertEquals(BuildingSite.SURFACE, plain.site());
    }
}
