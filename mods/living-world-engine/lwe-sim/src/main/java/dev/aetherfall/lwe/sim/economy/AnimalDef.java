package dev.aetherfall.lwe.sim.economy;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;

import java.util.List;
import java.util.Optional;

/**
 * Um animal de criação ({@code data/<ns>/livingworld/animals/<nome>.json}). O id é o da entidade.
 *
 * @param feed               itens que servem para procriar (como no Minecraft: trigo para vacas)
 * @param breedCooldownHours horas entre crias de um mesmo casal
 * @param growUpHours        horas até o filhote virar adulto
 * @param meat               o que o abate rende
 * @param product            produto periódico sem abate (ovos, lã), opcional
 * @param productHours       a cada quantas horas cada adulto dá o produto
 * @param breedingStock      adultos que nunca são abatidos (o rebanho não pode acabar)
 */
public record AnimalDef(Key id, List<Key> feed, int breedCooldownHours, int growUpHours, List<Drop> meat,
                        Optional<Drop> product, int productHours, int breedingStock) {
    public record Drop(Key item, int min, int max) {
        public static final Codec<Drop> CODEC = RecordCodecBuilder.create(i -> i.group(
                Key.CODEC.fieldOf("item").forGetter(Drop::item),
                Codec.intRange(0, 64).optionalFieldOf("min", 1).forGetter(Drop::min),
                Codec.intRange(0, 64).optionalFieldOf("max", 1).forGetter(Drop::max)
        ).apply(i, Drop::new));

        public float average() {
            return (min + max) / 2f;
        }
    }

    public static final Codec<AnimalDef> CODEC = RecordCodecBuilder.create(i -> i.group(
            Key.CODEC.fieldOf("id").forGetter(AnimalDef::id),
            Key.CODEC.listOf().fieldOf("feed").forGetter(AnimalDef::feed),
            Codec.intRange(1, 24 * 30).optionalFieldOf("breed_cooldown_hours", 6).forGetter(AnimalDef::breedCooldownHours),
            Codec.intRange(1, 24 * 30).optionalFieldOf("grow_up_hours", 24).forGetter(AnimalDef::growUpHours),
            Drop.CODEC.listOf().fieldOf("meat").forGetter(AnimalDef::meat),
            Drop.CODEC.optionalFieldOf("product").forGetter(AnimalDef::product),
            Codec.intRange(1, 24 * 30).optionalFieldOf("product_hours", 24).forGetter(AnimalDef::productHours),
            Codec.intRange(2, 64).optionalFieldOf("breeding_stock", 4).forGetter(AnimalDef::breedingStock)
    ).apply(i, AnimalDef::new));
}
