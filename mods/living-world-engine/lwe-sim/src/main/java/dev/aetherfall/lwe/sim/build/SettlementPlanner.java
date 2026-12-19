package dev.aetherfall.lwe.sim.build;

import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.leader.Agenda;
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
        return need(s, bp, residents, species, new Context(extraBeds, 0, Optional.empty()));
    }

    /**
     * O que vem de fora da lista de obras: camas e casas de uma vila antiga adotada e o rumo do líder.
     *
     * @param agenda vazio = a ordem de sempre (sem líder ou em testes)
     */
    public record Context(int extraBeds, int extraHouses, Optional<Agenda> agenda) {
        public static final Context NONE = new Context(0, 0, Optional.empty());
    }

    /** Um prédio extra (além das camas e do que o próximo nível pede) e a partir de quantos moradores. */
    private record Extra(BuildingFunction function, int minResidents, String why) {}

    public static Optional<Need> need(Settlement s, Blueprints bp, int residents, Key species, Context ctx) {
        int beds = ctx.extraBeds(), houses = ctx.extraHouses();
        boolean has[] = new boolean[BuildingFunction.values().length];
        for (Building b : s.buildings()) {
            BuildingPlan p = bp.plan(b.plan()).orElse(null);
            if (p == null) continue;
            has[p.def().function().ordinal()] = true;
            if (p.usable(b) && p.def().function() == BuildingFunction.HOUSING) { beds += p.beds(); houses++; }
        }
        var next = s.tier().next();
        // A lavoura que o próximo nível pede não espera camas para todos: com as casas que o nível pede de pé (ou
        // metade das camas), ela vem antes. Rodada de 7 dias no pack: o Vau das Pedras (8 moradores) fez casa atrás
        // de casa para chegar a 8 camas e nunca começou a plantação, e não virou Aldeia.
        if (beds < residents && next != s.tier() && next.buildings().contains(BuildingFunction.FARM)
                && !has[BuildingFunction.FARM.ordinal()] && bp.canBuild(BuildingFunction.FARM, species, s.tier())
                && (houses >= next.houses() || beds * 2 >= residents))
            return Optional.of(new Need(BuildingFunction.FARM, "lavoura para virar " + next.label()));
        if (beds < residents) return Optional.of(new Need(BuildingFunction.HOUSING, beds + " camas para " + residents + " moradores"));
        // Os prédios que o próximo nível pede vêm antes dos extras.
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
        boolean animals = s.farm().herds().stream().anyMatch(h -> h.adults() > 0);
        // Poço e mercado só se a espécie sabe construir: senão a fila parava num pedido que ninguém atende (Goblins e
        // Pillagers não tinham poço e nunca mais faziam casa).
        List<Extra> extras = new ArrayList<>(List.of(
                new Extra(BuildingFunction.FARM, 6, "lavoura construída"),
                new Extra(BuildingFunction.PEN, 0, "estábulo para os animais"),
                new Extra(BuildingFunction.WORKSHOP, 8, "oficina"),
                new Extra(BuildingFunction.STORAGE, 6, "depósito"),
                new Extra(BuildingFunction.WATCHTOWER, 6, "torre de vigia"),
                new Extra(BuildingFunction.WELL, 6, "poço"),
                new Extra(BuildingFunction.MARKET, 12, "banca de mercado"),
                new Extra(BuildingFunction.LIBRARY, 20, "biblioteca"),
                new Extra(BuildingFunction.TEMPLE, 20, "templo")));
        int spare = 2;
        if (ctx.agenda().isPresent()) {
            Agenda a = ctx.agenda().get();
            favor(extras, a);
            if (a == Agenda.BUILDER) spare = 3;
        }
        int bedGoal = Math.min(residents + spare, s.tier().maxResidents());
        for (Extra e : extras) {
            if (e.function() == BuildingFunction.HOUSING) {
                if (beds < bedGoal) return Optional.of(new Need(BuildingFunction.HOUSING, e.why()));
                continue;
            }
            if (residents < e.minResidents() || has[e.function().ordinal()]) continue;
            if (e.function() == BuildingFunction.PEN && !animals) continue;
            if (bp.canBuild(e.function(), species, s.tier())) return Optional.of(new Need(e.function(), e.why()));
        }
        // Camas sobrando chamam moradores novos (até o teto do nível).
        if (beds < bedGoal) return Optional.of(new Need(BuildingFunction.HOUSING, "camas para quem vai chegar"));
        return Optional.empty();
    }

    /**
     * O rumo do líder muda a ordem dos prédios extras (item 2.3): o que ele quer vem logo depois da lavoura e com menos
     * moradores. A lavoura fica sempre primeiro (comida).
     */
    private static void favor(List<Extra> extras, Agenda a) {
        List<Extra> first = switch (a) {
            case WARLIKE -> List.of(new Extra(BuildingFunction.WATCHTOWER, 4, "torre de vigia (o líder quer defesas)"),
                    new Extra(BuildingFunction.WORKSHOP, 6, "oficina (o líder quer armas)"));
            case MERCHANT -> List.of(new Extra(BuildingFunction.MARKET, 8, "banca de mercado (o líder quer comerciar)"),
                    new Extra(BuildingFunction.STORAGE, 6, "depósito (o líder quer comerciar)"));
            case BUILDER -> List.of(new Extra(BuildingFunction.PEN, 0, "estábulo para os animais"),
                    new Extra(BuildingFunction.WELL, 6, "poço (o líder quer crescer)"),
                    new Extra(BuildingFunction.HOUSING, 0, "casas para gente nova (o líder quer crescer)"));
            case EXPLORER -> List.of(new Extra(BuildingFunction.LIBRARY, 12, "biblioteca e mapas (o líder quer explorar)"),
                    new Extra(BuildingFunction.WATCHTOWER, 6, "torre de vigia (o líder quer ver longe)"));
        };
        for (Extra e : first) extras.removeIf(x -> x.function() == e.function());
        extras.addAll(1, first);
    }

    /**
     * Construções que a vila ainda vai querer (pedido do dono, 2026-12-16: "futuramente a gente vai fazer mais casa,
     * criação de animais, plantações"): o tamanho {largura, fundo} de cada uma, para o muro já nascer com espaço. Casas
     * para quem vai chegar no próximo nível (até 4), mais uma plantação, cercado, oficina, poço e mercado que faltarem.
     * O rumo do líder pesa: o construtor reserva mais, o guerreiro prefere muro compacto; e um pouco de sorte, para nem
     * toda vila fazer igual.
     */
    public static List<int[]> futureSizes(Settlement s, Blueprints bp, int residents, Key species, Optional<Agenda> agenda,
                                          SplittableRandom random) {
        int beds = 0;
        boolean has[] = new boolean[BuildingFunction.values().length];
        for (Building b : s.buildings()) {
            BuildingPlan p = bp.plan(b.plan()).orElse(null);
            if (p == null) continue;
            has[p.def().function().ordinal()] = true;
            if (p.def().function() == BuildingFunction.HOUSING) beds += p.beds();
        }
        var next = s.tier().next();
        List<BuildingFunction> want = new ArrayList<>();
        int target = Math.max(next.residents(), residents + 4);
        int[] house = avgSize(bp, BuildingFunction.HOUSING, species, new int[] {9, 9});
        double bedsPerHouse = Math.max(1, avgBeds(bp, species));
        int houses = (int) Math.min(4, Math.ceil(Math.max(0, target - beds) / bedsPerHouse));
        for (int i = 0; i < houses; i++) want.add(BuildingFunction.HOUSING);
        want.add(BuildingFunction.FARM);
        for (BuildingFunction f : new BuildingFunction[] {BuildingFunction.PEN, BuildingFunction.WORKSHOP, BuildingFunction.WELL,
                BuildingFunction.MARKET})
            if (!has[f.ordinal()] && bp.canBuild(f, species, next)) want.add(f);
        double keep = agenda.map(a -> switch (a) {
            case BUILDER -> 1.0;
            case WARLIKE -> 0.4;
            default -> 0.75;
        }).orElse(0.75);
        List<int[]> out = new ArrayList<>();
        for (BuildingFunction f : want) {
            if (random.nextDouble() > keep) continue;
            out.add(f == BuildingFunction.HOUSING ? house : avgSize(bp, f, species, new int[] {11, 11}));
        }
        return out;
    }

    private static int[] avgSize(Blueprints bp, BuildingFunction f, Key species, int[] fallback) {
        int n = 0, w = 0, d = 0;
        for (BuildingPlan p : bp.plans()) {
            if (p.def().function() != f || !p.buildable() || !p.def().builtBy(species)) continue;
            n++; w += p.sizeX(); d += p.sizeZ();
        }
        return n == 0 ? fallback : new int[] {Math.max(3, w / n), Math.max(3, d / n)};
    }

    private static double avgBeds(Blueprints bp, Key species) {
        int n = 0, b = 0;
        for (BuildingPlan p : bp.plans()) {
            if (p.def().function() != BuildingFunction.HOUSING || !p.buildable() || !p.def().builtBy(species) || p.beds() == 0) continue;
            n++; b += p.beds();
        }
        return n == 0 ? 2 : b / (double) n;
    }

    /** Casas prontas para morar (as que contam para o nível). */
    static int houses(Settlement s, Blueprints bp) {
        int n = 0;
        for (Building b : s.buildings()) {
            BuildingPlan p = bp.plan(b.plan()).orElse(null);
            if (p != null && p.def().function() == BuildingFunction.HOUSING && p.usable(b)) n++;
        }
        return n;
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
        return next(s, bp, residents, species, wood, feasible, random, now, lot, Context.NONE);
    }

    /** Como o anterior, com as camas de vila antiga e o rumo do líder ({@link Context}). */
    public static Optional<Building> next(Settlement s, Blueprints bp, int residents, Key species, Optional<Key> wood,
                                          Predicate<BuildingPlan> feasible, SplittableRandom random, long now, LotCheck lot,
                                          Context ctx) {
        if (s.activeBuilding().filter(b -> !b.parked()).isPresent()) return Optional.empty();
        Optional<Need> need = need(s, bp, residents, species, ctx);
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
        // Variedade: a planta que a aldeia já tem menos vezes vem antes (não repete a mesma casa em fila).
        java.util.Map<Key, Integer> built = new java.util.HashMap<>();
        for (Building b : s.buildings()) built.merge(b.plan(), 1, Integer::sum);
        if (small(s, residents)) {
            // Vila que ainda não é Vila (Acampamento e Aldeia): o que sai mais depressa. Casa pelo custo de cada cama
            // (o pescador, 323 blocos por 1 cama, não vem antes da casa pequena, 153 por 1). Cada vez que a vila já tem
            // a planta, ela custa 50% a mais na conta: varia sem escolher a casa de 530 blocos só por ser nova (7 dias no
            // pack: o Vau das Pedras escolheu a casa média por ser a única que ainda não tinha).
            options.sort(Comparator.comparingDouble((BuildingPlan p) -> quickCost(p, f) * (1 + 0.5 * built.getOrDefault(p.id(), 0)))
                    .thenComparing(BuildingPlan::id, Comparator.comparing(Key::toString)));
        } else {
            // Aldeia grande prefere os prédios maiores.
            Comparator<BuildingPlan> cost = Comparator.comparingInt(SettlementPlanner::cost);
            Comparator<BuildingPlan> byPriority = Comparator.comparingInt(p -> p.def().priority());
            Comparator<BuildingPlan> fresh = Comparator.comparingInt(p -> built.getOrDefault(p.id(), 0));
            options.sort(fresh.thenComparing(byPriority.reversed().thenComparing(cost)));
        }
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

    /** Vila pequena para o planejador: abaixo do nível Vila, ou com menos de 10 moradores. */
    static boolean small(Settlement s, int residents) {
        return residents < 10 || s.tier().ordinal() < dev.aetherfall.lwe.sim.settlement.SettlementTier.VILLAGE.ordinal();
    }

    static int cost(BuildingPlan p) {
        return p.materials().values().stream().mapToInt(Integer::intValue).sum();
    }

    /** Blocos da obra; para moradia, blocos por cama. */
    static double quickCost(BuildingPlan p, BuildingFunction f) {
        int c = Math.max(1, cost(p));
        return f == BuildingFunction.HOUSING ? c / (double) Math.max(1, p.beds()) : c;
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
        // Casas agrupadas (pedido do dono, 2026-12-16: "casas mais agrupadas no começo e depois vai expandindo"): os
        // lotes vêm do mais perto para o mais longe da praça e das casas que já existem. Mudando de lugar, a mesma
        // ordem: o lote seguinte é o vizinho livre mais perto, não um ponto sorteado na vila toda (era isso que
        // espalhava as casas de Colina Verde por 90 blocos).
        double[] mid = cluster(s, cx, cz);
        spots.sort(java.util.Comparator.comparingDouble(v -> Math.hypot(v[0] + w / 2.0 - mid[0], v[1] + d / 2.0 - mid[1])));
        for (int[] v : spots) if (check.ok(v[0], v[1], w, d, rotation)) return Optional.of(new int[] {v[0], v[1], rotation});
        return Optional.empty();
    }

    /** Centro do grupo de casas: a praça puxa metade, o meio das construções a outra metade. */
    private static double[] cluster(Settlement s, int cx, int cz) {
        double mx = 0, mz = 0;
        int n = 0;
        for (Building b : s.buildings()) {
            if (!b.sited()) continue;
            mx += b.x() + b.sizeX() / 2.0; mz += b.z() + b.sizeZ() / 2.0;
            n++;
        }
        if (n == 0) return new double[] {cx, cz};
        return new double[] {(cx + mx / n) / 2, (cz + mz / n) / 2};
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
