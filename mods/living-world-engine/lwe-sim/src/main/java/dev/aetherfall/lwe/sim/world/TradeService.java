package dev.aetherfall.lwe.sim.world;

import dev.aetherfall.lwe.sim.build.BuildingPlan;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.economy.TradeBook;
import dev.aetherfall.lwe.sim.economy.TradeDef;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;
import dev.aetherfall.lwe.sim.time.SimTime;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Comerciantes de fora. Uma vila com nível de Aldeia ou mais recebe, de tempos em tempos, um comerciante
 * que sai de uma vila de verdade da facção dele, perto e sem guerra entre as duas. Ele vende o que a vila
 * precisa para as construções que já pode fazer e não tira da região (osso, corantes), e leva sobras como
 * pagamento, que vão para o estoque da vila dele. Sem vila de comerciante por perto, ninguém aparece: o
 * material não surge do nada.
 */
final class TradeService {
    /** Quanto de cada item a vila nunca vende (além do que as obras e o estoque normal pedem). */
    static final int KEEP = 32;

    private final WorldSim sim;
    private List<TradeDef> defs = List.of();

    TradeService(WorldSim sim) { this.sim = sim; }

    void setDefinitions(List<TradeDef> defs) { this.defs = List.copyOf(defs); }
    List<TradeDef> definitions() { return defs; }

    java.util.Set<Key> tradedItems() {
        java.util.Set<Key> out = new java.util.HashSet<>();
        for (TradeDef d : defs) d.sells().forEach(o -> out.add(o.item()));
        return out;
    }

    /** Algum comerciante vende este item (material que só chega por comércio). */
    boolean traded(Key item) {
        for (TradeDef d : defs) if (d.selling(item).isPresent()) return true;
        return false;
    }

    /** Chamado uma vez por dia por vila. Devolve a visita, se houve. */
    Optional<TradeBook.Visit> day(Settlement s, long now) {
        if (defs.isEmpty() || s.abandoned() || s.tier().ordinal() < SettlementTier.HAMLET.ordinal()) return Optional.empty();
        TradeBook book = sim.data().trade;
        for (TradeDef d : defs) {
            var last = book.last(s.id());
            if (last.isPresent() && now - last.get().tick() < d.everyDays() * SimTime.TICKS_PER_DAY) continue;
            Optional<Settlement> from = source(s, d);
            if (from.isEmpty()) continue;
            TradeBook.Visit v = trade(s, from.get(), d, now);
            book.record(v);
            sim.bus().publish(new SimEvents.TraderVisited(now, s.id(), from.get().id(), v.bought(), v.paid()));
            return Optional.of(v);
        }
        return Optional.empty();
    }

    /** A vila mais perto da facção do comerciante, de pé, com gente e sem guerra com a vila visitada. */
    Optional<Settlement> source(Settlement s, TradeDef d) {
        Settlement best = null;
        double bestD = Double.MAX_VALUE;
        for (Settlement o : sim.communities().settlements()) {
            if (o.id().equals(s.id()) || o.abandoned() || !o.faction().filter(d.faction()::equals).isPresent()) continue;
            if (!o.center().dimension().equals(s.center().dimension())) continue;
            double dx = o.center().x() - s.center().x(), dz = o.center().z() - s.center().z();
            double dist = Math.sqrt(dx * dx + dz * dz);
            if (dist > d.range() || dist >= bestD) continue;
            if (sim.war().hostile(s, o)) continue;
            if (o.residentList().stream().noneMatch(id -> sim.data().personas.get(id).filter(Persona::alive).isPresent())) continue;
            best = o;
            bestD = dist;
        }
        return Optional.ofNullable(best);
    }

    /** O que a vila quer comprar: o que falta de material de comércio para a construção mais barata que ela já pode fazer. */
    Map<Key, Integer> wishlist(Settlement s, TradeDef d) {
        Optional<Key> species = sim.dominantSpecies(s);
        var bp = sim.blueprints();
        if (species.isEmpty() || bp == null) return Map.of();
        var econ = sim.economyFor(s);
        Map<Key, Integer> best = Map.of();
        int bestN = Integer.MAX_VALUE;
        java.util.Set<Key> built = new java.util.HashSet<>();
        for (var b : s.buildings()) built.add(b.plan());
        for (BuildingPlan p : bp.plans()) {
            if (!p.buildable() || !p.def().builtBy(species.get()) || !p.def().allowedAt(s.tier())) continue;
            if (built.contains(p.id())) continue; // primeiro o que a vila ainda não tem
            Map<Key, Integer> all = bp.expand(p.materials(), k -> s.stockpile().count(k), econ::isRaw, sim.here(s));
            Map<Key, Integer> want = new LinkedHashMap<>();
            int n = 0;
            boolean other = false;
            for (var e : all.entrySet()) {
                if (d.selling(e.getKey()).isPresent()) {
                    int miss = e.getValue() - s.stockpile().count(e.getKey());
                    if (miss > 0) { want.put(e.getKey(), miss); n += miss; }
                } else if (traded(e.getKey())) other = true; // material de outro comerciante: este sozinho não resolve
            }
            if (n == 0 || other || n >= bestN) continue;
            best = want;
            bestN = n;
        }
        return best;
    }

