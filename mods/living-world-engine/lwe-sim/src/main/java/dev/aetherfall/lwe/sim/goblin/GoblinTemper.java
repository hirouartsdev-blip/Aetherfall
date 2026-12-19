package dev.aetherfall.lwe.sim.goblin;

import dev.aetherfall.lwe.sim.civ.Personality;
import dev.aetherfall.lwe.sim.civ.Trait;

import java.util.UUID;

/**
 * O jeito de cada Goblin (plano do dono, doc 25): debochado, ganancioso, trapaceiro ou atrapalhado. Não vai para o
 * save: sai da personalidade que a Persona já tem, então o mesmo Goblin tem sempre o mesmo jeito.
 */
public enum GoblinTemper {
    /** Ri de tudo, provoca, faz careta. Na festa: ri alto e dança. */
    DEBOCHADO,
    /** Quer tudo para ele. Na festa: come primeiro (dentro do limite da festa) e guarda as sobras. */
    GANANCIOSO,
    /** Esperto e mentiroso. Na festa: mexe em portas e alçapões, se esconde, faz barulho. */
    TRAPACEIRO,
    /** Tropeça, erra a dança, derruba as coisas. Na festa: cai sentado, se perde dentro da casa. */
    ATRAPALHADO;

    public static GoblinTemper of(UUID id, Personality p) {
        // Um pouco de sorte fixa por Goblin, para dois Goblins de personalidade parecida não serem iguais.
        float luck = (Math.floorMod(id.hashCode(), 1000)) / 1000f * 0.3f;
        float[] score = {
                p.get(Trait.SOCIABILITY) + p.get(Trait.AGGRESSION) * 0.5f + (luck > 0.15f ? luck : 0),
                p.get(Trait.GRUDGE) + (1 - p.get(Trait.EMPATHY)) * 0.6f,
                p.get(Trait.CURIOSITY) + (1 - p.get(Trait.LOYALTY)) * 0.6f,
                (1 - p.get(Trait.COURAGE)) + (luck <= 0.15f ? luck * 2 : 0)
        };
        int best = 0;
        for (int i = 1; i < score.length; i++) if (score[i] > score[best]) best = i;
        return values()[best];
    }
}
