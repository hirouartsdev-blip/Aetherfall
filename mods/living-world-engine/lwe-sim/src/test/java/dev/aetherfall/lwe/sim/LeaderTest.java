package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.chronicle.ChronicleEntry;
import dev.aetherfall.lwe.sim.chronicle.NewsKind;
import dev.aetherfall.lwe.sim.civ.Personality;
import dev.aetherfall.lwe.sim.civ.Trait;
import dev.aetherfall.lwe.sim.leader.Agenda;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static dev.aetherfall.lwe.sim.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

/** Líderes: todo povoado tem um, a personalidade dá o rumo e a sucessão vai para a crônica. */
class LeaderTest {
    static Personality traits(float aggression, float courage, float empathy, float loyalty) {
        Map<Trait, Float> m = new EnumMap<>(Trait.class);
        for (Trait t : Trait.values()) m.put(t, 0.3f);
        m.put(Trait.AGGRESSION, aggression);
        m.put(Trait.COURAGE, courage);
        m.put(Trait.EMPATHY, empathy);
        m.put(Trait.LOYALTY, loyalty);
        return Personality.of(m);
    }

    @Test
    void agendaFollowsPersonality() {
        assertEquals(Agenda.WARLIKE, Agenda.of(traits(0.95f, 0.9f, 0.1f, 0.2f)));
        assertEquals(Agenda.BUILDER, Agenda.of(traits(0.05f, 0.2f, 0.9f, 0.9f)));
        assertTrue(Agenda.WARLIKE.militarism(0.5f) > Agenda.BUILDER.militarism(0.5f));
    }

    @Test
    void villagePicksLeaderAndSuccessorIsAnnounced() {
        WorldSim w = world(21);
        Settlement s = settlement(w, "Vale", MERCHANT_GUILD, 0, 0);
        List<Persona> people = List.of(resident(w, s, "Ana", VILLAGER), resident(w, s, "Beto", VILLAGER),
                resident(w, s, "Caio", VILLAGER));
        w.chronicle().observe(0);
        Persona first = w.leaders().check(s, 100).orElseThrow();
        assertEquals(first.id(), s.leader().orElseThrow());
        assertTrue(w.leaders().check(s, 200).isEmpty(), "já tem líder");

        w.killPersona(first, 300);
        Persona next = w.leaders().check(s, 400).orElseThrow();
        assertNotEquals(first.id(), next.id());
        var texts = w.chronicle().book().entries().stream().map(ChronicleEntry::text).toList();
        assertTrue(texts.stream().anyMatch(t -> t.contains(first.name()) && t.contains("morreu")), texts.toString());
        assertTrue(texts.stream().anyMatch(t -> t.startsWith(next.name() + " agora lidera Vale")), texts.toString());
        w.chronicle().observe(500);
        long leaderNews = w.chronicle().book().entries().stream()
                .filter(e -> e.kind() == NewsKind.NEW_LEADER || e.kind() == NewsKind.LEADER_DIED).count();
        assertEquals(3, leaderNews, "o observador não repete a notícia: " + texts);
        assertTrue(people.contains(next) || people.stream().anyMatch(p -> p.id().equals(next.id())));
    }
}
