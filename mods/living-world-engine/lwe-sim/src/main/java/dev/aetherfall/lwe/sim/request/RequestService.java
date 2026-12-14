package dev.aetherfall.lwe.sim.request;

import dev.aetherfall.lwe.sim.chronicle.NewsKind;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.memory.Closeness;
import dev.aetherfall.lwe.sim.memory.Deed;
import dev.aetherfall.lwe.sim.memory.Episode;
import dev.aetherfall.lwe.sim.memory.Subject;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.rumor.Rumor;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.space.Location;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.world.WorldSim;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * Pedidos dos NPCs ao jogador. Nascem de necessidades reais do povoado (falta material na obra,
 * falta comida, monstros rondando), têm recompensa do estoque da vila e deixam memória: quem
 * ajudou é lembrado com gratidão (e a notícia corre como boato e entra na crônica); quem aceitou
 * e sumiu decepciona um pouco quem pediu.
 */
public final class RequestService {
    public static final Key EMERALD = Key.of("minecraft", "emerald");
    /** Pedidos ativos por povoado, no máximo. */
    public static final int MAX_ACTIVE_PER_SETTLEMENT = 2;
    /** Pedidos aceitos por jogador ao mesmo tempo, no máximo. */
    public static final int MAX_ACCEPTED_PER_PLAYER = 3;
    /** Um pedido que ninguém aceitou some depois disso. */
    public static final long OFFER_TICKS = 2 * SimTime.TICKS_PER_DAY;
    /** Prazo para cumprir depois de aceitar. */
    public static final long DEADLINE_TICKS = 3 * SimTime.TICKS_PER_DAY;
    /** Entre um pedido novo e outro no mesmo povoado. */
    public static final long OFFER_GAP = SimTime.TICKS_PER_DAY / 2;
    /** Pedidos resolvidos ficam guardados por este tempo (para o jogador ver) e depois saem. */
    public static final long KEEP_DONE = 5 * SimTime.TICKS_PER_DAY;
    /** Comida abaixo disso (dias de reserva) vira pedido de comida. */
    public static final float FOOD_REQUEST_DAYS = 1.5f;

    private final WorldSim sim;
    private final RequestBook book;
    private final Map<UUID, Long> lastOffer = new HashMap<>();
    private int cursor;

    public RequestService(WorldSim sim, RequestBook book) {
        this.sim = sim;
        this.book = book;
    }

    public RequestBook book() {
        return book;
    }

    // ------------------------------------------------------------------ rodada

    public boolean slice(long now, Budget budget) {
        List<Settlement> all = new ArrayList<>(sim.communities().settlements());
        while (cursor < all.size()) {
            if (!budget.hasTime()) return false;
            review(all.get(cursor++), now);
        }
        cursor = 0;
        tidy(now);
        return true;
    }

    /** Vence prazos e, se faz sentido, cria um pedido novo no povoado. */
    public void review(Settlement s, long now) {
        for (Request r : book.activeIn(s.id())) expireIfLate(r, now);
        if (s.abandoned() || alive(s).size() < 2) return;
        List<Request> active = book.activeIn(s.id());
        if (active.size() >= MAX_ACTIVE_PER_SETTLEMENT) return;
        Long last = lastOffer.get(s.id());
        if (last != null && now - last < OFFER_GAP) return;
        Optional<Request> made = Optional.empty();
        if (active.stream().noneMatch(r -> r.kind() == Request.Kind.FOOD) && sim.reserveDays(s) < FOOD_REQUEST_DAYS) {
            made = offerFood(s, now);
        }
        if (made.isEmpty() && active.stream().noneMatch(r -> r.kind() == Request.Kind.BRING)) made = offerMaterial(s, now);
        made.ifPresent(r -> lastOffer.put(s.id(), now));
    }

