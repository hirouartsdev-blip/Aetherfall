package dev.aetherfall.lwe.sim.talk;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * O goblin porteiro na porta da casa do jogador, com as falas EXATAS do dono (plano 25, "Porteiro" e "Convite
 * falso"). Aqui só a lógica da conversa, sem Minecraft, para dar para testar: quais opções aparecem, o que o goblin
 * responde e como acaba. Quem chama (o mod) confere tudo no servidor (comida no inventário, item no espaço
 * escolhido) e nunca tira item do jogador: mostrar o convite NÃO gasta o item.
 *
 * <p>Uma única fala de ligação não veio do dono: "Sei sim." (resposta à flauta com o nariz).
 */
public final class PorterTalk {
    // --- falas do dono (não mudar o texto) ---
    public static final String NOT_INVITED = "Você não foi convidado 😡";
    public static final String MY_HOUSE = "Essa é a minha casa";
    public static final String RENTED = "Mas o clube goblin alugou ela";
    public static final String DID_NOT_RENT = "Eu não aluguei nada 🤨";
    public static final String MOVE = "Sai da frente eu vou entrar";
    public static final String FOOD = "Eu trouxe comida";
    public static final String MUSICIAN = "Eu sou o músico que contrataram";
    public static final String INVITE = "Eu tenho o convite (mostrar item)";
    public static final String OWNER = "Então você ser dono do clube?";
    public static final String NEED_INVITE = "Você precisar de convite para entrar!";
    public static final String NOW_INVITED = "AGORA VOCÊ SER CONVIDADO!";
    public static final String NOSE_FLUTE = "Você saber tocar flauta com o nariz?";
    public static final String FAKE_ACCEPT = "Pera, ter um convite… quero dizer, ah sim, isso realmente ser o convite.";
    public static final String YOU_HAVE_NONE = "Me parece que você não tem um convite.";
    public static final String WHERE_IS_IT = "Eu deixei ele aqui em algum lugar. Cadê… cadê…";
    public static final String NO_PARTY = "Sem convite você não pode participar.";
    public static final String GOING_HOME = "Droga, droga, tá bom eu vou pra casa, nem queria participar mesmo.";
    public static final String POTATO_REUNION = "VOCÊ! Você ser aquele humano do convite de batata!";
    // --- ligação (não é do dono) ---
    public static final String FLUTE_YES = "Sei sim.";
    /** Saída de qualquer conversa. */
    public static final String LEAVE = "Deixa pra lá";

    public static final String POTATO = "minecraft:potato";

    /** Ids das opções (o que volta do cliente). Itens: {@code item:<espaço do inventário>}. */
    public static final String O_HOME = "home", O_RENT = "rent", O_MOVE = "move", O_FOOD = "food", O_MUSIC = "music",
            O_INVITE = "invite", O_FLUTE = "flute", O_NONE = "none", O_NO_PARTY = "noparty", O_LEAVE = "leave";
    public static final String ITEM_PREFIX = "item:";

    /** Um item que o jogador pode mostrar: espaço no inventário, id e nome (o cliente mostra o ícone). */
    public record Shown(int slot, String item, String name) {}

    /**
     * O que é verdade agora, conferido pelo servidor a cada passo.
     *
     * @param hasFood tem comida que serve para a festa
     * @param hired   está registrado que este jogador foi contratado/convidado como músico
     * @param items   itens que pode mostrar (um por tipo)
     */
    public record Facts(boolean hasFood, boolean hired, List<Shown> items) {}

    /** Uma opção na tela. {@code item} é o id do item (ícone) ou vazio. */
    public record Option(String id, String label, String item) {
        static Option of(String id, String label) {
            return new Option(id, label, "");
        }
    }

    /** Como a conversa acabou. */
    public enum Outcome {
        /** Continua. */
        NONE,
        /** O goblin deixa o jogador entrar. */
        LET_IN,
        /** O goblin enganado vai para casa a pé (e lembra do item mostrado). */
        WENT_HOME,
        /** O jogador desistiu ("Deixa pra lá"). */
        LEFT
    }

    /**
     * Um passo da conversa.
     *
     * @param said    o que o jogador disse (vazio no começo)
     * @param npc     o que o goblin responde
     * @param options próximas opções (vazio quando acaba)
     * @param shown   id do item que o jogador mostrou (no convite falso)
     */
    public record Reply(String said, List<String> npc, List<Option> options, Outcome outcome, Optional<String> shown) {
        public boolean ends() {
            return outcome != Outcome.NONE;
        }
    }

    private enum Step { DOOR, RENTED, FLUTE, PICK, ACCEPTED, SEARCHING, DONE }

    /** Uma conversa em andamento (guardada na sessão, no servidor). */
    public static final class Run {
        private Step step = Step.DOOR;
        private final Set<String> used = new HashSet<>();
        private String shown;

        public boolean done() {
            return step == Step.DONE;
        }

        public Optional<String> shown() {
            return Optional.ofNullable(shown);
        }
    }

    private PorterTalk() {}

    public static Run run() {
        return new Run();
    }

    /** O goblin vê o jogador chegando na porta. */
    public static Reply start(Run r, Facts f) {
        r.step = Step.DOOR;
        return new Reply("", List.of(NOT_INVITED), door(r, f), Outcome.NONE, Optional.empty());
    }

    /** As opções da porta (só as que são verdade agora). */
    static List<Option> door(Run r, Facts f) {
        List<Option> out = new ArrayList<>();
        if (!r.used.contains(O_HOME)) out.add(Option.of(O_HOME, MY_HOUSE));
        if (!r.used.contains(O_MOVE)) out.add(Option.of(O_MOVE, MOVE));
        if (f.hasFood()) out.add(Option.of(O_FOOD, FOOD));
        if (f.hired()) out.add(Option.of(O_MUSIC, MUSICIAN));
        if (!f.items().isEmpty()) out.add(Option.of(O_INVITE, INVITE));
        out.add(Option.of(O_LEAVE, LEAVE));
        return out;
    }

    /**
     * O jogador escolheu {@code id}. Opção que não existe agora (pacote velho, item que saiu do inventário, comida
     * que acabou) devolve vazio: quem chama ignora e mostra a mesma tela de novo.
     */
    public static Optional<Reply> choose(Run r, Facts f, String id) {
        if (r.step == Step.DONE || id == null) return Optional.empty();
        if (id.equals(O_LEAVE)) {
            r.step = Step.DONE;
            return Optional.of(new Reply(LEAVE, List.of(), List.of(), Outcome.LEFT, r.shown()));
        }
        switch (r.step) {
            case DOOR -> {
                if (!has(door(r, f), id)) return Optional.empty();
                switch (id) {
                    case O_HOME -> {
                        r.used.add(O_HOME);
                        r.step = Step.RENTED;
                        return reply(MY_HOUSE, RENTED, List.of(Option.of(O_RENT, DID_NOT_RENT), Option.of(O_LEAVE, LEAVE)));
                    }
                    case O_MOVE -> {
                        r.used.add(O_MOVE);
                        return reply(MOVE, NEED_INVITE, door(r, f));
                    }
                    case O_FOOD -> {
                        return end(r, FOOD, NOW_INVITED, Outcome.LET_IN);
                    }
                    case O_MUSIC -> {
                        r.step = Step.FLUTE;
                        return reply(MUSICIAN, NOSE_FLUTE, List.of(Option.of(O_FLUTE, FLUTE_YES), Option.of(O_LEAVE, LEAVE)));
                    }
                    case O_INVITE -> {
                        r.step = Step.PICK;
                        List<Option> items = new ArrayList<>();
                        for (Shown s : f.items()) items.add(new Option(ITEM_PREFIX + s.slot(), s.name(), s.item()));
                        items.add(Option.of(O_LEAVE, LEAVE));
                        return Optional.of(new Reply(INVITE, List.of(), items, Outcome.NONE, Optional.empty()));
                    }
                    default -> {
                        return Optional.empty();
                    }
                }
            }
            case RENTED -> {
                if (!id.equals(O_RENT)) return Optional.empty();
                r.step = Step.DOOR;
                return reply(DID_NOT_RENT, OWNER, door(r, f));
            }
            case FLUTE -> {
                if (!id.equals(O_FLUTE) || !f.hired()) return Optional.empty();
                return end(r, FLUTE_YES, NOW_INVITED, Outcome.LET_IN);
            }
            case PICK -> {
                if (!id.startsWith(ITEM_PREFIX)) return Optional.empty();
                int slot;
                try {
                    slot = Integer.parseInt(id.substring(ITEM_PREFIX.length()));
                } catch (NumberFormatException e) {
                    return Optional.empty();
                }
                Shown s = null;
                for (Shown x : f.items()) if (x.slot() == slot) s = x;
                if (s == null) return Optional.empty(); // o item não está mais lá
                r.shown = s.item();
                r.step = Step.ACCEPTED;
                return Optional.of(new Reply(INVITE + " — " + s.name(), List.of(FAKE_ACCEPT),
                        List.of(Option.of(O_NONE, YOU_HAVE_NONE)), Outcome.NONE, r.shown()));
            }
            case ACCEPTED -> {
                if (!id.equals(O_NONE)) return Optional.empty();
                r.step = Step.SEARCHING;
                return Optional.of(new Reply(YOU_HAVE_NONE, List.of(WHERE_IS_IT), List.of(Option.of(O_NO_PARTY, NO_PARTY)),
                        Outcome.NONE, r.shown()));
            }
            case SEARCHING -> {
                if (!id.equals(O_NO_PARTY)) return Optional.empty();
                return end(r, NO_PARTY, GOING_HOME, Outcome.WENT_HOME);
            }
            default -> {
                return Optional.empty();
            }
        }
    }

    private static Optional<Reply> reply(String said, String npc, List<Option> options) {
        return Optional.of(new Reply(said, List.of(npc), options, Outcome.NONE, Optional.empty()));
    }

    private static Optional<Reply> end(Run r, String said, String npc, Outcome o) {
        r.step = Step.DONE;
        return Optional.of(new Reply(said, List.of(npc), List.of(), o, r.shown()));
    }

    private static boolean has(List<Option> l, String id) {
        for (Option o : l) if (o.id().equals(id)) return true;
        return false;
    }

    // ------------------------------------------------------------------ reencontro

    /** Nomes em português de itens comuns (para "o convite de pão"). Outros itens: fala genérica. */
    static final Map<String, String> NAMES = Map.ofEntries(
            Map.entry(POTATO, "batata"),
            Map.entry("minecraft:baked_potato", "batata assada"),
            Map.entry("minecraft:poisonous_potato", "batata venenosa"),
            Map.entry("minecraft:bread", "pão"),
            Map.entry("minecraft:carrot", "cenoura"),
            Map.entry("minecraft:apple", "maçã"),
            Map.entry("minecraft:stick", "graveto"),
            Map.entry("minecraft:dirt", "terra"),
            Map.entry("minecraft:cobblestone", "pedra"),
            Map.entry("minecraft:paper", "papel"),
            Map.entry("minecraft:book", "livro"),
            Map.entry("minecraft:wheat", "trigo"),
            Map.entry("minecraft:bone", "osso"),
            Map.entry("minecraft:rotten_flesh", "carne podre"),
            Map.entry("minecraft:feather", "pena"),
            Map.entry("minecraft:emerald", "esmeralda"),
            Map.entry("minecraft:cookie", "biscoito"),
            Map.entry("minecraft:egg", "ovo"),
            Map.entry("minecraft:string", "linha"),
            Map.entry("minecraft:flint", "pederneira"));

    /**
     * O que o goblin enganado diz ao ver o jogador de novo. Só fala "convite de batata" se a memória diz batata;
     * outro item conhecido entra pelo nome; item desconhecido vira fala genérica.
     */
    public static String reunion(String item) {
        if (POTATO.equals(item)) return POTATO_REUNION;
        String name = item == null ? null : NAMES.get(item);
        if (name != null) return "VOCÊ! Você ser aquele humano do convite de " + name + "!";
        return "VOCÊ! Você ser aquele humano do convite falso!";
    }
}
