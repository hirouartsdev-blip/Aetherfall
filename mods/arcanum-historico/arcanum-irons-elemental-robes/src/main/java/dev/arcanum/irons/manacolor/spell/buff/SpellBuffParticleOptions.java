package dev.arcanum.irons.manacolor.spell.buff;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.arcanum.irons.manacolor.ManaCastColor;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import java.util.Objects;
import java.util.UUID;

/** Carries per-buff identity through vanilla DATA_EFFECT_PARTICLES without replacing its native particle. */
public record SpellBuffParticleOptions(ParticleOptions original, ManaCastColor color) implements ParticleOptions {
    public static final MapCodec<SpellBuffParticleOptions> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            ParticleTypes.CODEC.fieldOf("particle").forGetter(SpellBuffParticleOptions::original),
            Codec.STRING.xmap(UUID::fromString, UUID::toString).fieldOf("caster").forGetter(options -> options.color.casterId()),
            Codec.intRange(0, 0xFFFFFF).fieldOf("rgb").forGetter(options -> options.color.rgb())
    ).apply(instance, (particle, caster, rgb) -> new SpellBuffParticleOptions(particle, new ManaCastColor(caster, rgb))));
    public static final StreamCodec<RegistryFriendlyByteBuf, SpellBuffParticleOptions> STREAM_CODEC = StreamCodec.of(
            (buffer, options) -> {
                ParticleTypes.STREAM_CODEC.encode(buffer, options.original);
                buffer.writeUUID(options.color.casterId());
                buffer.writeInt(options.color.rgb());
            }, buffer -> new SpellBuffParticleOptions(ParticleTypes.STREAM_CODEC.decode(buffer),
                    new ManaCastColor(buffer.readUUID(), buffer.readInt())));
    public static final ParticleType<SpellBuffParticleOptions> TYPE = new ParticleType<>(false) {
        @Override public MapCodec<SpellBuffParticleOptions> codec() { return CODEC; }
        @Override public StreamCodec<? super RegistryFriendlyByteBuf, SpellBuffParticleOptions> streamCodec() { return STREAM_CODEC; }
    };
    public SpellBuffParticleOptions {
        Objects.requireNonNull(original); Objects.requireNonNull(color);
        if (original instanceof SpellBuffParticleOptions nested) original = nested.original;
    }
    @Override public ParticleType<?> getType() { return TYPE; }
}