    private void expireIfLate(Request r, long now) {
        if (now < r.expires()) return;
        if (r.state() == Request.State.OPEN) {
            r.setState(Request.State.EXPIRED);
        } else if (r.state() == Request.State.ACCEPTED) {
            r.setState(Request.State.FAILED);
            // Quem pediu fica um pouco decepcionado (não é traição: perdoa com o tempo).
            Subject who = Subject.player(r.player().orElseThrow());
            sim.personas().get(r.giver()).filter(Persona::alive).ifPresent(g -> sim.remember(g,
                    Episode.witnessed(Deed.CHEATED_TRADE, who, Closeness.SELF, now, g.location(), 0.3f), now));
        }
    }

    private void tidy(long now) {
        for (Request r : new ArrayList<>(book.all())) {
            if (!r.state().active() && now - r.expires() > KEEP_DONE) book.remove(r.id());
            if (r.state().active() && sim.communities().settlement(r.settlement()).isEmpty()) book.remove(r.id());
        }
    }

    // ------------------------------------------------------------------ criar pedidos

    private Optional<Request> offerFood(Settlement s, long now) {
        int people = alive(s).size();
        int amount = Math.max(8, Math.min(48, people * 3));
        Optional<Persona> giver = giver(s, List.of("cook", "farmer"), now);
        if (giver.isEmpty()) return Optional.empty();
        Map<Key, Integer> reward = reward(s, amount / 6, amount / 2, true);
        return Optional.of(add(new Request(UUID.randomUUID(), book.nextNumber(), s.id(), giver.get().id(), Request.Kind.FOOD,
                Optional.empty(), amount, "comida (qualquer uma)", Optional.of(s.center()),
                "a comida guardada está acabando", now, now + OFFER_TICKS, reward)));
    }

    private Optional<Request> offerMaterial(Settlement s, long now) {
        Map<Key, Integer> demand = sim.demandOf(s);
        Key best = null;
        int bestCount = 0;
        for (Map.Entry<Key, Integer> e : demand.entrySet()) {
            if (e.getKey().namespace().equals(Key.DEFAULT_NAMESPACE)) continue;
            if (e.getValue() > bestCount) {
                best = e.getKey();
                bestCount = e.getValue();
            }
        }
        if (best == null) return Optional.empty();
        int amount = Math.max(4, Math.min(64, bestCount));
        Optional<Persona> giver = giver(s, List.of("builder"), now);
        if (giver.isEmpty()) return Optional.empty();
        String reason = s.activeBuilding().isPresent() ? "para a obra da vila" : "para a reserva da vila";
        Map<Key, Integer> reward = reward(s, amount / 8, amount / 2, false);
        return Optional.of(add(new Request(UUID.randomUUID(), book.nextNumber(), s.id(), giver.get().id(), Request.Kind.BRING,
                Optional.of(best), amount, "", Optional.of(s.center()), reason, now, now + OFFER_TICKS, reward)));
    }

    /**
     * Monstros rondando o povoado (quem vê é a camada do jogo): pede para alguém dar um jeito.
     * Vazio se já há um pedido desses ou o povoado não pode pedir agora.
     */
    public Optional<Request> offerSlay(Settlement s, Key monster, String monsterName, int count, Location where, long now) {
        if (s.abandoned() || alive(s).isEmpty()) return Optional.empty();
        List<Request> active = book.activeIn(s.id());
        if (active.size() >= MAX_ACTIVE_PER_SETTLEMENT + 1) return Optional.empty();
        if (active.stream().anyMatch(r -> r.kind() == Request.Kind.SLAY)) return Optional.empty();
        Optional<Persona> giver = giver(s, List.of("guard", "soldier", "warrior"), now);
        if (giver.isEmpty()) return Optional.empty();
        int amount = Math.max(1, Math.min(8, count));
        Map<Key, Integer> reward = reward(s, Math.max(1, amount / 2), amount * 2, false);
        return Optional.of(add(new Request(UUID.randomUUID(), book.nextNumber(), s.id(), giver.get().id(), Request.Kind.SLAY,
                Optional.of(monster), amount, monsterName, Optional.of(where), "estão rondando " + s.name(), now,
                now + SimTime.TICKS_PER_DAY, reward)));
    }

