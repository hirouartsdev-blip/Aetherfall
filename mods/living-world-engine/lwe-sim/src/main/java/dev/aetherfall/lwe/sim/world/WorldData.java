package dev.aetherfall.lwe.sim.world;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.civ.DiplomacyTable;
import dev.aetherfall.lwe.sim.persist.VersionedCodec;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.persona.PersonaRegistry;
import dev.aetherfall.lwe.sim.reputation.Decree;
import dev.aetherfall.lwe.sim.rumor.RumorBook;
import dev.aetherfall.lwe.sim.settlement.Communities;

import java.util.ArrayList;
import java.util.List;

/**
 * Tudo o que a simulação grava no save. As definições (espécies, facções…) NÃO entram aqui:
 * vêm dos datapacks a cada carregamento.
 */
public final class WorldData {
    /** Versão atual do esquema. Ao mudar o formato, aumente e registre a migração em {@link #CODEC}. */
    public static final int SCHEMA = 1;

    private static final Codec<WorldData> RAW = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.fieldOf("seed").forGetter(w -> w.seed),
            Persona.CODEC.listOf().optionalFieldOf("personas", List.of()).forGetter(w -> List.copyOf(w.personas.all())),
            Communities.CODEC.optionalFieldOf("communities").forGetter(w -> java.util.Optional.of(w.communities)),
            RumorBook.CODEC.optionalFieldOf("rumors").forGetter(w -> java.util.Optional.of(w.rumors)),
            Decree.CODEC.listOf().optionalFieldOf("decrees", List.of()).forGetter(w -> List.copyOf(w.decrees)),
            DiplomacyTable.CODEC.optionalFieldOf("diplomacy").forGetter(w -> java.util.Optional.of(w.diplomacy)),
            dev.aetherfall.lwe.sim.war.WarBook.CODEC.optionalFieldOf("war").forGetter(w -> java.util.Optional.of(w.war)),
            dev.aetherfall.lwe.sim.work.ExpeditionBook.CODEC.optionalFieldOf("expeditions").forGetter(w -> java.util.Optional.of(w.expeditions)),
            dev.aetherfall.lwe.sim.economy.TradeBook.CODEC.optionalFieldOf("trade").forGetter(w -> java.util.Optional.of(w.trade)),
            dev.aetherfall.lwe.sim.chronicle.Chronicle.CODEC.optionalFieldOf("chronicle").forGetter(w -> java.util.Optional.of(w.chronicle)),
            dev.aetherfall.lwe.sim.request.RequestBook.CODEC.optionalFieldOf("requests").forGetter(w -> java.util.Optional.of(w.requests)),
            dev.aetherfall.lwe.sim.explore.ExplorationBook.CODEC.optionalFieldOf("exploration").forGetter(w -> java.util.Optional.of(w.exploration)),
            dev.aetherfall.lwe.sim.caravan.CaravanBook.CODEC.optionalFieldOf("caravans").forGetter(w -> java.util.Optional.of(w.caravans)),
            dev.aetherfall.lwe.sim.diplomacy.RelationsBook.CODEC.optionalFieldOf("relations").forGetter(w -> java.util.Optional.of(w.relations))
    ).apply(i, (seed, personas, comm, rumors, decrees, dipl, war, exp, trade, chron, req, explo, caravans, relations) -> {
        WorldData w = new WorldData(seed, comm.orElseGet(Communities::new), rumors.orElseGet(RumorBook::new),
                new ArrayList<>(decrees), dipl.orElseGet(DiplomacyTable::new),
                war.orElseGet(dev.aetherfall.lwe.sim.war.WarBook::new),
                exp.orElseGet(dev.aetherfall.lwe.sim.work.ExpeditionBook::new));
        trade.ifPresent(t -> w.trade = t);
        chron.ifPresent(c -> w.chronicle = c);
        req.ifPresent(r -> w.requests = r);
        explo.ifPresent(x -> w.exploration = x);
        caravans.ifPresent(c -> w.caravans = c);
        relations.ifPresent(r -> w.relations = r);
        for (Persona p : personas) w.personas.restore(p);
        return w;
    }));

    public static final VersionedCodec<WorldData> CODEC = VersionedCodec.of(RAW, SCHEMA);

    final long seed;
    final PersonaRegistry personas = new PersonaRegistry(SimConfig.DEFAULT.maxPersonas());
    final Communities communities;
    final RumorBook rumors;
    final List<Decree> decrees;
    final DiplomacyTable diplomacy;
    final dev.aetherfall.lwe.sim.war.WarBook war;
    final dev.aetherfall.lwe.sim.work.ExpeditionBook expeditions;
    dev.aetherfall.lwe.sim.economy.TradeBook trade = new dev.aetherfall.lwe.sim.economy.TradeBook();
    /** Crônica do mundo (campo novo e opcional no save: saves antigos começam com a crônica vazia). */
    dev.aetherfall.lwe.sim.chronicle.Chronicle chronicle = new dev.aetherfall.lwe.sim.chronicle.Chronicle();
    /** Pedidos dos NPCs aos jogadores (campo novo e opcional no save). */
    dev.aetherfall.lwe.sim.request.RequestBook requests = new dev.aetherfall.lwe.sim.request.RequestBook();
    /** Expedições de exploração e lugares conhecidos (campo novo e opcional no save). */
    dev.aetherfall.lwe.sim.explore.ExplorationBook exploration = new dev.aetherfall.lwe.sim.explore.ExplorationBook();
    dev.aetherfall.lwe.sim.caravan.CaravanBook caravans = new dev.aetherfall.lwe.sim.caravan.CaravanBook();
    dev.aetherfall.lwe.sim.diplomacy.RelationsBook relations = new dev.aetherfall.lwe.sim.diplomacy.RelationsBook();

    private WorldData(long seed, Communities communities, RumorBook rumors, List<Decree> decrees, DiplomacyTable diplomacy,
                      dev.aetherfall.lwe.sim.war.WarBook war, dev.aetherfall.lwe.sim.work.ExpeditionBook expeditions) {
        this.war = war;
        this.expeditions = expeditions;
        this.seed = seed;
        this.communities = communities;
        this.rumors = rumors;
        this.decrees = decrees;
        this.diplomacy = diplomacy;
    }

    public static WorldData fresh(long seed) {
        return new WorldData(seed, new Communities(), new RumorBook(), new ArrayList<>(), new DiplomacyTable(),
                new dev.aetherfall.lwe.sim.war.WarBook(), new dev.aetherfall.lwe.sim.work.ExpeditionBook());
    }

    public long seed() {
        return seed;
    }
}
