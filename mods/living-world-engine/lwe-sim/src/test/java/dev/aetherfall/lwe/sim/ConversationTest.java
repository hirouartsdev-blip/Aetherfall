package dev.aetherfall.lwe.sim;

import com.mojang.serialization.JsonOps;
import dev.aetherfall.lwe.sim.talk.ConversationBook;
import dev.aetherfall.lwe.sim.talk.ConversationBook.EndReason;
import dev.aetherfall.lwe.sim.talk.ConversationBook.Initiator;
import dev.aetherfall.lwe.sim.talk.ConversationBook.Session;
import dev.aetherfall.lwe.sim.talk.ConversationBook.State;
import dev.aetherfall.lwe.sim.talk.PorterTalk;
import dev.aetherfall.lwe.sim.talk.PorterTalk.Facts;
import dev.aetherfall.lwe.sim.talk.PorterTalk.Outcome;
import dev.aetherfall.lwe.sim.talk.PorterTalk.Reply;
import dev.aetherfall.lwe.sim.talk.PorterTalk.Shown;
import dev.aetherfall.lwe.sim.talk.TalkMemory;
import dev.aetherfall.lwe.sim.world.WorldData;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static dev.aetherfall.lwe.sim.Fixtures.definitions;
import static dev.aetherfall.lwe.sim.Fixtures.world;
import static org.junit.jupiter.api.Assertions.*;

/** Conversa automática com NPCs (plano 25): sessão no servidor, sem reabrir, limpeza; porteiro e convite falso. */
class ConversationTest {
    private final UUID player = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();
    private final UUID goblin = UUID.randomUUID();
    private final UUID ogre = UUID.randomUUID();
    private final ConversationBook.Timing t = ConversationBook.Timing.DEFAULT;

    // ------------------------------------------------------------------ sessão

    @Test
    void npcThatDoesNotWantToTalkCreatesNothing() {
        ConversationBook b = new ConversationBook();
        assertTrue(b.begin(player, goblin, "greet", Initiator.NPC, false, true, 0).isEmpty());
        assertFalse(b.busy(player));
        assertEquals(State.IDLE, b.stateOf(player, goblin, 0));
        assertTrue(b.history().isEmpty(), "nem fica registrado: não houve tentativa visível");
        // E logo depois, se passar a querer, pode (não houve espera).
        assertTrue(b.begin(player, goblin, "greet", Initiator.NPC, true, true, 1).isPresent());
    }

    @Test
    void fullLifecycleApproachActiveEndCooldownIdle() {
        ConversationBook b = new ConversationBook();
        Session s = b.begin(player, goblin, "greet", Initiator.NPC, true, true, 0).orElseThrow();
        assertEquals(State.APPROACHING, b.stateOf(player, goblin, 0));
        assertTrue(b.arrive(s.id(), true, 40));
        assertEquals(State.ACTIVE, b.stateOf(player, goblin, 40));
        Session ended = b.end(s.id(), EndReason.NPC_ENDED, 100).orElseThrow();
        assertEquals(State.ENDED, ended.state());
        assertEquals(State.COOLDOWN, b.stateOf(player, goblin, 101));
        assertEquals(State.IDLE, b.stateOf(player, goblin, 100 + t.cooldownNpcEnded()));
    }

    @Test
    void onlyOneConversationPerPlayerAndPerNpc() {
        ConversationBook b = new ConversationBook();
        b.begin(player, goblin, "greet", Initiator.NPC, true, false, 0).orElseThrow();
        assertTrue(b.begin(player, ogre, "greet", Initiator.NPC, true, false, 0).isEmpty(), "outro NPC não abre junto");
        assertTrue(b.begin(player, ogre, "greet", Initiator.PLAYER, true, false, 0).isEmpty(), "nem clicando");
        assertTrue(b.begin(other, goblin, "greet", Initiator.NPC, true, false, 0).isEmpty(), "o NPC está ocupado");
        assertTrue(b.begin(player, goblin, "greet", Initiator.NPC, true, false, 0).isEmpty(), "o mesmo NPC não abre outra");
        assertEquals(1, b.live().size());
    }

