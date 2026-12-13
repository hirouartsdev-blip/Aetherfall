package dev.aetherfall.lwe.sim.magic;

import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.build.BuildingFunction;
import dev.aetherfall.lwe.sim.build.BuildingPlan;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.ProfessionDef;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;
import dev.aetherfall.lwe.sim.world.WorldSim;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;

/**
 * Magos (pedido do dono, 2026-12-13): "podem usar e aprender todas as magias do modpack [...] conforme a biblioteca
 * deles vai melhorando e upando [...] ou desbloqueia por nível da vila também. Aí mais forte é o mago".
 *
 * <p><b>O que existe</b>: o lado do jogo lê as magias instaladas (Iron's Spells e addons) e entrega o catálogo
 * ({@link #setCatalog}). Sem o Iron's o catálogo fica vazio e os magos lutam com magia simples (poções).
 *
 * <p><b>O que a vila sabe</b> ({@link #knowledgeCap}): sem biblioteca, só magias comuns. Cada biblioteca pronta e cada
 * nível da vila liberam uma raridade a mais (incomum, rara, épica, lendária).
 *
 * <p><b>O que cada mago sabe</b>: o grau dele ({@link Circle}) vem da arcana, que sobe estudando (todo dia, mais rápido
 * com biblioteca) e lutando. Ao estudar, o mago aprende uma magia nova por dia até o limite do grau, sempre dentro do
 * que a vila sabe, primeiro das escolas preferidas da espécie. A primeira magia é sempre de ataque.
 */
public final class MagicService {
    /** Arcana por dia de estudo sem biblioteca e com biblioteca; e por magia lançada em luta. */
    public static final int STUDY = 1, STUDY_LIBRARY = 3, PRACTICE = 1;

    private final WorldSim sim;
    private final Map<String, SpellInfo> catalog = new LinkedHashMap<>();

    public MagicService(WorldSim sim) {
        this.sim = sim;
    }

    // ------------------------------------------------------------------ catálogo

    /** Troca o catálogo de magias do servidor (lado do jogo, ao iniciar). */
    public void setCatalog(List<SpellInfo> spells) {
        catalog.clear();
        for (SpellInfo s : spells) catalog.put(s.id(), s);
    }

    public Optional<SpellInfo> spell(String id) { return Optional.ofNullable(catalog.get(id)); }
    public List<SpellInfo> catalog() { return List.copyOf(catalog.values()); }

    // ------------------------------------------------------------------ quem é mago

    public static boolean isMage(Optional<ProfessionDef> prof) {
        return prof.map(ProfessionDef::magic).orElse(false);
    }

    public boolean isMage(Persona p) { return isMage(sim.professionOf(p)); }

    public Circle circle(Persona p) { return Circle.of(p.grimoire().arcana()); }

    // ------------------------------------------------------------------ o que a vila sabe

    /** Bibliotecas prontas da vila. */
    public int libraries(Settlement s) {
        int n = 0;
        for (Building b : s.buildings()) {
            BuildingPlan plan = sim.blueprints().plan(b.plan()).orElse(null);
            if (plan != null && plan.def().function() == BuildingFunction.LIBRARY && plan.usable(b)) n++;
        }
        return n;
    }

    /**
     * Raridade máxima que a vila ensina: 0 sem biblioteca; com biblioteca, 1 + bibliotecas a mais + níveis da vila
     * acima de Vila. Ex.: Vila com 1 biblioteca → incomum; Cidade com 1 → rara; Cidade com 2 → épica; Capital com 2 →
     * lendária.
     */
    public int knowledgeCap(Settlement s) {
        int libs = libraries(s);
        if (libs == 0) return 0;
        int tier = Math.max(0, s.tier().ordinal() - SettlementTier.VILLAGE.ordinal());
        return Math.min(4, 1 + (libs - 1) + tier);
    }

    /** Raridade máxima que este mago lança agora: o menor entre o grau dele e o que a vila sabe. */
    public int rarityCap(Persona p) {
        int village = sim.homeOf(p).map(this::knowledgeCap).orElse(0);
        return Math.min(circle(p).rarity(), village);
    }

    /** Nível com que o mago lança esta magia. */
    public int levelOf(Persona p, SpellInfo s) {
        return Math.max(1, Math.min(s.maxLevel(), circle(p).level()));
    }

