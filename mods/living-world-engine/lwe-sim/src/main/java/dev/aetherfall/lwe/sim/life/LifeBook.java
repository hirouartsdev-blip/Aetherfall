package dev.aetherfall.lwe.sim.life;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persist.Codecs;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Vida das famílias da vila (item 2.2 e 2.4), guardada no save: túmulos, casais, quem é filho de quem, luto, quem está
 * de mudança (fome ou refúgio) e festas marcadas. Tudo opcional no save: mundo velho carrega com o caderno vazio.
 */
public final class LifeBook {
    /** Altura ainda não escolhida para o túmulo (ninguém olhou o terreno do cemitério). */
    public static final int UNSITED = Integer.MIN_VALUE;

    /** Um túmulo no cemitério da vila. A posição é escolhida pelo lado do jogo quando o lugar está carregado. */
    public record Grave(UUID persona, String name, Key species, Optional<Key> profession, UUID settlement, long died,
                        int index, int x, int y, int z) {
        public static final Codec<Grave> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codecs.UUID_CODEC.fieldOf("persona").forGetter(Grave::persona),
                Codec.STRING.fieldOf("name").forGetter(Grave::name),
                Key.CODEC.fieldOf("species").forGetter(Grave::species),
                Key.CODEC.optionalFieldOf("profession").forGetter(Grave::profession),
                Codecs.UUID_CODEC.fieldOf("settlement").forGetter(Grave::settlement),
                Codec.LONG.fieldOf("died").forGetter(Grave::died),
                Codec.INT.optionalFieldOf("index", 0).forGetter(Grave::index),
                Codec.INT.optionalFieldOf("x", 0).forGetter(Grave::x),
                Codec.INT.optionalFieldOf("y", UNSITED).forGetter(Grave::y),
                Codec.INT.optionalFieldOf("z", 0).forGetter(Grave::z)
        ).apply(i, Grave::new));

        public boolean placed() { return y != UNSITED; }
        public Grave at(int x, int y, int z) { return new Grave(persona, name, species, profession, settlement, died, index, x, y, z); }
    }

    /** Dois moradores que passaram a viver juntos. */
    public record Couple(UUID a, UUID b, long since) {
        public static final Codec<Couple> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codecs.UUID_CODEC.fieldOf("a").forGetter(Couple::a),
                Codecs.UUID_CODEC.fieldOf("b").forGetter(Couple::b),
                Codec.LONG.fieldOf("since").forGetter(Couple::since)
        ).apply(i, Couple::new));

        public boolean has(UUID p) { return a.equals(p) || b.equals(p); }
        public UUID other(UUID p) { return a.equals(p) ? b : a; }
    }

    /** Pais de uma criança nascida na vila. */
    public record Parents(UUID child, UUID a, UUID b) {
        public static final Codec<Parents> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codecs.UUID_CODEC.fieldOf("child").forGetter(Parents::child),
                Codecs.UUID_CODEC.fieldOf("a").forGetter(Parents::a),
                Codecs.UUID_CODEC.fieldOf("b").forGetter(Parents::b)
        ).apply(i, Parents::new));
    }

    /** Alguém de mudança: sai de uma vila e chega na outra depois de andar o caminho. */
    public record Migration(UUID persona, UUID from, UUID to, long departed, long arrives, String why) {
        public static final Codec<Migration> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codecs.UUID_CODEC.fieldOf("persona").forGetter(Migration::persona),
                Codecs.UUID_CODEC.fieldOf("from").forGetter(Migration::from),
                Codecs.UUID_CODEC.fieldOf("to").forGetter(Migration::to),
                Codec.LONG.fieldOf("departed").forGetter(Migration::departed),
                Codec.LONG.fieldOf("arrives").forGetter(Migration::arrives),
                Codec.STRING.optionalFieldOf("why", "").forGetter(Migration::why)
        ).apply(i, Migration::new));
    }

    /** Festa marcada numa vila (casamento, colheita farta, vila subiu de nível...). */
    public record Festival(UUID settlement, long day, String why) {
        public static final Codec<Festival> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codecs.UUID_CODEC.fieldOf("settlement").forGetter(Festival::settlement),
                Codec.LONG.fieldOf("day").forGetter(Festival::day),
                Codec.STRING.optionalFieldOf("why", "").forGetter(Festival::why)
        ).apply(i, Festival::new));
    }

    /** Caravana de comércio que veio para a feira de uma vila num dia (fica na praça até o fim da tarde). */
    public record Fair(UUID caravan, UUID settlement, long day) {
        public static final Codec<Fair> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codecs.UUID_CODEC.fieldOf("caravan").forGetter(Fair::caravan),
                Codecs.UUID_CODEC.fieldOf("settlement").forGetter(Fair::settlement),
                Codec.LONG.fieldOf("day").forGetter(Fair::day)
        ).apply(i, Fair::new));
    }

    /**
     * Vila do Minecraft que já existia no mundo e entrou no sistema (adoção): a estrutura (pelo chunk onde ela começa),
     * as camas e casas que ela já tinha. As casas não viram obra: continuam como o jogo as gerou.
     */
    public record Adopted(UUID settlement, long structure, int beds, int houses, long tick) {
        public static final Codec<Adopted> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codecs.UUID_CODEC.fieldOf("settlement").forGetter(Adopted::settlement),
                Codec.LONG.fieldOf("structure").forGetter(Adopted::structure),
                Codec.INT.optionalFieldOf("beds", 0).forGetter(Adopted::beds),
                Codec.INT.optionalFieldOf("houses", 0).forGetter(Adopted::houses),
                Codec.LONG.optionalFieldOf("tick", 0L).forGetter(Adopted::tick)
        ).apply(i, Adopted::new));
    }

    /** Morador nativo: a Persona cujo corpo é um villager do próprio jogo (não ganha corpo do mod: nada duplicado). */
    public record Native(UUID persona, UUID entity) {
        public static final Codec<Native> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codecs.UUID_CODEC.fieldOf("persona").forGetter(Native::persona),
                Codecs.UUID_CODEC.fieldOf("entity").forGetter(Native::entity)
        ).apply(i, Native::new));
    }

    private record Mourning(UUID persona, long until) {
        static final Codec<Mourning> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codecs.UUID_CODEC.fieldOf("persona").forGetter(Mourning::persona),
                Codec.LONG.fieldOf("until").forGetter(Mourning::until)
        ).apply(i, Mourning::new));
    }

    public static final Codec<LifeBook> CODEC = RecordCodecBuilder.create(i -> i.group(
            Grave.CODEC.listOf().optionalFieldOf("graves", List.of()).forGetter(b -> b.graves),
            Couple.CODEC.listOf().optionalFieldOf("couples", List.of()).forGetter(b -> b.couples),
            Parents.CODEC.listOf().optionalFieldOf("parents", List.of()).forGetter(b -> List.copyOf(b.parents.values())),
            Migration.CODEC.listOf().optionalFieldOf("migrations", List.of()).forGetter(b -> List.copyOf(b.migrations.values())),
            Festival.CODEC.listOf().optionalFieldOf("festivals", List.of()).forGetter(b -> b.festivals),
            Mourning.CODEC.listOf().optionalFieldOf("mourning", List.of()).forGetter(b -> b.mourning.entrySet().stream()
                    .map(e -> new Mourning(e.getKey(), e.getValue())).toList()),
            Fair.CODEC.listOf().optionalFieldOf("fairs", List.of()).forGetter(b -> b.fairs),
            Adopted.CODEC.listOf().optionalFieldOf("adopted", List.of()).forGetter(b -> List.copyOf(b.adopted.values())),
            Native.CODEC.listOf().optionalFieldOf("natives", List.of()).forGetter(b -> List.copyOf(b.natives.values()))
    ).apply(i, (graves, couples, parents, migrations, festivals, mourning, fairs, adopted, natives) -> {
        LifeBook b = new LifeBook();
        b.graves.addAll(graves);
        b.couples.addAll(couples);
        parents.forEach(p -> b.parents.put(p.child(), p));
        migrations.forEach(m -> b.migrations.put(m.persona(), m));
        b.festivals.addAll(festivals);
        mourning.forEach(m -> b.mourning.put(m.persona(), m.until()));
        b.fairs.addAll(fairs);
        adopted.forEach(a -> b.adopted.put(a.settlement(), a));
        natives.forEach(n -> { b.natives.put(n.persona(), n); b.nativeByEntity.put(n.entity(), n.persona()); });
        return b;
    }));

    private final List<Grave> graves = new ArrayList<>();
    private final List<Couple> couples = new ArrayList<>();
    private final Map<UUID, Parents> parents = new java.util.LinkedHashMap<>(); // ordem fixa: o save volta igual
    private final Map<UUID, Migration> migrations = new java.util.LinkedHashMap<>(); // ordem fixa: o save volta igual
    private final List<Festival> festivals = new ArrayList<>();
    private final Map<UUID, Long> mourning = new java.util.LinkedHashMap<>(); // ordem fixa: o save volta igual
    private final List<Fair> fairs = new ArrayList<>();
    private final Map<UUID, Adopted> adopted = new java.util.LinkedHashMap<>(); // ordem fixa: o save volta igual
    private final Map<UUID, Native> natives = new java.util.LinkedHashMap<>(); // ordem fixa: o save volta igual
    private final Map<UUID, UUID> nativeByEntity = new HashMap<>();

    // ------------------------------------------------------------------ vilas antigas adotadas

    public java.util.Collection<Adopted> adopted() { return Collections.unmodifiableCollection(adopted.values()); }

    public Optional<Adopted> adoptedOf(UUID settlement) { return Optional.ofNullable(adopted.get(settlement)); }

    public boolean structureAdopted(long structure) {
        return adopted.values().stream().anyMatch(a -> a.structure() == structure);
    }

    public void adopt(Adopted a) { adopted.put(a.settlement(), a); }

    /** Camas a mais (achadas de novo, por exemplo quando o jogador põe cama numa casa da vila antiga). */
    public void updateAdopted(UUID settlement, int beds, int houses) {
        Adopted a = adopted.get(settlement);
        if (a != null) adopted.put(settlement, new Adopted(settlement, a.structure(), beds, houses, a.tick()));
    }

    public void addNative(UUID persona, UUID entity) {
        natives.put(persona, new Native(persona, entity));
        nativeByEntity.put(entity, persona);
    }

    public boolean isNative(UUID persona) { return natives.containsKey(persona); }

    public Optional<UUID> nativeEntity(UUID persona) { return Optional.ofNullable(natives.get(persona)).map(Native::entity); }

    public Optional<UUID> personaOfEntity(UUID entity) { return Optional.ofNullable(nativeByEntity.get(entity)); }

    public void forgetNative(UUID persona) {
        Native n = natives.remove(persona);
        if (n != null) nativeByEntity.remove(n.entity());
    }

    // ------------------------------------------------------------------ feira

    public boolean fairSent(UUID settlement, long day) {
        return fairs.stream().anyMatch(f -> f.settlement().equals(settlement) && f.day() == day);
    }

    public void addFair(UUID caravan, UUID settlement, long day) {
        fairs.add(new Fair(caravan, settlement, day));
        if (fairs.size() > 128) fairs.remove(0);
    }

    public Optional<Fair> fairOf(UUID caravan) {
        return fairs.stream().filter(f -> f.caravan().equals(caravan)).findFirst();
    }

    // ------------------------------------------------------------------ túmulos

    public List<Grave> graves() { return Collections.unmodifiableList(graves); }

    public List<Grave> gravesOf(UUID settlement) {
        return graves.stream().filter(g -> g.settlement().equals(settlement)).toList();
    }

    public Grave addGrave(UUID persona, String name, Key species, Optional<Key> profession, UUID settlement, long died) {
        int index = (int) graves.stream().filter(g -> g.settlement().equals(settlement)).count();
        Grave g = new Grave(persona, name, species, profession, settlement, died, index, 0, UNSITED, 0);
        graves.add(g);
        return g;
    }

    /** O lado do jogo pôs o túmulo no mundo. */
    public void placeGrave(UUID persona, int x, int y, int z) {
        for (int i = 0; i < graves.size(); i++)
            if (graves.get(i).persona().equals(persona)) graves.set(i, graves.get(i).at(x, y, z));
    }

    // ------------------------------------------------------------------ casais e filhos

    public List<Couple> couples() { return Collections.unmodifiableList(couples); }

    public Optional<Couple> coupleOf(UUID p) {
        return couples.stream().filter(c -> c.has(p)).findFirst();
    }

    public void marry(UUID a, UUID b, long now) {
        if (coupleOf(a).isEmpty() && coupleOf(b).isEmpty() && !a.equals(b)) couples.add(new Couple(a, b, now));
    }

    /** Alguém morreu ou foi embora sozinho: o casal se desfaz (o outro pode casar de novo depois do luto). */
    public void widow(UUID p) {
        couples.removeIf(c -> c.has(p));
    }

    public void addChild(UUID child, UUID a, UUID b) { parents.put(child, new Parents(child, a, b)); }

    public Optional<Parents> parentsOf(UUID child) { return Optional.ofNullable(parents.get(child)); }

    public List<UUID> childrenOf(UUID parent) {
        return parents.values().stream().filter(p -> p.a().equals(parent) || p.b().equals(parent)).map(Parents::child).toList();
    }

    // ------------------------------------------------------------------ luto

    public void mourn(UUID p, long until) { mourning.merge(p, until, Math::max); }

    public boolean mourning(UUID p, long now) {
        Long u = mourning.get(p);
        return u != null && u > now;
    }

    public void forgetOldMourning(long now) { mourning.values().removeIf(u -> u <= now); }

    // ------------------------------------------------------------------ mudanças

    public Optional<Migration> migrationOf(UUID p) { return Optional.ofNullable(migrations.get(p)); }

    public java.util.Collection<Migration> migrations() { return Collections.unmodifiableCollection(migrations.values()); }

    public void migrate(Migration m) { migrations.put(m.persona(), m); }

    public void arrived(UUID p) { migrations.remove(p); }

    // ------------------------------------------------------------------ festas

    public void festival(UUID settlement, long day, String why) {
        if (festivals.stream().noneMatch(f -> f.settlement().equals(settlement) && f.day() == day))
            festivals.add(new Festival(settlement, day, why));
        if (festivals.size() > 256) festivals.remove(0);
    }

    public Optional<Festival> festivalOn(UUID settlement, long day) {
        return festivals.stream().filter(f -> f.settlement().equals(settlement) && f.day() == day).findFirst();
    }

    /** Morador que morreu: sai do casal; filhos e túmulo ficam (são história). */
    public void forgetDead(UUID p) {
        widow(p);
        migrations.remove(p);
        mourning.remove(p);
    }
}
