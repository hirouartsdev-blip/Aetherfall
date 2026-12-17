package dev.aetherfall.lwe.talk;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.entity.PersonaBody;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.talk.ConversationBook;
import dev.aetherfall.lwe.sim.talk.ConversationBook.EndReason;
import dev.aetherfall.lwe.sim.talk.ConversationBook.Initiator;
import dev.aetherfall.lwe.sim.talk.ConversationBook.Session;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

/**
 * Conversa automática com NPCs (plano 25, item 13.1 da lista 19). O servidor manda: aqui fica a única
 * {@link ConversationBook} (quem conversa com quem), os roteiros registrados e o detector de "o NPC tem motivo para
 * vir falar com o jogador".
 *
 * <h2>API para os outros chats</h2>
 * <ul>
 *   <li>{@link #register(String, ConvoScript)}: registra um assunto (roteiro) com nome;</li>
 *   <li>{@link #start(ServerPlayer, PersonaBody, String, boolean)}: o NPC puxa conversa sobre o assunto (andando até o
 *       jogador se {@code walk}); devolve falso se não deu (NPC sem vontade, alguém ocupado, esperando);</li>
 *   <li>{@link #addReason(Reason)}: um motivo para o NPC vir falar sozinho (o detector pergunta a cada 2 s);</li>
 *   <li>{@link #busy(ServerPlayer)}, {@link #end(ServerPlayer)}: saber se o jogador está conversando e encerrar.</li>
 * </ul>
 *
 * <p>Falha fechada: qualquer erro num roteiro encerra a conversa com {@code ERROR}, fecha a tela do jogador e solta
 * o NPC. Jogador sem o mod no cliente nunca entra numa conversa.
 */
public final class Conversations {
    /** Um motivo para o NPC vir falar sozinho com o jogador. Devolve o assunto, ou vazio se não tem motivo. */
    @FunctionalInterface
    public interface Reason {
        Optional<String> evaluate(ServerPlayer player, PersonaBody npc, Optional<Persona> persona, WorldSim sim, long now);
    }

    /** Distância em que o detector procura NPCs (blocos). */
    static final double LOOK_RADIUS = 14;
    /** Perto o bastante para conversar sem andar (blocos). */
    static final double TALK_RANGE = 3.2;
    /** Longe demais: só por segurança (o jogador foi levado/teleportado). Andar uns blocos NÃO encerra. */
    static final double SAFETY_RANGE = 64;

    static final ConversationBook BOOK = new ConversationBook();
    private static final Map<String, ConvoScript> scripts = new LinkedHashMap<>();
    private static final List<Reason> reasons = new ArrayList<>();
    private static final Map<Long, Live> live = new HashMap<>();
    /** Quem fica sabendo quando uma conversa acaba (Goblins: o porteiro saiu; etc.). */
    private static final List<BiConsumer<Session, ConvoScript.Ctx>> endListeners = new ArrayList<>();

    /** Teste: trata estes jogadores como se tivessem o mod no cliente e guarda o que seria enviado. */
    static Predicate<ServerPlayer> testClient = p -> false;
    static final List<CustomPacketPayload> testSent = new ArrayList<>();

    /** O que o servidor guarda de uma conversa viva. */
    static final class Live {
        final Session s;
        final ConvoScript script;
        final ConvoScript.Ctx ctx;
        final boolean holdNpc;
        /** Nós pusemos o NPC parado/andando (e precisamos soltar no fim). */
        boolean ownsPost;
        final List<ConvoNet.Line> transcript = new ArrayList<>();
        ConvoNet.Page lastPage;

        Live(Session s, ConvoScript script, ConvoScript.Ctx ctx, boolean holdNpc) {
            this.s = s;
            this.script = script;
            this.ctx = ctx;
            this.holdNpc = holdNpc;
        }
    }

    private Conversations() {}

    static {
        register("greet", new GreetScript());
        register(GreetScript.REUNION, new GreetScript.Reunion());
        register(PorterScript.TOPIC, new PorterScript());
        addReason(GreetScript::reunionReason);
        addReason(GreetScript::greetReason);
    }

    // ------------------------------------------------------------------ API

    /** Registra (ou troca) um assunto. */
    public static synchronized void register(String topic, ConvoScript script) {
        scripts.put(topic, script);
    }

