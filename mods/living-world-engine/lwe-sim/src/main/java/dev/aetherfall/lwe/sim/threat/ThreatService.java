package dev.aetherfall.lwe.sim.threat;

import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.economy.Herd;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.space.Location;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.world.WorldSim;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * Feras grandes (dragões, trolls, ciclopes, hidras, Dread...) como ameaça natural das vilas.
 *
 * <p><b>Perto de jogadores</b> o ataque é físico (o lado do jogo cuida: alarme, fuga, guardas, fogo de verdade e
 * reconstrução bloco a bloco). Aqui ficam o registro dos covis e o ataque <b>em números</b>, só para vilas sem
 * ninguém com corpo: uma vez por dia, cada vila perto de um covil conhecido pode ser atacada. Raro (padrão:
 * poucas vezes por mês para uma vila colada num ninho de dragão), com descanso entre ataques.
 *
 * <p>O ataque compara a força da fera com a defesa da vila (guardas, magos, milícia). Pode ser rechaçado (a fera
 * sai ferida e, ferida demais, morre: a vila fica com os troféus) ou vencer: mortos, animais levados, comida
 * perdida e, com dragão, construções queimadas que a vila conserta nos dias seguintes pagando o material.
 */
public final class ThreatService {
    /** Dias de choco do ovo de dragão na vila. */
    public static final int HATCH_DAYS = 7;
    /** O dragão da facção cresce um estágio a cada tantos dias. */
    public static final int DRAGON_GROWTH_DAYS = 6;
    /** Alcance das expedições ao tesouro de dragão. */
    public static final double EXPEDITION_RANGE = 640;
    /** Dias entre duas expedições da mesma vila, e para o tesouro de um ninho voltar a juntar. */
    public static final int EXPEDITION_REST_DAYS = 10, HOARD_REFILL_DAYS = 20;
    /** Lutadores mínimos para a vila ousar ir. */
    public static final int EXPEDITION_MIN_FIGHTERS = 6;
    /** Chance de achar um ovo inteiro depois de vencer o dragão no ninho (muito raro, pedido do dono). */
    public static final double EGG_CHANCE = 0.15;

    /** Raio em que uma fera vista é considerada a mesma de um covil já conhecido. */
    public static final double SAME_LAIR = 96;

    private final WorldSim sim;
    private final ThreatBook book;
    private ThreatConfig config = ThreatConfig.DEFAULT;
    /** Último dia em que cada vila foi sorteada (não precisa ir para o save: o descanso entre ataques já protege). */
    private final Map<UUID, Long> rolled = new HashMap<>();
    private int cursor;
    /** Último "agora" visto (para o estágio do dragão na defesa). */
    private long lastNow;

    public ThreatService(WorldSim sim, ThreatBook book) {
        this.sim = sim;
        this.book = book;
    }

    public ThreatBook book() { return book; }
    public ThreatConfig config() { return config; }
    public void setConfig(ThreatConfig c) { this.config = c; }

    // ------------------------------------------------------------------ covis

    /** Uma estrutura de fera foi achada (chunk gerado ou carregado perto de um jogador). */
    public Optional<ThreatBook.Lair> structureFound(String family, Key structure, Location where, long now) {
        if (BeastKind.of(family).isEmpty()) return Optional.empty();
        for (ThreatBook.Lair l : book.lairs.values())
            if (l.structure.equals(Optional.of(structure)) && l.where.horizontalDistance(where) < 8) return Optional.of(l);
        ThreatBook.Lair l = new ThreatBook.Lair(UUID.randomUUID(), family, Optional.empty(), Optional.of(structure), where,
                family.equals("dragon") ? 1f : 1f, now, now, -1, 0, false);
        book.lairs.put(l.id, l);
        sim.bus().publish(new BeastEvents.LairFound(now, l.id, family));
        return Optional.of(l);
    }

