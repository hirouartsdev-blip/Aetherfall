package dev.aetherfall.lwe.sim.talk;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Quem está conversando com quem — a autoridade é o servidor. Uma conversa ("sessão") liga UM jogador a UM NPC
 * e passa pelos estados {@code IDLE -> EVALUATING -> APPROACHING -> ACTIVE -> ENDED -> COOLDOWN -> IDLE}.
 *
 * <p>Regras (pedido do dono, plano 25):
 * <ul>
 *   <li>NPC que não quer falar não cria nada: {@link #begin} com {@code wants = false} só devolve vazio
 *       (nem tela, nem câmera, nem registro);</li>
 *   <li>uma conversa por jogador, e o NPC só conversa com um jogador por vez;</li>
 *   <li>a conversa só acaba quando o NPC encerra, quando o jogador escolhe "Deixa pra lá" ou por segurança
 *       (desconexão, morte, troca de dimensão, NPC sumiu, erro);</li>
 *   <li>depois de acabar, o mesmo NPC espera um tempo ({@code cooldown}) antes de puxar conversa de novo com
 *       aquele jogador, e nenhum NPC puxa conversa sozinho logo em seguida ({@code playerGap});</li>
 *   <li>pacote de escolha repetido ou atrasado é ignorado (número de sequência).</li>
 * </ul>
 *
 * <p>Nada disto vai para o save: conversa é coisa do momento. Ao reiniciar, tudo começa em {@code IDLE}.
 */
public final class ConversationBook {
    public enum State { IDLE, EVALUATING, APPROACHING, ACTIVE, ENDED, COOLDOWN }

    /** Quem começou: o NPC (andou até o jogador ou viu ele chegar) ou o próprio jogador (clicou no NPC). */
    public enum Initiator { NPC, PLAYER }

    /** Por que a conversa acabou (vai para o log e decide o tempo de espera). */
    public enum EndReason {
        /** O jogador escolheu "Deixa pra lá" (ou fechou a tela). */
        PLAYER_LEFT(true),
        /** O NPC disse o que tinha a dizer e encerrou. */
        NPC_ENDED(false),
        /** O NPC não chegou até o jogador (caminho fechado, demorou demais). */
        UNREACHABLE(false),
        /** Na hora de começar, o motivo já não valia (jogador em luta, NPC chamado para outra coisa...). */
        CONTEXT_LOST(false),
        DISCONNECT(true),
        DEATH(true),
        DIMENSION(true),
        NPC_GONE(false),
        /** Algo deu errado (tela não abriu, pacote estranho): fecha tudo e devolve o jogador ao normal. */
        ERROR(true),
        SERVER_STOP(false);

        /** Acabou por causa do jogador: o NPC espera mais antes de tentar de novo. */
        public final boolean playerSide;

        EndReason(boolean playerSide) {
            this.playerSide = playerSide;
        }
    }

    /** Tempos, em ticks (20 por segundo). */
    public record Timing(long approachTimeout, long cooldownPlayerLeft, long cooldownNpcEnded, long cooldownFailed,
                         long playerGap) {
        /** 30 s para chegar; 10 min de espera depois de "Deixa pra lá"; 3 min depois de o NPC encerrar. */
        public static final Timing DEFAULT = new Timing(30 * 20, 10 * 60 * 20, 3 * 60 * 20, 60 * 20, 45 * 20);

        long cooldown(EndReason r) {
            return switch (r) {
                case PLAYER_LEFT, DEATH, DISCONNECT, DIMENSION, ERROR -> cooldownPlayerLeft;
                case NPC_ENDED -> cooldownNpcEnded;
                case UNREACHABLE, CONTEXT_LOST, NPC_GONE, SERVER_STOP -> cooldownFailed;
            };
        }
    }

    /** Uma conversa. {@code topic} diz de que se trata ("porter", "greet", "remember_invite"...). */
    public static final class Session {
        private final long id;
        private final UUID player;
        private final UUID npc;
        private final String topic;
        private final Initiator initiator;
        private State state;
        private long since;
        private int lastSeq;
        private EndReason endReason;

        Session(long id, UUID player, UUID npc, String topic, Initiator initiator, State state, long now) {
            this.id = id;
            this.player = player;
            this.npc = npc;
            this.topic = topic;
            this.initiator = initiator;
            this.state = state;
            this.since = now;
        }

        public long id() { return id; }
        public UUID player() { return player; }
        public UUID npc() { return npc; }
        public String topic() { return topic; }
        public Initiator initiator() { return initiator; }
        public State state() { return state; }
        /** Desde quando está no estado atual. */
        public long since() { return since; }
        public Optional<EndReason> endReason() { return Optional.ofNullable(endReason); }

        public boolean live() {
            return state == State.APPROACHING || state == State.ACTIVE;
        }

        @Override
        public String toString() {
            return "Conversa#" + id + "[" + topic + ", " + state + (endReason != null ? ", " + endReason : "") + "]";
        }
    }

    /** O que ficou de uma conversa que acabou (para o log e o comando de status). */
    public record Ended(long id, UUID player, UUID npc, String topic, EndReason reason, long at) {}

    private final Timing timing;
    private long nextId = 1;
    /** Conversa viva de cada jogador (no máximo uma). */
    private final Map<UUID, Session> byPlayer = new HashMap<>();
    /** Conversa viva de cada NPC (no máximo uma). */
    private final Map<UUID, Session> byNpc = new HashMap<>();
    /** Até quando o NPC espera para puxar conversa de novo com o jogador ("jogador|npc"). */
    private final Map<String, Long> pairCooldown = new HashMap<>();
    /** Até quando nenhum NPC puxa conversa sozinho com o jogador. */
    private final Map<UUID, Long> playerGap = new HashMap<>();
    private final Deque<Ended> history = new ArrayDeque<>();
    private static final int HISTORY = 32;

    public ConversationBook() {
        this(Timing.DEFAULT);
    }

    public ConversationBook(Timing timing) {
        this.timing = timing;
    }

    public Timing timing() {
        return timing;
    }

    private static String pair(UUID player, UUID npc) {
        return player + "|" + npc;
    }

    /**
     * O NPC (ou o jogador) quer começar uma conversa. {@code wants} é a decisão do NPC depois de avaliar motivo,
     * vontade, relação, distância e situação: se for {@code false}, nada acontece — nenhum estado, nenhuma tela.
     *
     * @param approach o NPC ainda precisa andar até o jogador ({@code APPROACHING}); senão começa já ({@code ACTIVE})
     * @return a conversa nova, ou vazio se não pode começar agora (jogador ou NPC ocupados, ainda esperando...)
     */
    public Optional<Session> begin(UUID player, UUID npc, String topic, Initiator who, boolean wants, boolean approach, long now) {
        if (!wants || player == null || npc == null) return Optional.empty(); // EVALUATING -> IDLE, sem rastro
        if (!canBegin(player, npc, who, now)) return Optional.empty();
        Session s = new Session(nextId++, player, npc, topic == null ? "" : topic, who,
                approach ? State.APPROACHING : State.ACTIVE, now);
        byPlayer.put(player, s);
        byNpc.put(npc, s);
        return Optional.of(s);
    }

    /** Pode começar uma conversa agora? (Sem criar nada.) O detector de aproximação pergunta isto antes. */
    public boolean canBegin(UUID player, UUID npc, Initiator who, long now) {
        if (byPlayer.containsKey(player) || byNpc.containsKey(npc)) return false;
        if (who == Initiator.PLAYER) return true; // quem clicou quer falar: a espera é só para o NPC não insistir
        Long gap = playerGap.get(player);
        if (gap != null && now < gap) return false;
        Long cd = pairCooldown.get(pair(player, npc));
        return cd == null || now >= cd;
    }

    /** O jogador está numa conversa (ou um NPC está vindo falar com ele)? O detector de aproximação fica parado. */
    public boolean busy(UUID player) {
        return byPlayer.containsKey(player);
    }

    public boolean npcBusy(UUID npc) {
        return byNpc.containsKey(npc);
    }

    public Optional<Session> ofPlayer(UUID player) {
        return Optional.ofNullable(byPlayer.get(player));
    }

    public Optional<Session> ofNpc(UUID npc) {
        return Optional.ofNullable(byNpc.get(npc));
    }

    public Optional<Session> get(long id) {
        for (Session s : byPlayer.values()) if (s.id == id) return Optional.of(s);
        return Optional.empty();
    }

    public Collection<Session> live() {
        return List.copyOf(byPlayer.values());
    }

    /**
     * O NPC chegou perto do jogador. Se ainda vale ({@code stillValid}), a conversa começa ({@code ACTIVE}); senão
     * desiste sem mostrar nada ({@code COOLDOWN}).
     */
    public boolean arrive(long id, boolean stillValid, long now) {
        Session s = get(id).orElse(null);
        if (s == null || s.state != State.APPROACHING) return false;
        if (!stillValid) {
            end(id, EndReason.CONTEXT_LOST, now);
            return false;
        }
        s.state = State.ACTIVE;
        s.since = now;
        s.lastSeq = 0;
        return true;
    }

    /**
     * Uma escolha do jogador chegou. Só vale se é a conversa viva dele, já começada, e o número de sequência é
     * novo (pacote repetido ou atrasado é ignorado e não muda nada).
     */
    public boolean accept(UUID player, long id, int seq) {
        Session s = byPlayer.get(player);
        if (s == null || s.id != id || s.state != State.ACTIVE || seq <= s.lastSeq) return false;
        s.lastSeq = seq;
        return true;
    }

    /**
     * Encerra a conversa (ACTIVE ou APPROACHING -> ENDED -> COOLDOWN). Chamar de novo não faz nada.
     *
     * @return a conversa encerrada (estado {@code ENDED}), ou vazio se ela já tinha acabado
     */
    public Optional<Session> end(long id, EndReason reason, long now) {
        Session s = get(id).orElse(null);
        if (s == null) return Optional.empty();
        return Optional.of(close(s, reason, now));
    }

    private Session close(Session s, EndReason reason, long now) {
        byPlayer.remove(s.player, s);
        byNpc.remove(s.npc, s);
        s.state = State.ENDED;
        s.since = now;
        s.endReason = reason;
        pairCooldown.merge(pair(s.player, s.npc), now + timing.cooldown(reason), Math::max);
        // Depois de qualquer conversa (ou tentativa), o jogador tem um respiro antes do próximo NPC.
        playerGap.merge(s.player, now + timing.playerGap, Math::max);
        history.addLast(new Ended(s.id, s.player, s.npc, s.topic, reason, now));
        while (history.size() > HISTORY) history.removeFirst();
        return s;
    }

    /** Segurança: o jogador saiu, morreu ou trocou de mundo. Encerra o que ele tiver. */
    public Optional<Session> endPlayer(UUID player, EndReason reason, long now) {
        Session s = byPlayer.get(player);
        return s == null ? Optional.empty() : Optional.of(close(s, reason, now));
    }

    /** Segurança: o NPC sumiu (morreu, foi removido, descarregou). Encerra o que ele tiver. */
    public Optional<Session> endNpc(UUID npc, EndReason reason, long now) {
        Session s = byNpc.get(npc);
        return s == null ? Optional.empty() : Optional.of(close(s, reason, now));
    }

    /**
     * Passa o tempo: NPC que não chegou em {@code approachTimeout} desiste (sem tela); esperas vencidas são
     * apagadas. Devolve as conversas que acabaram aqui (quem chama solta o NPC).
     */
    public List<Session> tick(long now) {
        List<Session> out = new ArrayList<>();
        for (Session s : List.copyOf(byPlayer.values())) {
            if (s.state == State.APPROACHING && now - s.since > timing.approachTimeout) out.add(close(s, EndReason.UNREACHABLE, now));
        }
        for (Iterator<Map.Entry<String, Long>> it = pairCooldown.entrySet().iterator(); it.hasNext(); ) {
            if (now >= it.next().getValue()) it.remove();
        }
        playerGap.values().removeIf(t -> now >= t);
        return out;
    }

    /** Estado da dupla jogador+NPC agora (para testes e para o comando de status). */
    public State stateOf(UUID player, UUID npc, long now) {
        Session s = byPlayer.get(player);
        if (s != null && s.npc.equals(npc)) return s.state;
        Long cd = pairCooldown.get(pair(player, npc));
        return cd != null && now < cd ? State.COOLDOWN : State.IDLE;
    }

    /** Quanto falta (ticks) para o NPC poder puxar conversa de novo com o jogador. */
    public long cooldownLeft(UUID player, UUID npc, long now) {
        Long cd = pairCooldown.get(pair(player, npc));
        return cd == null ? 0 : Math.max(0, cd - now);
    }

    public List<Ended> history() {
        return List.copyOf(history);
    }

    /** Servidor parando: encerra tudo (ninguém fica preso numa conversa ao voltar). */
    public List<Session> clear(long now) {
        List<Session> out = new ArrayList<>();
        for (Session s : List.copyOf(byPlayer.values())) out.add(close(s, EndReason.SERVER_STOP, now));
        pairCooldown.clear();
        playerGap.clear();
        return out;
    }
}
