package dev.aetherfall.lwe.sim.talk;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;

/**
 * Biblioteca de falas dos NPCs, lida de arquivos de dados (fácil de aumentar sem mexer no código).
 * Cada fala tem um assunto ("greet", "smalltalk"...) e condições opcionais (humor, espécie, ofício,
 * hora, tempo, nível da vila, rumo do líder, traço de personalidade, situação). Na hora de falar, o
 * NPC escolhe entre as que servem, preferindo as mais específicas e evitando o que já disse àquela
 * pessoa.
 *
 * <p>No texto, {chaves} são trocadas: {tratamento} (senhor/senhora/nome), {nome}, {npc}, {vila},
 * {lider}, {oficio}, {direcao}, {casa}, {quando}, {o}/{a} etc. (ver a camada do jogo).
 */
public final class DialogueLibrary {
    /** Uma fala possível. Listas vazias = vale para qualquer um. */
    public record Line(String topic, String text, List<String> mood, List<String> species, List<String> profession,
                       List<String> time, List<String> weather, int minTier, List<String> agenda, List<String> traits,
                       List<String> flags, int weight) {
        public static final Codec<Line> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("topic").forGetter(Line::topic),
                Codec.STRING.fieldOf("text").forGetter(Line::text),
                Codec.STRING.listOf().optionalFieldOf("mood", List.of()).forGetter(Line::mood),
                Codec.STRING.listOf().optionalFieldOf("species", List.of()).forGetter(Line::species),
                Codec.STRING.listOf().optionalFieldOf("profession", List.of()).forGetter(Line::profession),
                Codec.STRING.listOf().optionalFieldOf("time", List.of()).forGetter(Line::time),
                Codec.STRING.listOf().optionalFieldOf("weather", List.of()).forGetter(Line::weather),
                Codec.INT.optionalFieldOf("min_tier", 0).forGetter(Line::minTier),
                Codec.STRING.listOf().optionalFieldOf("agenda", List.of()).forGetter(Line::agenda),
                Codec.STRING.listOf().optionalFieldOf("traits", List.of()).forGetter(Line::traits),
                Codec.STRING.listOf().optionalFieldOf("flags", List.of()).forGetter(Line::flags),
                Codec.INT.optionalFieldOf("weight", 1).forGetter(Line::weight)
        ).apply(i, Line::new));

        /** Um arquivo pode ter um assunto padrão e várias falas. */
        public static final Codec<List<Line>> FILE = RecordCodecBuilder.<FileForm>create(i -> i.group(
                Codec.STRING.optionalFieldOf("topic", "").forGetter(FileForm::topic),
                Raw.CODEC.listOf().fieldOf("lines").forGetter(FileForm::lines)
        ).apply(i, FileForm::new)).xmap(FileForm::resolve, l -> new FileForm("", l.stream().map(Raw::of).toList()));

        boolean matches(Context c) {
            if (c.tier() < minTier) return false;
            if (!mood.isEmpty() && !mood.contains(c.mood())) return false;
            if (!species.isEmpty() && !species.contains(c.species())) return false;
            if (!profession.isEmpty() && !profession.contains(c.profession())) return false;
            if (!time.isEmpty() && !time.contains(c.time())) return false;
            if (!weather.isEmpty() && !weather.contains(c.weather())) return false;
            if (!agenda.isEmpty() && !agenda.contains(c.agenda())) return false;
            for (String t : traits) if (!c.traits().contains(t)) return false;
            for (String f : flags) if (!c.flags().contains(f)) return false;
            return true;
        }

        /** Quanto mais condições, mais a fala combina com a situação. */
        int specificity() {
            int s = 0;
            for (List<String> l : List.of(mood, species, profession, time, weather, agenda)) if (!l.isEmpty()) s++;
            return s + traits.size() + flags.size() + (minTier > 0 ? 1 : 0);
        }
    }

    /** Forma do arquivo: o assunto pode vir uma vez só, no topo. */
    private record FileForm(String topic, List<Raw> lines) {
        List<Line> resolve() {
            List<Line> out = new ArrayList<>();
            for (Raw r : lines) out.add(r.toLine(topic));
            return out;
        }
    }

    private record Raw(Optional<String> topic, String text, List<String> mood, List<String> species, List<String> profession,
                       List<String> time, List<String> weather, int minTier, List<String> agenda, List<String> traits,
                       List<String> flags, int weight) {
        static final Codec<Raw> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.optionalFieldOf("topic").forGetter(Raw::topic),
                Codec.STRING.fieldOf("text").forGetter(Raw::text),
                Codec.STRING.listOf().optionalFieldOf("mood", List.of()).forGetter(Raw::mood),
                Codec.STRING.listOf().optionalFieldOf("species", List.of()).forGetter(Raw::species),
                Codec.STRING.listOf().optionalFieldOf("profession", List.of()).forGetter(Raw::profession),
                Codec.STRING.listOf().optionalFieldOf("time", List.of()).forGetter(Raw::time),
                Codec.STRING.listOf().optionalFieldOf("weather", List.of()).forGetter(Raw::weather),
                Codec.INT.optionalFieldOf("min_tier", 0).forGetter(Raw::minTier),
                Codec.STRING.listOf().optionalFieldOf("agenda", List.of()).forGetter(Raw::agenda),
                Codec.STRING.listOf().optionalFieldOf("traits", List.of()).forGetter(Raw::traits),
                Codec.STRING.listOf().optionalFieldOf("flags", List.of()).forGetter(Raw::flags),
                Codec.INT.optionalFieldOf("weight", 1).forGetter(Raw::weight)
        ).apply(i, Raw::new));

        Line toLine(String defaultTopic) {
            return new Line(topic.orElse(defaultTopic), text, mood, species, profession, time, weather, minTier, agenda, traits, flags,
                    Math.max(1, weight));
        }

        static Raw of(Line l) {
            return new Raw(Optional.of(l.topic()), l.text(), l.mood(), l.species(), l.profession(), l.time(), l.weather(),
                    l.minTier(), l.agenda(), l.traits(), l.flags(), l.weight());
        }
    }

    /**
     * Quem fala e em que situação.
     *
     * @param mood   hostile, afraid, friend, known, stranger, neighbor
     * @param time   morning, day, evening, night
     * @param weather clear, rain, thunder
     * @param tier   0 acampamento … 4 capital
     * @param traits brave, coward, sociable, shy, kind, cold, curious, angry, loyal, grudge
     * @param flags  famine, building, war, outlaw, citizen, leader, house_known…
     */
    public record Context(String mood, String species, String profession, String time, String weather, int tier,
                          String agenda, Set<String> traits, Set<String> flags) {}

    public static final DialogueLibrary EMPTY = new DialogueLibrary(List.of());

    private final Map<String, List<Line>> byTopic = new HashMap<>();
    private final int size;

    public DialogueLibrary(Collection<Line> lines) {
        for (Line l : lines) byTopic.computeIfAbsent(l.topic(), k -> new ArrayList<>()).add(l);
        size = lines.size();
    }

    public int size() {
        return size;
    }

    public int size(String topic) {
        return byTopic.getOrDefault(topic, List.of()).size();
    }

    public Set<String> topics() {
        return byTopic.keySet();
    }

    /**
     * Escolhe uma fala do assunto que sirva para a situação, sem repetir as de {@code avoid}. As mais
     * específicas pesam mais (mas as gerais ainda aparecem, para variar). Se tudo já foi dito, repete
     * a menos recente possível (quem chama controla {@code avoid}).
     */
    public Optional<Line> pick(String topic, Context c, Collection<String> avoid, SplittableRandom random) {
        List<Line> ok = new ArrayList<>();
        for (Line l : byTopic.getOrDefault(topic, List.of())) if (l.matches(c)) ok.add(l);
        if (ok.isEmpty()) return Optional.empty();
        List<Line> fresh = new ArrayList<>();
        for (Line l : ok) if (!avoid.contains(l.text())) fresh.add(l);
        List<Line> pool = fresh.isEmpty() ? ok : fresh;
        double total = 0;
        double[] w = new double[pool.size()];
        for (int i = 0; i < pool.size(); i++) {
            Line l = pool.get(i);
            w[i] = l.weight() * (1 + 1.5 * l.specificity());
            total += w[i];
        }
        double r = random.nextDouble() * total;
        for (int i = 0; i < pool.size(); i++) {
            r -= w[i];
            if (r <= 0) return Optional.of(pool.get(i));
        }
        return Optional.of(pool.get(pool.size() - 1));
    }

    /** Troca as {chaves} do texto. Chave desconhecida fica como está. */
    public static String fill(String text, Map<String, String> vars) {
        StringBuilder out = new StringBuilder(text.length() + 16);
        int i = 0;
        while (i < text.length()) {
            char ch = text.charAt(i);
            if (ch == '{') {
                int end = text.indexOf('}', i);
                if (end > i) {
                    String key = text.substring(i + 1, end);
                    String v = vars.get(key);
                    out.append(v != null ? v : text, v != null ? 0 : i, v != null ? v.length() : end + 1);
                    i = end + 1;
                    continue;
                }
            }
            out.append(ch);
            i++;
        }
        String s = out.toString();
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
