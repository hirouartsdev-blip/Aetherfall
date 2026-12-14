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
        // Teto por região (item 2.4): a vila em (500, 500) conta na região 0,0 de 1024 blocos e não na vizinha.
        assertEquals(1, Founding.inRegion(w.communities(), new Location(Location.OVERWORLD, 10, 70, 1000), 1024));
        assertEquals(0, Founding.inRegion(w.communities(), new Location(Location.OVERWORLD, -10, 70, 500), 1024));
        assertEquals(0, Founding.inRegion(w.communities(), new Location(Key.of("minecraft", "the_nether"), 500, 70, 500), 1024),
                "outra dimensão não conta");
    }

    @Test
    void anEmptyVillageBecomesARuinAndANewGroupMovesIn() {
        WorldSim w = world(62, hut(2));
        Location at = new Location(Location.OVERWORLD, 500, 70, 500);
        Settlement s = Founding.found(w, GOBLINS, at, 64, "Toca do Musgo", 0).orElseThrow();
        assertTrue(Founding.resettle(w, DESERT, s, 10).isEmpty(), "vila com gente não é ruína");
        for (var id : List.copyOf(s.residentList())) w.personas().get(id).ifPresent(p -> w.killPersona(p, 100));
        w.economyHour(s, 1000);
        assertTrue(s.abandoned(), "sem ninguém vivo vira ruína");
        assertEquals(1000, Founding.ruinAge(s, 2000));
        int before = w.communities().settlements().size();
        int bread = s.stockpile().count(new Key("minecraft", "bread"));
        Settlement again = Founding.resettle(w, DESERT, s, 3000).orElseThrow();
        assertSame(s, again, "a mesma vila, não uma nova");
        assertEquals(before, w.communities().settlements().size(), "nenhuma vila a mais no mundo");
        assertFalse(s.abandoned());
        assertEquals(MOSSFANG_CLAN, s.faction().orElseThrow());
        assertTrue(s.stockpile().count(new Key("minecraft", "bread")) >= bread, "o que sobrou no estoque fica");
        long alive = s.residentList().stream().filter(id -> w.personas().get(id).filter(p -> p.alive()).isPresent()).count();
        assertEquals(1, alive, "o grupo novo mora lá");
        w.economyHour(s, 4000);
        assertFalse(s.abandoned(), "com gente deixa de ser ruína");
    }
}
