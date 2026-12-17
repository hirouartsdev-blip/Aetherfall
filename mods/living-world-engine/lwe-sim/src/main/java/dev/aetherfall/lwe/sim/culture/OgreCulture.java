package dev.aetherfall.lwe.sim.culture;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Cultura dos ogros (item 13.4), sem Minecraft: papéis na aldeia, regras de caça que não esgotam os bichos, quando há
 * banquete e as histórias da fogueira.
 *
 * <p>Ogros não são só monstros grandes: caçam em grupo pequeno, pescam com lança, guardam comida e comemoram com
 * banquete, tambor, palmas, canto grave e dança pesada. Ninguém nasce do nada: a carne só vem de bicho que já existia no
 * mundo, e a caça para quando sobra pouco.
 */
public final class OgreCulture {
    private OgreCulture() {}

    /** Papel de cada ogro na vida da aldeia. */
    public enum Role { CHIEF, DRUMMER, STORYTELLER, HUNTER, FISHER, COOK }

    // ------------------------------------------------------------------ caça

    /** Sobram sempre pelo menos estes bichos da mesma espécie por perto (para a criação continuar). */
    public static final int MIN_LEFT = 3;
    /** Bichos caçados por aldeia por dia, no máximo. */
    public static final int DAILY_KILLS = 2;
    /** Grupo de caça: de 2 a 3 ogros. */
    public static final int MIN_HUNTERS = 2, MAX_HUNTERS = 3;

    /** O que se sabe de um bicho candidato a presa. */
    public record Prey(int sameKindNearby, boolean tamed, boolean named, boolean leashed, boolean baby, boolean nearPlayerHome,
                       boolean penned) {}

    /**
     * Pode caçar esse bicho? Nunca bicho de estimação, com nome, na coleira, filhote, cercado ou perto da casa de um
     * jogador; nunca o último dos de perto; e só até o limite do dia.
     */
    public static boolean mayHunt(Prey p, int killedToday) {
        if (p.tamed() || p.named() || p.leashed() || p.baby() || p.nearPlayerHome() || p.penned()) return false;
        if (killedToday >= DAILY_KILLS) return false;
        return p.sameKindNearby() - 1 >= MIN_LEFT;
    }

    /** Quantos vão caçar, dos ogros livres agora (menos de 2: ninguém caça, quem está livre pesca). */
    public static int hunters(int free) {
        return free < MIN_HUNTERS ? 0 : Math.min(MAX_HUNTERS, free);
    }

    /** Etapas da caçada. */
    public enum Phase { TRACK, CHASE, SURROUND, STRIKE, DONE }

    /** Perto o bastante para cercar (blocos) e para golpear com a lança. */
    public static final double SURROUND_AT = 8, STRIKE_AT = 3;

    /**
     * Próxima etapa: rastrear até ver a presa, perseguir até perto, cercar (cada um vai para um lado), e só golpear
     * quando a roda estiver fechada (ou a presa encostar em alguém). Presa morta ou perdida: fim.
     */
    public static Phase next(Phase now, boolean preyAlive, boolean seen, double distance, int inPlace, int hunters) {
        if (!preyAlive) return Phase.DONE;
        return switch (now) {
            case TRACK -> seen ? Phase.CHASE : Phase.TRACK;
            case CHASE -> !seen && distance > 24 ? Phase.TRACK : distance <= SURROUND_AT ? Phase.SURROUND : Phase.CHASE;
            case SURROUND -> distance > SURROUND_AT * 2 ? Phase.CHASE
                    : inPlace >= Math.max(1, hunters - 1) || distance <= STRIKE_AT ? Phase.STRIKE : Phase.SURROUND;
            case STRIKE -> distance > SURROUND_AT ? Phase.CHASE : Phase.STRIKE;
            case DONE -> Phase.DONE;
        };
    }

    /** Ângulo (radianos) do lugar de cada caçador em volta da presa: lados opostos, para fechar a fuga. */
    public static double surroundAngle(int index, int hunters, double fromAngle) {
        return fromAngle + Math.PI * 2 * index / Math.max(1, hunters);
    }

    // ------------------------------------------------------------------ banquete

    /** Banquete no máximo a cada 3 dias. */
    public static final int FEAST_EVERY_DAYS = 3;
    /** Carne/peixe por ogro para valer um banquete. */
    public static final int FOOD_PER_OGRE = 2;