    /** Acrescenta um motivo para o NPC vir falar sozinho (os primeiros registrados têm prioridade). */
    public static synchronized void addReason(Reason r) {
        reasons.add(r);
    }

    /** Avisa quando uma conversa acaba (com o motivo em {@code session.endReason()}). */
    public static synchronized void onEnd(BiConsumer<Session, ConvoScript.Ctx> listener) {
        endListeners.add(listener);
    }

    /** Assuntos registrados. */
    public static synchronized List<String> topics() {
        return List.copyOf(scripts.keySet());
    }

    public static boolean busy(ServerPlayer player) {
        return BOOK.busy(player.getUUID());
    }

    public static boolean busy(PersonaBody npc) {
        return BOOK.npcBusy(npc.getUUID());
    }

    /** Estado da dupla (IDLE, APPROACHING, ACTIVE, COOLDOWN...). */
    public static ConversationBook.State state(ServerPlayer player, PersonaBody npc) {
        return BOOK.stateOf(player.getUUID(), npc.getUUID(), now(player.getServer()));
    }

    /** Encerra a conversa do jogador como se ele tivesse escolhido "Deixa pra lá". */
    public static void end(ServerPlayer player) {
        BOOK.ofPlayer(player.getUUID()).ifPresent(s -> finish(s.id(), EndReason.PLAYER_LEFT));
    }

    /** O NPC encerra a conversa (ex.: foi chamado para lutar). */
    public static void npcEnds(PersonaBody npc) {
        BOOK.ofNpc(npc.getUUID()).ifPresent(s -> finish(s.id(), EndReason.NPC_ENDED));
    }

    /**
     * O NPC puxa conversa sobre {@code topic}. Avalia a vontade ({@link ConvoScript#wants}); se não quiser, nada
     * acontece. Com {@code walk}, o NPC vai a pé até o jogador (navegação normal); senão começa já se estiver perto.
     *
     * @return verdadeiro se a conversa começou ou o NPC está a caminho
     */
    public static boolean start(ServerPlayer player, PersonaBody npc, String topic, boolean walk) {
        return begin(player, npc, topic, Initiator.NPC, walk, true);
    }

    /** O jogador puxou conversa (clicou). Ignora a espera do NPC, mas não a regra de uma conversa por vez. */
    public static boolean startByPlayer(ServerPlayer player, PersonaBody npc, String topic) {
        return begin(player, npc, topic, Initiator.PLAYER, false, true);
    }

    /**
     * O NPC puxa conversa sem que esta classe mexa no posto dele (quem chama controla onde ele fica, como o porteiro
     * na porta da festa).
     */
    public static boolean startInPlace(ServerPlayer player, PersonaBody npc, String topic) {
        return begin(player, npc, topic, Initiator.NPC, false, false);
    }

    // ------------------------------------------------------------------ começo

    static long now(@Nullable MinecraftServer server) {
        return server == null ? 0 : server.overworld().getGameTime();
    }

    private static boolean canShow(ServerPlayer p) {
        return testClient.test(p) || ConvoNet.canShow(p);
    }

    private static synchronized boolean begin(ServerPlayer player, PersonaBody npc, String topic, Initiator who, boolean walk,
                                              boolean holdNpc) {
        try {
            ConvoScript script = scripts.get(topic);
            if (script == null || player.isRemoved() || !player.isAlive() || npc.isRemoved() || !npc.isAlive()) return false;
            if (player.level() != npc.level() || player.isSpectator() || player.isSleeping()) return false;
            if (!canShow(player)) return false; // cliente sem o mod: nunca abre (falha fechada)
            long now = now(player.getServer());
            if (!BOOK.canBegin(player.getUUID(), npc.getUUID(), who, now)) return false;
            if (who == Initiator.NPC && !npcFree(npc)) return false;
            Optional<WorldSim> sim = LweServer.get().flatMap(LweServer::sim);
            Optional<Persona> persona = npc.personaId().flatMap(id -> sim.flatMap(s -> s.personas().get(id))).filter(Persona::alive);
            // Avaliação: sem vontade, nada (nem estado, nem tela, nem câmera).
            ConvoScript.Ctx probe = new ConvoScript.Ctx(player, npc, persona, sim, 0, topic);
            if (!script.wants(probe)) return false;
            boolean far = npc.distanceTo(player) > TALK_RANGE || !npc.hasLineOfSight(player);
            boolean approach = walk && far && holdNpc && npc instanceof CivilianBody;
            if (far && !approach) return false; // longe e sem poder andar: não começa
            Session s = BOOK.begin(player.getUUID(), npc.getUUID(), topic, who, true, approach, now).orElse(null);
            if (s == null) return false;
            ConvoScript.Ctx ctx = new ConvoScript.Ctx(player, npc, persona, sim, s.id(), topic);
            ctx.state.putAll(probe.state);
            Live l = new Live(s, script, ctx, holdNpc);
            live.put(s.id(), l);
            if (approach) {
                walkTo(l);
                return true;
            }
            return open(l);
        } catch (RuntimeException e) {
            LivingWorld.LOG.error("Conversa: erro ao começar ({}), nada foi aberto", topic, e);
            BOOK.ofPlayer(player.getUUID()).ifPresent(s -> finish(s.id(), EndReason.ERROR));
            return false;
        }
    }

