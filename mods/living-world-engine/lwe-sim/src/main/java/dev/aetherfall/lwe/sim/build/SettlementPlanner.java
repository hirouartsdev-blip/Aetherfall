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
 * Decide a próxima construção de um assentamento e reserva o lote.
 *
 * <p>Ordem das necessidades: moradia (camas para todos), lavoura construída, estábulo quando há
 * animais, oficina, torre de vigia (Illagers), biblioteca e templo nas aldeias grandes. Entre as
 * construções da função escolhida, só entram as que a espécie constrói, que têm caminho para todos os
 * materiais e cujos materiais brutos existem na região. Uma obra de cada vez.
 *
 * <p>O lote fica num anel em volta do centro (a praça fica livre), com 3 blocos de folga entre prédios
 * para os caminhos. A altura do lote só é decidida pelo lado do jogo, olhando o terreno.
 */
public final class SettlementPlanner {
    static final int PLAZA = 5;
    static final int GAP = 3;

    private SettlementPlanner() {}

    public record Need(BuildingFunction function, String why) {}

    /** A necessidade mais urgente, se houver. */
    public static Optional<Need> need(Settlement s, Blueprints bp, int residents, Key species) {
        return need(s, bp, residents, species, 0);
    }

    /** {@code extraBeds}: camas que já existiam (casas de uma vila antiga adotada). */
    public static Optional<Need> need(Settlement s, Blueprints bp, int residents, Key species, int extraBeds) {
        int beds = extraBeds;
        boolean has[] = new boolean[BuildingFunction.values().length];
        for (Building b : s.buildings()) {
            BuildingPlan p = bp.plan(b.plan()).orElse(null);
            if (p == null) continue;
            has[p.def().function().ordinal()] = true;
            if (p.usable(b) && p.def().function() == BuildingFunction.HOUSING) beds += p.beds();
        }
        if (beds < residents) return Optional.of(new Need(BuildingFunction.HOUSING, beds + " camas para " + residents + " moradores"));
        // Os prédios que o próximo nível pede vêm antes dos extras.
        var next = s.tier().next();
        // Mas se o próximo nível pede mais gente, as camas para quem vai chegar vêm primeiro: uma obra que espera
        // material raro (ferro do armeiro) não pode segurar o crescimento da vila (vilarejo de teste 5).
        if (next != s.tier() && next.residents() > residents && beds < Math.min(residents + 2, s.tier().maxResidents()))
            return Optional.of(new Need(BuildingFunction.HOUSING, "camas para quem vai chegar (para virar " + next.label() + ")"));
        if (next != s.tier()) {
            for (BuildingFunction f : next.buildings()) {
                // Sem planta que a espécie saiba construir (ex.: torre de Villager só vem de mods do pack), não
                // trava a fila: o nível também não pede (ver VillageService.check).
                if (!has[f.ordinal()] && bp.canBuild(f, species, s.tier())) return Optional.of(new Need(f, "para virar " + next.label()));
            }
        }
        if (residents >= 6 && !has[BuildingFunction.FARM.ordinal()] && bp.canBuild(BuildingFunction.FARM, species, s.tier())) return Optional.of(new Need(BuildingFunction.FARM, "lavoura construída"));
        boolean animals = s.farm().herds().stream().anyMatch(h -> h.adults() > 0);
        if (animals && !has[BuildingFunction.PEN.ordinal()] && bp.canBuild(BuildingFunction.PEN, species, s.tier())) return Optional.of(new Need(BuildingFunction.PEN, "estábulo para os animais"));
        if (residents >= 8 && !has[BuildingFunction.WORKSHOP.ordinal()] && bp.canBuild(BuildingFunction.WORKSHOP, species, s.tier())) return Optional.of(new Need(BuildingFunction.WORKSHOP, "oficina"));
        if (residents >= 6 && !has[BuildingFunction.STORAGE.ordinal()] && bp.canBuild(BuildingFunction.STORAGE, species, s.tier()))
            return Optional.of(new Need(BuildingFunction.STORAGE, "depósito"));
        if (residents >= 6 && !has[BuildingFunction.WATCHTOWER.ordinal()] && bp.canBuild(BuildingFunction.WATCHTOWER, species, s.tier()))
            return Optional.of(new Need(BuildingFunction.WATCHTOWER, "torre de vigia"));
        // Poço e mercado só se a espécie sabe construir: senão a fila parava num pedido que ninguém atende (Goblins e
        // Pillagers não tinham poço e nunca mais faziam casa).
        if (residents >= 6 && !has[BuildingFunction.WELL.ordinal()] && bp.canBuild(BuildingFunction.WELL, species, s.tier()))
            return Optional.of(new Need(BuildingFunction.WELL, "poço"));
        if (residents >= 12 && !has[BuildingFunction.MARKET.ordinal()] && bp.canBuild(BuildingFunction.MARKET, species, s.tier()))
            return Optional.of(new Need(BuildingFunction.MARKET, "banca de mercado"));
        if (residents >= 20 && !has[BuildingFunction.LIBRARY.ordinal()] && bp.canBuild(BuildingFunction.LIBRARY, species, s.tier())) return Optional.of(new Need(BuildingFunction.LIBRARY, "biblioteca"));
        if (residents >= 20 && !has[BuildingFunction.TEMPLE.ordinal()] && bp.canBuild(BuildingFunction.TEMPLE, species, s.tier())) return Optional.of(new Need(BuildingFunction.TEMPLE, "templo"));
        // Camas sobrando chamam moradores novos (até o teto do nível).
        if (beds < Math.min(residents + 2, s.tier().maxResidents()))
            return Optional.of(new Need(BuildingFunction.HOUSING, "camas para quem vai chegar"));
        return Optional.empty();
    }

