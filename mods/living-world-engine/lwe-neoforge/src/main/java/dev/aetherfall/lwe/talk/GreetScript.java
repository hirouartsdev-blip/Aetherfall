package dev.aetherfall.lwe.talk;

import dev.aetherfall.lwe.entity.PersonaBody;
import dev.aetherfall.lwe.sim.chronicle.ChronicleService;
import dev.aetherfall.lwe.sim.civ.Trait;
import dev.aetherfall.lwe.sim.memory.Opinion;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.talk.PorterTalk;
import dev.aetherfall.lwe.sim.talk.TalkMemory;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Os motivos que já existem para um NPC vir falar sozinho, usando a memória e as relações de verdade:
 * <ul>
 *   <li>{@code greet}: um AMIGO sociável (gratidão ou confiança, da memória dele) vem cumprimentar e contar uma
 *       notícia — no máximo uma vez por dia de jogo;</li>
 *   <li>{@code reunion}: o goblin enganado pelo convite falso reconhece o jogador (só com o caso na memória, e diz o
 *       item certo).</li>
 * </ul>
 * Estranho, desconfiado, com medo ou com rancor não vem: nada aparece.
 */
final class GreetScript implements ConvoScript {
    static final String REUNION = "reunion";
    /** Último cumprimento espontâneo de cada NPC a cada jogador. */
    private static final Map<String, Long> lastGreet = new HashMap<>();

    static Optional<String> greetReason(ServerPlayer player, PersonaBody npc, Optional<Persona> persona, WorldSim sim, long now) {
        if (persona.isEmpty()) return Optional.empty();
        Persona p = persona.get();
        if (p.personality().get(Trait.SOCIABILITY) < 0.45f) return Optional.empty(); // tímido não vem
        Opinion o = p.mind().opinionOf(Subject.player(player.getUUID()), p.personality(), now);
        if (Talk.Mood.of(o) != Talk.Mood.FRIEND) return Optional.empty();
        Long last = lastGreet.get(p.id() + "|" + player.getUUID());
        if (last != null && now - last < SimTime.TICKS_PER_DAY) return Optional.empty();
        return Optional.of("greet");
    }

    static Optional<String> reunionReason(ServerPlayer player, PersonaBody npc, Optional<Persona> persona, WorldSim sim, long now) {
        if (persona.isEmpty()) return Optional.empty();
        return sim.data().talkMemory().find(persona.get().id(), player.getUUID(), TalkMemory.FAKE_INVITE)
                .filter(a -> a.told() == 0 || now - a.told() > 3 * SimTime.TICKS_PER_DAY)
                .map(a -> REUNION);
    }

    /** Só quem gosta do jogador (ou o conhece sem rancor) quer conversar; com rancor ou medo, nada aparece. */
    @Override
    public boolean wants(Ctx c) {
        if (c.persona.isEmpty() || c.sim.isEmpty()) return false;
        Persona p = c.persona.get();
        Talk.Mood m = Talk.Mood.of(p.mind().opinionOf(Subject.player(c.player.getUUID()), p.personality(), c.now()));
        return m != Talk.Mood.HOSTILE && m != Talk.Mood.AFRAID;
    }

    @Override
    public Step open(Ctx c) {
        Persona p = c.persona.orElseThrow();
        WorldSim sim = c.sim.orElseThrow();
        long now = c.now();
        lastGreet.put(p.id() + "|" + c.player.getUUID(), now);
        Optional<Settlement> home = p.home().flatMap(sim.communities()::settlement);
        Dialogue.Scene scene = Talk.scene(sim, p, c.player, home);
        Talk.meet(sim, p, Subject.player(c.player.getUUID()), c.player, now);
        Step s = Step.npc(scene.mood("friend").line("greet", Talk.greeting(Talk.Mood.FRIEND, c.player, home, false)));
        news(c, sim, home, scene, s);
        return s.option("more", "Alguma novidade?").leave();
    }

    @Override
    public Step choose(Ctx c, String id) {
        if (!id.equals("more")) return null;
        WorldSim sim = c.sim.orElseThrow();
        Persona p = c.persona.orElseThrow();
        Optional<Settlement> home = p.home().flatMap(sim.communities()::settlement);
        Step s = Step.npc().said("Alguma novidade?");
        if (!news(c, sim, home, Talk.scene(sim, p, c.player, home), s)) {
            return s.line("Por hoje é só. Até mais!").end();
        }
        return s.option("more", "Alguma novidade?").leave();
    }

    /** Uma notícia de verdade (a crônica que o povoado conhece); falso se não tinha nada novo. */
    private static boolean news(Ctx c, WorldSim sim, Optional<Settlement> home, Dialogue.Scene scene, Step s) {
        if (home.isEmpty()) return false;
        long now = c.now();
        List<ChronicleService.Telling> told = sim.chronicle().tell(home.get().id(), c.player.getUUID(), now, 1);
        if (told.isEmpty()) {
            if (s.npc.size() <= 1 && !c.state.containsKey("small")) {
                c.state.put("small", true);
                s.line(scene.line("smalltalk", Talk.smallTalk(sim, home.get(), now)));
                return true;
            }
            return false;
        }
        for (ChronicleService.Telling t : told) s.line(Talk.phrase(t, home.get(), now, scene));
        return true;
    }

    /** O goblin do convite falso reconhece o jogador. */
    static final class Reunion implements ConvoScript {
        @Override
        public boolean wants(Ctx c) {
            return c.persona.isPresent() && c.sim.isPresent() && c.sim.get().data().talkMemory()
                    .find(c.persona.get().id(), c.player.getUUID(), TalkMemory.FAKE_INVITE).isPresent();
        }

        @Override
        public Step open(Ctx c) {
            TalkMemory mem = c.sim.orElseThrow().data().talkMemory();
            Persona p = c.persona.orElseThrow();
            TalkMemory.Anecdote a = mem.find(p.id(), c.player.getUUID(), TalkMemory.FAKE_INVITE).orElseThrow();
            mem.told(p.id(), c.player.getUUID(), TalkMemory.FAKE_INVITE, c.now());
            return Step.npc(PorterTalk.reunion(a.item())).end();
        }

        @Override
        public Step choose(Ctx c, String id) {
            return null;
        }
    }

    static void clear() {
        lastGreet.clear();
    }
}
