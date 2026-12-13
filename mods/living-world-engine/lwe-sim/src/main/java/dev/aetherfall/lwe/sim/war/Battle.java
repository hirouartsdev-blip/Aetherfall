package dev.aetherfall.lwe.sim.war;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Batalha resolvida em números, para quando nenhum jogador está perto para ver.
 *
 * <p>Em cada rodada, cada lutador vivo ataca um inimigo vivo ao acaso. Acerta metade das vezes e
 * tira {@code DAMAGE × poder do atacante ÷ resistência do alvo} da vida dele (vida de 0 a 1, a
 * mesma da Persona). Assim, quem tem mais gente e mais força ganha mais depressa, mas um Ogro
 * aguenta vários golpes de Goblin. Um lado foge quando a força viva cai abaixo de
 * {@code retreatRatio} da força com que começou; quem fica com o campo vence.
 */
public final class Battle {
    /** Dano de um golpe de um lutador de poder 1 num alvo de resistência 1. */
    static final float DAMAGE = 0.34f;
    static final float HIT_CHANCE = 0.5f;
    static final int MAX_ROUNDS = 40;

    /** Um lutador. {@code power} já inclui se está armado; {@code toughness} vem da espécie. */
    public record Fighter(UUID id, float power, float toughness, float health) {
        public float strength() {
            return power * health;
        }
    }

    public enum Winner { ATTACKERS, DEFENDERS }

    /**
     * Resultado: vida final de cada um (0 = morto), quem ganhou e quantas rodadas durou.
     */
    public record Result(Map<UUID, Float> health, Winner winner, int rounds, List<UUID> dead) {
        public boolean died(UUID id) {
            return health.getOrDefault(id, 1f) <= 0f;
        }
    }

    private Battle() {}

    public static float strength(List<Fighter> side) {
        float s = 0;
        for (Fighter f : side) s += f.strength();
        return s;
    }

    public static Result resolve(List<Fighter> attackers, List<Fighter> defenders, float retreatRatio, Random random) {
        Map<UUID, Float> hp = new HashMap<>();
        Map<UUID, Fighter> who = new HashMap<>();
        for (Fighter f : attackers) { hp.put(f.id(), f.health()); who.put(f.id(), f); }
        for (Fighter f : defenders) { hp.put(f.id(), f.health()); who.put(f.id(), f); }
        float startA = strength(attackers), startD = strength(defenders);
        Winner winner = startD <= 0 ? Winner.ATTACKERS : startA <= 0 ? Winner.DEFENDERS : null;
        int round = 0;
        while (winner == null && round < MAX_ROUNDS) {
            round++;
            List<Fighter> a = alive(attackers, hp), d = alive(defenders, hp);
            // Os golpes da rodada são simultâneos: calcula tudo e só depois aplica.
            Map<UUID, Float> dmg = new HashMap<>();
            strike(a, d, hp, dmg, random);
            strike(d, a, hp, dmg, random);
            dmg.forEach((id, x) -> hp.merge(id, -x, Float::sum));
            float sa = live(attackers, hp), sd = live(defenders, hp);
            if (sd <= 0 || sd < startD * retreatRatio && sa >= startA * retreatRatio) winner = Winner.ATTACKERS;
            else if (sa <= 0 || sa < startA * retreatRatio) winner = Winner.DEFENDERS;
        }
        if (winner == null) winner = live(attackers, hp) / Math.max(1e-3f, startA) > live(defenders, hp) / Math.max(1e-3f, startD)
                ? Winner.ATTACKERS : Winner.DEFENDERS;
        List<UUID> dead = new ArrayList<>();
        hp.replaceAll((id, h) -> Math.max(0f, h));
        hp.forEach((id, h) -> { if (h <= 0f) dead.add(id); });
        return new Result(hp, winner, round, dead);
    }

    private static void strike(List<Fighter> from, List<Fighter> at, Map<UUID, Float> hp, Map<UUID, Float> dmg, Random random) {
        if (at.isEmpty()) return;
        for (Fighter f : from) {
            if (random.nextFloat() >= HIT_CHANCE) continue;
            Fighter t = at.get(random.nextInt(at.size()));
            dmg.merge(t.id(), DAMAGE * f.power() / Math.max(0.05f, t.toughness()), Float::sum);
        }
    }

    private static List<Fighter> alive(List<Fighter> side, Map<UUID, Float> hp) {
        List<Fighter> out = new ArrayList<>();
        for (Fighter f : side) if (hp.get(f.id()) > 0f) out.add(f);
        return out;
    }

    private static float live(List<Fighter> side, Map<UUID, Float> hp) {
        float s = 0;
        for (Fighter f : side) s += f.power() * Math.max(0f, hp.get(f.id()));
        return s;
    }
}