    /**
     * Planeja a próxima obra (se não houver uma em andamento) e devolve o prédio já com o lote reservado.
     *
     * @param feasible  a construção cabe na região (materiais brutos disponíveis)
     */
    public static Optional<Building> next(Settlement s, Blueprints bp, int residents, Key species,
                                          Predicate<BuildingPlan> feasible, SplittableRandom random, long now) {
        return next(s, bp, residents, species, Optional.empty(), feasible, random, now);
    }

    /**
     * Como {@link #next(Settlement, Blueprints, int, Key, Predicate, SplittableRandom, long)}, com a madeira da
     * região no lugar do carvalho das plantas (os materiais e a viabilidade já contam com ela).
     */
    public static Optional<Building> next(Settlement s, Blueprints bp, int residents, Key species, Optional<Key> wood,
                                          Predicate<BuildingPlan> feasible, SplittableRandom random, long now) {
        return next(s, bp, residents, species, wood, feasible, random, now, (ox, oz, w, d, r) -> true);
    }

    /** Como o anterior, só em lotes que passam em {@code lot} (fora dos que o mundo já recusou). */
    public static Optional<Building> next(Settlement s, Blueprints bp, int residents, Key species, Optional<Key> wood,
                                          Predicate<BuildingPlan> feasible, SplittableRandom random, long now, LotCheck lot) {
        if (s.activeBuilding().filter(b -> !b.parked()).isPresent()) return Optional.empty();
        Optional<Need> need = need(s, bp, residents, species);
        if (need.isEmpty()) return Optional.empty();
        BuildingFunction f = need.get().function();
        List<BuildingPlan> options = new ArrayList<>();
        for (BuildingPlan p : bp.plans()) {
            if (p.def().function() != f || !p.buildable() || !p.def().builtBy(species) || !p.def().allowedAt(s.tier())) continue;
            if (f == BuildingFunction.HOUSING && p.beds() == 0) continue; // moradia sem cama não abriga ninguém
            BuildingPlan local = bp.withWood(p, wood);
            if (feasible.test(local)) options.add(local);
            else if (local != p && feasible.test(p)) options.add(p); // sem a madeira da região, vai de carvalho
        }
        if (options.isEmpty()) return Optional.empty();
        // Aldeia pequena começa pelo mais simples; aldeia grande prefere os prédios maiores.
        Comparator<BuildingPlan> cost = Comparator.comparingInt(p -> p.materials().values().stream().mapToInt(Integer::intValue).sum());
        Comparator<BuildingPlan> byPriority = Comparator.comparingInt(p -> p.def().priority());
        // Variedade: a planta que a aldeia já tem menos vezes vem antes (não repete a mesma casa em fila).
        java.util.Map<Key, Integer> built = new java.util.HashMap<>();
        for (Building b : s.buildings()) built.merge(b.plan(), 1, Integer::sum);
        Comparator<BuildingPlan> fresh = Comparator.comparingInt(p -> built.getOrDefault(p.id(), 0));
        options.sort(fresh.thenComparing(residents < 10 ? byPriority.thenComparing(cost) : byPriority.reversed().thenComparing(cost)));
        for (BuildingPlan p : options) {
            Optional<Key> used = bp.plan(p.id()).filter(orig -> orig != p).isPresent() ? Blueprints.woodFor(p, wood) : Optional.empty();
            Optional<Building> placed = spot(s, p, random, null, lot)
                    .map(v -> Building.planned(new UUID(random.nextLong(), random.nextLong()), p, v[0], v[1], v[2], now, used));
            if (placed.isPresent()) {
                s.buildings().add(placed.get());
                return placed;
            }
        }
        return Optional.empty();
    }