    /** O NPC está livre para vir conversar (não está lutando, em posto de combate, de serviço ou fugindo)? */
    static boolean npcFree(PersonaBody npc) {
        if (npc.getTarget() != null) return false;
        if (npc instanceof CivilianBody c) {
            if (dev.aetherfall.lwe.combat.CombatBrain.holdsPosition(c)) return false; // posto de combate: não sai
            if (c.onDuty()) return false; // tripulação de nave, guarda no portão, fugindo...
        }
        return true;
    }

    /** Começa de verdade: o NPC para, olha para o jogador, e a primeira página vai para a tela. */
    private static boolean open(Live l) {
        long now = now(l.ctx.player.getServer());
        if (l.s.state() == ConversationBook.State.APPROACHING && !BOOK.arrive(l.s.id(), true, now)) {
            finish(l.s.id(), EndReason.CONTEXT_LOST);
            return false;
        }
        hold(l);
        ConvoScript.Step first = l.script.open(l.ctx);
        if (first == null) {
            finish(l.s.id(), EndReason.ERROR);
            return false;
        }
        show(l, first);
        return true;
    }

    /** O NPC fica parado olhando para o jogador durante a conversa. */
    private static void hold(Live l) {
        PersonaBody npc = l.ctx.npc;
        npc.getNavigation().stop();
        npc.getLookControl().setLookAt(l.ctx.player);
        if (l.holdNpc && npc instanceof CivilianBody c && (!c.onDuty() || l.ownsPost)) {
            c.setDutyWalk(c.position(), l.ctx.player.getEyePosition());
            l.ownsPost = true;
        }
    }

    private static void walkTo(Live l) {
        if (!(l.ctx.npc instanceof CivilianBody c)) return;
        Vec3 p = l.ctx.player.position();
        Vec3 away = c.position().subtract(p).multiply(1, 0, 1);
        if (away.lengthSqr() < 0.01) away = new Vec3(1, 0, 0);
        Vec3 spot = p.add(away.normalize().scale(2.0));
        c.setDutyWalk(spot, l.ctx.player.getEyePosition());
        l.ownsPost = true;
    }

    // ------------------------------------------------------------------ páginas

    private static void show(Live l, ConvoScript.Step step) {
        // Só a troca de agora (o que o jogador disse e a resposta): o painel não cresce até cobrir a tela.
        l.transcript.clear();
        if (!step.said.isEmpty()) l.transcript.add(new ConvoNet.Line(false, step.said));
        for (String t : step.npc) l.transcript.add(new ConvoNet.Line(true, t));
        List<ConvoNet.Choice> options = new ArrayList<>(step.options);
        boolean closing = step.end;
        if (!closing && options.stream().noneMatch(c -> c.id().equals(ConvoNet.LEAVE))) {
            options.add(new ConvoNet.Choice(ConvoNet.LEAVE, dev.aetherfall.lwe.sim.talk.PorterTalk.LEAVE, "")); // sempre há saída
        }
        String name = l.ctx.persona.map(Persona::name).orElse(l.ctx.npc.getName().getString());
        String sub = "", moodLabel = "";
        int moodColor = 0xFFAAAAAA;
        if (l.ctx.persona.isPresent() && l.ctx.sim.isPresent()) {
            // Quem é e o que acha do jogador, como no painel de conversa de sempre.
            Persona p = l.ctx.persona.get();
            WorldSim sim = l.ctx.sim.get();
            var home = p.home().flatMap(sim.communities()::settlement);
            sub = Talk.subtitle(sim, p, home);
            Talk.Mood m = Talk.Mood.of(p.mind().opinionOf(dev.aetherfall.lwe.sim.memory.Subject.player(l.ctx.player.getUUID()),
                    p.personality(), now(l.ctx.player.getServer())));
            boolean neighbor = home.isPresent() && sim.justice().book().citizen(home.get().id(), l.ctx.player.getUUID());
            moodLabel = Talk.moodLabel(m, neighbor);
            moodColor = Talk.moodColor(m);
        }
        ConvoNet.Page page = new ConvoNet.Page(l.s.id(), l.ctx.npc.getId(), name, sub, moodLabel, moodColor,
                List.copyOf(l.transcript), closing ? List.of() : options, closing);
        l.lastPage = page;
        send(l.ctx.player, page);
        if (closing) finish(l.s.id(), EndReason.NPC_ENDED, false);
    }

