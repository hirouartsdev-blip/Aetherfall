package dev.aetherfall.lwe.talk;

import dev.aetherfall.lwe.entity.PersonaBody;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.talk.ConversationBook;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Um assunto de conversa (o "roteiro"). Cada assunto tem um nome ({@code topic}) e é registrado uma vez com
 * {@link Conversations#register}. Tudo roda no servidor; o cliente só mostra.
 *
 * <pre>{@code
 * Conversations.register("ogre_cat", new ConvoScript() {
 *     public boolean wants(Ctx c) { return gatoSumiuDeVerdade(c); }      // falso: nada aparece
 *     public Step open(Ctx c) {
 *         return Step.npc("Você perder bicho pequeno? Ogro ver coelho de orelha pequena.")
 *                 .option("what", "Que coelho?").leave();
 *     }
 *     public Step choose(Ctx c, String id) {
 *         if (id.equals("what")) return Step.npc("Ogro comer. Quer os bigodes?").end();
 *         return null;                                                   // escolha que não existe: ignora
 *     }
 * });
 * }</pre>
 */
public interface ConvoScript {
    /**
     * O NPC quer falar agora? Chamado antes de começar e de novo quando o NPC chega perto do jogador. Falso: nada
     * acontece (nem tela, nem câmera). Padrão: quer.
     */
    default boolean wants(Ctx c) {
        return true;
    }

    /** Primeira página (o NPC fala primeiro). */
    Step open(Ctx c);

    /**
     * O jogador escolheu {@code id} (nunca é "leave": "Deixa pra lá" é tratado antes). Devolva a próxima página, ou
     * {@code null} se a opção não vale agora (a tela fica como está).
     */
    @Nullable
    Step choose(Ctx c, String id);

    /** A conversa acabou (por qualquer motivo, inclusive erro). Para limpar o que o roteiro guardou. */
    default void ended(Ctx c, ConversationBook.EndReason reason) {}

    /** Quem conversa com quem. {@code state} é um lugar para o roteiro guardar o que precisar entre as páginas. */
    final class Ctx {
        public final ServerPlayer player;
        public final PersonaBody npc;
        public final Optional<Persona> persona;
        public final Optional<WorldSim> sim;
        public final long session;
        public final String topic;
        public final Map<String, Object> state = new HashMap<>();

        Ctx(ServerPlayer player, PersonaBody npc, Optional<Persona> persona, Optional<WorldSim> sim, long session, String topic) {
            this.player = player;
            this.npc = npc;
            this.persona = persona;
            this.sim = sim;
            this.session = session;
            this.topic = topic;
        }

        public long now() {
            return player.serverLevel().getServer().overworld().getGameTime();
        }

        @SuppressWarnings("unchecked")
        public <T> T get(String key) {
            return (T) state.get(key);
        }
    }

    /**
     * Uma página: o que o jogador acabou de dizer (opcional), o que o NPC fala, e as opções. {@link #end()} marca que
     * o NPC encerra depois desta página. "Deixa pra lá" ({@link #leave()}) deve estar em toda página que não encerra.
     */
    final class Step {
        String said = "";
        final List<String> npc = new ArrayList<>();
        final List<ConvoNet.Choice> options = new ArrayList<>();
        boolean end;

        public static Step npc(String... lines) {
            Step s = new Step();
            for (String l : lines) s.npc.add(l);
            return s;
        }

        /** O que o jogador disse antes (aparece na tela como fala dele). */
        public Step said(String text) {
            this.said = text == null ? "" : text;
            return this;
        }

        public Step line(String text) {
            npc.add(text);
            return this;
        }

        public Step option(String id, String label) {
            options.add(new ConvoNet.Choice(id, label, ""));
            return this;
        }

        /** Opção com o ícone de um item (ex.: escolher um item do inventário). */
        public Step option(String id, String label, String itemId) {
            options.add(new ConvoNet.Choice(id, label, itemId == null ? "" : itemId));
            return this;
        }

        /** Acrescenta a opção de saída "Deixa pra lá". */
        public Step leave() {
            options.add(new ConvoNet.Choice(ConvoNet.LEAVE, dev.aetherfall.lwe.sim.talk.PorterTalk.LEAVE, ""));
            return this;
        }

        /** O NPC encerra depois desta página. */
        public Step end() {
            this.end = true;
            options.clear();
            return this;
        }

        public List<String> lines() {
            return List.copyOf(npc);
        }

        public boolean ends() {
            return end;
        }
    }
}
