package dev.aetherfall.lwe.sim.talk;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.persist.Codecs;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Casos que um NPC lembra de uma conversa com um jogador, com o detalhe que importa ("o humano me mostrou uma
 * BATATA dizendo que era o convite"). A memória comum ({@code Episode}) guarda o que a pessoa fez e muda a opinião;
 * aqui fica o detalhe para o NPC poder falar do caso depois, sem inventar: o item guardado é o item de verdade.
 *
 * <p>Vai para o save (campo opcional: saves antigos começam vazios).
 */
public final class TalkMemory {
    /** Tipos de caso conhecidos. Outros chats podem usar os seus (texto livre). */
    public static final String FAKE_INVITE = "fake_invite";

    /**
     * Um caso.
     *
     * @param item  id do item de verdade (ex.: {@code minecraft:potato}); vazio se não houve item
     * @param told  última vez que o NPC falou do caso com o jogador (0 = nunca)
     */
    public record Anecdote(UUID npc, UUID player, String kind, String item, long tick, long told) {
        static final Codec<Anecdote> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codecs.UUID_CODEC.fieldOf("npc").forGetter(Anecdote::npc),
                Codecs.UUID_CODEC.fieldOf("player").forGetter(Anecdote::player),
                Codec.STRING.fieldOf("kind").forGetter(Anecdote::kind),
                Codec.STRING.optionalFieldOf("item", "").forGetter(Anecdote::item),
                Codec.LONG.fieldOf("tick").forGetter(Anecdote::tick),
                Codec.LONG.optionalFieldOf("told", 0L).forGetter(Anecdote::told)
        ).apply(i, Anecdote::new));
    }

    public static final Codec<TalkMemory> CODEC = Anecdote.CODEC.listOf().xmap(l -> {
        TalkMemory m = new TalkMemory();
        m.cases.addAll(l);
        return m;
    }, m -> List.copyOf(m.cases));

    /** Limite de casos guardados (os mais antigos saem primeiro). */
    static final int MAX = 4000;

    private final List<Anecdote> cases = new ArrayList<>();

    /** Guarda um caso (o mesmo NPC, jogador e tipo: o novo substitui o antigo). */
    public void remember(UUID npc, UUID player, String kind, String item, long tick) {
        cases.removeIf(a -> a.npc.equals(npc) && a.player.equals(player) && a.kind.equals(kind));
        cases.add(new Anecdote(npc, player, kind, item == null ? "" : item, tick, 0));
        while (cases.size() > MAX) cases.remove(0);
    }

    public Optional<Anecdote> find(UUID npc, UUID player, String kind) {
        for (int i = cases.size() - 1; i >= 0; i--) {
            Anecdote a = cases.get(i);
            if (a.npc.equals(npc) && a.player.equals(player) && a.kind.equals(kind)) return Optional.of(a);
        }
        return Optional.empty();
    }

    /** Todos os casos que o NPC lembra (de qualquer jogador). */
    public List<Anecdote> of(UUID npc) {
        List<Anecdote> out = new ArrayList<>();
        for (Anecdote a : cases) if (a.npc.equals(npc)) out.add(a);
        return out;
    }

    /** O NPC acabou de contar o caso ao jogador (para não repetir toda hora). */
    public void told(UUID npc, UUID player, String kind, long now) {
        for (int i = 0; i < cases.size(); i++) {
            Anecdote a = cases.get(i);
            if (a.npc.equals(npc) && a.player.equals(player) && a.kind.equals(kind)) {
                cases.set(i, new Anecdote(a.npc, a.player, a.kind, a.item, a.tick, now));
            }
        }
    }

    public int size() {
        return cases.size();
    }
}
