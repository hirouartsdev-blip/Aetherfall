package dev.aetherfall.lwe.sim.persona;

import dev.aetherfall.lwe.sim.civ.Personality;
import dev.aetherfall.lwe.sim.civ.Trait;
import dev.aetherfall.lwe.sim.memory.Opinion;

import java.util.EnumMap;
import java.util.Map;

/**
 * Função de utilidade: opinião × personalidade × situação → postura.
 *
 * <p>Ordens da facção pesam conforme a lealdade do indivíduo. Por isso um Goblin muito grato a
 * um jogador pode se recusar a atacá-lo mesmo quando a facção manda: é assim que se pode ser
 * inimigo de uma civilização e aliado de um indivíduo dela.
 */
public final class AttitudeDecider {
    private AttitudeDecider() {}

    public record Decision(Attitude attitude, Map<Attitude, Float> scores) {}

    public static Decision decide(Personality p, Opinion o, AttitudeContext c) {
        float courage = p.get(Trait.COURAGE), loyalty = p.get(Trait.LOYALTY), aggression = p.get(Trait.AGGRESSION);
        float sociability = p.get(Trait.SOCIABILITY), empathy = p.get(Trait.EMPATHY), curiosity = p.get(Trait.CURIOSITY);
        float order = c.factionOrdersHostility() ? loyalty : 0f;
        float protect = c.factionProtectsSubject() ? loyalty : 0f;
        float allies = c.alliesNearby() ? 1f : 0f;
        float injured = c.injured() ? 1f : 0f;
        float effectiveFear = Math.min(1, o.fear() + 0.6f * c.threatLevel());

        Map<Attitude, Float> s = new EnumMap<>(Attitude.class);
        s.put(Attitude.ATTACK, 0.9f * o.resentment() + 0.35f * aggression + 0.9f * order
                - 1.1f * o.gratitude() - 0.5f * Math.max(0, o.trust()) - 0.6f * protect
                - effectiveFear * (1 - courage) - 0.4f * injured + 0.15f * allies * courage - 0.25f);
        s.put(Attitude.HELP, 0.8f * o.gratitude() + 0.5f * Math.max(0, o.trust()) + 0.2f * empathy
                + 0.3f * protect - 0.7f * o.resentment() - 0.4f * order - 0.15f);
        s.put(Attitude.TRADE, 0.45f * o.trust() + 0.2f * o.respect() + 0.25f * sociability + 0.1f * curiosity
                - 0.5f * o.resentment() - 0.5f * order - 0.3f * effectiveFear + 0.1f);
        s.put(Attitude.FLEE, 1.2f * effectiveFear * (1 - courage) + 0.5f * injured - 0.3f * allies - 0.2f);
        s.put(Attitude.AVOID, 0.45f * (o.resentment() + effectiveFear) - 0.2f * sociability - 0.2f * o.trust()
                + 0.2f * order * (1 - aggression) + 0.05f);
        s.put(Attitude.WARN_OTHERS, (0.6f * o.resentment() + 0.4f * effectiveFear) * sociability * (0.3f + allies)
                + 0.3f * order * sociability - 0.2f);
        s.put(Attitude.IGNORE, 0.15f - 0.1f * curiosity);

        Attitude best = Attitude.IGNORE;
        float bestScore = Float.NEGATIVE_INFINITY;
        for (Map.Entry<Attitude, Float> e : s.entrySet()) {
            if (e.getValue() > bestScore) {
                bestScore = e.getValue();
                best = e.getKey();
            }
        }
        return new Decision(best, Map.copyOf(s));
    }
}