    private static void send(ServerPlayer player, CustomPacketPayload p) {
        if (testClient.test(player)) {
            testSent.add(p);
            return;
        }
        ConvoNet.send(player, p);
    }

    /** Escolha do jogador (pacote). Valida tudo: conversa dele, viva, sequência nova, opção que existe. */
    static synchronized void onChoose(ServerPlayer player, ConvoNet.Choose c) {
        Live l = live.get(c.session());
        try {
            if (l == null || !l.s.player().equals(player.getUUID())) {
                // Conversa que já acabou (ou não é dele): manda fechar a tela, por garantia.
                send(player, new ConvoNet.Close(c.session()));
                return;
            }
            if (!BOOK.accept(player.getUUID(), c.session(), c.seq())) return; // repetido, atrasado ou ainda vindo
            if (c.id().equals(ConvoNet.FAIL)) {
                finish(l.s.id(), EndReason.ERROR);
                return;
            }
            if (c.id().equals(ConvoNet.LEAVE)) {
                finish(l.s.id(), EndReason.PLAYER_LEFT);
                return;
            }
            boolean offered = l.lastPage != null && l.lastPage.choices().stream().anyMatch(o -> o.id().equals(c.id()));
            ConvoScript.Step next = offered ? l.script.choose(l.ctx, c.id()) : null;
            if (next == null) {
                if (l.lastPage != null) send(player, l.lastPage); // opção que não vale agora: a tela fica como está
                return;
            }
            show(l, next);
        } catch (RuntimeException e) {
            LivingWorld.LOG.error("Conversa: erro na escolha '{}', encerrando", c.id(), e);
            if (l != null) finish(l.s.id(), EndReason.ERROR);
        }
    }

    // ------------------------------------------------------------------ fim

    static void finish(long id, EndReason reason) {
        finish(id, reason, true);
    }

    private static synchronized void finish(long id, EndReason reason, boolean closeUi) {
        Live l = live.remove(id);
        MinecraftServer server = l != null ? l.ctx.player.getServer() : LweServer.get().map(LweServer::server).orElse(null);
        Optional<Session> s = BOOK.end(id, reason, now(server));
        if (l == null) return;
        if (closeUi && !l.ctx.player.hasDisconnected()) send(l.ctx.player, new ConvoNet.Close(id));
        release(l);
        try {
            l.script.ended(l.ctx, reason);
        } catch (RuntimeException e) {
            LivingWorld.LOG.error("Conversa: erro ao encerrar o roteiro", e);
        }
        s.ifPresent(ended -> {
            for (var listener : List.copyOf(endListeners)) {
                try {
                    listener.accept(ended, l.ctx);
                } catch (RuntimeException e) {
                    LivingWorld.LOG.error("Conversa: erro num ouvinte do fim", e);
                }
            }
        });
        LivingWorld.LOG.debug("Conversa #{} ({}) acabou: {}", id, l.s.topic(), reason);
    }

    /** Solta o NPC (só se fomos nós que o prendemos). O roteiro pode ter dado outro posto depois (voltar para casa). */
    private static void release(Live l) {
        if (!l.ownsPost || !(l.ctx.npc instanceof CivilianBody c) || c.isRemoved()) return;
        if (l.ctx.state.containsKey(KEEP_POST)) return;
        c.setDuty(null, null);
    }

    /** O roteiro põe esta chave no {@code ctx.state} quando deu um posto novo ao NPC no fim (não soltar). */
    public static final String KEEP_POST = "lwe:keep_post";

