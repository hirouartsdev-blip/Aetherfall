package dev.aetherfall.lwe.sim.diplomacy;

import dev.aetherfall.lwe.sim.caravan.CaravanEvents;
import dev.aetherfall.lwe.sim.chronicle.ChronicleService;
import dev.aetherfall.lwe.sim.chronicle.NewsKind;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldSim;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Leva para a crônica (e daí para os boatos) o que acontece na economia e na diplomacia: rota de caravana nova,
 * caravana atacada, patrulha, refugiados, trégua, paz, aliança e conquista. A declaração de guerra a crônica já ouve
 * sozinha.
 */
public final class ChronicleBridge {
    private final WorldSim sim;

    public ChronicleBridge(WorldSim sim) {
        this.sim = sim;
        var bus = sim.bus();
        bus.subscribe(CaravanEvents.Arrived.class, e -> {
            ChronicleService c = sim.chronicle();
            if (c == null || !c.book().newRoute(e.home(), e.dest())) return;
            name(e.home()).ifPresent(from -> name(e.dest()).ifPresent(to ->
                    c.book().learn(e.home(), c.record(NewsKind.TRADE_ROUTE, e.dest(),
                            "Caravanas de " + from + " começaram a trazer mercadorias para " + to + ".", e.tick()).id(), e.tick())));
        });
        bus.subscribe(CaravanEvents.Ambushed.class, e -> name(e.home()).ifPresent(home -> {
            ChronicleService c = sim.chronicle();
            if (c == null) return;
            String who = e.foeFaction().map(f -> "gente de " + sim.definitions().faction(f).map(d -> d.name()).orElse(f.path()))
                    .orElse(e.foe().equals("bandidos") ? "bandidos" : "monstros");
            String what = e.patrol() ? "Uma patrulha de " + home : "Uma caravana de " + home;
            String end = e.held() ? " foi atacada por " + who + " na estrada e resistiu."
                    : " foi atacada por " + who + " na estrada" + (e.dead() > 0 ? " e perdeu " + e.dead() + " pessoas." : " e perdeu a carga.");
            c.recordAt(e.foeFaction().isPresent() ? NewsKind.ATTACKED : NewsKind.MONSTERS, e.where(),
                    sim.communities().settlement(e.home()).flatMap(Settlement::faction), what + end,
                    e.foeFaction().isPresent() ? 3 : 2, e.tick());
        }));
        bus.subscribe(CaravanEvents.PatrolDone.class, e -> name(e.home()).ifPresent(home -> {
            if (sim.chronicle() == null) return;
            sim.chronicle().record(NewsKind.MONSTERS, e.home(), e.held()
                    ? "A patrulha de " + home + " limpou a estrada e recuperou a carga perdida."
                    : "A patrulha de " + home + " não conseguiu recuperar a carga perdida.", e.tick());
        }));
        bus.subscribe(CaravanEvents.RefugeesArrived.class, e -> name(e.settlement()).ifPresent(to -> {
            if (sim.chronicle() != null) sim.chronicle().record(NewsKind.MIGRANTS, e.settlement(),
                    e.people() + " refugiados chegaram a " + to + ", fugindo de uma vila conquistada.", e.tick());
        }));
        bus.subscribe(DiplomacyEvents.TruceAgreed.class, e -> civs(NewsKind.PEACE, e.asker(), e.other(),
                civ(e.asker()) + " pediu trégua a " + civ(e.other()) + " (" + e.why() + ").", e.tick()));
        bus.subscribe(DiplomacyEvents.PeaceMade.class, e -> civs(NewsKind.PEACE, e.a(), e.b(),
                civ(e.a()) + " e " + civ(e.b()) + " fizeram as pazes.", e.tick()));
        bus.subscribe(DiplomacyEvents.AllianceMade.class, e -> civs(NewsKind.PEACE, e.a(), e.b(),
                civ(e.a()) + " e " + civ(e.b()) + " agora são aliados.", e.tick()));
        bus.subscribe(DiplomacyEvents.TensionRose.class, e -> civs(NewsKind.OTHER, e.a(), e.b(),
                "Cresce a desconfiança entre " + civ(e.a()) + " e " + civ(e.b()) + ".", e.tick()));
        bus.subscribe(DiplomacyEvents.Conquered.class, e -> name(e.settlement()).ifPresent(s -> {
            if (sim.chronicle() == null) return;
            String to = sim.definitions().faction(e.to()).map(d -> d.name()).orElse(e.to().path());
            sim.chronicle().record(NewsKind.ATTACKED, e.settlement(), s + " foi conquistada por " + to
                    + (e.fled() > 0 ? "; " + e.fled() + " moradores fugiram." : "."), 3, e.tick());
        }));
    }

    private Optional<String> name(UUID settlement) {
        return sim.communities().settlement(settlement).map(Settlement::name);
    }

    private String civ(Key k) {
        return sim.definitions().civilization(k).map(c -> c.name()).orElse(k.path());
    }

    private void civs(NewsKind kind, Key a, Key b, String text, long now) {
        if (sim.chronicle() != null) sim.chronicle().recordForCivilizations(kind, List.of(a, b), text, now);
    }
}
