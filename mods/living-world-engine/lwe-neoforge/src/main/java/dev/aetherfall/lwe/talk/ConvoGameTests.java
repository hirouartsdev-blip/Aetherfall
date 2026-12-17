package dev.aetherfall.lwe.talk;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.embodiment.EmbodimentManager;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.entity.PersonaBody;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.memory.Closeness;
import dev.aetherfall.lwe.sim.memory.Deed;
import dev.aetherfall.lwe.sim.memory.Episode;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.talk.ConversationBook;
import dev.aetherfall.lwe.sim.talk.PorterTalk;
import dev.aetherfall.lwe.sim.talk.TalkMemory;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;

/**
 * Conversa automática dentro de um servidor de verdade (jogador falso; o "cliente" é simulado guardando os pacotes):
 * porteiro e convite falso, "Deixa pra lá" sem reabrir, pacotes repetidos, morte, desconexão, NPC removido, NPC sem
 * vontade e cliente sem o mod.
 */
@GameTestHolder(LivingWorld.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ConvoGameTests {
    private static final int FLOOR = 2;

    private ConvoGameTests() {}

    private static WorldSim sim() {
        return LweServer.get().flatMap(LweServer::sim).orElseThrow();
    }

    private static EmbodimentManager bodies() {
        return LweServer.get().flatMap(LweServer::embodiment).orElseThrow();
    }

    private static Persona persona(GameTestHelper h, String name, String species) {
        Key sp = Key.lwe(species);
        Key faction = sim().definitions().allFactions().stream().filter(f -> f.accepts(sp)).map(f -> f.id()).findFirst()
                .orElseThrow();
        Vec3 pos = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3, FLOOR, 3)));
        return sim().createPersona(name, sp, Optional.of(faction), DimensionKeys.location(h.getLevel(), pos), h.getLevel().getGameTime())
                .orElseThrow();
    }

    @SuppressWarnings("removal")
    private static ServerPlayer player(GameTestHelper h) {
        ServerPlayer pl = h.makeMockServerPlayerInLevel();
        Vec3 at = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, FLOOR, 4)));
        pl.moveTo(at.x, at.y, at.z);
        return pl;
    }

    private static PersonaBody body(GameTestHelper h, Persona p) {
        return bodies().embody(h.getLevel(), p).orElseThrow(() -> new AssertionError("não materializou"));
    }

    private static void cleanup(GameTestHelper h, List<ServerPlayer> players, Persona... ps) {
        for (ServerPlayer pl : players) Conversations.onPlayerGone(pl, ConversationBook.EndReason.DISCONNECT);
        Conversations.testClient = p -> false;
        Conversations.testSent.clear();
        for (Persona p : ps) {
            bodies().body(p.id()).ifPresent(Entity::discard);
            sim().killPersona(p, 0);
            sim().personas().remove(p.id());
        }
        for (ServerPlayer pl : players) h.getLevel().removePlayerImmediately(pl, Entity.RemovalReason.DISCARDED);
    }

    private static ConvoNet.Page lastPage() {
        for (int i = Conversations.testSent.size() - 1; i >= 0; i--) {
            if (Conversations.testSent.get(i) instanceof ConvoNet.Page p) return p;
        }
        throw new AssertionError("nenhuma página foi enviada");
    }

    private static long pages() {
        return Conversations.testSent.stream().filter(x -> x instanceof ConvoNet.Page).count();
    }

    private static boolean closed(long session) {
        return Conversations.testSent.stream().anyMatch(x -> x instanceof ConvoNet.Close c && c.session() == session);
    }

    /** Porteiro: convite falso com as falas do dono; a batata não é gasta; o goblin lembra da batata e vai a pé. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "convo")
    public static void porterFakeInvite(GameTestHelper h) {
        Persona g = persona(h, "Grik", "goblin");
        ServerPlayer pl = player(h);
        try {
            Conversations.testClient = p -> p == pl;
            Conversations.testSent.clear();
            pl.getInventory().setItem(2, new ItemStack(Items.DIRT, 5));
            pl.getInventory().setItem(3, new ItemStack(Items.POTATO, 7));
            PersonaBody b = body(h, g);
            b.moveTo(pl.getX() + 1.5, pl.getY(), pl.getZ());
            h.assertTrue(Conversations.startInPlace(pl, b, PorterScript.TOPIC), "o porteiro falou");
            ConvoNet.Page first = lastPage();
            h.assertTrue(first.lines().get(0).text().equals("Você não foi convidado 😡"), "fala do dono: " + first.lines());
            h.assertTrue(first.choices().stream().anyMatch(c -> c.id().equals(PorterTalk.O_FOOD)),
                    "a batata é comida: a opção aparece");
            h.assertTrue(first.choices().stream().noneMatch(c -> c.id().equals(PorterTalk.O_MUSIC)), "sem contrato: sem músico");
            long s = first.session();
            Conversations.onChoose(pl, new ConvoNet.Choose(s, 1, PorterTalk.O_INVITE));
            ConvoNet.Page pick = lastPage();
            h.assertTrue(pick.choices().stream().anyMatch(c -> c.id().equals("item:3") && c.item().equals("minecraft:potato")),
                    "a batata está na lista: " + pick.choices());
            Conversations.onChoose(pl, new ConvoNet.Choose(s, 2, "item:3"));
            long before = pages();
            Conversations.onChoose(pl, new ConvoNet.Choose(s, 2, "item:3")); // pacote repetido
            h.assertTrue(pages() == before, "pacote repetido não mostrou nada de novo");
            h.assertTrue(lastPage().lines().stream().anyMatch(l -> l.text().startsWith("Pera, ter um convite")), "aceitou o convite");
            Conversations.onChoose(pl, new ConvoNet.Choose(s, 3, PorterTalk.O_NONE));
            h.assertTrue(lastPage().lines().stream().anyMatch(l -> l.text().equals("Eu deixei ele aqui em algum lugar. Cadê… cadê…")),
                    "procurando o convite");
            Conversations.onChoose(pl, new ConvoNet.Choose(s, 4, PorterTalk.O_NO_PARTY));
            ConvoNet.Page last = lastPage();
            h.assertTrue(last.closing(), "o goblin encerrou");
            h.assertTrue(last.lines().get(last.lines().size() - 1).text()
                    .equals("Droga, droga, tá bom eu vou pra casa, nem queria participar mesmo."), "última fala");
            h.assertTrue(pl.getInventory().getItem(3).is(Items.POTATO) && pl.getInventory().getItem(3).getCount() == 7,
                    "mostrar não gastou a batata");
            h.assertTrue(!Conversations.busy(pl), "conversa acabou");
            TalkMemory.Anecdote a = sim().data().talkMemory().find(g.id(), pl.getUUID(), TalkMemory.FAKE_INVITE)
                    .orElseThrow(() -> new AssertionError("não lembrou"));
            h.assertTrue(a.item().equals("minecraft:potato"), "lembra da batata: " + a);
            h.assertTrue(b instanceof CivilianBody c && c.onDuty() && NpcWalks.walking(c), "vai para casa andando");
            // Reencontro: o motivo existe e a fala é a da batata.
            h.assertTrue(GreetScript.reunionReason(pl, b, Optional.of(g), sim(), h.getLevel().getGameTime())
                    .equals(Optional.of(GreetScript.REUNION)), "reconhece o jogador");
            h.assertTrue(PorterTalk.reunion(a.item()).equals("VOCÊ! Você ser aquele humano do convite de batata!"), "fala do dono");
        } finally {
            cleanup(h, List.of(pl), g);
        }
        h.succeed();
    }

    private static Persona friend(GameTestHelper h, ServerPlayer pl, String name) {
        Persona p = persona(h, name, "villager");
        long now = h.getLevel().getGameTime();
        sim().remember(p, Episode.witnessed(Deed.SAVED_MY_LIFE, Subject.player(pl.getUUID()), Closeness.SELF, now, p.location(), 1.5f), now);
        return p;
    }

    /** "Deixa pra lá" encerra; o mesmo NPC não reabre logo; outro NPC também não pula em cima; clicar ainda funciona. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "convo")
    public static void leaveDoesNotReopen(GameTestHelper h) {
        ServerPlayer pl = player(h);
        Persona a = friend(h, pl, "Ana");
        Persona b2 = friend(h, pl, "Bia");
        try {
            Conversations.testClient = p -> p == pl;
            Conversations.testSent.clear();
            PersonaBody ba = body(h, a), bb = body(h, b2);
            ba.moveTo(pl.getX() + 1.5, pl.getY(), pl.getZ());
            bb.moveTo(pl.getX() - 1.5, pl.getY(), pl.getZ());
            h.assertTrue(Conversations.start(pl, ba, "greet", false), "Ana puxou conversa");
            h.assertTrue(!Conversations.start(pl, bb, "greet", false), "Bia não abre outra junto");
            h.assertTrue(!Conversations.startByPlayer(pl, bb, "greet"), "nem clicando");
            long s = lastPage().session();
            Conversations.onChoose(pl, new ConvoNet.Choose(s, 1, ConvoNet.LEAVE));
            h.assertTrue(!Conversations.busy(pl) && closed(s), "Deixa pra lá fechou");
            Conversations.onChoose(pl, new ConvoNet.Choose(s, 2, ConvoNet.LEAVE)); // repetido depois do fim: nada quebra
            h.assertTrue(Conversations.state(pl, ba) == ConversationBook.State.COOLDOWN, "Ana esperando");
            h.assertTrue(!Conversations.start(pl, ba, "greet", false), "Ana não reabre");
            h.assertTrue(!Conversations.start(pl, bb, "greet", false), "Bia também espera um pouco");
            h.assertTrue(Conversations.startByPlayer(pl, ba, "greet"), "o jogador clicando ainda conversa");
        } finally {
            cleanup(h, List.of(pl), a, b2);
        }
        h.succeed();
    }

    /** Morte, desconexão, troca de dimensão, NPC removido: a conversa some e a tela fecha. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "convo")
    public static void safetyCleanup(GameTestHelper h) {
        ServerPlayer pl = player(h);
        Persona a = friend(h, pl, "Caio");
        try {
            Conversations.testClient = p -> p == pl;
            Conversations.testSent.clear();
            PersonaBody ba = body(h, a);
            ba.moveTo(pl.getX() + 1.5, pl.getY(), pl.getZ());
            for (ConversationBook.EndReason r : List.of(ConversationBook.EndReason.DEATH, ConversationBook.EndReason.DIMENSION,
                    ConversationBook.EndReason.DISCONNECT)) {
                h.assertTrue(Conversations.startByPlayer(pl, ba, "greet"), "começou (" + r + ")");
                long s = lastPage().session();
                Conversations.onPlayerGone(pl, r);
                h.assertTrue(!Conversations.busy(pl) && !Conversations.busy(ba) && closed(s), "limpou: " + r);
            }
            h.assertTrue(Conversations.startByPlayer(pl, ba, "greet"), "começou (NPC removido)");
            long s = lastPage().session();
            ba.discard(); // sai do mundo: evento de verdade
            h.assertTrue(!Conversations.busy(pl) && closed(s), "NPC removido limpou");
        } finally {
            cleanup(h, List.of(pl), a);
        }
        h.succeed();
    }

    /** NPC com rancor não quer falar: nada aparece. Cliente sem o mod: nada aparece. */
    @GameTest(template = "empty", timeoutTicks = 200, batch = "convo")
    public static void noWillNoUi(GameTestHelper h) {
        ServerPlayer pl = player(h);
        Persona a = persona(h, "Duda", "villager");
        try {
            long now = h.getLevel().getGameTime();
            sim().remember(a, Episode.witnessed(Deed.ATTACKED_ME, Subject.player(pl.getUUID()), Closeness.SELF, now, a.location(), 2f), now);
            PersonaBody ba = body(h, a);
            ba.moveTo(pl.getX() + 1.5, pl.getY(), pl.getZ());
            Conversations.testClient = p -> false;
            Conversations.testSent.clear();
            h.assertTrue(!Conversations.startByPlayer(pl, ba, PorterScript.TOPIC), "cliente sem o mod: não abre");
            Conversations.testClient = p -> p == pl;
            h.assertTrue(!Conversations.start(pl, ba, "greet", true), "com rancor não quer falar");
            h.assertTrue(Conversations.testSent.isEmpty(), "nem tela, nem câmera");
            h.assertTrue(Conversations.state(pl, ba) == ConversationBook.State.IDLE, "nem espera: não houve tentativa");
            h.assertTrue(!(ba instanceof CivilianBody c) || !c.onDuty(), "o NPC não saiu da rotina");
        } finally {
            cleanup(h, List.of(pl), a);
        }
        h.succeed();
    }

    /** O NPC amigo vem a pé até o jogador e só então a tela abre. */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "convo")
    public static void npcWalksUpThenTalks(GameTestHelper h) {
        ServerPlayer pl = player(h);
        Persona a = friend(h, pl, "Edu");
        Conversations.testClient = p -> p == pl;
        Conversations.testSent.clear();
        PersonaBody ba = body(h, a);
        Vec3 far = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(0, FLOOR, 8)));
        ba.moveTo(far.x, far.y, far.z);
        if (!Conversations.start(pl, ba, "greet", true)) {
            cleanup(h, List.of(pl), a);
            throw new AssertionError("não começou a vir");
        }
        h.assertTrue(Conversations.testSent.isEmpty(), "ainda andando: nada na tela");
        h.assertTrue(Conversations.state(pl, ba) == ConversationBook.State.APPROACHING, "vindo");
        h.onEachTick(() -> {
            if (Conversations.state(pl, ba) == ConversationBook.State.ACTIVE && pages() > 0) {
                double d = ba.distanceTo(pl);
                cleanup(h, List.of(pl), a);
                h.assertTrue(d <= Conversations.TALK_RANGE + 0.5, "chegou perto: " + d);
                h.succeed();
            } else if (!Conversations.busy(pl)) {
                cleanup(h, List.of(pl), a);
                h.fail("desistiu antes de chegar");
            }
        });
    }
}
