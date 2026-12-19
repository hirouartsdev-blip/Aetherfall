package dev.arcanum.irons.manacolor.spell.buff;

import com.mojang.logging.LogUtils;
import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.spell.SpellEffectColors;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import io.netty.buffer.Unpooled;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import java.util.UUID;

/** Exercises attributed buff application/hidden promotion and exact native particle data preservation. */
public final class SpellBuffColorRuntimeProbe {
    public static void run(ServerLevel world) {
        ManaCastColor blue = new ManaCastColor(UUID.randomUUID(), 0x75B9FF);
        ManaCastColor pink = new ManaCastColor(UUID.randomUUID(), 0xFF85CC);
        Pig target = new Pig(EntityType.PIG, world);
        var position = world.getSharedSpawnPos().above(30);
        world.getChunkAt(position);
        target.setPos(position.getX() + 2, position.getY(), position.getZ());
        require(world.addFreshEntity(target), "target spawns");
        try {
            MobEffectInstance haste;
            try (var ignored = SpellManaColorContext.push(blue)) { haste = new MobEffectInstance(MobEffects.DIG_SPEED, 200, 0); }
            require(target.addEffect(haste), "native buff applies");
            require(((SpellBuffColorCarrier) target.getEffect(MobEffects.DIG_SPEED)).arcanum$getBuffColor().orElseThrow().equals(blue),
                    "created-in-cast snapshot survives delayed application");
            require(SpellEffectColors.colorFor(target).isEmpty(), "buff target body remains original");
            require(haste.getParticleOptions() instanceof SpellBuffParticleOptions wrapper && wrapper.color().equals(blue),
                    "ambient metadata retains individual source");
            MobEffectInstance ordinary = new MobEffectInstance(MobEffects.POISON, 100, 0);
            require(target.addEffect(ordinary) && ((SpellBuffColorCarrier) ordinary).arcanum$getBuffColor().isEmpty()
                    && !(ordinary.getParticleOptions() instanceof SpellBuffParticleOptions), "ordinary potion keeps native particles");

            var map = SpellBuffColors.snapshots(target);
            require(map.size() == 1 && map.get(SpellBuffColors.id(haste)).equals(blue), "only cast-authored effect enters target map");
            var payload = SpellBuffColorPayload.of(target, map);
            RegistryFriendlyByteBuf stateBuffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), world.registryAccess());
            SpellBuffColorPayload.STREAM_CODEC.encode(stateBuffer, payload);
            require(SpellBuffColorPayload.STREAM_CODEC.decode(stateBuffer).equals(payload), "target map wire round trip");
            stateBuffer.release();
            require(!new SpellBuffColorPayload(world.dimension().location(), target.getId(), UUID.randomUUID(), map).apply(world),
                    "target UUID mismatch rejects buff metadata");
            MobEffectInstance appliedLater = new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 100, 0);
            try (var ignored = SpellManaColorContext.push(pink)) { require(target.addEffect(appliedLater), "prebuilt effect applies inside native cast"); }
            require(((SpellBuffColorCarrier) appliedLater).arcanum$getBuffColor().orElseThrow().equals(pink),
                    "application inside cast captures source even when construction was earlier");

            MobEffectInstance stronger;
            try (var ignored = SpellManaColorContext.push(pink)) { stronger = new MobEffectInstance(MobEffects.DIG_SPEED, 100, 1); }
            require(target.addEffect(stronger), "native stronger buff replaces active details");
            MobEffectInstance active = target.getEffect(MobEffects.DIG_SPEED);
            require(((SpellBuffColorCarrier) active).arcanum$getBuffColor().orElseThrow().equals(pink), "new strongest buff owns its source");
            MobEffectInstance hidden = ((SpellBuffColorCarrier) active).arcanum$getHiddenManaEffect();
            require(hidden != null && ((SpellBuffColorCarrier) hidden).arcanum$getBuffColor().orElseThrow().equals(blue),
                    "previous hidden buff retains original source");
            MobEffectInstance restored = MobEffectInstance.load((CompoundTag) active.save());
            require(restored != null && ((SpellBuffColorCarrier) restored).arcanum$getBuffColor().orElseThrow().equals(pink)
                    && ((SpellBuffColorCarrier) ((SpellBuffColorCarrier) restored).arcanum$getHiddenManaEffect()).arcanum$getBuffColor().orElseThrow().equals(blue),
                    "NBT preserves the entire native hidden chain");
            for (int tick = 0; tick < 100; tick++) restored.tick(target, () -> {});
            require(restored.getAmplifier() == 0 && restored.getDuration() == 100
                    && ((SpellBuffColorCarrier) restored).arcanum$getBuffColor().orElseThrow().equals(blue), "hidden promotion restores source and native duration");

            ColorParticleOption nativeParticle = ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, 0x603369AA);
            SpellBuffParticleOptions wrapper = new SpellBuffParticleOptions(nativeParticle, blue);
            RegistryFriendlyByteBuf particleBuffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), world.registryAccess());
            SpellBuffParticleOptions.STREAM_CODEC.encode(particleBuffer, wrapper);
            SpellBuffParticleOptions decoded = SpellBuffParticleOptions.STREAM_CODEC.decode(particleBuffer);
            particleBuffer.release();
            ColorParticleOption decodedNative = (ColorParticleOption) decoded.original();
            require(decoded.color().equals(blue) && decodedNative.getAlpha() == nativeParticle.getAlpha()
                    && decodedNative.getRed() == nativeParticle.getRed() && decodedNative.getGreen() == nativeParticle.getGreen()
                    && decodedNative.getBlue() == nativeParticle.getBlue(), "particle wire preserves native RGBA and source");
            var particleTag = ParticleTypes.CODEC.encodeStart(NbtOps.INSTANCE, wrapper).getOrThrow();
            var codecRestored = (SpellBuffParticleOptions) ParticleTypes.CODEC.parse(NbtOps.INSTANCE, particleTag).getOrThrow();
            require(codecRestored.color().equals(blue) && codecRestored.original().getType() == nativeParticle.getType(), "registered particle codec preserves native type");

            boolean[] tickSource = {false};
            MobEffect tickFixture = new MobEffect(MobEffectCategory.BENEFICIAL, 0x123456) {
                @Override public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) { return true; }
                @Override public boolean applyEffectTick(LivingEntity entity, int amplifier) {
                    tickSource[0] = SpellManaColorContext.current().orElseThrow().equals(blue);
                    return true;
                }
            };
            MobEffectInstance delayed;
            try (var ignored = SpellManaColorContext.push(blue)) { delayed = new MobEffectInstance(Holder.direct(tickFixture), 3, 0); }
            delayed.tick(target, () -> {});
            require(tickSource[0] && delayed.getDuration() == 2 && SpellManaColorContext.current().isEmpty(),
                    "individual buff tick restores source without changing native countdown");
            MobEffectInstance ordinaryReplacement = new MobEffectInstance(MobEffects.DIG_SPEED, 300, 2);
            require(target.addEffect(ordinaryReplacement)
                    && ((SpellBuffColorCarrier) target.getEffect(MobEffects.DIG_SPEED)).arcanum$getBuffColor().isEmpty(),
                    "ordinary stronger potion does not inherit prior spell tint");
            LogUtils.getLogger().info("ARCANUM_BUFF_COLOR_PROBE PASS createdOrAppliedInCast=true delayedTick=true hiddenChain=true targetBodyUnchanged=true ordinaryPotionUnchanged=true nativeParticleRgbaPreserved=true codecs=true visual=false");
        } finally { target.discard(); }
    }
    private static void require(boolean condition, String message) { if (!condition) throw new IllegalStateException("Buff color probe: " + message); }
    private SpellBuffColorRuntimeProbe() { }
}