    @Test
    void leavingDoesNotReopenRightAway() {
        ConversationBook b = new ConversationBook();
        Session s = b.begin(player, goblin, "greet", Initiator.NPC, true, false, 0).orElseThrow();
        b.end(s.id(), EndReason.PLAYER_LEFT, 10);
        // O jogador continua perto: o detector tenta a cada 2 s e o NPC não reabre.
        for (long now = 11; now < 10 + t.cooldownPlayerLeft(); now += 40) {
            assertTrue(b.begin(player, goblin, "greet", Initiator.NPC, true, false, now).isEmpty(), "reabriu em " + now);
        }
        assertTrue(b.begin(player, goblin, "greet", Initiator.NPC, true, false, 10 + t.cooldownPlayerLeft()).isPresent());
    }

    @Test
    void afterAnyEndNoOtherNpcJumpsInImmediately() {
        ConversationBook b = new ConversationBook();
        Session s = b.begin(player, goblin, "greet", Initiator.NPC, true, false, 0).orElseThrow();
        b.end(s.id(), EndReason.NPC_ENDED, 10);
        assertTrue(b.begin(player, ogre, "greet", Initiator.NPC, true, false, 11).isEmpty());
        assertTrue(b.begin(player, ogre, "greet", Initiator.NPC, true, false, 10 + t.playerGap()).isPresent());
    }

    @Test
    void playerCanStillClickAfterLeaving() {
        ConversationBook b = new ConversationBook();
        Session s = b.begin(player, goblin, "greet", Initiator.NPC, true, false, 0).orElseThrow();
        b.end(s.id(), EndReason.PLAYER_LEFT, 10);
        assertTrue(b.begin(player, goblin, "talk", Initiator.PLAYER, true, false, 12).isPresent(),
                "a espera é para o NPC não insistir; quem clica quer falar");
    }

    @Test
    void duplicateAndLatePacketsAreIgnored() {
        ConversationBook b = new ConversationBook();
        Session s = b.begin(player, goblin, "greet", Initiator.NPC, true, true, 0).orElseThrow();
        assertFalse(b.accept(player, s.id(), 1), "ainda não começou (NPC vindo)");
        b.arrive(s.id(), true, 5);
        assertTrue(b.accept(player, s.id(), 1));
        assertFalse(b.accept(player, s.id(), 1), "o mesmo pacote de novo");
        assertFalse(b.accept(player, s.id(), 0), "pacote atrasado");
        assertTrue(b.accept(player, s.id(), 2));
        assertFalse(b.accept(other, s.id(), 3), "outro jogador não mexe na conversa");
        assertFalse(b.accept(player, s.id() + 99, 3), "conversa errada");
        b.end(s.id(), EndReason.PLAYER_LEFT, 9);
        assertFalse(b.accept(player, s.id(), 3), "conversa já acabou");
        assertTrue(b.end(s.id(), EndReason.PLAYER_LEFT, 9).isEmpty(), "encerrar duas vezes não faz nada");
        assertEquals(1, b.history().size());
    }

    @Test
    void reapproachingDoesNotDuplicateSession() {
        ConversationBook b = new ConversationBook();
        Session s = b.begin(player, goblin, "greet", Initiator.NPC, true, true, 0).orElseThrow();
        b.arrive(s.id(), true, 5);
        assertFalse(b.arrive(s.id(), true, 6), "chegar de novo não reinicia");
        assertEquals(State.ACTIVE, s.state());
        assertEquals(1, b.live().size());
    }

