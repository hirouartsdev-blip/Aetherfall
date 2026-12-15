package dev.aetherfall.lwe.sim.world;

import dev.aetherfall.lwe.sim.economy.Prices;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.memory.Deed;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.rumor.Rumor;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.space.Location;
import dev.aetherfall.lwe.sim.time.SimTime;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * O depósito da vila visto de fora (E6d, item 3.1): um jogador deixa ou tira coisas do estoque.
 *
 * <p><b>Doar</b> entra no estoque e quem viu fica grato (a gratidão cresce com o valor). Devolver o que tinha
 * roubado não conta como presente: primeiro paga a dívida.
 *
 * <p><b>Tirar</b> sem ser morador é roubo. Se ninguém viu, a vila só percebe que falta (fica no livro-caixa, sem
 * culpado). Se alguém viu, todos que viram lembram e contam aos outros. A primeira vez, pequena, o guarda só avisa;
 * roubo grande, ou de novo depois do aviso, os guardas vão atrás do ladrão. Devolver tudo antes acaba com o aviso.
 *
 * <p>O estado dos avisos não vai para o save: depois de um dia ele some de qualquer jeito.
 */
public final class DepotService {
    /** Valor (pontos) a partir do qual um roubo visto já chama os guardas direto. */
    public static final float BIG_THEFT = 40f;
    /** Quanto tempo vale o aviso do guarda. */
    public static final long WARNING_TICKS = SimTime.TICKS_PER_DAY;
    /** Presentes seguidos do mesmo jogador viram uma lembrança só a cada este tempo (não dá para "comprar" amizade
     * com mil presentes de um item). */
    public static final long GIFT_MEMORY_EVERY = 6000;

    /** O que os guardas fazem depois de um roubo. */
    public enum Reaction {
        /** Ninguém viu ou não há guarda: nada acontece agora. */
        NONE,
        /** O guarda vai até o jogador e avisa para devolver. */
        WARN,
        /** Os guardas atacam o ladrão. */
        CHASE,
        /** O jogador devolveu o que levou: o aviso acabou. */
        FORGIVEN
    }

    /** Resultado de uma visita ao depósito. */
    public record Outcome(Map<Key, Integer> given, Map<Key, Integer> taken, float givenValue, float takenValue,
                          boolean seen, Reaction reaction) {}

    private record Debt(float value, long since, boolean warned) {}

    private final WorldSim sim;
    private Prices prices;
    /** Dívida de cada jogador com cada vila (chave: jogador|vila). */
    private final Map<String, Debt> debts = new HashMap<>();
    private final Map<String, Long> lastGift = new HashMap<>();

    public DepotService(WorldSim sim, Prices prices) {
        this.sim = sim;
        this.prices = prices;
    }

    public void setPrices(Prices prices) { this.prices = prices; }
    public Prices prices() { return prices; }

    /**
     * Fecha uma visita: {@code moved} é o saldo de cada item (positivo: o jogador deixou; negativo: levou). O estoque
     * já deve ter sido mexido pela camada do jogo (por {@link #put} e {@link #take}); aqui ficam a memória e a reação.
     *
     * @param witnesses moradores com corpo que viram (perto e com o depósito à vista)
     * @param guardNear se há um guarda da vila perto para reagir
     */
    public Outcome settle(Settlement s, UUID player, Map<Key, Integer> moved, Collection<Persona> witnesses,
                          boolean guardNear, Location where, long now) {
        Map<Key, Integer> given = new LinkedHashMap<>(), taken = new LinkedHashMap<>();
        moved.forEach((k, n) -> {
            if (n > 0) given.put(k, n);
            else if (n < 0) taken.put(k, -n);
        });
        float gv = prices.value(given), tv = prices.value(taken);
        boolean seen = witnesses.stream().anyMatch(Persona::alive);
        String key = player + "|" + s.id();
        Debt debt = debts.get(key);
        if (debt != null && now - debt.since > WARNING_TICKS) {
            debts.remove(key);
            debt = null;
        }
        Reaction reaction = Reaction.NONE;
        // Devolver primeiro paga a dívida; só o que passa disso é presente.
        float gift = gv;
        if (debt != null && gv > 0) {
            float left = debt.value - gv;
            gift = Math.max(0, -left);
            if (left <= 0.01f) {
                debts.remove(key);
                if (debt.warned) reaction = Reaction.FORGIVEN;
                debt = null;
            } else {
                debt = new Debt(left, debt.since, debt.warned);
                debts.put(key, debt);
            }
        }
        if (seen && gift > 0.01f) {
            Long last = lastGift.get(key);
            if (last == null || now - last >= GIFT_MEMORY_EVERY) {
                lastGift.put(key, now);
                float intensity = clamp(gift / 40f, 0.1f, 1f);
                sim.witness(fact(Deed.HELPED_COMMUNITY, player, s, where, now, intensity), witnesses, now);
            }
        }
        if (tv > 0.01f) {
            if (seen) {
                float total = tv + (debt == null ? 0 : debt.value);
                boolean wasWarned = debt != null && debt.warned;
                sim.witness(fact(Deed.STOLE_FROM_COMMUNITY, player, s, where, now, clamp(tv / 30f, 0.2f, 1.5f)), witnesses, now);
                if (guardNear) reaction = wasWarned || total >= BIG_THEFT ? Reaction.CHASE : Reaction.WARN;
                debts.put(key, new Debt(total, now, guardNear || wasWarned));
            }
            sim.bus().publish(new EconomyEvents.DepotRobbed(now, s.id(), player, Map.copyOf(taken), seen));
        }
        if (gv > 0.01f) sim.bus().publish(new EconomyEvents.DepotGift(now, s.id(), player, Map.copyOf(given), seen));
        return new Outcome(given, taken, gv, tv, seen, reaction);
    }

    /** O jogador deixou {@code n} itens: entra o que couber; devolve quanto entrou. */
    public int put(Settlement s, Key item, int n, long now) {
        return sim.stockIn(s, item, n, StockReason.DONATED, now);
    }

    /** O jogador tirou {@code n} itens: sai o que houver; devolve quanto saiu. */
    public int take(Settlement s, Key item, int n, long now) {
        return sim.stockOut(s, item, n, StockReason.STOLEN, now);
    }

    /** Quanto o jogador ainda deve à vila (roubo visto e não devolvido). */
    public float debt(UUID player, Settlement s, long now) {
        Debt d = debts.get(player + "|" + s.id());
        return d == null || now - d.since > WARNING_TICKS ? 0 : d.value;
    }

    private static Rumor fact(Deed deed, UUID player, Settlement s, Location where, long now, float intensity) {
        return new Rumor(UUID.randomUUID(), deed, Subject.player(player), Subject.settlement(s.id()), s.faction(),
                Optional.of(s.id()), now, Optional.ofNullable(where), intensity);
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
