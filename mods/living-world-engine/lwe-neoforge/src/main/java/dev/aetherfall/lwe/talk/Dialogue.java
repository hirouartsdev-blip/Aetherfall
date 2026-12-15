package dev.aetherfall.lwe.talk;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.sim.civ.Trait;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.talk.DialogueLibrary;
import dev.aetherfall.lwe.sim.talk.PlayerBook;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * As falas dos NPCs vêm de {@code data/<mod>/livingworld_dialogue/*.json} (qualquer datapack pode
 * acrescentar mais). Aqui se monta a situação (humor, espécie, ofício, hora, tempo, vila) e as trocas
 * de {chaves}, e se lembra do que cada NPC já disse a cada pessoa para não repetir.
 */
public final class Dialogue {
    private static volatile DialogueLibrary library = DialogueLibrary.EMPTY;
    /** Últimas falas ditas a cada jogador (não repete as 60 mais recentes). */
    private static final Map<UUID, ArrayDeque<String>> recent = new HashMap<>();
    private static final int MEMORY = 60;

    private Dialogue() {}

    public static DialogueLibrary library() {
        return library;
    }

    /** Lê os arquivos de falas (no início e a cada /reload). */
    public static final class Loader extends SimpleJsonResourceReloadListener {
        public Loader() {
            super(new com.google.gson.Gson(), "livingworld_dialogue");
        }

        @Override
        protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
            List<DialogueLibrary.Line> all = new ArrayList<>();
            for (Map.Entry<ResourceLocation, JsonElement> e : files.entrySet()) {
                DialogueLibrary.Line.FILE.parse(JsonOps.INSTANCE, e.getValue())
                        .resultOrPartial(err -> LivingWorld.LOG.warn("Falas {}: {}", e.getKey(), err))
                        .ifPresent(all::addAll);
            }
            library = new DialogueLibrary(all);
            LivingWorld.LOG.info("Living World: {} falas de NPC em {} assuntos", all.size(), library.topics().size());
        }
    }

    /** Situação da conversa: quem fala, com quem, onde e de que jeito. */
    public static final class Scene {
        final WorldSim sim;
        final Persona npc;
        final ServerPlayer player;
        final Optional<Settlement> home;
        String mood = "stranger";
        final Set<String> flags = new HashSet<>();
        final Map<String, String> vars = new HashMap<>();

        public Scene(WorldSim sim, Persona npc, ServerPlayer player, Optional<Settlement> home) {
            this.sim = sim;
            this.npc = npc;
            this.player = player;
            this.home = home;
            String name = player.getGameProfile().getName();
            PlayerBook.Address a = sim.data().players().get(player.getUUID()).address();
            boolean fem = a == PlayerBook.Address.SENHORA;
            vars.put("nome", name);
            vars.put("tratamento", switch (a) { case SENHOR -> "senhor"; case SENHORA -> "senhora"; case NOME -> name; });
            vars.put("o_tratamento", switch (a) { case SENHOR -> "o senhor"; case SENHORA -> "a senhora"; case NOME -> "você"; });
            vars.put("o", fem ? "a" : "o");
            vars.put("bemvindo", fem ? "bem-vinda" : "bem-vindo");
            vars.put("amigo", fem ? "amiga" : "amigo");
            vars.put("vizinho", fem ? "vizinha" : "vizinho");
            vars.put("npc", npc.name());
            home.ifPresent(h -> {
                vars.put("vila", h.name());
                vars.put("lider", sim.leaders().leaderOf(h).map(Persona::name).orElse("nosso conselho"));
                vars.put("rumo", sim.leaders().agendaOf(h).goal());
                if (sim.reserveDays(h) < 1f && !h.residents().isEmpty()) flags.add("famine");
                if (h.activeBuilding().isPresent()) flags.add("building");
                if (sim.war().book().bandFrom(h.id()).isPresent()) flags.add("war");
                if (sim.justice().book().citizen(h.id(), player.getUUID())) flags.add("citizen");
                if (h.leader().filter(npc.id()::equals).isPresent()) flags.add("leader");
            });
            vars.putIfAbsent("vila", "estas terras");
            vars.putIfAbsent("lider", "nosso conselho");
            vars.putIfAbsent("rumo", "crescer em paz");
        }

        public Scene mood(String m) {
            this.mood = m;
            return this;
        }

        public Scene flag(String f) {
            flags.add(f);
            return this;
        }

        public Scene var(String k, String v) {
            vars.put(k, v);
            return this;
        }

        DialogueLibrary.Context context() {
            long t = player.level().getDayTime() % 24000;
            String time = t < 1000 || t >= 23000 ? "morning" : t < 4000 ? "morning" : t < 11000 ? "day" : t < 13500 ? "evening" : "night";
            String weather = player.level().isThundering() ? "thunder" : player.level().isRaining() ? "rain" : "clear";
            var p = npc.personality();
            Set<String> traits = new HashSet<>();
            if (p.get(Trait.COURAGE) > 0.65f) traits.add("brave");
            if (p.get(Trait.COURAGE) < 0.3f) traits.add("coward");
            if (p.get(Trait.SOCIABILITY) > 0.65f) traits.add("sociable");
            if (p.get(Trait.SOCIABILITY) < 0.3f) traits.add("shy");
            if (p.get(Trait.EMPATHY) > 0.65f) traits.add("kind");
            if (p.get(Trait.EMPATHY) < 0.3f) traits.add("cold");
            if (p.get(Trait.CURIOSITY) > 0.65f) traits.add("curious");
            if (p.get(Trait.AGGRESSION) > 0.65f) traits.add("angry");
            if (p.get(Trait.LOYALTY) > 0.65f) traits.add("loyal");
            if (p.get(Trait.GRUDGE) > 0.65f) traits.add("grudge");
            int tier = home.map(h -> h.tier().ordinal()).orElse(0);
            String agenda = home.map(h -> sim.leaders().agendaOf(h).name()).orElse("BUILDER");
            return new DialogueLibrary.Context(mood, npc.species().path(), npc.profession().map(k -> k.path()).orElse(""),
                    time, weather, tier, agenda, traits, flags);
        }

        /** Uma fala do assunto, já com as trocas feitas; vazio se não há fala que sirva. */
        public Optional<String> line(String topic) {
            ArrayDeque<String> mem = recent.computeIfAbsent(player.getUUID(), k -> new ArrayDeque<>());
            SplittableRandom r = new SplittableRandom(System.nanoTime() ^ npc.id().getLeastSignificantBits());
            return library.pick(topic, context(), mem, r).map(l -> {
                mem.addLast(l.text());
                while (mem.size() > MEMORY) mem.removeFirst();
                return DialogueLibrary.fill(l.text(), vars);
            });
        }

        /** A fala do assunto, ou o texto de reserva (se o arquivo de falas não tiver nada). */
        public String line(String topic, String fallback) {
            return line(topic).orElseGet(() -> DialogueLibrary.fill(fallback, vars));
        }
    }

    public static void clear() {
        recent.clear();
    }
}
