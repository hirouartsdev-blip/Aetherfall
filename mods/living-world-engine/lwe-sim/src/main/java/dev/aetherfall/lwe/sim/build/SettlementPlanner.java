package dev.aetherfall.lwe.sim.build;

import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.settlement.Settlement;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Escolhe a próxima obra de um assentamento pela necessidade e reserva um lote em anel em volta da
 * praça, sem encostar nas outras construções.
 *
 * <p>Ordem: camas para todos; lavoura; estábulo; oficina; torre de vigia (Illagers); biblioteca e
 * templo em aldeias grandes. Só entra construção que a espécie sabe fazer, que tem caminho para todos
 * os materiais e cujos materiais brutos existem na região.
 */
public final class SettlementPlanner {
    /** Raio da praça, sempre livre. */
    public static final int PLAZA = 6;
    /** Folga entre construções. */
    public static final int GAP = 2;
    /** Lotes examinados ao procurar um lugar. */
    public static final int LOTS = 24;

    /** O lado do jogo aprova (ou não) o terreno de um lote: canto, largura (x), fundo (z) e giro. */
    @FunctionalInterface
    public interface LotCheck {
        boolean ok(int x, int z, int width, int depth, int rotation);

        LotCheck ANY = (x, z, w, d, r) -> true;
    }

    private SettlementPlanner() {}

    public static Optional<Building> next(Settlement s, Blueprints bp, int alive, Key species,
                                          Predicate<BuildingPlan> feasible, SplittableRandom random, long now) {
        if (s.activeBuilding().isPresent() || alive <= 0) return Optional.empty();
        for (BuildingFunction f : wanted(s, bp, alive, species)) {
            List<BuildingPlan> options = new ArrayList<>();
            for (BuildingPlan p : bp.plans())
                if (p.def().function() == f && p.buildable() && p.def().builtBy(species) && feasible.test(p)) options.add(p);
            options.sort(Comparator.comparingInt((BuildingPlan p) -> p.def().priority()).thenComparingInt(BuildingPlan::totalItems));
            for (BuildingPlan p : options) {
                Optional<Building> b = place(s, p, random, now, LotCheck.ANY);
                if (b.isPresent()) return b;
            }
        }
        return Optional.empty();
    }

    /** Administrador/teste: reserva o lote desta construção, se não há obra em andamento. */
    public static Optional<Building> force(Settlement s, BuildingPlan p, SplittableRandom random, long now) {
        if (s.activeBuilding().isPresent()) return Optional.empty();
        return place(s, p, random, now, LotCheck.ANY);
    }

    /** Funções que o assentamento quer agora, da mais urgente para a menos. */
    static List<BuildingFunction> wanted(Settlement s, Blueprints bp, int alive, Key species) {
        List<BuildingFunction> out = new ArrayList<>();
        if (beds(s, bp) < alive) out.add(BuildingFunction.HOUSING);
        if (count(s, bp, BuildingFunction.FARM) == 0) out.add(BuildingFunction.FARM);
        if (count(s, bp, BuildingFunction.PEN) == 0) out.add(BuildingFunction.PEN);
        if (count(s, bp, BuildingFunction.WORKSHOP) == 0) out.add(BuildingFunction.WORKSHOP);
        if (species.path().equals("illager") && count(s, bp, BuildingFunction.WATCHTOWER) == 0) out.add(BuildingFunction.WATCHTOWER);
        if (alive >= 12 && count(s, bp, BuildingFunction.LIBRARY) == 0) out.add(BuildingFunction.LIBRARY);
        if (alive >= 20 && count(s, bp, BuildingFunction.TEMPLE) == 0) out.add(BuildingFunction.TEMPLE);
        return out;
    }

    static int beds(Settlement s, Blueprints bp) {
        int beds = 0;
        for (Building b : s.buildings()) {
            if (b.stage() != Building.Stage.DONE) continue;
            BuildingPlan p = bp.plan(b.plan()).orElse(null);
            if (p != null && p.def().function() == BuildingFunction.HOUSING) beds += p.beds();
        }
        return beds;
    }

    static int count(Settlement s, Blueprints bp, BuildingFunction f) {
        int n = 0;
        for (Building b : s.buildings()) {
            BuildingPlan p = bp.plan(b.plan()).orElse(null);
            if (p != null && p.def().function() == f) n++;
        }
        return n;
    }

    private static Optional<Building> place(Settlement s, BuildingPlan p, SplittableRandom random, long now, LotCheck check) {
        for (Lot lot : lots(s, p, random, null)) {
            if (!check.ok(lot.x, lot.z, lot.w, lot.d, lot.rot)) continue;
            Building b = Building.of(p, new UUID(random.nextLong(), random.nextLong()), lot.x, lot.z, lot.rot, now);
            s.buildings().add(b);
            return Optional.of(b);
        }
        return Optional.empty();
    }

    /**
     * O terreno do lote não serve: procura outro lote livre que o lado do jogo aprove. Depois do primeiro
     * bloco no mundo a obra não muda mais de lugar.
     */
    public static boolean relocate(Settlement s, Building b, BuildingPlan p, SplittableRandom random, LotCheck check) {
        if (b.placed() > 0) return false;
        for (Lot lot : lots(s, p, random, b)) {
            if (lot.x == b.x() && lot.z == b.z()) continue;
            if (!check.ok(lot.x, lot.z, lot.w, lot.d, lot.rot)) continue;
            b.moveTo(lot.x, lot.z, lot.rot, lot.w, lot.d);
            return true;
        }
        return false;
    }

    private record Lot(int x, int z, int w, int d, int rot) {}

    /**
     * Até {@link #LOTS} lotes livres em anéis em volta da praça, espalhados em ângulo, do anel de dentro
     * para fora, dentro do raio do assentamento.
     */
    private static List<Lot> lots(Settlement s, BuildingPlan p, SplittableRandom random, Building ignore) {
        int cx = (int) Math.floor(s.center().x()), cz = (int) Math.floor(s.center().z());
        int rot = random.nextInt(4);
        boolean turned = (rot & 1) == 1;
        int w = turned ? p.sizeZ() : p.sizeX(), d = turned ? p.sizeX() : p.sizeZ();
        double half = Math.hypot(w, d) / 2.0;
        double start = random.nextDouble() * Math.PI * 2;
        List<Lot> out = new ArrayList<>();
        for (double ring = PLAZA + GAP + half + 1; ring + half <= Math.max(s.radius(), PLAZA + 2 * half + 4) && out.size() < LOTS;
             ring += half * 2 + GAP) {
            int slots = Math.max(6, (int) (2 * Math.PI * ring / (half * 2 + GAP)));
            for (int i = 0; i < slots && out.size() < LOTS; i++) {
                double a = start + i * 2 * Math.PI / slots;
                int x = cx + (int) Math.round(Math.cos(a) * ring - w / 2.0);
                int z = cz + (int) Math.round(Math.sin(a) * ring - d / 2.0);
                if (free(s, x, z, w, d, ignore)) out.add(new Lot(x, z, w, d, rot));
            }
        }
        return out;
    }

    private static boolean free(Settlement s, int x, int z, int w, int d, Building ignore) {
        for (Building o : s.buildings()) if (o != ignore && o.overlaps(x, z, w, d, GAP)) return false;
        return true;
    }
}