    /**
     * Uma fera foi vista. Junta com o covil mais perto da mesma família; sem nenhum, a área dela vira um "covil"
     * (onde ela caça). {@code power}: tamanho (dragão: estágio ÷ 3).
     */
    public ThreatBook.Lair sighted(String family, Key type, Location where, float power, long now) {
        ThreatBook.Lair best = nearest(family, where, SAME_LAIR, true);
        if (best == null) {
            best = new ThreatBook.Lair(UUID.randomUUID(), family, Optional.of(type), Optional.empty(), where, power, now, now, -1, 0, false);
            book.lairs.put(best.id, best);
            sim.bus().publish(new BeastEvents.LairFound(now, best.id, family));
        }
        best.type = Optional.of(type);
        best.power = Math.max(0.2f, power);
        best.seen = now;
        best.cleared = false; // há fera ali de novo
        return best;
    }

    /** A fera morreu ali (morta por qualquer um). O covil mais perto da mesma família fica vazio. */
    public Optional<ThreatBook.Lair> slain(String family, Location where, Optional<UUID> bySettlement, long now) {
        ThreatBook.Lair l = nearest(family, where, SAME_LAIR * 1.5, false);
        if (l == null || l.cleared) return Optional.ofNullable(l);
        l.cleared = true;
        sim.bus().publish(new BeastEvents.Slain(now, l.id, family, bySettlement.orElse(null)));
        return Optional.of(l);
    }

    private ThreatBook.Lair nearest(String family, Location where, double max, boolean includeCleared) {
        ThreatBook.Lair best = null;
        double bd = max;
        for (ThreatBook.Lair l : book.lairs.values()) {
            if (!l.family.equals(family) || (!includeCleared && l.cleared)) continue;
            double d = l.where.horizontalDistance(where);
            if (d < bd) { bd = d; best = l; }
        }
        return best;
    }

    /** Covis com fera viva que alcançam a vila, do mais perto ao mais longe. */
    public List<ThreatBook.Lair> threatsTo(Settlement s) {
        List<ThreatBook.Lair> out = new ArrayList<>();
        for (ThreatBook.Lair l : book.lairs.values()) {
            if (l.cleared) continue;
            if (l.where.horizontalDistance(s.center()) <= l.kind().range() + s.radius()) out.add(l);
        }
        out.sort(java.util.Comparator.comparingDouble(l -> l.where.horizontalDistance(s.center())));
        return out;
    }

    // ------------------------------------------------------------------ ataque em números

    /** Fatia da agenda: sorteio diário das vilas e um dia de conserto. */
    public boolean slice(long now, Budget budget) {
        if (config.frequency() <= 0 && book.repairs.isEmpty()) return true;
        List<Settlement> all = new ArrayList<>(sim.communities().settlements());
        long day = SimTime.day(now);
        for (int n = 0; n < all.size(); n++) {
            if (!budget.hasTime()) return false;
            Settlement s = all.get((cursor + n) % all.size());
            if (rolled.getOrDefault(s.id(), Long.MIN_VALUE) >= day) continue;
            rolled.put(s.id(), day);
            repairDay(s, now);
            growDragon(s, now);
            if (!s.abandoned() && !watched(s)) expeditionDay(s, now, new SplittableRandom(sim.data().seed() ^ s.id().hashCode() * 131L ^ day * 0x632BE59BD9B4E019L));
            if (!s.abandoned() && !watched(s)) roll(s, now, new SplittableRandom(sim.data().seed() ^ s.id().hashCode() * 31L ^ day * 0x9E3779B97F4A7C15L));
        }
        if (!all.isEmpty()) cursor = (cursor + 1) % all.size();
        return true;
    }

    /** Alguém da vila tem corpo (há jogador perto): a vila vive no mundo de verdade, sem ataque em números. */
    public boolean watched(Settlement s) {
        for (UUID id : s.residentList()) if (sim.isEmbodied(id)) return true;
        return false;
    }

