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

    /** Justiça das vilas e perfil dos jogadores (mundo vivo), guardados juntos. */
    record Law(dev.aetherfall.lwe.sim.justice.JusticeBook justice, dev.aetherfall.lwe.sim.talk.PlayerBook players,
               dev.aetherfall.lwe.sim.talk.TalkMemory talk) {}

    private static final Codec<Law> LAW = RecordCodecBuilder.create(i -> i.group(
            dev.aetherfall.lwe.sim.justice.JusticeBook.CODEC.optionalFieldOf("justice").forGetter(l -> java.util.Optional.of(l.justice())),
            dev.aetherfall.lwe.sim.talk.PlayerBook.CODEC.optionalFieldOf("players").forGetter(l -> java.util.Optional.of(l.players())),
            // Casos de conversa que os NPCs lembram (convite falso...). Opcional: saves antigos começam vazios.
            dev.aetherfall.lwe.sim.talk.TalkMemory.CODEC.optionalFieldOf("talk").forGetter(l -> java.util.Optional.of(l.talk()))
    ).apply(i, (j, p, t) -> new Law(j.orElseGet(dev.aetherfall.lwe.sim.justice.JusticeBook::new),
            p.orElseGet(dev.aetherfall.lwe.sim.talk.PlayerBook::new), t.orElseGet(dev.aetherfall.lwe.sim.talk.TalkMemory::new))));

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
            dev.aetherfall.lwe.sim.diplomacy.RelationsBook.CODEC.optionalFieldOf("relations").forGetter(w -> java.util.Optional.of(w.relations)),
            // Multas e perfil dos jogadores juntos num campo só (o formato aceita no máximo 16 campos aqui).
            LAW.optionalFieldOf("law").forGetter(w -> java.util.Optional.of(new Law(w.justice, w.players, w.talk))),
            // Vida da vila (túmulos, casais, filhos, mudanças, festas). Com este são 16 campos: o máximo do formato.
            // Campo novo daqui para a frente: junte num campo só, como o "law" acima.
            dev.aetherfall.lwe.sim.life.LifeBook.CODEC.optionalFieldOf("life").forGetter(w -> java.util.Optional.of(w.life))
    ).apply(i, (seed, personas, comm, rumors, decrees, dipl, war, exp, trade, chron, req, explo, caravans, relations, law, life) -> {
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
        law.ifPresent(x -> {
            w.justice = x.justice();
            w.players = x.players();
            w.talk = x.talk();
        });
        life.ifPresent(l -> w.life = l);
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
    /** Túmulos, casais, filhos, mudanças e festas (vida da vila, itens 2.2 e 2.4). */
    dev.aetherfall.lwe.sim.life.LifeBook life = new dev.aetherfall.lwe.sim.life.LifeBook();
    /** Crônica do mundo (campo novo e opcional no save: saves antigos começam com a crônica vazia). */
    dev.aetherfall.lwe.sim.chronicle.Chronicle chronicle = new dev.aetherfall.lwe.sim.chronicle.Chronicle();
    /** Pedidos dos NPCs aos jogadores (campo novo e opcional no save). */
    dev.aetherfall.lwe.sim.request.RequestBook requests = new dev.aetherfall.lwe.sim.request.RequestBook();
    /** Expedições de exploração e lugares conhecidos (campo novo e opcional no save). */
    dev.aetherfall.lwe.sim.explore.ExplorationBook exploration = new dev.aetherfall.lwe.sim.explore.ExplorationBook();
    /** Multas e visitas de cobrança (campo novo e opcional no save). */
    dev.aetherfall.lwe.sim.justice.JusticeBook justice = new dev.aetherfall.lwe.sim.justice.JusticeBook();
    /** Como cada jogador quer ser tratado e como é a casa dele (campo novo e opcional no save). */
    dev.aetherfall.lwe.sim.talk.PlayerBook players = new dev.aetherfall.lwe.sim.talk.PlayerBook();

    public dev.aetherfall.lwe.sim.talk.PlayerBook players() { return players; }
    /** Casos de conversa que os NPCs lembram, com o item de verdade (campo novo e opcional no save). */
    dev.aetherfall.lwe.sim.talk.TalkMemory talk = new dev.aetherfall.lwe.sim.talk.TalkMemory();

    public dev.aetherfall.lwe.sim.talk.TalkMemory talkMemory() { return talk; }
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