    /** Magias que o mago pode lançar agora (aprendidas, ainda instaladas, dentro do teto). */
    public List<SpellInfo> usable(Persona p) {
        int cap = Math.max(rarityCap(p), 0);
        List<SpellInfo> out = new ArrayList<>();
        for (String id : p.grimoire().spells()) {
            SpellInfo s = catalog.get(id);
            if (s != null && s.rarity() <= cap) out.add(s);
        }
        return out;
    }

    // ------------------------------------------------------------------ estudar e praticar

    /**
     * Um dia de estudo: ganha arcana e, se cabe mais uma no grau, aprende uma magia nova que a vila ensina. Devolve a
     * magia aprendida, se aprendeu.
     */
    public Optional<SpellInfo> study(Persona p, SplittableRandom random) {
        Settlement home = sim.homeOf(p).orElse(null);
        int libs = home == null ? 0 : libraries(home);
        p.grimoire().addArcana(libs > 0 ? STUDY_LIBRARY : STUDY);
        Circle c = circle(p);
        if (p.grimoire().spells().size() >= c.spells()) return Optional.empty();
        int cap = Math.min(c.rarity(), home == null ? 0 : knowledgeCap(home));
        List<String> schools = sim.professionOf(p).map(d -> d.schools().getOrDefault(p.species(), List.of())).orElse(List.of());
        boolean hasAttack = usable(p).stream().anyMatch(s -> s.role() == SpellInfo.Role.ATTACK);
        List<SpellInfo> options = new ArrayList<>();
        for (SpellInfo s : catalog.values()) {
            if (s.rarity() > cap || s.role() == SpellInfo.Role.UTILITY || s.role() == SpellInfo.Role.MOVE || p.grimoire().knows(s.id())) continue;
            if (!hasAttack && s.role() != SpellInfo.Role.ATTACK) continue;
            options.add(s);
        }
        if (options.isEmpty()) return Optional.empty();
        // Escolas preferidas da espécie primeiro; dentro delas, as mais raras que ele já alcança; o resto, sorteado.
        options.sort(Comparator.<SpellInfo>comparingInt(s -> schools.contains(s.school()) ? 0 : 1)
                .thenComparingInt(s -> -s.rarity()).thenComparing(SpellInfo::id));
        boolean preferred = schools.contains(options.get(0).school());
        int best = options.get(0).rarity();
        List<SpellInfo> top = options.stream()
                .filter(s -> schools.contains(s.school()) == preferred && s.rarity() == best).toList();
        SpellInfo pick = top.get(random.nextInt(top.size()));
        p.grimoire().learn(pick.id());
        return Optional.of(pick);
    }

    /** O mago lançou uma magia em luta: aprende com a prática. */
    public void practice(Persona p) { p.grimoire().addArcana(PRACTICE); }

    /** Esquece magias que não existem mais no servidor (um addon saiu). */
    public int prune(Persona p) {
        if (catalog.isEmpty()) return 0; // sem o Iron's ninguém esquece nada: pode voltar
        int n = 0;
        for (String id : List.copyOf(p.grimoire().spells())) if (!catalog.containsKey(id) && p.grimoire().forget(id)) n++;
        return n;
    }

    /** Força de luta extra do mago na guerra em números: 25% por grau acima de Aprendiz. */
    public float combatBonus(Persona p) {
        return isMage(p) ? 1f + 0.25f * circle(p).ordinal() : 1f;
    }

    /** Os magos da vila estudam (uma vez por dia). */
    public int studyDay(Settlement s, SplittableRandom random) {
        int learned = 0;
        for (var id : s.residentList()) {
            Persona p = sim.personas().get(id).orElse(null);
            if (p == null || !p.alive() || !isMage(p) || sim.isAway(p.id())) continue;
            prune(p);
            if (study(p, random).isPresent()) learned++;
        }
        return learned;
    }

    /** Magos que a vila quer: um por biblioteca pronta, mais um a partir de Cidade e mais um na Capital. */
    public int magesWanted(Settlement s) {
        int libs = libraries(s);
        if (libs == 0) return 0;
        int extra = Math.max(0, s.tier().ordinal() - SettlementTier.VILLAGE.ordinal());
        return libs + extra;
    }

    /** Profissão de mago que a espécie pode ter. */
    public Optional<Key> mageJob(Persona p) {
        return sim.definitions().species(p.species()).flatMap(sp -> sp.professions().stream()
                .filter(k -> sim.definitions().profession(k).map(ProfessionDef::magic).orElse(false)).findFirst());
    }
}