    /** Sorteia o ataque do dia. Devolve o ataque, se houve. */
    public Optional<ThreatBook.Raid> roll(Settlement s, long now, SplittableRandom rng) {
        lastNow = now;
        if (s.residents().isEmpty()) return Optional.empty();
        long rest = SimTime.daysToTicks(config.villageRestDays());
        var last = book.lastRaidOn(s.id());
        if (last.isPresent() && now - last.get().tick() < rest) return Optional.empty();
        for (ThreatBook.Lair l : threatsTo(s)) {
            if (l.lastRaid >= 0 && now - l.lastRaid < SimTime.daysToTicks(config.lairRestDays())) continue;
            BeastKind k = l.kind();
            double d = l.where.horizontalDistance(s.center());
            double near = Math.max(0.15, 1 - d / (k.range() + s.radius()));   // colado no covil: chance cheia
            double chance = k.chancePerDay() * near * config.frequency() * Math.min(1.5, 0.5 + l.power);
            if (rng.nextDouble() < chance) return Optional.of(raid(s, l, now, rng));
        }
        return Optional.empty();
    }

    /** Força de defesa da vila contra feras: lutadores, milícia e magos (que valem mais contra dragão). */
    public float defense(Settlement s, BeastKind k) {
        float d = 0;
        for (Persona p : sim.war().defenders(s)) {
            float f = sim.war().fighter(p).strength();
            if (k == BeastKind.DRAGON && sim.magic().isMage(p)) f *= 1.5f; // magia alcança quem voa
            d += f;
        }
        // Dragão da própria facção defende a vila (cada estágio vale uns 4 guardas).
        int stage = book.dragonOf(s.id()).map(fd -> fd.stage(lastNow)).orElse(0);
        return d + 0.5f * s.tier().ordinal() + 4f * stage; // muro, torre, casas de pedra
    }

    /** O ataque em si (público para o comando de teste do administrador). */
    public ThreatBook.Raid raid(Settlement s, ThreatBook.Lair l, long now, SplittableRandom rng) {
        BeastKind k = l.kind();
        float attack = (float) (k.power() * Math.max(0.2f, l.power) * (0.7 + 0.6 * rng.nextDouble()));
        float def = (float) (defense(s, k) * (0.7 + 0.6 * rng.nextDouble()));
        boolean repelled = def > attack;
        float edge = repelled ? 0.3f : Math.min(3f, attack / Math.max(0.5f, def));
        List<Persona> people = sim.war().defenders(s);
        // Mortos: quem luta fica na frente; quem não luta, nas casas que queimam.
        int maxDead = (int) Math.floor(people.size() * config.maxDeadShare());
        int dead = Math.min(maxDead, (int) Math.round(edge * k.lethality() * Math.sqrt(people.size()) * (0.5 + rng.nextDouble())));
        if (repelled && dead > 1) dead = Math.max(1, dead / 2);
        List<Persona> order = new ArrayList<>(people);
        order.sort(java.util.Comparator.comparingDouble(p -> (sim.war().isFighter(p) ? 0 : 1) + rng.nextDouble() * 1.5));
        int killed = 0;
        for (Persona p : order) {
            if (killed >= dead) break;
            sim.killPersona(p, now);
            killed++;
        }
        // Animais levados e comida perdida (queimada, pisoteada, roubada).
        int animals = 0;
        int take = repelled ? k.livestock() / 2 : k.livestock();
        for (Herd h : new ArrayList<>(s.farm().herds())) {
            while (take > 0 && h.adults() > 0) {
                sim.herdLost(s, h.animal(), now);
                take--;
                animals++;
            }
        }
        int food = 0;
        double share = k.foodShare() * (repelled ? 0.4 : 1.0);
        if (share > 0) {
            for (Key item : new ArrayList<>(s.stockpile().items())) {
                if (!sim.catalog().isFood(item)) continue;
                int lose = (int) Math.floor(s.stockpile().count(item) * share);
                if (lose > 0) food += sim.stockOut(s, item, lose, StockReason.CONSUMED, now);
            }
        }
        // Dragão queima construções prontas; a vila paga o conserto depois.
        int burned = 0;
        if (k.burns()) {
            List<Building> done = new ArrayList<>();
            for (Building b : s.buildings()) if (b.stage() == Building.Stage.DONE && !underRepair(b.id())) done.add(b);
            int n = Math.min(done.size(), repelled ? rng.nextInt(2) : 1 + rng.nextInt(3));
            for (int i = 0; i < n; i++) {
                Building b = done.remove(rng.nextInt(done.size()));
                Map<Key, Integer> cost = repairCost(b, 0.2 + 0.3 * rng.nextDouble());
                if (cost.isEmpty()) continue;
                book.repairs.add(new ThreatBook.Repair(s.id(), b.id(), new HashMap<>(cost), now));
                burned++;
            }
        }
        // Rechaçada, a fera sai ferida; ferida demais, morre ali e a vila fica com os troféus.
        boolean slain = false;
        if (repelled) {
            l.power -= 0.35f * Math.min(2f, def / Math.max(0.5f, attack));
            if (l.power <= 0.05f) {
                slain = true;
                l.power = 0;
                l.cleared = true;
                trophies(s, l, now);
                sim.bus().publish(new BeastEvents.Slain(now, l.id, l.family, s.id()));
            }
        }
        l.lastRaid = now;
        l.raids++;
        ThreatBook.Raid r = new ThreatBook.Raid(now, l.id, s.id(), s.name(), l.family, l.type, repelled, slain, killed, burned,
                animals, food, false);
        book.log(r);
        sim.bus().publish(new BeastEvents.Raided(now, r));
        return r;
    }