    private Request add(Request r) {
        book.add(r);
        return r;
    }

    /** Quem pede: alguém do ofício que sente a falta; senão o líder; senão qualquer morador. */
    private Optional<Persona> giver(Settlement s, List<String> professions, long now) {
        List<Persona> people = alive(s);
        for (String prof : professions) {
            for (Persona p : people) if (p.profession().filter(k -> k.path().equals(prof)).isPresent()) return Optional.of(p);
        }
        Optional<Persona> leader = s.leader().flatMap(sim.personas()::get).filter(Persona::alive);
        if (leader.isPresent()) return leader;
        if (people.isEmpty()) return Optional.empty();
        return Optional.of(people.get(new SplittableRandom(s.id().getMostSignificantBits() ^ now).nextInt(people.size())));
    }

    /**
     * Recompensa oferecida: esmeraldas, se a vila tem; senão, o que sobra no estoque (o item mais
     * abundante que não está faltando).
     */
    private Map<Key, Integer> reward(Settlement s, int emeralds, int surplusAmount, boolean notFood) {
        Map<Key, Integer> out = new LinkedHashMap<>();
        int have = s.stockpile().count(EMERALD);
        if (have > 0 && emeralds > 0) {
            out.put(EMERALD, Math.min(have, Math.max(1, emeralds)));
            return out;
        }
        Map<Key, Integer> demand = sim.demandOf(s);
        Key best = null;
        int bestCount = 0;
        for (Key k : s.stockpile().items()) {
            if (demand.containsKey(k) || k.namespace().equals(Key.DEFAULT_NAMESPACE)) continue;
            if (notFood && sim.catalog().isFood(k)) continue;
            int c = s.stockpile().count(k);
            if (c > bestCount) {
                best = k;
                bestCount = c;
            }
        }
        if (best != null && bestCount > 16) out.put(best, Math.max(4, Math.min(32, Math.min(bestCount - 16, surplusAmount))));
        return out;
    }

    // ------------------------------------------------------------------ o jogador

    /** Motivo de recusa, ou vazio se aceitou. */
    public Optional<String> accept(Request r, UUID player, long now) {
        if (r.state() != Request.State.OPEN) return Optional.of("Esse pedido já não está aberto.");
        if (book.acceptedBy(player).size() >= MAX_ACCEPTED_PER_PLAYER) {
            return Optional.of("Você já tem " + MAX_ACCEPTED_PER_PLAYER + " pedidos aceitos. Termine ou desista de um antes.");
        }
        long deadline = r.kind() == Request.Kind.SLAY ? now + SimTime.TICKS_PER_DAY : now + DEADLINE_TICKS;
        r.accept(player, deadline);
        return Optional.empty();
    }

    /** O jogador desiste: o pedido volta a ficar aberto e quem pediu fica um pouco decepcionado. */
    public boolean giveUp(Request r, UUID player, long now) {
        if (r.state() != Request.State.ACCEPTED || r.player().filter(player::equals).isEmpty()) return false;
        r.release();
        sim.personas().get(r.giver()).filter(Persona::alive).ifPresent(g -> sim.remember(g,
                Episode.witnessed(Deed.CHEATED_TRADE, Subject.player(player), Closeness.SELF, now, g.location(), 0.1f), now));
        return true;
    }

    /**
     * O jogador entregou {@code count} itens (já tirados do inventário dele). Entram no estoque da
     * vila como doação. Devolve quantos foram aceitos (o resto deve voltar ao jogador).
     */
    public int deliver(Request r, Key item, int count, long now) {
        if (r.state() != Request.State.ACCEPTED) return 0;
        if (r.kind() == Request.Kind.BRING && r.item().filter(item::equals).isEmpty()) return 0;
        if (r.kind() == Request.Kind.FOOD && !sim.catalog().isFood(item)) return 0;
        if (r.kind() != Request.Kind.BRING && r.kind() != Request.Kind.FOOD) return 0;
        Settlement s = sim.communities().settlement(r.settlement()).orElse(null);
        if (s == null) return 0;
        int want = Math.min(count, r.remaining());
        int stored = sim.stockIn(s, item, want, StockReason.DONATED, now);
        return r.addProgress(stored);
    }

