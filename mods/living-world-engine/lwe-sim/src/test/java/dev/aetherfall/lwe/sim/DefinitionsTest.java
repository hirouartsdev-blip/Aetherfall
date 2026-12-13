package dev.aetherfall.lwe.sim;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.aetherfall.lwe.sim.civ.Definitions;
import dev.aetherfall.lwe.sim.civ.FactionDef;
import dev.aetherfall.lwe.sim.civ.FactionValues;
import dev.aetherfall.lwe.sim.civ.Personality;
import dev.aetherfall.lwe.sim.civ.SpeciesDef;
import dev.aetherfall.lwe.sim.civ.Trait;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;

import static dev.aetherfall.lwe.sim.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

class DefinitionsTest {
    @Test
    void speciesIsNotFaction() {
        WorldSim w = world(1);
        Persona legionGoblin = w.createPersona("Grik", GOBLIN, Optional.of(PILLAGER_LEGION), at(0, 0), 0).orElseThrow();
        Persona clanGoblin = w.createPersona("Nub", GOBLIN, Optional.of(MOSSFANG_CLAN), at(0, 0), 0).orElseThrow();
        Persona rivalGoblin = w.createPersona("Zog", GOBLIN, Optional.of(IRONBELLY_CLAN), at(0, 0), 0).orElseThrow();
        Persona freeGoblin = w.createPersona("Pip", GOBLIN, Optional.empty(), at(0, 0), 0).orElseThrow();
        assertEquals(GOBLIN, legionGoblin.species());
        assertEquals(4, List.of(legionGoblin, clanGoblin, rivalGoblin, freeGoblin).stream().map(Persona::faction).distinct().count());
        assertEquals(ILLAGER_EMPIRE, w.definitions().faction(PILLAGER_LEGION).orElseThrow().civilization().orElseThrow());
    }

    @Test
    void sameTickCreationsNeverRepeatIds() {
        // Bug achado no GameTest: a semente usava o tamanho da lista, que volta ao mesmo valor
        // quando alguém é removido no mesmo tick, e a Persona nova herdava o ID da removida.
        WorldSim w = world(1);
        Persona a = w.createPersona("A", GOBLIN, Optional.of(MOSSFANG_CLAN), at(0, 0), 5).orElseThrow();
        w.personas().remove(a.id());
        Persona b = w.createPersona("B", GOBLIN, Optional.of(MOSSFANG_CLAN), at(0, 0), 5).orElseThrow();
        Persona c = w.createPersona("C", GOBLIN, Optional.of(MOSSFANG_CLAN), at(0, 0), 5).orElseThrow();
        assertNotEquals(a.id(), b.id());
        assertNotEquals(b.id(), c.id());
    }

    @Test
    void refusesInvalidMemberships() {
        WorldSim w = world(1);
        assertThrows(IllegalArgumentException.class,
                () -> w.createPersona("X", VILLAGER, Optional.of(PILLAGER_LEGION), at(0, 0), 0), "a legião não aceita villagers");
        assertThrows(IllegalArgumentException.class,
                () -> w.createPersona("Z", ZOMBIE, Optional.empty(), at(0, 0), 0), "criaturas instintivas não têm Persona");
        assertThrows(IllegalArgumentException.class,
                () -> w.createPersona("Q", Key.lwe("dragao"), Optional.empty(), at(0, 0), 0));
    }

    @Test
    void validationDropsBrokenFactionsAndReportsWhy() {
        Definitions d = Definitions.builder()
                .species(new SpeciesDef(GOBLIN, true, 100, java.util.Map.of(), List.of(), Optional.empty(), 9))
                .species(new SpeciesDef(ZOMBIE, false, 100, java.util.Map.of(), List.of(), Optional.empty(), 9))
                .faction(new FactionDef(Key.lwe("a"), "A", Optional.of(Key.lwe("nao_existe")), List.of(), List.of(), FactionValues.DEFAULT))
                .faction(new FactionDef(Key.lwe("b"), "B", Optional.empty(), List.of(Key.lwe("elfo")), List.of(), FactionValues.DEFAULT))
                .faction(new FactionDef(Key.lwe("c"), "C", Optional.empty(), List.of(ZOMBIE), List.of(), FactionValues.DEFAULT))
                .faction(new FactionDef(Key.lwe("d"), "D", Optional.empty(), List.of(GOBLIN), List.of(), FactionValues.DEFAULT))
                .build();
        assertEquals(List.of(Key.lwe("d")), d.allFactions().stream().map(FactionDef::id).toList());
        assertEquals(3, d.problems().size(), d.problems().toString());
    }

    @Test
    void speciesDecodesFromDatapackJson() {
        String json = """
                {"id":"livingworld:goblin","lifespan_days":300,
                 "inclinations":{"curiosity":{"mean":0.7,"spread":0.1},"courage":{"mean":0.3}},
                 "professions":["livingworld:engineer"]}""";
        SpeciesDef s = SpeciesDef.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
        assertTrue(s.sentient());
        assertEquals(0.7f, s.inclination(Trait.CURIOSITY).mean());
        assertEquals(0.2f, s.inclination(Trait.COURAGE).spread(), "dispersão padrão");
        assertEquals(0.5f, s.inclination(Trait.LOYALTY).mean(), "traço ausente é neutro");
    }

    @Test
    void personalityFollowsSpeciesInclinationButVaries() {
        SpeciesDef goblin = definitions().species(GOBLIN).orElseThrow();
        SplittableRandom r = new SplittableRandom(42);
        double sum = 0;
        float min = 1, max = 0;
        for (int i = 0; i < 2000; i++) {
            float c = Personality.roll(goblin, r).get(Trait.CURIOSITY);
            sum += c;
            min = Math.min(min, c);
            max = Math.max(max, c);
        }
        assertEquals(0.7, sum / 2000, 0.02);
        assertTrue(max - min > 0.5, "indivíduos variam");
        assertEquals(Personality.roll(goblin, new SplittableRandom(7)), Personality.roll(goblin, new SplittableRandom(7)), "determinístico");
    }
}
