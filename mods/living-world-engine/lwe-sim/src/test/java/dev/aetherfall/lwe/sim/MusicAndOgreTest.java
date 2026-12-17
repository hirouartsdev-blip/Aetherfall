package dev.aetherfall.lwe.sim;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import dev.aetherfall.lwe.sim.culture.OgreBook;
import dev.aetherfall.lwe.sim.culture.OgreCulture;
import dev.aetherfall.lwe.sim.culture.PetIncident;
import dev.aetherfall.lwe.sim.music.Band;
import dev.aetherfall.lwe.sim.music.MusicMood;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Itens 13.4 (ogros) e 13.5 (música): regras puras, sem Minecraft. */
class MusicAndOgreTest {
    static List<UUID> people(int n) {
        List<UUID> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(new UUID(i * 7919L + 1, i * 104729L + 3));
        return out;
    }

    // ------------------------------------------------------------------ música

    @Test
    void funeralHasOneMusicianAndNobodyDances() {
        List<UUID> crowd = people(10);
        Map<UUID, Band.Role> roles = Band.assign(MusicMood.SAD, crowd, crowd, 42);
        assertEquals(1, roles.values().stream().filter(r -> r == Band.Role.MUSICIAN).count());
        for (UUID u : crowd) {
            Band.Role r = roles.get(u);
            assertTrue(r == Band.Role.MUSICIAN || r == Band.Role.LISTENER, "no funeral ninguém dança: " + r);
            for (long t = 0; t < 20 * Band.ROLE_TICKS; t += Band.ROLE_TICKS)
                assertEquals(r, Band.now(r, MusicMood.SAD, u, t), "no funeral ninguém troca para riso ou dança");
        }
    }

    @Test
    void partyHasDancersClappersAndSomeLaughterOverTime() {
        List<UUID> crowd = people(8);
        Map<UUID, Band.Role> roles = Band.assign(MusicMood.HAPPY, crowd, crowd, 7);
        assertEquals(3, roles.values().stream().filter(r -> r == Band.Role.MUSICIAN).count());
        assertTrue(roles.containsValue(Band.Role.DANCER));
        assertTrue(roles.containsValue(Band.Role.CLAPPER));
        Set<Band.Role> seen = new HashSet<>();
        for (UUID u : crowd) for (long t = 0; t < 200 * Band.ROLE_TICKS; t += Band.ROLE_TICKS) seen.add(Band.now(roles.get(u), MusicMood.HAPPY, u, t));
        assertTrue(seen.contains(Band.Role.LAUGHER), "alguém ri de vez em quando");
    }

    @Test
    void musiciansOnlyFromThoseWhoCanPlayAndAssignmentIsStable() {
        List<UUID> crowd = people(6);
        List<UUID> adults = crowd.subList(0, 1); // só um pode tocar (o resto: crianças, guardas em posto)
        Map<UUID, Band.Role> a = Band.assign(MusicMood.PARTY, crowd, adults, 99);
        assertEquals(Band.Role.MUSICIAN, a.get(crowd.get(0)));
        assertEquals(1, a.values().stream().filter(r -> r == Band.Role.MUSICIAN).count());
        assertEquals(a, Band.assign(MusicMood.PARTY, crowd, adults, 99), "mesma semente, mesmos papéis");
    }

    @Test
    void tracksAreSplitWithoutDoubling() {
        int total = 5, musicians = 3;
        Set<Integer> all = new HashSet<>();
        for (int i = 0; i < musicians; i++) for (int t : Band.tracks(i, musicians, total)) assertTrue(all.add(t), "faixa repetida: " + t);
        assertEquals(total, all.size());
        assertTrue(Band.tracks(2, 3, 2).isEmpty(), "músico a mais não dobra faixa");
    }

    @Test
    void melodyFitsMoodAndEventsKeepDistance() {
        List<String> available = List.of("megalovania", "mondscheinsonate", "hopser_walzer", "mountain_king");
        assertEquals("mondscheinsonate", Band.melody(MusicMood.SAD, available, 1));
        assertEquals("hopser_walzer", Band.melody(MusicMood.HAPPY, available, 5));
        assertEquals("mountain_king", Band.melody(MusicMood.FEAST, available, 3));
        assertEquals("", Band.melody(MusicMood.HAPPY, List.of(), 3), "sem Immersive Melodies: notas simples");
        assertTrue(Band.tooClose(63 * 63));
        assertFalse(Band.tooClose(65 * 65));
        for (MusicMood m : MusicMood.values()) assertFalse(Band.fallback(m).isEmpty());
        assertEquals(MusicMood.SAD, MusicMood.of("sad").orElseThrow());
    }

    // ------------------------------------------------------------------ ogros

    @Test
    void huntNeverTakesPetsNamedBabiesPennedOrTheLastOnes() {
        OgreCulture.Prey wild = new OgreCulture.Prey(6, false, false, false, false, false, false);
        assertTrue(OgreCulture.mayHunt(wild, 0));
        assertFalse(OgreCulture.mayHunt(new OgreCulture.Prey(6, true, false, false, false, false, false), 0), "pet");
        assertFalse(OgreCulture.mayHunt(new OgreCulture.Prey(6, false, true, false, false, false, false), 0), "com nome");
        assertFalse(OgreCulture.mayHunt(new OgreCulture.Prey(6, false, false, true, false, false, false), 0), "na coleira");
        assertFalse(OgreCulture.mayHunt(new OgreCulture.Prey(6, false, false, false, true, false, false), 0), "filhote");
        assertFalse(OgreCulture.mayHunt(new OgreCulture.Prey(6, false, false, false, false, true, false), 0), "perto da casa do jogador");
        assertFalse(OgreCulture.mayHunt(new OgreCulture.Prey(6, false, false, false, false, false, true), 0), "cercado");
        assertFalse(OgreCulture.mayHunt(new OgreCulture.Prey(OgreCulture.MIN_LEFT, false, false, false, false, false, false), 0), "sobram poucos");
        assertFalse(OgreCulture.mayHunt(wild, OgreCulture.DAILY_KILLS), "limite do dia");
    }

