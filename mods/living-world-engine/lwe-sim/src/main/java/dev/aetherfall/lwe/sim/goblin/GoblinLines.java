package dev.aetherfall.lwe.sim.goblin;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Falas curtas dos Goblins na festa e nas travessuras (aparecem no chat de quem está perto). Do jeito que o dono
 * escreveu os Goblins: debochados, gananciosos, trapaceiros e atrapalhados, com o "ser" no lugar dos verbos.
 *
 * <p>As falas do porteiro e do convite falso são do chat do Diálogo; aqui não tem nenhuma delas.
 */
public final class GoblinLines {
    public enum When {
        /** O batedor olhando a casa de longe. */
        SCOUT,
        /** O grupo saindo da vila. */
        MARCH,
        /** Chegando na casa. */
        ARRIVE,
        DANCE, EAT, LAUGH,
        /** Bagunça sem estragar nada (porta, alçapão, bloco de nota). */
        MESS,
        /** Porteiro foi embora: discutem quem fica na porta. */
        ARGUE_DOOR,
        /** Travessura: bate na porta e foge. */
        PRANK,
        /** A festa acabou bem. */
        LEAVE,
        /** Alguém bateu num Goblin: fogem rindo. */
        RUN
    }

    private static final Map<When, Map<GoblinTemper, List<String>>> LINES = new EnumMap<>(When.class);

    private static void put(When w, GoblinTemper t, String... lines) {
        LINES.computeIfAbsent(w, k -> new EnumMap<>(GoblinTemper.class)).put(t, List.of(lines));
    }