    @Test
    void disconnectDeathDimensionAndNpcGoneCleanUp() {
        for (EndReason r : List.of(EndReason.DISCONNECT, EndReason.DEATH, EndReason.DIMENSION, EndReason.ERROR)) {
            ConversationBook b = new ConversationBook();
            Session s = b.begin(player, goblin, "greet", Initiator.NPC, true, false, 0).orElseThrow();
            assertTrue(b.endPlayer(player, r, 5).isPresent());
            assertFalse(b.busy(player), r + ": jogador livre");
            assertFalse(b.npcBusy(goblin), r + ": NPC livre");
            assertEquals(r, s.endReason().orElseThrow());
            assertTrue(b.endPlayer(player, r, 6).isEmpty(), "de novo não faz nada");
        }
        ConversationBook b = new ConversationBook();
        b.begin(player, goblin, "greet", Initiator.NPC, true, false, 0).orElseThrow();
        assertTrue(b.endNpc(goblin, EndReason.NPC_GONE, 5).isPresent());
        assertFalse(b.busy(player));
        assertTrue(b.begin(player, ogre, "greet", Initiator.PLAYER, true, false, 6).isPresent(), "jogador pode falar com outro");
    }

    @Test
    void npcThatCannotReachGivesUpWithoutUi() {
        ConversationBook b = new ConversationBook();
        Session s = b.begin(player, goblin, "greet", Initiator.NPC, true, true, 0).orElseThrow();
        assertTrue(b.tick(t.approachTimeout()).isEmpty());
        List<Session> gave = b.tick(t.approachTimeout() + 1);
        assertEquals(1, gave.size());
        assertEquals(EndReason.UNREACHABLE, s.endReason().orElseThrow());
        assertEquals(State.COOLDOWN, b.stateOf(player, goblin, t.approachTimeout() + 2));
        assertFalse(b.busy(player));
    }

    @Test
    void contextLostOnArrivalEndsWithoutActive() {
        ConversationBook b = new ConversationBook();
        Session s = b.begin(player, goblin, "greet", Initiator.NPC, true, true, 0).orElseThrow();
        assertFalse(b.arrive(s.id(), false, 30));
        assertEquals(EndReason.CONTEXT_LOST, s.endReason().orElseThrow());
        assertFalse(b.busy(player));
    }

    @Test
    void serverStopClearsEverything() {
        ConversationBook b = new ConversationBook();
        b.begin(player, goblin, "greet", Initiator.NPC, true, false, 0);
        b.begin(other, ogre, "greet", Initiator.NPC, true, true, 0);
        assertEquals(2, b.clear(5).size());
        assertTrue(b.live().isEmpty());
        assertEquals(State.IDLE, b.stateOf(player, goblin, 6));
    }

    // ------------------------------------------------------------------ porteiro

    private static final Shown POTATO = new Shown(3, PorterTalk.POTATO, "Batata");
    private static final Shown DIRT = new Shown(7, "minecraft:dirt", "Terra");

    private static List<String> ids(Reply r) {
        return r.options().stream().map(PorterTalk.Option::id).toList();
    }

    @Test
    void porterOpensWithOwnersLineAndOnlyTrueOptions() {
        PorterTalk.Run r = PorterTalk.run();
        Reply first = PorterTalk.start(r, new Facts(false, false, List.of()));
        assertEquals(List.of("Você não foi convidado 😡"), first.npc());
        assertEquals(List.of(PorterTalk.O_HOME, PorterTalk.O_MOVE, PorterTalk.O_LEAVE), ids(first),
                "sem comida, sem contrato e sem item: só as opções verdadeiras");
        Reply all = PorterTalk.start(PorterTalk.run(), new Facts(true, true, List.of(POTATO)));
        assertEquals(List.of(PorterTalk.O_HOME, PorterTalk.O_MOVE, PorterTalk.O_FOOD, PorterTalk.O_MUSIC, PorterTalk.O_INVITE,
                PorterTalk.O_LEAVE), ids(all));
        assertEquals("Eu tenho o convite (mostrar item)", all.options().get(4).label());
    }

