package dev.aetherfall.lwe.sim.world;

import dev.aetherfall.lwe.sim.chronicle.NewsKind;
import dev.aetherfall.lwe.sim.life.WorkKind;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Highway;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;

import java.util.Optional;
import java.util.UUID;

/**
 * Estradas entre vilas amigas (item 2.4 de 19-o-que-falta).
 *
 * <p>Uma vez por dia, cada vila de nível Aldeia ou mais, com construtor e sem estrada em obra, liga-se à vila amiga mais
 * perto (mesma facção, mesma civilização ou aliada), até {@link #maxDistance()} blocos, que ainda não tem estrada com
 * ela. A obra anda dos dois lados: {@link #PER_SIDE} blocos por dia de cada vila com construtor, o dobro se a vila não
 * tem obra de casa em andamento (os construtores estão livres). Pronta, a crônica conta e as caravanas entre as duas
 * andam mais depressa e correm menos risco.
 */
public final class HighwayService {
    /** Blocos de estrada por dia de cada lado com construtor ocupado em outra obra. */
    public static final int PER_SIDE = 24;

    private final WorldSim sim;
    private boolean enabled = true;
    private int maxDistance = 400;

    HighwayService(WorldSim sim) {
        this.sim = sim;
    }

    public boolean enabled() { return enabled; }
    public void setEnabled(boolean v) { enabled = v; }
    public int maxDistance() { return maxDistance; }
    public void setMaxDistance(int v) { maxDistance = Math.max(32, v); }

    /** O dia de uma vila: começa uma estrada nova, se for o caso, e avança a parte dela nas estradas em obra. */
    void day(Settlement s, long now) {
        if (!enabled || s.abandoned()) return;
        int side = side(s);
        for (Highway h : sim.communities().highways()) {
            if (h.done() || !h.touches(s.id())) continue;
            Optional<Settlement> other = sim.communities().settlement(h.a().equals(s.id()) ? h.b() : h.a());
            if (h.advance(side, now)) finished(h, s, other.orElse(null), now);
        }
        if (side > 0 && s.tier().ordinal() >= SettlementTier.HAMLET.ordinal() && building(s).isEmpty()) plan(s, now);
    }

    /** A estrada em obra desta vila, se houver. */
    public Optional<Highway> building(Settlement s) {
        return sim.communities().highways().stream().filter(h -> !h.done() && h.touches(s.id())).findFirst();
    }

    /** A estrada pronta entre as duas vilas, se houver. */
    public boolean linked(UUID a, UUID b) {
        return sim.communities().highway(a, b).filter(Highway::done).isPresent();
    }

    /** Escolhe a vila amiga mais perto sem estrada e começa a obra. */
    public Optional<Highway> plan(Settlement s, long now) {
        Settlement best = null;
        double bestD = maxDistance;
        for (Settlement o : sim.communities().settlements()) {
            if (o == s || o.abandoned() || !o.center().dimension().equals(s.center().dimension())) continue;
            if (o.tier().ordinal() < SettlementTier.HAMLET.ordinal() || !sim.caravans().friendly(s, o)) continue;
            if (sim.communities().highway(s.id(), o.id()).isPresent() || building(o).isPresent()) continue;
            double d = s.center().horizontalDistance(o.center());
            if (d <= bestD) { bestD = d; best = o; }
        }
        if (best == null) return Optional.empty();
        Highway h = new Highway(s.id(), best.id(), (int) Math.round(bestD), now);
        sim.communities().highways().add(h);
        return Optional.of(h);
    }

    private void finished(Highway h, Settlement s, Settlement other, long now) {
        if (other == null) return;
        String text = "Uma estrada agora liga " + s.name() + " e " + other.name() + ".";
        sim.chronicle().record(NewsKind.TRADE_ROUTE, s.id(), text, 2, now);
    }

    /** Blocos de estrada que esta vila faz hoje: 0 sem construtor. */
    int side(Settlement s) {
        boolean builder = false;
        for (UUID id : s.residentList()) {
            Persona p = sim.personas().get(id).orElse(null);
            if (p == null || !p.alive()) continue;
            if (sim.professionOf(p).map(d -> d.work() == WorkKind.BUILD).orElse(false)) { builder = true; break; }
        }
        if (!builder) return 0;
        boolean busy = s.activeBuilding().filter(b -> !b.parked()).isPresent();
        return busy ? PER_SIDE : PER_SIDE * 2;
    }
}
