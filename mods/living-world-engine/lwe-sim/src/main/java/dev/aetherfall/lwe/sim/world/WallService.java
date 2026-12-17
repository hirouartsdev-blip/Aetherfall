package dev.aetherfall.lwe.sim.world;

import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.build.BuildingFunction;
import dev.aetherfall.lwe.sim.build.BuildingPlan;
import dev.aetherfall.lwe.sim.build.SettlementPlanner;
import dev.aetherfall.lwe.sim.build.WallOutline;
import dev.aetherfall.lwe.sim.chronicle.NewsKind;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.leader.Agenda;
import dev.aetherfall.lwe.sim.life.WorkKind;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;
import dev.aetherfall.lwe.sim.settlement.WallWork;
import dev.aetherfall.lwe.sim.time.SimTime;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * Muralhas das vilas, nos números (pedido do dono, 2026-12-16).
 *
 * <ul>
 *   <li><b>Quando começa:</b> no mínimo com 5 casas, 15 moradores, uma plantação e um criadouro prontos (2026-12-17).
 *   O primeiro muro é pequeno, colado nas casas; com 25 moradores vira a paliçada com corredor, num anel maior. Daí em diante, a cada dia há uma chance que cresce
 *   com o perigo (ataques registrados na crônica nos últimos 7 dias, vilas hostis até 600 blocos) e com o rumo do líder
 *   (guerreiro cedo, construtor mais tarde).</li>
 *   <li><b>Por onde passa:</b> em volta das construções, torta e larga ({@link WallOutline}), com espaço reservado para
 *   casas e oficinas futuras ({@link SettlementPlanner#futureSizes}). Plantações e cercados futuros podem ficar fora.</li>
 *   <li><b>Quanto anda:</b> pelos construtores (até 3), mais devagar se há casa em obra; gasta o material que a vila
 *   tiver: paliçada com qualquer tronco, pedra com qualquer pedra do estoque. Sem material, espera (e a vila passa a
 *   pedir o que falta).</li>
 *   <li><b>Cresce:</b> quando uma casa ou oficina pronta fica fora do muro, a vila traça um anel maior em volta de tudo;
 *   quando ele fica pronto, o antigo é desmanchado (metade do material volta ao estoque).</li>
 *   <li><b>Evolui:</b> na Cidade, a paliçada vira pedra trecho por trecho. Goblins e Ogros nunca fazem pedra.</li>
 * </ul>
 */
public final class WallService {
    /**
     * O mínimo para a vila pensar no muro (pedido do dono, 2026-12-17): 5 casas, 15 moradores, plantação e criadouro.
     * É o mínimo: depois disso ela decide (sorteio pelo perigo e pelo rumo do líder). O primeiro muro é pequeno,
     * colado nas casas; ele cresce com a vila.
     */
    public static final int MIN_HOUSES = 5;
    public static final int MIN_RESIDENTS = 15;
    /** Mantido para o comando de informação. */
    public static final int MIN_BUILDINGS = MIN_HOUSES;
    /** Moradores para trocar o muro pequeno pela paliçada grossa com corredor de arqueiros, num anel maior. */
    public static final int PALISADE_RESIDENTS = 25;
    /** Folga entre as casas e o muro, e quanto os vãos são fechados. */
    public static final int MARGIN = 6, CLOSE = 14, PLAZA = 6;
    /** Blocos estimados por coluna de muro e por torre. */
    static final int PER_COLUMN = 8, PER_TOWER = 110, TOWER_EVERY = 45;
    /** Blocos por dia de cada construtor (até 3): livre e com casa em obra. */
    static final int PER_BUILDER_FREE = 90, PER_BUILDER_BUSY = 30;

    /** Espécies que não fazem muralha de pedra (nem portão do Create). */
    public static final Set<Key> NO_STONE = Set.of(Key.lwe("goblin"), Key.lwe("ogre"));

    static final List<Key> STONES = List.of(mc("cobblestone"), mc("cobbled_deepslate"), mc("stone"), mc("andesite"), mc("diorite"),
            mc("granite"), mc("tuff"), mc("blackstone"), mc("mossy_cobblestone"), mc("stone_bricks"), mc("deepslate"));

    private final WorldSim sim;
    private boolean enabled = true;

    WallService(WorldSim sim) {
        this.sim = sim;
    }

    private static Key mc(String p) { return Key.of("minecraft", p); }

    public boolean enabled() { return enabled; }
    public void setEnabled(boolean v) { enabled = v; }

    public Optional<WallWork> of(Settlement s) {
        return sim.communities().wall(s.id());
    }

    /** O dia da vila (chamado pela rodada diária; público para testes). */
    public void day(Settlement s, long now, SplittableRandom random) {
        if (!enabled || s.abandoned()) return;
        Optional<Key> species = sim.dominantSpecies(s);
        if (species.isEmpty()) return;
        WallWork w = sim.communities().wall(s.id()).orElse(null);
        if (w == null) {
            // O mínimo: 5 casas, 15 moradores, plantação e criadouro. Começa pequeno, colado nas casas.
            if (!ready(s)) return;
            if (random.nextFloat() >= startChance(s, now)) return;
            start(s, species.get(), 1, WallWork.Stage.FENCE, List.of(), now);
            return;
        }
        if (!w.done()) {
            work(s, w, now);
            return;
        }
        // Muro pequeno pronto e a vila chegou a 25 moradores: paliçada com corredor, num anel maior; o pequeno é desmanchado.
        if (w.stage() == WallWork.Stage.FENCE && alive(s) >= PALISADE_RESIDENTS) {
            start(s, species.get(), w.generation() + 1, WallWork.Stage.PALISADE, new ArrayList<>(w.loop()), now);
            return;
        }
        // Cresceu para fora do muro: anel novo, maior.
        if (outgrown(s, w)) {
            List<Long> old = new ArrayList<>(w.loop());
            start(s, species.get(), w.generation() + 1, w.stage(), old, now);
            return;
        }
        // Cidade: a paliçada vira pedra (quem sabe fazer pedra).
        if (w.stage() == WallWork.Stage.PALISADE && s.tier().ordinal() >= SettlementTier.TOWN.ordinal() && !NO_STONE.contains(species.get())) {
            w.upgrade(WallWork.Stage.STONE, estimate(w.loop().size()) + w.loop().size() * 2, now);
            sim.chronicle().record(NewsKind.BUILT, s.id(), s.name() + " começou a trocar a paliçada por uma muralha de pedra.", 2, now);
        }
    }

    /** Começa uma muralha (ou um anel novo) agora, sem sorteio. Para comandos e testes. */
    public WallWork start(Settlement s, Key species, int generation, WallWork.Stage stage, List<Long> oldLoop, long now) {
        List<Long> loop = trace(s, species, stage);
        WallWork w = new WallWork(s.id(), generation, stage, loop, now);
        w.oldLoop().addAll(oldLoop);
        w.setTotal(estimate(loop.size(), stage));
        sim.communities().putWall(w);
        String what = stage == WallWork.Stage.FENCE ? "uma cerca" : NO_STONE.contains(species) ? "uma paliçada de troncos"
                : stage == WallWork.Stage.STONE ? "uma muralha de pedra" : "uma paliçada";
        sim.chronicle().record(NewsKind.BUILT, s.id(), generation == 1
                ? s.name() + " começou a levantar " + what + " em volta da vila."
                : stage == WallWork.Stage.PALISADE && oldLoop.size() > 0 ? s.name() + " cresceu e começou a trocar a cerca por uma paliçada, maior."
                : s.name() + " cresceu além do muro e começou um anel novo, maior.", 2, now);
        return w;
    }

    static int estimate(int columns) {
        return columns * PER_COLUMN + Math.max(3, columns / TOWER_EVERY) * PER_TOWER;
    }

    /** Blocos estimados: a cerca é baixa e sem torre (3 por coluna). */
    public static int estimate(int columns, WallWork.Stage stage) {
        return stage == WallWork.Stage.FENCE ? columns * 3 : estimate(columns);
    }

    /** Linha do muro em volta das construções (e do espaço para as futuras). */
    public List<Long> trace(Settlement s, Key species) {
        return trace(s, species, WallWork.Stage.PALISADE);
    }

    /**
     * Linha do muro. A cerca básica passa colada nas casas (folga 1, sem espaço para o futuro: a parede da casa vira parte
     * do muro onde encosta); a paliçada e a pedra, largas e com espaço reservado.
     */
    public List<Long> trace(Settlement s, Key species, WallWork.Stage stage) {
        List<WallOutline.Rect> rects = rects(s);
        int[] c = center(s, rects);
        if (stage == WallWork.Stage.FENCE) {
            var r = WallOutline.of(rects, c[0], c[1], 4, 1, 6);
            List<Long> loop = new ArrayList<>(r.loop().size());
            for (int[] p : r.loop()) loop.add(WallWork.cell(p[0], p[1]));
            return loop;
        }
        int alive = alive(s);
        Optional<Agenda> agenda = sim.leaders().leaderOf(s).isPresent() ? Optional.of(sim.leaders().agendaOf(s)) : Optional.empty();
        List<int[]> sizes = SettlementPlanner.futureSizes(s, sim.blueprints(), alive, species, agenda,
                new SplittableRandom(s.id().getLeastSignificantBits()));
        List<WallOutline.Rect> all = new ArrayList<>(rects);
        all.addAll(WallOutline.futureLots(rects, c[0], c[1], sizes.subList(0, Math.min(3, sizes.size())), 2));
        var r = WallOutline.of(all, c[0], c[1], PLAZA, MARGIN, CLOSE);
        List<Long> loop = new ArrayList<>(r.loop().size());
        for (int[] p : r.loop()) loop.add(WallWork.cell(p[0], p[1]));
        return loop;
    }

    /** As construções no chão (com lugar no mundo). */
    public static List<WallOutline.Rect> rects(Settlement s) {
        List<WallOutline.Rect> out = new ArrayList<>();
        for (Building b : s.buildings()) if (b.sited()) out.add(new WallOutline.Rect(b.x(), b.z(), b.sizeX(), b.sizeZ()));
        return out;
    }

    /** Centro do muro: a praça, ou o meio das construções se a praça ficou longe delas (mais de 20 blocos). */
    public static int[] center(Settlement s, List<WallOutline.Rect> rects) {
        int cx = (int) Math.floor(s.center().x()), cz = (int) Math.floor(s.center().z());
        if (rects.isEmpty()) return new int[] {cx, cz};
        double near = Double.MAX_VALUE, mx = 0, mz = 0;
        for (var r : rects) {
            near = Math.min(near, Math.hypot(r.x() + r.w() / 2.0 - cx, r.z() + r.d() / 2.0 - cz));
            mx += r.x() + r.w() / 2.0; mz += r.z() + r.d() / 2.0;
        }
        if (near > 20) return new int[] {(int) Math.round(mx / rects.size()), (int) Math.round(mz / rects.size())};
        return new int[] {cx, cz};
    }

    /** Chance do dia de começar o muro: base, perigo e rumo do líder. */
    float startChance(Settlement s, long now) {
        float p = 0.1f + 0.35f * threat(s, now);
        if (sim.leaders().leaderOf(s).isPresent()) {
            p += switch (sim.leaders().agendaOf(s)) {
                case WARLIKE -> 0.25f;
                case BUILDER -> -0.06f;
                default -> 0f;
            };
        }
        return Math.max(0.02f, Math.min(0.9f, p));
    }

    /** Perigo de 0 a 1: ataques nos últimos 7 dias (crônica) e vilas hostis até 600 blocos. */
    public float threat(Settlement s, long now) {
        int attacks = 0;
        for (var e : sim.chronicle().book().entries()) {
            if (e.settlement().filter(s.id()::equals).isEmpty() || now - e.tick() > 7 * SimTime.TICKS_PER_DAY) continue;
            if (e.kind() == NewsKind.ATTACKED || e.kind() == NewsKind.RAID || e.kind() == NewsKind.MONSTERS || e.kind() == NewsKind.WAR) attacks++;
        }
        int hostile = 0;
        for (Settlement o : sim.communities().settlements()) {
            if (o == s || o.abandoned() || !o.center().dimension().equals(s.center().dimension())) continue;
            if (o.center().horizontalDistance(s.center()) <= 600 && sim.war().hostile(s, o)) hostile++;
        }
        return Math.min(1f, attacks * 0.35f + hostile * 0.25f);
    }

    /** Já pode pensar no muro? 5 casas, 15 moradores, uma plantação e um criadouro prontos. */
    public boolean ready(Settlement s) {
        return done(s, BuildingFunction.HOUSING) >= MIN_HOUSES && alive(s) >= MIN_RESIDENTS
                && done(s, BuildingFunction.FARM) > 0 && done(s, BuildingFunction.PEN) > 0;
    }

    /** O que falta para pensar no muro, em texto. */
    public String missing(Settlement s) {
        List<String> m = new ArrayList<>();
        int h = done(s, BuildingFunction.HOUSING), r = alive(s);
        if (h < MIN_HOUSES) m.add((MIN_HOUSES - h) + " casa(s)");
        if (r < MIN_RESIDENTS) m.add((MIN_RESIDENTS - r) + " morador(es)");
        if (done(s, BuildingFunction.FARM) == 0) m.add("plantação");
        if (done(s, BuildingFunction.PEN) == 0) m.add("criadouro");
        return m.isEmpty() ? "nada (a vila decide)" : String.join(", ", m);
    }

    int done(Settlement s, BuildingFunction f) {
        int n = 0;
        for (Building b : s.buildings()) {
            if (b.stage() != Building.Stage.DONE) continue;
            BuildingPlan p = sim.blueprints().plan(b.plan()).orElse(null);
            if (p != null && p.def().function() == f) n++;
        }
        return n;
    }

    int doneBuildings(Settlement s) {
        int n = 0;
        for (Building b : s.buildings()) if (b.stage() == Building.Stage.DONE) n++;
        return n;
    }

    /** Uma casa, oficina, depósito... pronta ficou fora do muro (plantação e cercado podem ficar fora). */
    public boolean outgrown(Settlement s, WallWork w) {
        Set<Long> in = WallOutline.insideOf(w.loop());
        for (Building b : s.buildings()) {
            if (b.stage() != Building.Stage.DONE || !b.sited()) continue;
            BuildingPlan p = sim.blueprints().plan(b.plan()).orElse(null);
            if (p != null && (p.def().function() == BuildingFunction.FARM || p.def().function() == BuildingFunction.PEN)) continue;
            int[][] corners = {{b.x(), b.z()}, {b.x() + b.sizeX() - 1, b.z()}, {b.x(), b.z() + b.sizeZ() - 1}, {b.x() + b.sizeX() - 1, b.z() + b.sizeZ() - 1}};
            for (int[] c : corners) if (!in.contains(WallOutline.key(c[0], c[1]))) return true;
        }
        return false;
    }

    /** Um dia de obra: construtores e material. */
    public void work(Settlement s, WallWork w, long now) {
        int builders = 0;
        for (UUID id : s.residentList()) {
            Persona p = sim.personas().get(id).orElse(null);
            if (p != null && p.alive() && sim.professionOf(p).map(d -> d.work() == WorkKind.BUILD).orElse(false)) builders++;
        }
        if (builders == 0) return;
        boolean busy = s.activeBuilding().filter(b -> !b.parked()).isPresent();
        int blocks = Math.min(3, builders) * (busy ? PER_BUILDER_BUSY : PER_BUILDER_FREE);
        blocks = Math.min(blocks, w.total() - w.built());
        // Material: paliçada, 1 tronco a cada 3 blocos (qualquer tronco); pedra, 1 pedra por bloco (qualquer pedra).
        boolean stone = w.stage() == WallWork.Stage.STONE;
        int need = stone ? blocks : (blocks + 2) / 3;
        int got = 0;
        for (Key k : materials(s, stone)) {
            if (got >= need) break;
            got += sim.stockOut(s, k, need - got, StockReason.BUILT, now);
        }
        int made = stone ? got : Math.min(blocks, got * 3);
        if (w.advance(made, now)) finished(s, w, now);
    }

    private void finished(Settlement s, WallWork w, long now) {
        if (!w.oldLoop().isEmpty()) {
            // Anel velho desmanchado: metade do material volta.
            int back = estimate(w.oldLoop().size()) / (w.stage() == WallWork.Stage.STONE ? 2 : 6);
            Key k = w.stage() == WallWork.Stage.STONE ? mc("cobblestone") : sim.regionalWood(s).orElse(mc("oak_log"));
            sim.stockIn(s, k, back, StockReason.GATHERED, now);
            sim.chronicle().record(NewsKind.BUILT, s.id(), s.name() + " terminou o muro novo e desmanchou o velho.", 2, now);
            return;
        }
        sim.chronicle().record(NewsKind.BUILT, s.id(), s.name() + " terminou " + (w.stage() == WallWork.Stage.STONE
                ? "a muralha de pedra." : "a paliçada em volta da vila."), 2, now);
    }

    /** O que a vila tem que serve: troncos (qualquer um) ou pedras, do mais guardado para o menos. */
    List<Key> materials(Settlement s, boolean stone) {
        List<Key> out = new ArrayList<>();
        for (Key k : s.stockpile().items()) {
            if (s.stockpile().count(k) <= 0) continue;
            boolean ok = stone ? STONES.contains(k) : k.path().endsWith("_log") || k.path().endsWith("_stem");
            if (ok) out.add(k);
        }
        out.sort((a, b) -> Integer.compare(s.stockpile().count(b), s.stockpile().count(a)));
        return out;
    }

    /** O que o muro em obra pede hoje (para os coletores buscarem). */
    public Map<Key, Integer> demand(Settlement s) {
        Map<Key, Integer> out = new LinkedHashMap<>();
        WallWork w = sim.communities().wall(s.id()).orElse(null);
        if (w == null || w.done()) return out;
        if (w.stage() == WallWork.Stage.STONE) out.put(mc("cobblestone"), 64);
        else out.put(sim.regionalWood(s).orElse(mc("oak_log")), 32);
        return out;
    }

    private int alive(Settlement s) {
        int n = 0;
        for (UUID id : s.residentList()) if (sim.personas().get(id).filter(Persona::alive).isPresent()) n++;
        return n;
    }
}
