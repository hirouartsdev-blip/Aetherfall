package dev.aetherfall.lwe.sim;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.aetherfall.lwe.sim.talk.DialogueLibrary;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** O arquivo de falas dos NPCs: carrega, não deixa chave sem troca, não repete e não chama ninguém de "jogador". */
class DialogueTest {
    static final Path DIR = Path.of("../lwe-neoforge/src/main/resources/data/livingworld/livingworld_dialogue");
    static final Set<String> KEYS = Set.of("tratamento", "o_tratamento", "nome", "o", "bemvindo", "amigo", "vizinho", "npc", "vila",
            "lider", "rumo", "direcao", "casa", "quando", "monstro", "motivo", "valor");

    static DialogueLibrary load() throws Exception {
        List<DialogueLibrary.Line> all = new ArrayList<>();
        try (var files = Files.list(DIR)) {
            for (Path f : files.toList()) {
                var json = JsonParser.parseString(Files.readString(f));
                all.addAll(DialogueLibrary.Line.FILE.parse(JsonOps.INSTANCE, json).getOrThrow(e -> new AssertionError(f + ": " + e)));
            }
        }
        return new DialogueLibrary(all);
    }

    @Test
    void everyLineLoadsAndUsesKnownKeys() throws Exception {
        DialogueLibrary lib = load();
        assertTrue(lib.size() > 150, "muitas falas: " + lib.size());
        for (String t : List.of("greet", "hostile", "afraid", "smalltalk", "house", "news_far", "news_local", "offer", "thanks",
                "warn", "fine_village", "fine_door", "fine_paid", "fine_refused", "fine_refused_door", "fine_promise", "haggle_ok",
                "haggle_no", "leader")) {
            assertTrue(lib.size(t) > 0, "assunto sem falas: " + t);
        }
        Pattern key = Pattern.compile("\\{([a-z_]+)}");
        try (var files = Files.list(DIR)) {
            for (Path f : files.toList()) {
                String text = Files.readString(f);
                Matcher m = key.matcher(text);
                while (m.find()) assertTrue(KEYS.contains(m.group(1)), "chave desconhecida {" + m.group(1) + "} em " + f.getFileName());
                assertFalse(text.toLowerCase().contains("jogador"), "fala chama alguém de jogador em " + f.getFileName());
            }
        }
    }

    @Test
    void picksMatchingSituationAndDoesNotRepeat() throws Exception {
        DialogueLibrary lib = load();
        var goblin = new DialogueLibrary.Context("stranger", "goblin", "", "day", "clear", 1, "BUILDER", Set.of(), Set.of());
        Set<String> said = new HashSet<>();
        SplittableRandom r = new SplittableRandom(1);
        int n = 0;
        for (int i = 0; i < 6; i++) {
            var l = lib.pick("greet", goblin, said, r).orElseThrow();
            assertTrue(l.mood().isEmpty() || l.mood().contains("stranger"), "fala de outro humor: " + l.text());
            assertTrue(l.species().isEmpty() || l.species().contains("goblin"), "fala de outra espécie: " + l.text());
            assertTrue(said.add(l.text()) || said.size() >= countFor(lib, goblin), "repetiu cedo: " + l.text());
            n++;
        }
        assertEquals(6, n);
        String filled = DialogueLibrary.fill("{o_tratamento} é {nome}, de {vila}?", Map.of("o_tratamento", "o senhor", "nome", "Igor", "vila", "Vale"));
        assertEquals("O senhor é Igor, de Vale?", filled);
    }

    static int countFor(DialogueLibrary lib, DialogueLibrary.Context c) {
        int n = 0;
        Set<String> seen = new HashSet<>();
        SplittableRandom r = new SplittableRandom(9);
        for (int i = 0; i < 500; i++) lib.pick("greet", c, seen, r).ifPresent(l -> seen.add(l.text()));
        return seen.size();
    }
}
