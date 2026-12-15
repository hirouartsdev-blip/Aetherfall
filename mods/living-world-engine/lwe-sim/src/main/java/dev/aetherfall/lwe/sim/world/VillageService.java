package dev.aetherfall.lwe.sim.world;

import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.build.BuildingFunction;
import dev.aetherfall.lwe.sim.build.BuildingPlan;
import dev.aetherfall.lwe.sim.civ.SpeciesDef;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.ProfessionDef;
import dev.aetherfall.lwe.sim.life.WorkKind;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;
import dev.aetherfall.lwe.sim.space.Location;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * Vida da vila, uma vez por dia: subir ou cair de nível, manter guardas e receber moradores novos.
 *
 * <p><b>Nível</b>: ver {@link SettlementTier}. Sobe um degrau por dia no máximo, só com tudo cumprido.
 * Cai um degrau quando os moradores ficam abaixo de 60% do mínimo do nível atual.
 *
 * <p><b>Guardas</b>: o nível diz quantos guardas a vila mantém; se faltam, coletores, carregadores ou
 * comerciantes viram guardas (a profissão armada da espécie).
 *
 * <p><b>Moradores novos</b> (como as casas de Terraria): chega alguém quando há cama sobrando, a vila
 * ainda não está no teto do nível, há comida guardada para os dias pedidos pelo nível e a reserva de
 * comida dá para o recém-chegado. Quem chega pega do estoque um kit: comida para 2 dias e, se virar
 * guarda, flechas. A reserva de suprimentos do nível ({@link SettlementTier#supplies()}) entra na lista
 * do que a vila precisa juntar, então coletores e mineiros a enchem aos poucos.
 */
public final class VillageService {
    /** Chance por dia de chegar alguém quando há vaga e comida (com 1 cama sobrando; sobe com mais camas vazias). */
    public static final float ARRIVAL_CHANCE = 0.5f;
    /** Quanto cada cama vazia a mais aumenta a chance do dia, até {@link #ARRIVAL_CHANCE_MAX}. */
    static final float ARRIVAL_CHANCE_PER_BED = 0.15f, ARRIVAL_CHANCE_MAX = 0.9f;
    static final int ARROWS_PER_GUARD = 16;
    private final WorldSim sim;
    private boolean enabled = true;

    VillageService(WorldSim sim) {
        this.sim = sim;
    }

    public boolean enabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    /** O dia da vila: nível, guardas e chegada de moradores. */
    void day(Settlement s, long now, SplittableRandom random) {
        if (!enabled) return;
        evolve(s, now);
        keepGuards(s);
        keepChampions(s);
        keepMages(s);
        sim.magic().studyDay(s, random);
        if (random.nextFloat() < arrivalChance(s)) arrive(s, now, random);
    }

    // ------------------------------------------------------------------ nível

    public record Check(SettlementTier tier, List<String> missing) {
        public boolean ok() { return missing.isEmpty(); }
    }

    /** O que falta para {@code s} ser do nível {@code tier}. */
    public Check check(Settlement s, SettlementTier tier) {
        List<String> missing = new ArrayList<>();
        int alive = alive(s).size();
        if (alive < tier.residents()) missing.add(alive + "/" + tier.residents() + " moradores");
        int houses = 0;
        Set<BuildingFunction> done = EnumSet.noneOf(BuildingFunction.class);
        for (Building b : s.buildings()) {
            BuildingPlan p = sim.blueprints().plan(b.plan()).orElse(null);
            if (p == null || !p.usable(b)) continue;
            done.add(p.def().function());
            if (p.def().function() == BuildingFunction.HOUSING) houses++;
        }
        // Vila antiga adotada: as casas que o jogo já tinha gerado contam (ver LifeBook.Adopted).
        houses += sim.life().book().adoptedOf(s.id()).map(a -> a.houses()).orElse(0);
        if (houses < tier.houses()) missing.add(houses + "/" + tier.houses() + " casas");
        // Um prédio que a espécie não sabe construir (nenhuma planta dela) não é cobrado: a vila não pode travar
        // num nível por falta de uma planta que não existe no servidor.
        Optional<Key> sp = species(s);
        for (BuildingFunction f : tier.buildings())
            if (!done.contains(f) && (sp.isEmpty() || sim.blueprints().plans().isEmpty() || sim.blueprints().canBuild(f, sp.get())))
                missing.add(f.name().toLowerCase());
        int guards = guards(s).size();
        if (guards < tier.guards()) missing.add(guards + "/" + tier.guards() + " guardas");
        float food = sim.reserveDays(s);
        if (food < tier.foodDays()) missing.add(String.format(java.util.Locale.ROOT, "%.1f/%d dias de comida", food, tier.foodDays()));
        return new Check(tier, missing);
    }

    /** Sobe ou cai um degrau, se for o caso. Devolve se mudou. */
    public boolean evolve(Settlement s, long now) {
        SettlementTier cur = s.tier();
        if (cur != SettlementTier.CAMP && alive(s).size() < Math.ceil(cur.residents() * 0.6)) {
            s.setTier(cur.previous());
            sim.bus().publish(new SimEvents.SettlementTierChanged(now, s.id(), cur, s.tier()));
            return true;
        }
        if (cur == SettlementTier.CAPITAL) return false;
        if (!check(s, cur.next()).ok()) return false;
        s.setTier(cur.next());
        sim.bus().publish(new SimEvents.SettlementTierChanged(now, s.id(), cur, s.tier()));
        return true;
    }

    // ------------------------------------------------------------------ guardas

    private List<Persona> alive(Settlement s) {
        List<Persona> out = new ArrayList<>();
        for (UUID id : s.residentList()) sim.personas().get(id).filter(Persona::alive).ifPresent(out::add);
        return out;
    }

    private List<Persona> guards(Settlement s) {
        return alive(s).stream().filter(p -> sim.professionOf(p).map(d -> d.armed() && !d.magic()).orElse(false)).toList();
    }

    /** Profissão armada que a espécie pode ter (guarda, soldado...). */
    private Optional<Key> armedJob(Persona p) {
        return sim.definitions().species(p.species()).flatMap(sp -> sp.professions().stream()
                .filter(k -> sim.definitions().profession(k).map(d -> d.armed() && !d.magic()).orElse(false)).findFirst());
    }

    /**
     * Guardas que a vila quer: os do nível atual; e, quando só faltam guardas para o próximo nível, os do
     * próximo. Sem isso a vila travaria: um acampamento (que não pede guarda) nunca chegaria a Aldeia, que
     * pede um, e o mesmo em cada degrau.
     */
    int guardsWanted(Settlement s) {
        SettlementTier cur = s.tier(), next = cur.next();
        if (next == cur || next.guards() <= cur.guards()) return cur.guards();
        boolean onlyGuardsMissing = check(s, next).missing().stream().allMatch(m -> m.endsWith("guardas"));
        return onlyGuardsMissing ? next.guards() : cur.guards();
    }

    /** Profissão de elite (armada e mais forte que o guarda, como o Campeão Villager), primeira da lista da espécie. */
    private Optional<Key> eliteJob(Persona p) {
        return sim.definitions().species(p.species()).flatMap(sp -> sp.professions().stream()
                .filter(k -> sim.definitions().profession(k).map(d -> d.armed() && !d.magic() && d.combat() > 1f).orElse(false)).findFirst());
    }

    private boolean elite(Persona p) {
        return sim.professionOf(p).map(d -> d.armed() && !d.magic() && d.combat() > 1f).orElse(false);
    }

    /**
     * Campeões (Fase 5, pedido do dono: "um villager mais bombado [...] pra bater de frente com os pillagers"): a
     * partir de Vila, 1 de cada 3 guardas é promovido a Campeão, se a espécie tiver essa profissão. Os mais antigos
     * na lista de moradores são promovidos primeiro. Devolve quantos foram promovidos.
     */
    public int keepChampions(Settlement s) {
        if (s.tier().ordinal() < SettlementTier.VILLAGE.ordinal()) return 0;
        List<Persona> g = guards(s);
        int want = g.size() / 3;
        long have = g.stream().filter(this::elite).count();
        int moved = 0;
        for (Persona p : g) {
            if (have >= want) break;
            if (sim.isAway(p.id()) || elite(p)) continue;
            Optional<Key> job = eliteJob(p);
            if (job.isEmpty()) break;
            if (sim.assignProfession(p, job.get())) {
                have++;
                moved++;
            }
        }
        return moved;
    }

    /**
     * Magos (pedido do dono, 2026-12-13): a vila com biblioteca forma magos, um por biblioteca e mais um por nível
     * acima de Vila ({@link dev.aetherfall.lwe.sim.magic.MagicService#magesWanted}). Vêm de coletores, carregadores e
     * comerciantes, como os guardas, e nunca mais de 1 para cada 6 moradores. Devolve quantos viraram mago.
     */
    public int keepMages(Settlement s) {
        var magic = sim.magic();
        int want = Math.min(magic.magesWanted(s), alive(s).size() / 6);
        int have = (int) alive(s).stream().filter(magic::isMage).count();
        int moved = 0;
        for (WorkKind from : List.of(WorkKind.GATHER, WorkKind.HAUL, WorkKind.TRADE)) {
            for (Persona p : alive(s)) {
                if (have >= want) return moved;
                if (sim.isAway(p.id())) continue;
                ProfessionDef cur = sim.professionOf(p).orElse(null);
                if (cur != null && (cur.work() != from || cur.armed())) continue;
                Optional<Key> job = magic.mageJob(p);
                if (job.isPresent() && sim.assignProfession(p, job.get())) {
                    have++;
                    moved++;
                }
            }
        }
        return moved;
    }

    /** Completa os guardas do nível. Devolve quantos viraram guarda. */
    public int keepGuards(Settlement s) {
        int want = guardsWanted(s);
        int have = guards(s).size();
        if (have >= want) return 0;
        // Nunca deixa a vila sem quem produz: no máximo 1 guarda para cada 3 moradores.
        want = Math.min(want, Math.max(1, alive(s).size() / 3));
        int moved = 0;
        for (WorkKind from : List.of(WorkKind.GATHER, WorkKind.HAUL, WorkKind.TRADE)) {
            for (Persona p : alive(s)) {
                if (have >= want) return moved;
                if (sim.isAway(p.id())) continue;
                ProfessionDef cur = sim.professionOf(p).orElse(null);
                if (cur != null && (cur.work() != from || cur.armed())) continue;
                Optional<Key> job = armedJob(p);
                if (job.isPresent() && sim.assignProfession(p, job.get())) {
                    have++;
                    moved++;
                }
            }
        }
        return moved;
    }

    // ------------------------------------------------------------------ moradores novos

    /** Camas em casas prontas. */
    public int beds(Settlement s) {
        int beds = 0;
        for (Building b : s.buildings()) {
            BuildingPlan p = sim.blueprints().plan(b.plan()).orElse(null);
            if (p != null && p.usable(b) && p.def().function() == BuildingFunction.HOUSING) beds += p.beds();
        }
        return beds + sim.life().book().adoptedOf(s.id()).map(a -> a.beds()).orElse(0); // casas da vila antiga
    }

    /** Chance de chegar alguém hoje: casa nova e vazia atrai gente mais depressa. */
    public float arrivalChance(Settlement s) {
        int free = beds(s) - alive(s).size();
        if (free <= 0) return 0f;
        return Math.min(ARRIVAL_CHANCE_MAX, ARRIVAL_CHANCE + ARRIVAL_CHANCE_PER_BED * (free - 1));
    }

    /** Por que ninguém chega agora (vazio = pode chegar). */
    public List<String> arrivalBlockers(Settlement s) {
        List<String> out = new ArrayList<>();
        int alive = alive(s).size();
        if (beds(s) <= alive) out.add("sem cama sobrando (" + beds(s) + " camas, " + alive + " moradores)");
        if (alive >= s.tier().maxResidents()) out.add("no teto do nível (" + s.tier().maxResidents() + ")");
        float food = sim.reserveDays(s);
        if (food < Math.max(1, s.tier().foodDays())) out.add(String.format(java.util.Locale.ROOT, "pouca comida (%.1f dias)", food));
        if (species(s).isEmpty()) out.add("ninguém mora aqui para chamar parentes");
        return out;
    }

    /** A espécie mais comum da vila (quem chega é dela). */
    private Optional<Key> species(Settlement s) {
        Map<Key, Integer> n = new LinkedHashMap<>();
        for (Persona p : alive(s)) n.merge(p.species(), 1, Integer::sum);
        return n.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey);
    }

    /** Chega um morador novo, se der. */
    public Optional<Persona> arrive(Settlement s, long now, SplittableRandom random) {
        if (!arrivalBlockers(s).isEmpty()) return Optional.empty();
        Key sp = species(s).orElseThrow();
        Location c = s.center();
        double a = random.nextDouble() * Math.PI * 2, r = s.radius() * 0.9;
        Location at = new Location(c.dimension(), c.x() + Math.cos(a) * r, c.y(), c.z() + Math.sin(a) * r);
        Optional<Persona> created = sim.createPersona(newcomerName(sp, random), sp, s.faction(), at, now);
        if (created.isEmpty()) return Optional.empty();
        Persona p = created.get();
        sim.moveIn(s, p);
        // Profissão: guarda se faltar guarda; senão a primeira profissão não armada da espécie (coletor, lavrador...).
        boolean guard = guards(s).size() < Math.min(guardsWanted(s), Math.max(1, (alive(s).size() + 1) / 3));
        Optional<Key> job = guard ? armedJob(p) : sim.definitions().species(sp).flatMap(d -> d.professions().stream()
                .filter(k -> sim.definitions().profession(k).map(x -> !x.armed()).orElse(false)).findFirst());
        job.ifPresent(k -> sim.assignProfession(p, k));
        // Kit de quem chega, da reserva da vila: comida para 2 dias e flechas para guarda.
        for (int i = 0; i < 2; i++) {
            Key food = s.stockpile().best(sim.catalog()::nutrition);
            if (food == null || sim.catalog().nutrition(food) <= 0) break;
            if (p.inventory().add(food, 1) == 1) sim.stockOut(s, food, 1, StockReason.WITHDRAWN, now);
        }
        if (guard) {
            Key arrow = new Key("minecraft", "arrow");
            int n = Math.min(ARROWS_PER_GUARD, s.stockpile().count(arrow));
            if (n > 0) {
                int took = p.inventory().add(arrow, n);
                sim.stockOut(s, arrow, took, StockReason.WITHDRAWN, now);
            }
        }
        sim.bus().publish(new SimEvents.ResidentArrived(now, s.id(), p.id()));
        return Optional.of(p);
    }

    private static final String[] SYLLABLES = {"ar", "be", "ka", "lo", "mi", "nor", "ra", "sel", "tu", "vin", "do", "gra", "il", "ma", "zu"};

    private static String newcomerName(Key species, SplittableRandom random) {
        StringBuilder b = new StringBuilder();
        int n = 2 + random.nextInt(2);
        for (int i = 0; i < n; i++) b.append(SYLLABLES[random.nextInt(SYLLABLES.length)]);
        return Character.toUpperCase(b.charAt(0)) + b.substring(1);
    }

    // ------------------------------------------------------------------ reserva de suprimentos

    /** Quanto falta da reserva do nível (entra no que a vila precisa juntar). */
    /** A reserva do nível, com o tronco de carvalho trocado pela madeira da região. */
    public Map<Key, Integer> suppliesFor(Settlement s) {
        Optional<Key> wood = sim.regionalWood(s);
        if (wood.isEmpty()) return s.tier().supplies();
        Key oak = new Key("minecraft", "oak_log");
        Map<Key, Integer> out = new LinkedHashMap<>();
        s.tier().supplies().forEach((k, n) -> out.merge(k.equals(oak) ? wood.get() : k, n, Integer::sum));
        return out;
    }

    public Map<Key, Integer> suppliesMissing(Settlement s) {
        Map<Key, Integer> out = new LinkedHashMap<>();
        for (var e : suppliesFor(s).entrySet()) {
            int missing = e.getValue() - s.stockpile().count(e.getKey());
            if (missing > 0) out.put(e.getKey(), missing);
        }
        return out;
    }
}
