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
 * @param regrowthPerDay quanto a região repõe por dia, como fração do que o levantamento achou (0 = sem limite).
 *                      Madeira usa isto: a aldeia só tira por dia o que a floresta replantada consegue repor,
 *                      então a coleta abstrata nunca desmata a região.
 * @param reach         até onde (blocos do centro) os coletores vão buscar; 0 = só dentro do assentamento.
 *                      O que fica fora do assentamento rende {@link Survey#FAR_YIELD} por causa da caminhada.
 * @param mined         só sai de mineração (expedição a uma encosta ou caverna), nunca da coleta comum
 */
public record GatherDef(Key id, Key item, float perWorkerHour, int saturation, boolean everywhere, boolean food,
                        List<String> blocks, int stockTarget, float regrowthPerDay, int reach, boolean mined) {
    public static final Codec<GatherDef> CODEC = RecordCodecBuilder.create(i -> i.group(
            Key.CODEC.fieldOf("id").forGetter(GatherDef::id),
            Key.CODEC.fieldOf("item").forGetter(GatherDef::item),
            Codec.floatRange(0, 256).fieldOf("per_worker_hour").forGetter(GatherDef::perWorkerHour),
            Codec.intRange(1, 1_000_000).optionalFieldOf("saturation", 64).forGetter(GatherDef::saturation),
            Codec.BOOL.optionalFieldOf("everywhere", false).forGetter(GatherDef::everywhere),
            Codec.BOOL.optionalFieldOf("food", false).forGetter(GatherDef::food),
            Codec.STRING.listOf().optionalFieldOf("blocks", List.of()).forGetter(GatherDef::blocks),
            Codec.intRange(0, 100_000).optionalFieldOf("stock_target", 0).forGetter(GatherDef::stockTarget),
            Codec.floatRange(0, 1).optionalFieldOf("regrowth_per_day", 0f).forGetter(GatherDef::regrowthPerDay),
            Codec.intRange(0, 512).optionalFieldOf("reach", 0).forGetter(GatherDef::reach),
            Codec.BOOL.optionalFieldOf("mined", false).forGetter(GatherDef::mined)
    ).apply(i, GatherDef::new));

    public GatherDef(Key id, Key item, float perWorkerHour, int saturation, boolean everywhere, boolean food,
                     List<String> blocks, int stockTarget, float regrowthPerDay, int reach) {
        this(id, item, perWorkerHour, saturation, everywhere, food, blocks, stockTarget, regrowthPerDay, reach, false);
    }

    /** Sem limite de reposição (pedra, areia, argila...). */
    public GatherDef(Key id, Key item, float perWorkerHour, int saturation, boolean everywhere, boolean food,
                     List<String> blocks, int stockTarget) {
        this(id, item, perWorkerHour, saturation, everywhere, food, blocks, stockTarget, 0f, 0);
    }

    public GatherDef(Key id, Key item, float perWorkerHour, int saturation, boolean everywhere, boolean food,
                     List<String> blocks, int stockTarget, float regrowthPerDay) {
        this(id, item, perWorkerHour, saturation, everywhere, food, blocks, stockTarget, regrowthPerDay, 0);
    }

    /** O mesmo recurso com outro alcance e outra reposição (ajustes do administrador para madeira). */
    public GatherDef withRange(int newReach, float newRegrowth) {
        return new GatherDef(id, item, perWorkerHour, saturation, everywhere, food, blocks, stockTarget, newRegrowth, newReach, mined);
    }

    /** O mesmo recurso, contando também estes blocos no levantamento (ex.: galhos do Dynamic Trees). */
    public GatherDef withBlocks(List<String> more) {
        List<String> all = new java.util.ArrayList<>(blocks);
        for (String b : more) if (!all.contains(b)) all.add(b);
        return new GatherDef(id, item, perWorkerHour, saturation, everywhere, food, List.copyOf(all), stockTarget, regrowthPerDay, reach, mined);
    }

    /**
     * Quanto se pode tirar por dia sem esgotar a região ({@link Integer#MAX_VALUE} = sem limite).
     * Com algo achado, nunca é menos que 1.
     */
    public int dailyQuota(Survey survey) {
        if (regrowthPerDay <= 0f || everywhere) return Integer.MAX_VALUE;
        int found = survey.resource(id) + survey.far(id);
        if (found <= 0) return 0;
        return Math.max(1, Math.round(found * regrowthPerDay));
    }

    /** Quanto do ritmo cheio a região permite (0 a 1). */
    public float availability(Survey survey) {
        if (everywhere) return 1f;
        float found = survey.resource(id) + survey.far(id) * Survey.FAR_YIELD;
        return Math.min(1f, found / saturation);
    }
}