    // ------------------------------------------------------------------ segurança (eventos)

    public static void onPlayerGone(ServerPlayer player, EndReason reason) {
        BOOK.ofPlayer(player.getUUID()).ifPresent(s -> finish(s.id(), reason));
    }

    public static void onNpcGone(Entity npc) {
        if (npc instanceof PersonaBody) BOOK.ofNpc(npc.getUUID()).ifPresent(s -> finish(s.id(), EndReason.NPC_GONE));
    }

    // ------------------------------------------------------------------ a cada tick

    private static final Map<UUID, Long> nextLook = new HashMap<>();

    public static synchronized void tick(MinecraftServer server) {
        long now = now(server);
        // NPC que não chegou a tempo: desiste sem tela.
        for (Live l : List.copyOf(live.values())) {
            if (l.s.state() == ConversationBook.State.APPROACHING && now - l.s.since() > BOOK.timing().approachTimeout()) {
                finish(l.s.id(), EndReason.UNREACHABLE);
            }
        }
        BOOK.tick(now);
        NpcWalks.tick(now);
        if (now % 5 == 0) {
            for (Live l : List.copyOf(live.values())) check(l, now);
        }
        // Detector: cada jogador a cada 2 s (espalhado), só se não está conversando.
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            long at = nextLook.getOrDefault(p.getUUID(), now + (p.getUUID().hashCode() & 31));
            if (now < at) {
                nextLook.putIfAbsent(p.getUUID(), at);
                continue;
            }
            nextLook.put(p.getUUID(), now + 40);
            try {
                look(p, now);
            } catch (RuntimeException e) {
                LivingWorld.LOG.error("Conversa: erro no detector", e);
            }
        }
    }

    /** Confere uma conversa viva (segurança) e move o NPC que está vindo. */
    private static void check(Live l, long now) {
        ServerPlayer p = l.ctx.player;
        PersonaBody npc = l.ctx.npc;
        if (p.isRemoved() || p.hasDisconnected()) {
            finish(l.s.id(), EndReason.DISCONNECT);
            return;
        }
        if (!p.isAlive()) {
            finish(l.s.id(), EndReason.DEATH);
            return;
        }
        if (npc.isRemoved() || !npc.isAlive()) {
            finish(l.s.id(), EndReason.NPC_GONE);
            return;
        }
        if (p.level() != npc.level()) {
            finish(l.s.id(), EndReason.DIMENSION);
            return;
        }
        if (npc.distanceTo(p) > SAFETY_RANGE) {
            finish(l.s.id(), l.s.state() == ConversationBook.State.APPROACHING ? EndReason.UNREACHABLE : EndReason.ERROR);
            return;
        }
        if (l.s.state() == ConversationBook.State.APPROACHING) {
            // Foi chamado para outra coisa (luta, posto de combate): desiste sem tela.
            if (npc.getTarget() != null || (npc instanceof CivilianBody c && dev.aetherfall.lwe.combat.CombatBrain.holdsPosition(c))) {
                finish(l.s.id(), EndReason.CONTEXT_LOST);
                return;
            }
            if (npc.distanceTo(p) <= TALK_RANGE && npc.hasLineOfSight(p)) {
                // Chegou: confere de novo se ainda quer e se o jogador não está em apuros.
                boolean ok = !inTrouble(p, now) && l.script.wants(l.ctx);
                if (!ok) {
                    finish(l.s.id(), EndReason.CONTEXT_LOST);
                    return;
                }
                open(l);
            } else if (now % 20 == 0) {
                walkTo(l); // o jogador andou: atualiza o destino
            }
        } else if (l.s.state() == ConversationBook.State.ACTIVE) {
            if (npc.getTarget() != null) { // atacado ou chamado para lutar: o NPC encerra
                finish(l.s.id(), EndReason.NPC_ENDED);
                return;
            }
        }
    }

    /**
     * Durante a conversa o NPC fica de frente para o jogador (cabeça e corpo), mesmo se o jogador andar em volta dele.
     * Chamado a cada tick.
     */
    private static void face(Live l) {
        face(l.ctx.npc, l.ctx.player);
        PersonaBody npc = l.ctx.npc;
        ServerPlayer p = l.ctx.player;
        // O posto de conversa guarda para onde olhar: atualiza (sem recalcular caminho) para seguir o jogador.
        if (l.ownsPost && npc instanceof CivilianBody c && c.onDuty() && npc.tickCount % 5 == 0) {
            c.setDutyWalk(c.position(), p.getEyePosition());
        }
    }

    /** Cabeça e corpo do NPC virados para o jogador (suave). */
    static void face(PersonaBody npc, ServerPlayer p) {
        npc.getLookControl().setLookAt(p, 40f, 40f);
        double dx = p.getX() - npc.getX(), dz = p.getZ() - npc.getZ();
        if (dx * dx + dz * dz > 0.01) {
            float yaw = (float) (Math.atan2(dz, dx) * 180 / Math.PI) - 90f;
            float body = net.minecraft.util.Mth.approachDegrees(npc.getYRot(), yaw, 25f);
            npc.setYRot(body);
            npc.setYBodyRot(body);
            npc.setYHeadRot(net.minecraft.util.Mth.approachDegrees(npc.getYHeadRot(), yaw, 40f));
        }
    }

    /**
     * Logo depois do tick do NPC (antes de o jogo mandar a posição aos jogadores): se ele está numa conversa, fica de
     * frente para o jogador. Assim a IA dele não desvira o corpo antes de os clientes verem.
     */
    public static void afterNpcTick(net.minecraft.world.entity.Entity e) {
        if (!(e instanceof PersonaBody b)) return;
        ServerPlayer clicked = Talk.heldBy(b); // conversa de clique (painel de sempre): também fica de frente
        if (clicked != null) {
            face(b, clicked);
            return;
        }
        if (live.isEmpty()) return;
        Session s = BOOK.ofNpc(b.getUUID()).orElse(null);
        if (s == null || s.state() != ConversationBook.State.ACTIVE) return;
        Live l = live.get(s.id());
        if (l != null && l.ctx.npc == b) face(l);
    }

    /** O jogador está em luta ou levou dano há pouco: NPC não puxa conversa. */
    static boolean inTrouble(ServerPlayer p, long now) {
        return p.hurtTime > 0 || p.tickCount - p.getLastHurtByMobTimestamp() < 200 && p.getLastHurtByMob() != null
                || p.isSleeping() || p.isFallFlying() || p.isPassenger() || p.isSpectator();
    }

    /** Procura um NPC perto com motivo para falar com o jogador. */
    private static void look(ServerPlayer p, long now) {
        if (BOOK.busy(p.getUUID()) || Talk.talking(p) || reasons.isEmpty() || !canShow(p) || inTrouble(p, now) || !p.isAlive()) return;
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        if (sim == null) return;
        AABB box = p.getBoundingBox().inflate(LOOK_RADIUS, 4, LOOK_RADIUS);
        List<PersonaBody> near = p.serverLevel().getEntitiesOfClass(PersonaBody.class, box,
                b -> b.isAlive() && b.personaId().isPresent() && !BOOK.npcBusy(b.getUUID()));
        near.sort(Comparator.comparingDouble(b -> b.distanceToSqr(p)));
        int checked = 0;
        for (PersonaBody b : near) {
            if (checked++ >= 8) break; // poucos por vez
            if (!BOOK.canBegin(p.getUUID(), b.getUUID(), Initiator.NPC, now) || !npcFree(b) || !b.hasLineOfSight(p)) continue;
            Optional<Persona> persona = b.personaId().flatMap(sim.personas()::get).filter(Persona::alive);
            if (persona.isEmpty()) continue;
            for (Reason r : List.copyOf(reasons)) {
                Optional<String> topic = r.evaluate(p, b, persona, sim, now);
                if (topic.isPresent() && start(p, b, topic.get(), true)) return;
            }
        }
    }

    // ------------------------------------------------------------------ status e limpeza

    static List<String> status() {
        List<String> out = new ArrayList<>();
        for (Live l : live.values()) {
            out.add("#" + l.s.id() + " " + l.ctx.player.getGameProfile().getName() + " ↔ " + l.ctx.npc.getName().getString()
                    + " [" + l.s.topic() + ", " + l.s.state() + "]");
        }
        for (ConversationBook.Ended e : BOOK.history()) {
            out.add("acabou #" + e.id() + " [" + e.topic() + "]: " + e.reason());
        }
        return out;
    }

    public static synchronized void clear() {
        for (Live l : List.copyOf(live.values())) release(l);
        live.clear();
        BOOK.clear(0);
        nextLook.clear();
        testSent.clear();
        NpcWalks.clear();
    }
}