    @Test
    void myHouseExchangeUsesExactLines() {
        PorterTalk.Run r = PorterTalk.run();
        Facts f = new Facts(false, false, List.of());
        PorterTalk.start(r, f);
        Reply a = PorterTalk.choose(r, f, PorterTalk.O_HOME).orElseThrow();
        assertEquals("Essa é a minha casa", a.said());
        assertEquals(List.of("Mas o clube goblin alugou ela"), a.npc());
        assertEquals("Eu não aluguei nada 🤨", a.options().get(0).label());
        Reply b = PorterTalk.choose(r, f, PorterTalk.O_RENT).orElseThrow();
        assertEquals(List.of("Então você ser dono do clube?"), b.npc());
        assertFalse(ids(b).contains(PorterTalk.O_HOME), "não repete a mesma pergunta");
        Reply c = PorterTalk.choose(r, f, PorterTalk.O_MOVE).orElseThrow();
        assertEquals(List.of("Você precisar de convite para entrar!"), c.npc());
        assertEquals(Outcome.NONE, c.outcome());
    }

    @Test
    void foodAndMusicianOnlyWhenTrue() {
        PorterTalk.Run r = PorterTalk.run();
        Facts none = new Facts(false, false, List.of());
        PorterTalk.start(r, none);
        assertTrue(PorterTalk.choose(r, none, PorterTalk.O_FOOD).isEmpty(), "sem comida a opção não vale");
        assertTrue(PorterTalk.choose(r, none, PorterTalk.O_MUSIC).isEmpty(), "sem contrato a opção não vale");
        Facts food = new Facts(true, false, List.of());
        Reply in = PorterTalk.choose(r, food, PorterTalk.O_FOOD).orElseThrow();
        assertEquals(List.of("AGORA VOCÊ SER CONVIDADO!"), in.npc());
        assertEquals(Outcome.LET_IN, in.outcome());

        PorterTalk.Run m = PorterTalk.run();
        Facts hired = new Facts(false, true, List.of());
        PorterTalk.start(m, hired);
        assertEquals(List.of("Você saber tocar flauta com o nariz?"), PorterTalk.choose(m, hired, PorterTalk.O_MUSIC).orElseThrow().npc());
        assertEquals(Outcome.LET_IN, PorterTalk.choose(m, hired, PorterTalk.O_FLUTE).orElseThrow().outcome());
    }

    @Test
    void fakeInviteSequenceRemembersRealItem() {
        PorterTalk.Run r = PorterTalk.run();
        Facts f = new Facts(false, false, List.of(DIRT, POTATO));
        PorterTalk.start(r, f);
        Reply pick = PorterTalk.choose(r, f, PorterTalk.O_INVITE).orElseThrow();
        assertEquals(List.of("item:7", "item:3", PorterTalk.O_LEAVE), ids(pick));
        assertEquals(PorterTalk.POTATO, pick.options().get(1).item(), "o cliente mostra o ícone do item");
        assertTrue(PorterTalk.choose(r, f, "item:99").isEmpty(), "espaço que não tem o item: ignora");
        Reply s2 = PorterTalk.choose(r, f, "item:3").orElseThrow();
        assertEquals(List.of("Pera, ter um convite… quero dizer, ah sim, isso realmente ser o convite."), s2.npc());
        assertEquals("Me parece que você não tem um convite.", s2.options().get(0).label());
        Reply s4 = PorterTalk.choose(r, f, PorterTalk.O_NONE).orElseThrow();
        assertEquals(List.of("Eu deixei ele aqui em algum lugar. Cadê… cadê…"), s4.npc());
        assertEquals("Sem convite você não pode participar.", s4.options().get(0).label());
        Reply s6 = PorterTalk.choose(r, f, PorterTalk.O_NO_PARTY).orElseThrow();
        assertEquals(List.of("Droga, droga, tá bom eu vou pra casa, nem queria participar mesmo."), s6.npc());
        assertEquals(Outcome.WENT_HOME, s6.outcome());
        assertEquals(Optional.of(PorterTalk.POTATO), s6.shown(), "guarda o item de verdade");
        assertTrue(PorterTalk.choose(r, f, PorterTalk.O_NO_PARTY).isEmpty(), "acabou: pacote repetido não faz nada");
    }

