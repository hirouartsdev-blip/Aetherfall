package dev.aetherfall.lwe.sim.economy;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;

import java.util.List;

/**
 * Uma cultura que os NPCs sabem plantar ({@code data/<ns>/livingworld/crops/<nome>.json}).
 *
 * @param seed           item plantado (1 por canteiro)
 * @param product        item colhido
 * @param productPerPlot média colhida por canteiro maduro
 * @param seedsPerPlot   sementes devolvidas por canteiro (além do produto; o trigo devolve sementes)
 * @param growHours      horas de jogo do plantio à colheita
 * @param requiresMods   mods que precisam estar instalados (ex.: farmersdelight para tomate)
 */
public record CropDef(Key id, Key seed, Key product, float productPerPlot, float seedsPerPlot, int growHours,
                      List<String> requiresMods) {
    public static final Codec<CropDef> CODEC = RecordCodecBuilder.create(i -> i.group(
            Key.CODEC.fieldOf("id").forGetter(CropDef::id),
            Key.CODEC.fieldOf("seed").forGetter(CropDef::seed),
            Key.CODEC.fieldOf("product").forGetter(CropDef::product),
            Codec.floatRange(0, 64).fieldOf("product_per_plot").forGetter(CropDef::productPerPlot),
            Codec.floatRange(0, 64).optionalFieldOf("seeds_per_plot", 0f).forGetter(CropDef::seedsPerPlot),
            Codec.intRange(1, 24 * 30).fieldOf("grow_hours").forGetter(CropDef::growHours),
            Codec.STRING.listOf().optionalFieldOf("requires_mods", List.of()).forGetter(CropDef::requiresMods)
    ).apply(i, CropDef::new));
}
