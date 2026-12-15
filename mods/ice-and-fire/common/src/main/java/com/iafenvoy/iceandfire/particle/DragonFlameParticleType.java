package com.iafenvoy.iceandfire.particle;

import com.iafenvoy.iceandfire.registry.IafParticles;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.particle.ParticleType;

public class DragonFlameParticleType extends DragonParticleType<DragonFlameParticleType> {
    private static final MapCodec<DragonFlameParticleType> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.FLOAT.fieldOf("scale").forGetter(DragonFlameParticleType::getScale),
            Codec.FLOAT.optionalFieldOf("max_travel_distance", 0F).forGetter(DragonFlameParticleType::getMaxTravelDistance),
            Codec.INT.optionalFieldOf("dragon_id", -1).forGetter(DragonFlameParticleType::getDragonId)
    ).apply(i, DragonFlameParticleType::new));
    private final float maxTravelDistance;
    private final int dragonId;

    public DragonFlameParticleType() {
        this(1);
    }

    public DragonFlameParticleType(float scale) {
        this(scale, 0);
    }

    public DragonFlameParticleType(float scale, float maxTravelDistance) {
        this(scale, maxTravelDistance, -1);
    }

    public DragonFlameParticleType(float scale, float maxTravelDistance, int dragonId) {
        super(scale);
        this.maxTravelDistance = Float.isFinite(maxTravelDistance) ? Math.max(0, Math.min(128, maxTravelDistance)) : 0;
        this.dragonId = dragonId;
    }

    public float getMaxTravelDistance() {
        return this.maxTravelDistance;
    }

    public int getDragonId() {
        return this.dragonId;
    }

    @Override
    public ParticleType<?> getType() {
        return IafParticles.DRAGON_FLAME.get();
    }

    @Override
    public MapCodec<DragonFlameParticleType> getCodec() {
        return CODEC;
    }

    @Override
    public PacketCodec<? super RegistryByteBuf, DragonFlameParticleType> getPacketCodec() {
        return PacketCodec.tuple(PacketCodecs.FLOAT, DragonFlameParticleType::getScale,
                PacketCodecs.FLOAT, DragonFlameParticleType::getMaxTravelDistance,
                PacketCodecs.VAR_INT, DragonFlameParticleType::getDragonId, DragonFlameParticleType::new);
    }
}
