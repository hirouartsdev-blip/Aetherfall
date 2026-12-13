package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.settlement.Founding;
import dev.aetherfall.lwe.sim.settlement.FoundingDef;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.space.Location;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.SplittableRandom;

import static dev.aetherfall.lwe.sim.ConstructionTest.*;
import static dev.aetherfall.lwe.sim.Fixtures.*;
import static dev.aetherfall.lwe.sim.FoodEconomyTest.*;
import static org.junit.jupiter.api.Assertions.*;

/** Povoados que surgem sozinhos: tipo pelo bioma, distância entre vilas, moradores e kit. */
class FoundingTest {
    static final FoundingDef GOBLINS = new FoundingDef(Key.lwe("goblin_camp"), MOSSFANG_CLAN, List.of("#minecraft:is_forest"), 10,
            List.of(new FoundingDef.Member(GOBLIN, BUILDER, 2), new FoundingDef.Member(GOBLIN, GATHERER, 2),
                    new FoundingDef.Member(GOBLIN, FARMER, 1)),
            List.of("Toca do Musgo"), new Key("minecraft", "bread"), 10);
    static final FoundingDef DESERT = new FoundingDef(Key.lwe("desert_camp"), MOSSFANG_CLAN, List.of("minecraft:desert"), 10,
            List.of(new FoundingDef.Member(GOBLIN, GATHERER, 1)), List.of("Areal"), new Key("minecraft", "bread"), 10);

    @Test
    void theBiomeChoosesWhoSettles() {
        SplittableRandom r = new SplittableRandom(1);
        for (int i = 0; i < 20; i++) {
            assertEquals(GOBLINS, Founding.pick(List.of(GOBLINS, DESERT), b -> b.equals("#minecraft:is_forest"), r).orElseThrow());
        }
        assertTrue(Founding.pick(List.of(GOBLINS, DESERT), b -> b.equals("minecraft:ocean"), r).isEmpty(), "no mar ninguém funda");
    }

    @Test
    void aCampIsFoundedWithItsPeopleAndFood() {
        WorldSim w = world(61, hut(2));
        Location at = new Location(Location.OVERWORLD, 500, 70, 500);
        Settlement s = Founding.found(w, GOBLINS, at, 64, "Toca do Musgo", 0).orElseThrow();
        assertEquals(5, s.residentList().size(), "os 5 chegaram");
        assertTrue(s.stockpile().count(new Key("minecraft", "bread")) >= 64, "trouxeram comida");
        assertEquals("Toca do Musgo", s.name());
        assertFalse(Founding.farFromSettlements(w.communities(), new Location(Location.OVERWORLD, 600, 70, 500), 300),
                "outra vila a 100 blocos: perto demais");
        assertTrue(Founding.farFromSettlements(w.communities(), new Location(Location.OVERWORLD, 900, 70, 500), 300));
        assertEquals("Toca do Musgo 2", Founding.name(GOBLINS, w.communities(), new SplittableRandom(2)), "nome repetido ganha número");
    }
}
