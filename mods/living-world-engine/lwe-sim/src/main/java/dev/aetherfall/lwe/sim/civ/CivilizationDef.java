package dev.aetherfall.lwe.sim.civ;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;

/**
 * Civilização: política comum que agrupa facções, assentamentos e territórios.
 * As facções apontam para a civilização (não o contrário), para não haver duas fontes da verdade.
 *
 * @param strangerStance postura inicial diante de quem ela ainda não conhece
 */
public record CivilizationDef(Key id, String name, DiplomaticStatus strangerStance) {
    public static final Codec<CivilizationDef> CODEC = RecordCodecBuilder.create(i -> i.group(
            Key.CODEC.fieldOf("id").forGetter(CivilizationDef::id),
            Codec.STRING.fieldOf("name").forGetter(CivilizationDef::name),
            DiplomaticStatus.CODEC.optionalFieldOf("stranger_stance", DiplomaticStatus.NEUTRAL).forGetter(CivilizationDef::strangerStance)
    ).apply(i, CivilizationDef::new));
}
