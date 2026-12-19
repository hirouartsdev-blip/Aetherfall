package dev.aetherfall.lwe.sim.settlement;

import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.economy.Farm;
import dev.aetherfall.lwe.sim.economy.Ledger;
import dev.aetherfall.lwe.sim.economy.Survey;
import dev.aetherfall.lwe.sim.life.Inventory;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persist.Codecs;
import dev.aetherfall.lwe.sim.space.Location;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Assentamento (versão mínima da Fase 2: identidade, centro, facção e moradores).
 * Prédios e evolução entram na Fase 4.
 */
public final class Settlement {
    /** Espaço do estoque de um assentamento sem depósitos construídos (uma pilha de caixotes). */
    public static final int DEFAULT_STOCKPILE_SLOTS = 27;

    public static final Codec<Settlement> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codecs.UUID_CODEC.fieldOf("id").forGetter(Settlement::id),
            Codec.STRING.fieldOf("name").forGetter(Settlement::name),
            Key.CODEC.optionalFieldOf("faction").forGetter(Settlement::faction),
            Location.CODEC.fieldOf("center").forGetter(Settlement::center),
            Codec.intRange(8, 2048).optionalFieldOf("radius", 64).forGetter(Settlement::radius),
            Codecs.UUID_CODEC.listOf().optionalFieldOf("residents", List.of()).forGetter(s -> List.copyOf(s.residents)),
            Codecs.UUID_CODEC.optionalFieldOf("leader").forGetter(Settlement::leader),
            Inventory.CODEC.optionalFieldOf("stockpile").forGetter(s -> Optional.of(s.stockpile)),
            Ledger.CODEC.optionalFieldOf("ledger").forGetter(s -> Optional.of(s.ledger)),
            Farm.CODEC.optionalFieldOf("farm").forGetter(s -> Optional.of(s.farm)),
            Survey.CODEC.optionalFieldOf("survey", Survey.NONE).forGetter(Settlement::survey),
            Building.CODEC.listOf().optionalFieldOf("buildings", List.of()).forGetter(s -> List.copyOf(s.buildings)),
            SettlementTier.CODEC.optionalFieldOf("tier", SettlementTier.CAMP).forGetter(Settlement::tier),
            Codec.LONG.listOf().optionalFieldOf("roads", List.of()).forGetter(s -> List.copyOf(s.roads)),
            Codecs.UUID_CODEC.listOf().optionalFieldOf("roaded", List.of()).forGetter(s -> List.copyOf(s.roaded)),
            Codec.LONG.optionalFieldOf("empty_since", -1L).forGetter(Settlement::emptySince)
    ).apply(i, (id, name, faction, center, radius, residents, leader, stock, ledger, farm, survey, buildings, tier,
                roads, roaded, emptySince) -> {
        Inventory inv = stock.orElseGet(() -> new Inventory(DEFAULT_STOCKPILE_SLOTS));
        // Saves sem livro-caixa: o estoque que já existia vira saldo de abertura.
        Settlement st = new Settlement(id, name, faction, center, radius, residents, leader, inv,
                ledger.orElseGet(() -> Ledger.openingFrom(inv)));
        farm.ifPresent(f -> st.farm = f);
        st.survey = survey;
        st.buildings.addAll(buildings);
        st.tier = tier;
        st.roads.addAll(roads);
        st.roaded.addAll(roaded);
        st.emptySince = emptySince;
        return st;
    }));

    private final UUID id;
    private final String name;
    private Optional<Key> faction;
    private final Location center;
    private int radius;
    private SettlementTier tier = SettlementTier.CAMP;
    private final Set<UUID> residents;
    private Optional<UUID> leader;
    private final Inventory stockpile;
    private final Ledger ledger;
    private Farm farm = Farm.camp();
    private Survey survey = Survey.NONE;
    private final List<Building> buildings = new ArrayList<>();
    /** Blocos de estrada já feitos (posição empacotada do mundo; quem empacota é a camada do jogo). */
    private final Set<Long> roads = new LinkedHashSet<>();
    /** Construções cuja porta já está ligada à estrada. */
    private final Set<UUID> roaded = new LinkedHashSet<>();
    /** Desde quando (tick) não mora ninguém aqui; -1 enquanto tem gente. */
    private long emptySince = -1;

    public Settlement(UUID id, String name, Optional<Key> faction, Location center, int radius,
                      List<UUID> residents, Optional<UUID> leader) {
        this(id, name, faction, center, radius, residents, leader, new Inventory(DEFAULT_STOCKPILE_SLOTS));
    }

    public Settlement(UUID id, String name, Optional<Key> faction, Location center, int radius,
                      List<UUID> residents, Optional<UUID> leader, Inventory stockpile) {
        this(id, name, faction, center, radius, residents, leader, stockpile, Ledger.openingFrom(stockpile));
    }

    public Settlement(UUID id, String name, Optional<Key> faction, Location center, int radius,
                      List<UUID> residents, Optional<UUID> leader, Inventory stockpile, Ledger ledger) {
        this.id = id;
        this.name = name;
        this.faction = faction;
        this.center = center;
        // O save só aceita 8..2048: fora disso o servidor cairia ao salvar.
        this.radius = Math.max(8, Math.min(2048, radius));
        this.residents = new LinkedHashSet<>(residents);
        this.leader = leader;
        this.stockpile = stockpile;
        this.ledger = ledger;
    }

    public UUID id() { return id; }
    public String name() { return name; }
    public Optional<Key> faction() { return faction; }
    public Location center() { return center; }
    public int radius() { return radius; }
    public Set<UUID> residents() { return Collections.unmodifiableSet(residents); }
    public Optional<UUID> leader() { return leader; }
    /** Estoque da sociedade: o que é de todos no assentamento. */
    /**
     * O estoque. Para mudar, use {@code WorldSim.stockIn/stockOut}, que lançam no livro-caixa;
     * mexer direto aqui deixa o livro fora de conciliação.
     */
    public Inventory stockpile() { return stockpile; }

    public Ledger ledger() { return ledger; }

    /** Lavouras, cercados e onde se cozinha. */
    public Farm farm() { return farm; }

    /** Construções do assentamento (planejadas, em obra e prontas), na ordem em que foram planejadas. */
    public List<Building> buildings() { return buildings; }

    /** A obra em andamento (ou a próxima planejada), se houver. */
    /** A obra em que a vila trabalha: a primeira inacabada que não foi deixada de lado; senão, uma deixada de lado. */
    public Optional<Building> activeBuilding() {
        Optional<Building> open = buildings.stream().filter(b -> b.stage() != Building.Stage.DONE && !b.parked()).findFirst();
        return open.isPresent() ? open : buildings.stream().filter(b -> b.stage() != Building.Stage.DONE).findFirst();
    }

    /** Último levantamento de recursos e animais da região. */
    public Survey survey() { return survey; }
    public void setSurvey(Survey survey) { this.survey = survey; }

    /** Nível do assentamento (acampamento, aldeia, vila, cidade, capital). */
    public SettlementTier tier() { return tier; }

    /** Muda o nível; o raio só cresce (uma vila que cai de nível não encolhe as construções que tem). */
    public void setTier(SettlementTier tier) {
        this.tier = tier;
        this.radius = Math.max(radius, tier.radius());
    }

    public void setFaction(Optional<Key> faction) { this.faction = faction; }
    public void setLeader(Optional<UUID> leader) { this.leader = leader; }

    boolean addResident(UUID persona) { return residents.add(persona); }
    boolean removeResident(UUID persona) {
        if (leader.filter(persona::equals).isPresent()) leader = Optional.empty();
        return residents.remove(persona);
    }

    /** Estrada da vila: posições (empacotadas) dos blocos de caminho já feitos. */
    public Set<Long> roads() { return roads; }
    /** Construções que já têm caminho da porta até a estrada (ou que não precisam). */
    public Set<UUID> roaded() { return roaded; }

    public long emptySince() { return emptySince; }
    public void setEmptySince(long tick) { this.emptySince = tick; }
    /** Ruína: ninguém mora aqui. As construções e o que sobrou do estoque ficam para quem vier ocupar. */
    public boolean abandoned() { return emptySince >= 0; }

    public List<UUID> residentList() {
        return new ArrayList<>(residents);
    }
}