    @Test
    void huntIsASmallGroupThatTracksChasesSurroundsThenStrikes() {
        assertEquals(0, OgreCulture.hunters(1));
        assertEquals(2, OgreCulture.hunters(2));
        assertEquals(3, OgreCulture.hunters(7));
        var P = OgreCulture.Phase.class;
        assertEquals(OgreCulture.Phase.TRACK, OgreCulture.next(OgreCulture.Phase.TRACK, true, false, 30, 0, 3));
        assertEquals(OgreCulture.Phase.CHASE, OgreCulture.next(OgreCulture.Phase.TRACK, true, true, 30, 0, 3));
        assertEquals(OgreCulture.Phase.SURROUND, OgreCulture.next(OgreCulture.Phase.CHASE, true, true, 6, 0, 3));
        assertEquals(OgreCulture.Phase.SURROUND, OgreCulture.next(OgreCulture.Phase.SURROUND, true, true, 6, 1, 3), "espera fechar a roda");
        assertEquals(OgreCulture.Phase.STRIKE, OgreCulture.next(OgreCulture.Phase.SURROUND, true, true, 6, 2, 3));
        assertEquals(OgreCulture.Phase.CHASE, OgreCulture.next(OgreCulture.Phase.STRIKE, true, true, 12, 3, 3), "fugiu: persegue");
        assertEquals(OgreCulture.Phase.DONE, OgreCulture.next(OgreCulture.Phase.STRIKE, false, true, 1, 3, 3));
        double a0 = OgreCulture.surroundAngle(0, 2, 0), a1 = OgreCulture.surroundAngle(1, 2, 0);
        assertEquals(Math.PI, a1 - a0, 1e-9, "dois caçadores: lados opostos");
        assertNotNull(P);
    }

    @Test
    void feastNeedsFoodForAllAndAPause() {
        assertFalse(OgreCulture.feastDue(10, -1, 5, 3), "pouca comida");
        assertTrue(OgreCulture.feastDue(10, -1, 6, 3));
        assertFalse(OgreCulture.feastDue(10, 9, 60, 3), "banquete ontem");
        assertTrue(OgreCulture.feastDue(12, 9, 60, 3));
        assertEquals(6, OgreCulture.feastCost(3));
    }

    @Test
    void rolesAreFixedAndOwnerLinesAreKeptWordForWord() {
        List<UUID> ogres = people(4);
        Map<UUID, OgreCulture.Role> r = OgreCulture.roles(ogres);
        assertEquals(OgreCulture.Role.CHIEF, r.get(ogres.get(0)));
        assertEquals(OgreCulture.Role.DRUMMER, r.get(ogres.get(1)));
        assertEquals(OgreCulture.Role.STORYTELLER, r.get(ogres.get(2)));
        assertEquals(OgreCulture.Role.HUNTER, r.get(ogres.get(3)));
        assertEquals(List.of(ogres.get(1), ogres.get(0)), OgreCulture.byAge(Map.of(ogres.get(0), 50L, ogres.get(1), 10L)));
        assertEquals(7, OgreCulture.OWNER_LINES.size());
        assertTrue(OgreCulture.OWNER_LINES.contains("Eu saber contar, mas ficar muito difícil depois do 2"));
        assertTrue(OgreCulture.OWNER_LINES.contains("Eu não vou vender pra você eu não saber quanto é 10 esmeraldas"));
    }

    @Test
    void catTalkOnlyAfterARealIncidentAndOnlyOnce() {
        OgreBook book = new OgreBook();
        UUID player = new UUID(1, 1), village = new UUID(2, 2), other = new UUID(3, 3);
        assertTrue(book.untold(player, village).isEmpty(), "sem acontecimento real: sem conversa");
        PetIncident cat = new PetIncident(player, village, "cat", "Mingau", "caiu na lava", 4, false);
        book.petIncident(cat);
        assertTrue(book.untold(player, other).isEmpty(), "outra aldeia não sabe");
        assertTrue(book.untold(other, village).isEmpty(), "outro jogador não");
        assertTrue(book.untold(player, village).orElseThrow().isCat());
        book.told(cat);
        assertTrue(book.untold(player, village).isEmpty(), "só uma vez");
    }

    @Test
    void bookSurvivesSaveAndOldSavesLoadEmpty() {
        OgreBook book = new OgreBook();
        UUID v = new UUID(5, 5);
        book.killed(v, 3);
        book.killed(v, 3);
        book.feasted(v, 2);
        book.petIncident(new PetIncident(new UUID(1, 1), v, "cat", "", "zumbi", 3, false));
        JsonElement json = OgreBook.CODEC.encodeStart(JsonOps.INSTANCE, book).getOrThrow();
        OgreBook back = OgreBook.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(2, back.killsToday(v, 3));
        assertEquals(0, back.killsToday(v, 4), "dia novo, contador zera");
        assertEquals(2, back.village(v).lastFeastDay());
        assertEquals(1, back.pets().size());
        OgreBook empty = OgreBook.CODEC.parse(JsonOps.INSTANCE, new com.google.gson.JsonObject()).getOrThrow();
        assertTrue(empty.pets().isEmpty());
    }
}