    static {
        put(When.SCOUT, GoblinTemper.DEBOCHADO, "Hihi... casa de humano ser feia por fora.", "Humano nem saber que eu estar olhando.");
        put(When.SCOUT, GoblinTemper.GANANCIOSO, "Aquela casa ter cheiro de comida.", "Muita coisa lá dentro. Muita.");
        put(When.SCOUT, GoblinTemper.TRAPACEIRO, "Porta ali. Janela ali. Fácil, fácil.", "Eu contar tudo pro bando. Menos a parte que eu querer.");
        put(When.SCOUT, GoblinTemper.ATRAPALHADO, "Shhh! Eu estar escondido. Acho.", "Qual ser a casa mesmo? Aquela? Ou aquela?");

        put(When.MARCH, GoblinTemper.DEBOCHADO, "Festa na casa do humano! Ele nem saber!", "Bora, bora! Humano ter cama macia!");
        put(When.MARCH, GoblinTemper.GANANCIOSO, "Eu levar a comida. A comida ser minha no caminho.", "Quem chegar primeiro pegar o melhor lugar.");
        put(When.MARCH, GoblinTemper.TRAPACEIRO, "Ninguém contar pro humano, combinado?", "Eu saber o caminho. Mais ou menos.");
        put(When.MARCH, GoblinTemper.ATRAPALHADO, "Espera! Meu pé ficar preso na raiz!", "Pra que lado ser a festa?");

        put(When.ARRIVE, GoblinTemper.DEBOCHADO, "Chegamos! Casa mais feia que eu imaginar!", "Hehehe, humano não estar em casa.");
        put(When.ARRIVE, GoblinTemper.GANANCIOSO, "Eu entrar primeiro!", "Essa casa agora ser do clube.");
        put(When.ARRIVE, GoblinTemper.TRAPACEIRO, "Porta de madeira. Goblin gostar de porta de madeira.", "Entrar quietinho... quietinho...");
        put(When.ARRIVE, GoblinTemper.ATRAPALHADO, "Ai! Quem colocar essa parede aqui?", "Eu achar a porta! Não, isso ser janela.");

        put(When.DANCE, GoblinTemper.DEBOCHADO, "Olha eu dançar melhor que humano!", "Dança do goblin! Pé pra lá, pé pra cá!");
        put(When.DANCE, GoblinTemper.GANANCIOSO, "Eu dançar mais, eu ganhar mais comida.", "Ninguém dançar no meu canto!");
        put(When.DANCE, GoblinTemper.TRAPACEIRO, "Gira, gira! Ninguém ver eu pisar no pé dele.", "Dança secreta do clube. Não contar.");
        put(When.DANCE, GoblinTemper.ATRAPALHADO, "Opa! Opa! Eu cair de novo!", "Esquerda ser qual lado?");

        put(When.EAT, GoblinTemper.DEBOCHADO, "Comida de goblin ser melhor que de humano. Mas eu comer.", "Nham! Hehe.");
        put(When.EAT, GoblinTemper.GANANCIOSO, "Esse pedaço ser meu. E esse também.", "Ninguém olhar minha comida!");
        put(When.EAT, GoblinTemper.TRAPACEIRO, "Eu só provar. Pra ver se não ter veneno.", "Shh, eu esconder um pedaço pra depois.");
        put(When.EAT, GoblinTemper.ATRAPALHADO, "Deixei cair... mas ainda servir.", "Isso ser pão ou ser pedra?");

        put(When.LAUGH, GoblinTemper.DEBOCHADO, "HAHAHA! Humano vai voltar e achar a gente aqui!", "Hihihihi!");
        put(When.LAUGH, GoblinTemper.GANANCIOSO, "Hehehe, melhor festa. Festa de graça!", "Hah! Tudo nosso!");
        put(When.LAUGH, GoblinTemper.TRAPACEIRO, "Hihi, ninguém saber que fui eu.", "Kekeke!");
        put(When.LAUGH, GoblinTemper.ATRAPALHADO, "Por que todo mundo rir? Eu rir também! HAHA!", "Hehe... do que a gente estar rindo?");

        put(When.MESS, GoblinTemper.DEBOCHADO, "Abre, fecha, abre, fecha! Hahaha!", "Humano gostar da porta assim? Não? Ótimo.");
        put(When.MESS, GoblinTemper.GANANCIOSO, "Essa porta ser minha agora. Eu abrir quando quiser.", "Barulho de goblin rico!");
        put(When.MESS, GoblinTemper.TRAPACEIRO, "Eu mudar tudo de lugar... não, só a porta. Por enquanto.", "Tic, tac, ninguém achar quem foi.");
        put(When.MESS, GoblinTemper.ATRAPALHADO, "Eu só querer fechar! Por que abrir?", "Essa coisa fazer barulho sozinha!");

        put(When.ARGUE_DOOR, GoblinTemper.DEBOCHADO, "Porteiro fugir! Hahaha, porteiro medroso!", "Eu não ficar na porta, eu ser bonito demais.");
        put(When.ARGUE_DOOR, GoblinTemper.GANANCIOSO, "Quem ficar na porta perder a comida. Eu não!", "Porteiro ganhar o quê? Nada? Não.");
        put(When.ARGUE_DOOR, GoblinTemper.TRAPACEIRO, "Ele ficar na porta! Ele! Não eu!", "Vamos tirar na sorte. Eu sempre ganhar na sorte.");
        put(When.ARGUE_DOOR, GoblinTemper.ATRAPALHADO, "Cadê o porteiro? Eu ser o porteiro? Ah não.", "Eu ficar na porta, mas onde ser a porta?");

        put(When.PRANK, GoblinTemper.DEBOCHADO, "Toc toc! Hahaha, corre!", "Humano abrir a porta e não ter ninguém! Hihi!");
        put(When.PRANK, GoblinTemper.GANANCIOSO, "Toc toc, entrega de nada!", "Eu bater, você correr, combinado?");
        put(When.PRANK, GoblinTemper.TRAPACEIRO, "Abre tudo e some! Kekeke!", "Ninguém ver, ninguém saber.");
        put(When.PRANK, GoblinTemper.ATRAPALHADO, "Eu bater na porta errada? Bater de novo!", "Correr pra que lado?!");

        put(When.LEAVE, GoblinTemper.DEBOCHADO, "Festa boa! Humano nem merecer.", "Tchau, casa feia! A gente voltar!");
        put(When.LEAVE, GoblinTemper.GANANCIOSO, "Eu levar a lembrança... na barriga.", "Próxima festa ser na casa maior.");
        put(When.LEAVE, GoblinTemper.TRAPACEIRO, "Ninguém viu nada. Nada aconteceu.", "Saindo de fininho...");
        put(When.LEAVE, GoblinTemper.ATRAPALHADO, "Esperem eu! Eu ainda estar dentro!", "Por onde a gente entrar mesmo?");

        put(When.RUN, GoblinTemper.DEBOCHADO, "Ai! Humano sem graça! Corre, bando!", "Hahaha, nem doer! Corre!");
        put(When.RUN, GoblinTemper.GANANCIOSO, "Pega a comida e corre!", "Festa acabou! Cada um por si!");
        put(When.RUN, GoblinTemper.TRAPACEIRO, "Não fui eu! Foi ele!", "Plano B! Plano B ser correr!");
        put(When.RUN, GoblinTemper.ATRAPALHADO, "Aaaah! Pra onde, pra onde?!", "Eu tropeçar na festa!");
    }

    private GoblinLines() {}

    /** Uma fala para a situação, pelo jeito do Goblin. {@code salt} muda a escolha (o tick, por exemplo). */
    public static String pick(When when, GoblinTemper temper, UUID who, long salt) {
        List<String> l = LINES.get(when).get(temper);
        return l.get(Math.floorMod(who.hashCode() * 31 + (int) (salt ^ (salt >>> 32)), l.size()));
    }

    /** Todas as falas de uma situação (testes). */
    public static List<String> all(When when, GoblinTemper temper) {
        return LINES.get(when).get(temper);
    }
}
