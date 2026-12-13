package dev.aetherfall.lwe.sim.economy;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;

import java.util.List;

/**
 * Comerciante de uma facção, lido dos datapacks ({@code data/<ns>/livingworld/trade/<nome>.json}).
 * Ele sai de uma vila de verdade dessa facção e visita vilas próximas que não estão em guerra com ela:
 * vende o que a vila não consegue tirar da região (osso, corantes) e leva as sobras como pagamento.
 *
 * @param faction    facção do comerciante (precisa ter uma vila de pé)
 * @param sells      o que ele traz: preço em pontos por item e quanto traz, no máximo, por visita
 * @param buys       o que ele aceita como pagamento e quanto vale cada item
 * @param everyDays  dias entre duas visitas à mesma vila
 * @param range      distância máxima (blocos) entre a vila dele e a vila visitada
 */
public record TradeDef(Key id, Key faction, List<Offer> sells, List<Offer> buys, int everyDays, int range) {
    public record Offer(Key item, float price, int perVisit) {
        public static final Codec<Offer> CODEC = RecordCodecBuilder.create(i -> i.group(
                Key.CODEC.fieldOf("item").forGetter(Offer::item),
                Codec.FLOAT.fieldOf("price").forGetter(Offer::price),
                Codec.INT.optionalFieldOf("per_visit", 64).forGetter(Offer::perVisit)
        ).apply(i, Offer::new));
    }

    public static final Codec<TradeDef> CODEC = RecordCodecBuilder.create(i -> i.group(
            Key.CODEC.fieldOf("id").forGetter(TradeDef::id),
            Key.CODEC.fieldOf("faction").forGetter(TradeDef::faction),
            Offer.CODEC.listOf().fieldOf("sells").forGetter(TradeDef::sells),
            Offer.CODEC.listOf().fieldOf("buys").forGetter(TradeDef::buys),
            Codec.INT.optionalFieldOf("every_days", 4).forGetter(TradeDef::everyDays),
            Codec.INT.optionalFieldOf("range", 1500).forGetter(TradeDef::range)
    ).apply(i, TradeDef::new));

    public java.util.Optional<Offer> selling(Key item) {
        return sells.stream().filter(o -> o.item().equals(item)).findFirst();
    }
}