    @Test
    void itemThatLeftInventoryIsRejected() {
        PorterTalk.Run r = PorterTalk.run();
        Facts f = new Facts(false, false, List.of(POTATO));
        PorterTalk.start(r, f);
        PorterTalk.choose(r, f, PorterTalk.O_INVITE).orElseThrow();
        Facts gone = new Facts(false, false, List.of());
        assertTrue(PorterTalk.choose(r, gone, "item:3").isEmpty(), "jogou a batata fora antes de mostrar");
    }

    @Test
    void leaveIsAlwaysThere() {
        PorterTalk.Run r = PorterTalk.run();
        Facts f = new Facts(false, false, List.of());
        PorterTalk.start(r, f);
        Reply bye = PorterTalk.choose(r, f, PorterTalk.O_LEAVE).orElseThrow();
        assertEquals(Outcome.LEFT, bye.outcome());
        assertEquals("Deixa pra lá", bye.said());
    }

    @Test
    void reunionSaysPotatoOnlyIfItWasPotato() {
        assertEquals("VOCÊ! Você ser aquele humano do convite de batata!", PorterTalk.reunion(PorterTalk.POTATO));
        assertEquals("VOCÊ! Você ser aquele humano do convite de pão!", PorterTalk.reunion("minecraft:bread"));
        assertFalse(PorterTalk.reunion("minecraft:bread").contains("batata"));
        assertEquals("VOCÊ! Você ser aquele humano do convite falso!", PorterTalk.reunion("othermod:thing"));
    }

    // ------------------------------------------------------------------ memória do caso

    @Test
    void talkMemorySurvivesSaveAndOldSavesLoad() {
        WorldSim w = world(7);
        w.data().talkMemory().remember(goblin, player, TalkMemory.FAKE_INVITE, PorterTalk.POTATO, 1234);
        var json = WorldData.CODEC.encodeStart(JsonOps.INSTANCE, w.data()).getOrThrow();
        WorldData back = WorldData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        TalkMemory.Anecdote a = back.talkMemory().find(goblin, player, TalkMemory.FAKE_INVITE).orElseThrow();
        assertEquals(PorterTalk.POTATO, a.item());
        assertEquals(1234, a.tick());
        assertTrue(back.talkMemory().find(ogre, player, TalkMemory.FAKE_INVITE).isEmpty());

        // Save antigo (sem o campo "talk" dentro de "law"): carrega vazio.
        var obj = json.getAsJsonObject();
        obj.getAsJsonObject("data").getAsJsonObject("law").remove("talk");
        WorldData old = WorldData.CODEC.parse(JsonOps.INSTANCE, obj).getOrThrow();
        assertEquals(0, old.talkMemory().size());
        assertNotNull(new WorldSim(definitions(), w.config(), old, new dev.aetherfall.lwe.sim.time.BudgetScheduler()));
    }

    @Test
    void sameCaseReplacesOldOneAndToldIsTracked() {
        TalkMemory m = new TalkMemory();
        m.remember(goblin, player, TalkMemory.FAKE_INVITE, "minecraft:dirt", 1);
        m.remember(goblin, player, TalkMemory.FAKE_INVITE, PorterTalk.POTATO, 2);
        assertEquals(1, m.size());
        assertEquals(PorterTalk.POTATO, m.find(goblin, player, TalkMemory.FAKE_INVITE).orElseThrow().item());
        m.told(goblin, player, TalkMemory.FAKE_INVITE, 50);
        assertEquals(50, m.find(goblin, player, TalkMemory.FAKE_INVITE).orElseThrow().told());
    }
}