    /** Confere um lote no mundo de verdade (terreno, árvores, água, blocos de jogadores). */
    @FunctionalInterface
    public interface LotCheck {
        boolean ok(int ox, int oz, int w, int d, int rotation);
    }

    /** Quantos lotes, no máximo, são examinados numa mudança de lugar (cada exame lê blocos do mundo). */
    static final int MAX_RELOCATION_CHECKS = 40;

    /**
     * O terreno do lote não serve: procura outro lote livre que o lado do jogo aprove. A obra mantém o
     * que já foi entregue e feito no papel; só muda o lugar.
     */
    public static boolean relocate(Settlement s, Building b, BuildingPlan p, SplittableRandom random, LotCheck check) {
        if (b.placed() > 0) return false;
        int[] tries = {0};
        Optional<int[]> spot = spot(s, p, random, b, (ox, oz, w, d, r) -> {
            if (ox == b.x() && oz == b.z()) return false;
            if (tries[0]++ >= MAX_RELOCATION_CHECKS) return false;
            return check.ok(ox, oz, w, d, r);
        });
        if (spot.isEmpty()) return false;
        int[] v = spot.get();
        return b.moveTo(v[0], v[1], v[2], p.sizeX(), p.sizeZ());
    }

    /** Comando de administrador: reserva um lote para esta construção, sem olhar a necessidade da aldeia. */
    public static Optional<Building> force(Settlement s, BuildingPlan p, SplittableRandom random, long now) {
        if (s.activeBuilding().isPresent()) return Optional.empty();
        Optional<Building> b = place(s, p, random, now);
        b.ifPresent(s.buildings()::add);
        return b;
    }

    /** Acha um lote livre no anel em volta do centro, dentro do raio. */
    static Optional<Building> place(Settlement s, BuildingPlan p, SplittableRandom random, long now) {
        return place(s, p, random, now, Optional.empty());
    }

    static Optional<Building> place(Settlement s, BuildingPlan p, SplittableRandom random, long now, Optional<Key> wood) {
        return spot(s, p, random, null, (ox, oz, w, d, r) -> true)
                .map(v -> Building.planned(new UUID(random.nextLong(), random.nextLong()), p, v[0], v[1], v[2], now, wood));
    }

    /** Primeiro lote livre (sem contar {@code ignore}) que passa em {@code check}: {x, z, rotação}. */
    private static Optional<int[]> spot(Settlement s, BuildingPlan p, SplittableRandom random, Building ignore, LotCheck check) {
        if (p.def().site() == BuildingSite.HILLSIDE) return hillside(s, p, random, ignore, check);
        int rotation = random.nextInt(4);
        boolean turned = (rotation & 1) == 1;
        int w = turned ? p.sizeZ() : p.sizeX(), d = turned ? p.sizeX() : p.sizeZ();
        int cx = (int) Math.floor(s.center().x()), cz = (int) Math.floor(s.center().z());
        double phase = random.nextDouble() * Math.PI * 2;
        List<int[]> spots = new ArrayList<>();
        for (int ring = PLAZA + 2; ring + Math.max(w, d) <= s.radius(); ring += 2) {
            int slots = Math.max(8, ring);
            for (int k = 0; k < slots; k++) {
                double a = phase + k * (Math.PI * 2 / slots);
                int mx = cx + (int) Math.round(Math.cos(a) * (ring + w / 2.0));
                int mz = cz + (int) Math.round(Math.sin(a) * (ring + d / 2.0));
                int ox = mx - w / 2, oz = mz - d / 2;
                if (!inside(s, ox, oz, w, d, cx, cz)) continue;
                boolean free = s.buildings().stream().noneMatch(b -> b != ignore && b.overlaps(ox, oz, w, d, GAP));
                if (free) spots.add(new int[] {ox, oz});
            }
        }
        // Mudando de lugar (o terreno perto do primeiro lote não serviu): os lotes a examinar vêm espalhados
        // pela vila toda, não só o anel seguinte, que costuma ter o mesmo morro ou a mesma mata.
        if (ignore != null)
            for (int i = spots.size() - 1; i > 0; i--) { int j = random.nextInt(i + 1); int[] t = spots.get(i); spots.set(i, spots.get(j)); spots.set(j, t); }
        for (int[] v : spots) if (check.ok(v[0], v[1], w, d, rotation)) return Optional.of(new int[] {v[0], v[1], rotation});
        return Optional.empty();
    }

