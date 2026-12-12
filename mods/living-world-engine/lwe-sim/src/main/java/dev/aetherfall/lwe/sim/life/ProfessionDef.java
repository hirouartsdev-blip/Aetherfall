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
 */
public record ProfessionDef(Key id, WorkKind work, Schedule schedule, boolean armed) {
    public static final Codec<ProfessionDef> CODEC = RecordCodecBuilder.create(i -> i.group(
            Key.CODEC.fieldOf("id").forGetter(ProfessionDef::id),
            WorkKind.CODEC.fieldOf("work").forGetter(ProfessionDef::work),
            Schedule.CODEC.optionalFieldOf("schedule", Schedule.DEFAULT).forGetter(ProfessionDef::schedule),
            Codec.BOOL.optionalFieldOf("armed", false).forGetter(ProfessionDef::armed)
    ).apply(i, ProfessionDef::new));
}