    private TradeBook.Visit trade(Settlement s, Settlement from, TradeDef d, long now) {
        Map<Key, Integer> want = wishlist(s, d);
        Map<Key, Integer> demand = sim.demandOf(s);
        // O que a vila pode dar: sobras dos itens que o comerciante aceita.
        List<Object[]> goods = new ArrayList<>();
        float budget = 0;
        for (TradeDef.Offer o : d.buys()) {
            int spare = s.stockpile().count(o.item()) - Math.max(KEEP, demand.getOrDefault(o.item(), 0));
            if (spare <= 0 || o.price() <= 0) continue;
            spare = Math.min(spare, o.perVisit());
            goods.add(new Object[]{o, spare});
            budget += spare * o.price();
        }
        // A moeda: esmeraldas do caixa da vila também pagam (e vão primeiro).
        Key emerald = dev.aetherfall.lwe.sim.economy.Treasury.EMERALD;
        float coinValue = dev.aetherfall.lwe.sim.economy.Treasury.VALUE;
        budget += dev.aetherfall.lwe.sim.economy.Treasury.spendable(s) * coinValue;
        Map<Key, Integer> bought = new LinkedHashMap<>();
        float cost = 0;
        for (var e : want.entrySet()) {
            TradeDef.Offer o = d.selling(e.getKey()).orElseThrow();
            int qty = Math.min(e.getValue(), o.perVisit());
            if (o.price() > 0) qty = Math.min(qty, (int) Math.floor((budget - cost) / o.price()));
            if (qty <= 0) continue;
            bought.put(e.getKey(), qty);
            cost += qty * o.price();
        }
        // Paga primeiro em esmeraldas; o resto, item por item, na ordem em que o comerciante prefere.
        Map<Key, Integer> paid = new LinkedHashMap<>();
        float owed = cost;
        int coins = dev.aetherfall.lwe.sim.economy.Treasury.pay(sim, s, from, owed, now);
        if (coins > 0) {
            paid.put(emerald, coins);
            owed -= coins * coinValue;
        }
        Map<Key, Integer> given = new java.util.HashMap<>();
        for (Object[] g : goods) {
            if (owed <= 0.0001f) break;
            TradeDef.Offer o = (TradeDef.Offer) g[0];
            int give = Math.min((Integer) g[1], (int) Math.ceil(owed / o.price()));
            give = sim.stockOut(s, o.item(), give, StockReason.TRADED, now);
            if (give <= 0) continue;
            paid.put(o.item(), give);
            given.put(o.item(), give);
            sim.stockIn(from, o.item(), give, StockReason.TRADED, now);
            owed -= give * o.price();
        }
        bought.forEach((k, n) -> sim.stockIn(s, k, n, StockReason.TRADED, now));
        // E compra sobras da vila pagando em esmeraldas do caixa da vila dele (no máximo 4 por visita): é assim que a
        // vila rica em minério ou em comida junta dinheiro para comprar o que não tem.
        int purse = Math.min(4, dev.aetherfall.lwe.sim.economy.Treasury.spendable(from));
        for (Object[] g : goods) {
            if (purse <= 0) break;
            TradeDef.Offer o = (TradeDef.Offer) g[0];
            int left = (Integer) g[1] - given.getOrDefault(o.item(), 0);
            int coinsFor = (int) Math.floor(left * o.price() / coinValue);
            coinsFor = Math.min(coinsFor, purse);
            if (coinsFor <= 0) continue;
            int qty = (int) Math.ceil(coinsFor * coinValue / o.price());
            qty = sim.stockOut(s, o.item(), Math.min(qty, left), StockReason.TRADED, now);
            if (qty <= 0) continue;
            coinsFor = Math.min(coinsFor, (int) Math.floor(qty * o.price() / coinValue));
            if (coinsFor <= 0) {
                sim.stockIn(s, o.item(), qty, StockReason.TRADED, now); // não fechou uma esmeralda: devolve
                continue;
            }
            sim.stockIn(from, o.item(), qty, StockReason.TRADED, now);
            int got = sim.stockOut(from, emerald, coinsFor, StockReason.TRADED, now);
            sim.stockIn(s, emerald, got, StockReason.TRADED, now);
            paid.merge(o.item(), qty, Integer::sum);
            bought.merge(emerald, got, Integer::sum);
            purse -= got;
        }
        return new TradeBook.Visit(s.id(), now, from.id(), bought, paid);
    }
}