    /** Até onde, além do raio da vila, uma toca escavada pode ficar. */
    static final int HILLSIDE_REACH = 24;
    private static final int[] DEPTH_X = {0, -1, 0, 1}, DEPTH_Z = {1, 0, -1, 0};

    /**
     * Toca escavada: nos lugares de pedra exposta do levantamento (encosta, paredão, entrada de caverna)
     * perto da vila, do mais perto para o mais longe, tentando as quatro direções da porta.
     */
    private static Optional<int[]> hillside(Settlement s, BuildingPlan p, SplittableRandom random, Building ignore, LotCheck check) {
        double cx = s.center().x(), cz = s.center().z();
        double reach = s.radius() + HILLSIDE_REACH;
        List<dev.aetherfall.lwe.sim.economy.MineSite> sites = new ArrayList<>();
        for (var m : s.survey().mines()) {
            if (!m.at().dimension().equals(s.center().dimension())) continue;
            double dx = m.at().x() - cx, dz = m.at().z() - cz;
            if (dx * dx + dz * dz <= reach * reach) sites.add(m);
        }
        sites.sort(java.util.Comparator.comparingDouble(m -> {
            double dx = m.at().x() - cx, dz = m.at().z() - cz;
            return dx * dx + dz * dz;
        }));
        int first = random.nextInt(4);
        for (var m : sites) {
            for (int k = 0; k < 4; k++) {
                int rotation = (first + k) & 3;
                boolean turned = (rotation & 1) == 1;
                int w = turned ? p.sizeZ() : p.sizeX(), d = turned ? p.sizeX() : p.sizeZ();
                // A porta fica no ponto de pedra exposta e a toca entra na pedra, para o lado de trás da
                // estrutura girada (local +z: 0 → +z, 1 → −x, 2 → −z, 3 → +x).
                int depth = p.sizeZ() / 2 + 1;
                int mx = (int) Math.floor(m.at().x()) + DEPTH_X[rotation] * depth;
                int mz = (int) Math.floor(m.at().z()) + DEPTH_Z[rotation] * depth;
                int ox = mx - w / 2, oz = mz - d / 2;
                // Fora da praça: a toca não ocupa o meio da vila.
                int icx = (int) Math.floor(cx), icz = (int) Math.floor(cz);
                if (ox < icx + PLAZA && icx - PLAZA < ox + w && oz < icz + PLAZA && icz - PLAZA < oz + d) continue;
                boolean free = s.buildings().stream().noneMatch(b -> b != ignore && b.overlaps(ox, oz, w, d, GAP));
                if (free && check.ok(ox, oz, w, d, rotation)) return Optional.of(new int[] {ox, oz, rotation});
            }
        }
        return Optional.empty();
    }

    private static boolean inside(Settlement s, int ox, int oz, int w, int d, int cx, int cz) {
        // fora da praça
        if (ox < cx + PLAZA && cx - PLAZA < ox + w && oz < cz + PLAZA && cz - PLAZA < oz + d) return false;
        // todos os cantos dentro do raio
        int[][] corners = {{ox, oz}, {ox + w, oz}, {ox, oz + d}, {ox + w, oz + d}};
        for (int[] c : corners) {
            double dx = c[0] - s.center().x(), dz = c[1] - s.center().z();
            if (dx * dx + dz * dz > (double) s.radius() * s.radius()) return false;
        }
        return true;
    }
}