    /** Registra um ataque que aconteceu com corpos (o lado do jogo conta mortos e estragos). */
    public ThreatBook.Raid physicalRaid(Settlement s, String family, Optional<Key> type, Location where, boolean repelled,
                                        boolean slain, int dead, int burned, long now) {
        ThreatBook.Lair l = nearest(family, where, SAME_LAIR * 2, true);
        if (l == null) l = sighted(family, type.orElse(Key.of("minecraft", "unknown")), where, 1f, now);
        l.lastRaid = now;
        l.raids++;
        if (slain) {
            l.cleared = true;
            trophies(s, l, now);
        }
        ThreatBook.Raid r = new ThreatBook.Raid(now, l.id, s.id(), s.name(), family, type, repelled, slain, dead, burned, 0, 0, true);
        book.log(r);
        sim.bus().publish(new BeastEvents.Raided(now, r));
        return r;
    }

    private void trophies(Settlement s, ThreatBook.Lair l, long now) {
        Optional<String> variant = l.variant();
        l.kind().trophies().forEach((item, n) -> {
            Key it = item;
            if (variant.isPresent() && it.path().equals("fire_dragon_blood")) it = Key.of(it.namespace(), variant.get() + "_dragon_blood");
            int count = Math.max(1, Math.round(n * Math.max(0.5f, l.power + 0.5f)));
            sim.stockIn(s, it, count, StockReason.LOOT, now);
        });
    }

    // ------------------------------------------------------------------ expedição ao tesouro do dragão

    /**
     * Uma vez por dia: uma vila forte (Vila ou maior, com pelo menos {@link #EXPEDITION_MIN_FIGHTERS} lutadores) perto de
     * um ninho ou caverna de dragão conhecido pode mandar uma expedição ao ouro dele. Perigosa: com o dragão em casa é
     * luta de verdade (em números); sem dragão, só o caminho e os bichos da caverna.
     */
    public Optional<ThreatBook.Expedition> expeditionDay(Settlement s, long now, SplittableRandom rng) {
        lastNow = now;
        if (config.frequency() <= 0 || s.tier().ordinal() < dev.aetherfall.lwe.sim.settlement.SettlementTier.VILLAGE.ordinal())
            return Optional.empty();
        for (int i = book.expeditions.size() - 1; i >= 0; i--) {
            var e = book.expeditions.get(i);
            if (e.settlement().equals(s.id())) {
                if (now - e.tick() < SimTime.daysToTicks(EXPEDITION_REST_DAYS)) return Optional.empty();
                break;
            }
        }
        List<Persona> fighters = new ArrayList<>();
        for (Persona p : sim.war().defenders(s)) if (sim.war().isFighter(p)) fighters.add(p);
        if (fighters.size() < EXPEDITION_MIN_FIGHTERS) return Optional.empty();
        ThreatBook.Lair hoard = null;
        double best = EXPEDITION_RANGE;
        for (ThreatBook.Lair l : book.lairs.values()) {
            if (!l.family.equals("dragon") || l.structure.isEmpty()) continue;   // tesouro só nos ninhos e cavernas
            if (l.looted >= 0 && now - l.looted < SimTime.daysToTicks(HOARD_REFILL_DAYS)) continue;
            double d = l.where.horizontalDistance(s.center());
            if (d < best) { best = d; hoard = l; }
        }
        if (hoard == null || rng.nextDouble() >= 0.06 * config.frequency()) return Optional.empty();
        return Optional.of(expedition(s, hoard, fighters, now, rng));
    }