    /** Um monstro do tipo pedido morreu pelas mãos do jogador perto do povoado. */
    public boolean killed(Request r, long now) {
        if (r.state() != Request.State.ACCEPTED || r.kind() != Request.Kind.SLAY) return false;
        return r.addProgress(1) > 0;
    }

    /** Já dá para receber a recompensa? */
    public boolean ready(Request r) {
        return r.state() == Request.State.ACCEPTED && r.remaining() == 0;
    }

    /**
     * Encerra o pedido cumprido: paga a recompensa (o que a vila ainda tiver), cria a lembrança de
     * gratidão em quem pediu e em quem viu, espalha como boato e registra na crônica.
     *
     * @return os itens que o jogador recebe
     */
    public Map<Key, Integer> complete(Request r, String playerName, long now) {
        if (!ready(r)) return Map.of();
        r.setState(Request.State.DONE);
        Settlement s = sim.communities().settlement(r.settlement()).orElse(null);
        Map<Key, Integer> paid = new LinkedHashMap<>();
        if (s == null) return paid;
        for (Map.Entry<Key, Integer> e : r.reward().entrySet()) {
            int got = sim.stockOut(s, e.getKey(), Math.min(e.getValue(), s.stockpile().count(e.getKey())), StockReason.TRADED, now);
            if (got > 0) paid.put(e.getKey(), got);
        }
        UUID player = r.player().orElseThrow();
        Subject who = Subject.player(player);
        float intensity = r.kind() == Request.Kind.SLAY ? 1.0f : Math.min(1.5f, 0.6f + r.amount() / 64f);
        Deed deed = r.kind() == Request.Kind.SLAY ? Deed.PROTECTED_CARAVAN : Deed.HELPED_COMMUNITY;
        Rumor fact = new Rumor(UUID.randomUUID(), deed, who, Subject.settlement(s.id()), s.faction(), Optional.of(s.id()),
                now, Optional.of(s.center()), intensity);
        List<Persona> witnesses = new ArrayList<>();
        sim.personas().get(r.giver()).filter(Persona::alive).ifPresent(witnesses::add);
        s.leader().flatMap(sim.personas()::get).filter(Persona::alive).filter(p -> !witnesses.contains(p)).ifPresent(witnesses::add);
        List<Persona> people = alive(s);
        SplittableRandom random = new SplittableRandom(r.id().getLeastSignificantBits() ^ now);
        for (int i = 0; i < 4 && !people.isEmpty(); i++) {
            Persona p = people.get(random.nextInt(people.size()));
            if (!witnesses.contains(p)) witnesses.add(p);
        }
        sim.witness(fact, witnesses, now);
        // Quem pediu sente a ajuda como pessoal (foi a ele que o jogador atendeu).
        sim.personas().get(r.giver()).filter(Persona::alive).ifPresent(g -> sim.remember(g,
                Episode.witnessed(deed, who, Closeness.SELF, now, g.location(), intensity), now));
        String did = switch (r.kind()) {
            case FOOD -> "trouxe comida quando ela estava acabando";
            case SLAY -> "acabou com os monstros (" + r.what() + ") que rondavam o povoado";
            default -> "trouxe material " + r.reason();
        };
        sim.chronicle().record(NewsKind.PLAYER, s.id(), playerName + " ajudou " + s.name() + ": " + did + ".", now);
        return paid;
    }

    private List<Persona> alive(Settlement s) {
        List<Persona> out = new ArrayList<>();
        for (UUID id : s.residentList()) sim.personas().get(id).filter(Persona::alive).ifPresent(out::add);
        return out;
    }
}
