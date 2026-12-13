package dev.aetherfall.lwe.sim.life;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;

/**
 * Profissão, definida em {@code data/<ns>/livingworld/professions/<nome>.json}.
 * As espécies dizem quais profissões podem exercer ({@code SpeciesDef.professions}).
 *
 * @param work     o que a Persona faz no horário de trabalho
 * @param schedule agenda diária
 * @param armed    se a profissão anda armada e defende o assentamento quando há perigo
 * @param combat   multiplica a força de luta da espécie (o Campeão Villager bate e aguenta mais que o guarda comum)
 * @param body     corpo próprio da profissão (entidade), no lugar do corpo da espécie; vazio = o da espécie
 * @param bodies   corpo próprio só para algumas espécies (espécie → corpo); vale antes de {@code body}. Ex.: o guarda
 *                 Villager tem modelo próprio, o guarda Ogro continua com o corpo de Ogro
 * @param magic    mago: luta com magia, estuda na biblioteca e não conta como guarda
 * @param schools  escolas de magia que cada espécie prefere aprender (espécie → ids de escola do Iron's)
 */
public record ProfessionDef(Key id, WorkKind work, Schedule schedule, boolean armed, float combat,
                            java.util.Optional<Key> body, java.util.Map<Key, Key> bodies, boolean magic,
                            java.util.Map<Key, java.util.List<String>> schools) {
    public static final Codec<ProfessionDef> CODEC = RecordCodecBuilder.create(i -> i.group(
            Key.CODEC.fieldOf("id").forGetter(ProfessionDef::id),
            WorkKind.CODEC.fieldOf("work").forGetter(ProfessionDef::work),
            Schedule.CODEC.optionalFieldOf("schedule", Schedule.DEFAULT).forGetter(ProfessionDef::schedule),
            Codec.BOOL.optionalFieldOf("armed", false).forGetter(ProfessionDef::armed),
            Codec.floatRange(0.1f, 20f).optionalFieldOf("combat", 1f).forGetter(ProfessionDef::combat),
            Key.CODEC.optionalFieldOf("body").forGetter(ProfessionDef::body),
            Codec.unboundedMap(Key.CODEC, Key.CODEC).optionalFieldOf("bodies", java.util.Map.of()).forGetter(ProfessionDef::bodies),
            Codec.BOOL.optionalFieldOf("magic", false).forGetter(ProfessionDef::magic),
            Codec.unboundedMap(Key.CODEC, Codec.STRING.listOf()).optionalFieldOf("schools", java.util.Map.of()).forGetter(ProfessionDef::schools)
    ).apply(i, ProfessionDef::new));

    public ProfessionDef(Key id, WorkKind work, Schedule schedule, boolean armed, float combat,
                         java.util.Optional<Key> body, java.util.Map<Key, Key> bodies) {
        this(id, work, schedule, armed, combat, body, bodies, false, java.util.Map.of());
    }

    public ProfessionDef(Key id, WorkKind work, Schedule schedule, boolean armed, float combat, java.util.Optional<Key> body) {
        this(id, work, schedule, armed, combat, body, java.util.Map.of());
    }

    /** Corpo da profissão para esta espécie, se a profissão tiver um. */
    public java.util.Optional<Key> bodyFor(Key species) {
        Key b = bodies.get(species);
        return b != null ? java.util.Optional.of(b) : body;
    }

    public ProfessionDef(Key id, WorkKind work, Schedule schedule, boolean armed) {
        this(id, work, schedule, armed, 1f, java.util.Optional.empty(), java.util.Map.of());
    }
}