    /** A expedição em si (público para o comando de teste). */
    public ThreatBook.Expedition expedition(Settlement s, ThreatBook.Lair hoard, List<Persona> fighters, long now, SplittableRandom rng) {
        fighters = new ArrayList<>(fighters);
        fighters.sort(java.util.Comparator.comparingDouble(p -> -sim.war().fighter(p).strength()));
        // Vai metade dos lutadores (no máximo 10): a vila não fica sem guarda.
        List<Persona> party = new ArrayList<>(fighters.subList(0, Math.min(10, Math.max(EXPEDITION_MIN_FIGHTERS / 2, fighters.size() / 2))));
        float strength = 0;
        for (Persona p : party) strength += sim.war().fighter(p).strength();
        boolean fought = !hoard.cleared;
        boolean won;
        int dead = 0;
        if (fought) {
            float dragon = (float) (BeastKind.DRAGON.power() * Math.max(0.3f, hoard.power) * (0.8 + 0.5 * rng.nextDouble()));
            won = strength * (0.7 + 0.6 * rng.nextDouble()) > dragon * 1.2f; // no ninho o dragão luta em casa
            float edge = won ? Math.min(1f, dragon / Math.max(1f, strength)) : 1f;
            dead = Math.min(party.size(), (int) Math.round(party.size() * (won ? 0.15 + 0.35 * edge * rng.nextDouble() : 0.5 + 0.5 * rng.nextDouble())));
        } else {
            won = true;
            dead = rng.nextDouble() < 0.2 ? 1 : 0;                                  // caverna vazia: só os bichos do caminho
        }
        for (int i = 0; i < dead; i++) sim.killPersona(party.get(party.size() - 1 - i), now);
        int gold = 0;
        boolean egg = false;
        if (won) {
            gold = 16 + rng.nextInt(fought ? 49 : 33);
            sim.stockIn(s, Key.of("minecraft", "gold_ingot"), gold, StockReason.LOOT, now);
            if (rng.nextDouble() < 0.5) sim.stockIn(s, Key.of("minecraft", "emerald"), 2 + rng.nextInt(6), StockReason.LOOT, now);
            hoard.looted = now;
            if (fought) {
                hoard.cleared = true;
                hoard.power = 0;
                trophies(s, hoard, now);
                sim.bus().publish(new BeastEvents.Slain(now, hoard.id, hoard.family, s.id()));
                // O ovo: muito raro, e só se a vila ainda não tem dragão.
                if (rng.nextDouble() < EGG_CHANCE && book.dragonOf(s.id()).isEmpty()) {
                    String variant = hoard.variant().orElse("fire");
                    String color = switch (variant) { case "ice" -> "white"; case "lightning" -> "electric"; default -> "red"; };
                    book.dragons.add(new ThreatBook.FactionDragon(s.id(), variant, color, now, now + SimTime.daysToTicks(HATCH_DAYS)));
                    egg = true;
                }
            }
        }
        ThreatBook.Expedition e = new ThreatBook.Expedition(now, s.id(), s.name(), hoard.id, party.size(), fought, won, dead, gold, egg);
        book.logExpedition(e);
        sim.bus().publish(new BeastEvents.ExpeditionReturned(now, e));
        return e;
    }