    /** Há banquete hoje? Precisa de comida guardada para todos e de alguns dias desde o último. */
    public static boolean feastDue(long day, long lastFeastDay, int foodInStock, int ogres) {
        if (ogres <= 0) return false;
        if (lastFeastDay >= 0 && day - lastFeastDay < FEAST_EVERY_DAYS) return false;
        return foodInStock >= ogres * FOOD_PER_OGRE;
    }

    /** Quanto de comida o banquete gasta (o resto fica guardado). */
    public static int feastCost(int ogres) {
        return Math.max(1, ogres) * FOOD_PER_OGRE;
    }

    // ------------------------------------------------------------------ papéis

    /**
     * Papéis dos ogros da aldeia, sempre os mesmos para os mesmos ogros: o mais velho (primeiro da lista) é o chefe do
     * banquete; depois tambor, contador de histórias, caçadores, pescador e cozinheiro.
     */
    public static Map<UUID, Role> roles(List<UUID> ogresByAge) {
        Map<UUID, Role> out = new LinkedHashMap<>();
        Role[] order = {Role.CHIEF, Role.DRUMMER, Role.STORYTELLER, Role.HUNTER, Role.HUNTER, Role.FISHER, Role.COOK};
        for (int i = 0; i < ogresByAge.size(); i++) {
            Role r = i < order.length ? order[i] : (i % 2 == 0 ? Role.HUNTER : Role.FISHER);
            out.put(ogresByAge.get(i), r);
        }
        return out;
    }

    /** Ordena por idade (o mais velho primeiro), desempate pelo id: a mesma aldeia dá sempre a mesma ordem. */
    public static List<UUID> byAge(Map<UUID, Long> bornAt) {
        List<UUID> out = new ArrayList<>(bornAt.keySet());
        out.sort(Comparator.<UUID>comparingLong(bornAt::get).thenComparing(UUID::toString));
        return out;
    }

    // ------------------------------------------------------------------ falas

    /**
     * Falas do dono (2026-12-16), exatamente como ele escreveu. Vão também nos arquivos de diálogo (espécie ogre);
     * aqui ficam para o teste conferir que nenhuma se perdeu.
     */
    public static final List<String> OWNER_LINES = List.of(
            "Você ser muito feio",
            "Porque ogro não poder matar você? Você ser pequeno e carnudo tipo ovelha",
            "Minha mãe dizer que sou o mais bonito da aldeia",
            "Porque aquele villager correu? Ele não querer virar comida?",
            "Humano ser muito burro",
            "Eu saber contar, mas ficar muito difícil depois do 2",
            "Eu não vou vender pra você eu não saber quanto é 10 esmeraldas");

    /** Histórias da fogueira (o contador fala uma por banquete, para quem estiver perto). */
    public static final List<List<String>> STORIES = List.of(
            List.of("Ogro contar história do avô.", "Avô lutar com urso. Urso ganhar.", "Avô fazer amizade com urso. Fim."),
            List.of("Uma vez ogro pescar peixe muito grande.", "Peixe ser maior que ogro.", "...Ogro talvez estar sonhando."),
            List.of("Antigamente ogros morar na montanha.", "Montanha ficar com frio.", "Ogros descer. Montanha continuar lá."),
            List.of("Ogro caçar porco com lança.", "Porco correr para um lado. Ogro correr para outro.", "Ninguém ganhar. Porco feliz."),
            List.of("História de quando chefe contar até 3.", "Todos ogros ficar com medo.", "Ninguém saber o que vir depois do 2."));

    /** Canto grave do banquete (sílabas que os ogros cantam juntos). */
    public static final List<String> CHANTS = List.of("HUM... HUM... HO!", "OOO-GA! OOO-GA!", "Carne! Fogo! Carne!", "BUM. BUM. HO!");

    /** A conversa do gato (só com evento real; ver {@link PetIncident}). A ordem é a da conversa. */
    public static final List<String> CAT_LINES = List.of(
            "Gato? Ogro não ver gato. Ogro ver coelho de orelha pequena.",
            "Coelho muito difícil de acertar com lança. Correr, pular, fazer miau.",
            "...Tá bom. Ogro comer. Era gato.",
            "Ogro guardar os bigodes. Você querer os bigodes?");
}
