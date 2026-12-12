package dev.aetherfall.lwe.sim.economy;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;

import java.util.List;

/**
 * Algo que os coletores tiram da região: madeira das árvores, pedra, areia, frutas silvestres...
 *
 * @param id            identificador (vem do arquivo)
 * @param item          o que entra no estoque
 * @param perWorkerHour quanto um coletor traz por hora quando há bastante na região
 * @param saturation    quantos blocos achados no levantamento contam como "bastante"; com menos, rende proporcionalmente menos
 * @param everywhere    existe em qualquer lugar do Overworld sem precisar aparecer no levantamento (pedra do subsolo)
 * @param food          é comida: só é coletado com prioridade quando a reserva está baixa
 * @param blocks        blocos ou tags ({@code #minecraft:logs}) que o levantamento conta; usado só do lado do jogo
 * @param stockTarget   quanto os coletores mantêm guardado sem ninguém pedir (0 = só coletam quando uma obra pede)
 */
public record GatherDef(Key id, Key item, float perWorkerHour, int saturation, boolean everywhere, boolean food,
                        List<String> blocks, int stockTarget) {
    public static final Codec<GatherDef> CODEC = RecordCodecBuilder.create(i -> i.group(
            Key.CODEC.fieldOf("id").forGetter(GatherDef::id),
            Key.CODEC.fieldOf("item").forGetter(GatherDef::item),
            Codec.floatRange(0, 256).fieldOf("per_worker_hour").forGetter(GatherDef::perWorkerHour),
            Codec.intRange(1, 1_000_000).optionalFieldOf("saturation", 64).forGetter(GatherDef::saturation),
            Codec.BOOL.optionalFieldOf("everywhere", false).forGetter(GatherDef::everywhere),
            Codec.BOOL.optionalFieldOf("food", false).forGetter(GatherDef::food),
            Codec.STRING.listOf().optionalFieldOf("blocks", List.of()).forGetter(GatherDef::blocks),
            Codec.intRange(0, 100_000).optionalFieldOf("stock_target", 0).forGetter(GatherDef::stockTarget)
    ).apply(i, GatherDef::new));

    /** Quanto do ritmo cheio a região permite (0 a 1). */
    public float availability(Survey survey) {
        if (everywhere) return 1f;
        int found = survey.resource(id);
        return Math.min(1f, found / (float) saturation);
    }
}