    /** O ovo choca depois de {@link #HATCH_DAYS} dias; o dragão morre se a vila acaba. */
    void growDragon(Settlement s, long now) {
        lastNow = now;
        var d = book.dragonOf(s.id());
        if (d.isEmpty()) return;
        if (s.abandoned()) { d.get().dead = true; return; }
        if (d.get().hatched(now) && d.get().hatched(now - SimTime.TICKS_PER_DAY) == false)
            sim.bus().publish(new BeastEvents.DragonHatched(now, s.id(), d.get().variant));
    }

    /** Põe um dragão (ovo) na vila: usado pela expedição e pelo comando de teste do administrador. */
    public ThreatBook.FactionDragon giveDragon(Settlement s, String variant, String color, long now, long hatch) {
        ThreatBook.FactionDragon d = new ThreatBook.FactionDragon(s.id(), variant, color, now, hatch);
        book.dragons.add(d);
        return d;
    }

    /** O dragão da facção morreu (no mundo de verdade). */
    public void dragonDied(UUID settlement) {
        book.dragonOf(settlement).ifPresent(d -> d.dead = true);
    }

    // ------------------------------------------------------------------ conserto em números

    /** Quanto de cada material os moradores conseguem repor por dia numa construção. */
    public static final int REPAIR_PER_DAY = 24;

    boolean underRepair(UUID building) {
        for (ThreatBook.Repair r : book.repairs) if (r.building.equals(building)) return true;
        return false;
    }

    /** Parte do material da construção (a parte queimada), em itens. */
    Map<Key, Integer> repairCost(Building b, double share) {
        Map<Key, Integer> base = sim.blueprints().plan(b.plan()).map(p -> p.materials()).orElse(b.needed());
        Map<Key, Integer> out = new HashMap<>();
        base.forEach((item, n) -> {
            int c = (int) Math.ceil(n * share);
            if (c > 0) out.put(item, c);
        });
        return out;
    }

    /**
     * Um dia de conserto: a vila paga do estoque até {@link #REPAIR_PER_DAY} de cada material que falta em cada
     * construção atingida (o resto espera o material chegar e o trabalho do dia seguinte). Quando nada falta, a construção está reconstruída.
     */
    public void repairDay(Settlement s, long now) {
        for (ThreatBook.Repair r : new ArrayList<>(book.repairs)) {
            if (!r.settlement.equals(s.id())) continue;
            boolean exists = s.buildings().stream().anyMatch(b -> b.id().equals(r.building));
            if (!exists) { book.repairs.remove(r); continue; }
            for (Key item : new ArrayList<>(r.left.keySet())) {
                int want = r.left.get(item);
                int pay = Math.min(s.stockpile().count(item), Math.min(want, REPAIR_PER_DAY));
                if (pay <= 0) continue;
                int got = sim.stockOut(s, item, Math.min(pay, want), StockReason.BUILT, now);
                if (got >= want) r.left.remove(item); else r.left.put(item, want - got);
            }
            if (r.left.isEmpty()) {
                book.repairs.remove(r);
                if (r.since >= 0) sim.bus().publish(new BeastEvents.Rebuilt(now, s.id(), r.building)); // fiado não é obra nova
            }
        }
    }

    /**
     * Bloco reposto no mundo sem o material no estoque (a vila não deixa a casa aberta esperando): fica devendo, e o
     * material sai do estoque nos dias seguintes, quando houver ({@link #repairDay}).
     */
    public void owe(UUID settlement, UUID building, Key item, int n) {
        for (ThreatBook.Repair r : book.repairs) {
            if (r.since < 0 && r.building.equals(building)) { r.left.merge(item, n, Integer::sum); return; }
        }
        Map<Key, Integer> left = new HashMap<>();
        left.put(item, n);
        book.repairs.add(new ThreatBook.Repair(settlement, building, left, -1));
    }

    /** Construções desta vila ainda em conserto por ataque de fera. */
    public List<ThreatBook.Repair> repairsOf(Settlement s) {
        List<ThreatBook.Repair> out = new ArrayList<>();
        for (ThreatBook.Repair r : book.repairs) if (r.settlement.equals(s.id())) out.add(r);
        return out;
    }
}
