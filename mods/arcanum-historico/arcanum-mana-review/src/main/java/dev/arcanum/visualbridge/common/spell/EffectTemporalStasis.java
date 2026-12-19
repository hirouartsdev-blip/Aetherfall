package dev.arcanum.visualbridge.common.spell;

import com.hollingsworth.arsnouveau.api.spell.AbstractAugment;
import com.hollingsworth.arsnouveau.api.spell.AbstractEffect;
import com.hollingsworth.arsnouveau.api.spell.IPotionEffect;
import com.hollingsworth.arsnouveau.api.spell.SpellContext;
import com.hollingsworth.arsnouveau.api.spell.SpellResolver;
import com.hollingsworth.arsnouveau.api.spell.SpellSchool;
import com.hollingsworth.arsnouveau.api.spell.SpellSchools;
import com.hollingsworth.arsnouveau.api.spell.SpellStats;
import com.hollingsworth.arsnouveau.api.spell.SpellTier;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentAmplify;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentDurationDown;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentExtendTime;
import dev.arcanum.visualbridge.ArcanumVisualBridge;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.jetbrains.annotations.NotNull;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Set;

/** Ars resolves and pays for the glyph; Chronomancy optionally owns the bounded local stasis. */
public final class EffectTemporalStasis extends AbstractEffect implements IPotionEffect {
    public static final EffectTemporalStasis INSTANCE = new EffectTemporalStasis();
    public static final ResourceLocation STASIS_EFFECT =
            ResourceLocation.fromNamespaceAndPath("chronomancy", "temporal_stasis");
    public static final int MIN_DURATION_TICKS = 20;
    public static final int MAX_DURATION_TICKS = 120;

    private static final ResourceLocation ONSET_PARTICLE =
            ResourceLocation.fromNamespaceAndPath("chronomancy", "temporal_rune");
    private static boolean lookedUpNativeBridge;
    private static NativeBridge nativeBridge;
    private static boolean warnedInvocation;

    private EffectTemporalStasis() {
        super(ResourceLocation.fromNamespaceAndPath(ArcanumVisualBridge.MOD_ID, "glyph_temporal_stasis"),
                "Temporal Stasis");
    }

    @Override
    public void onResolveEntity(EntityHitResult hit, Level world, @NotNull LivingEntity shooter,
                                SpellStats stats, SpellContext context, SpellResolver resolver) {
        if (!(world instanceof ServerLevel level) || hit == null || stats == null
                || !(hit.getEntity() instanceof LivingEntity target) || !target.isAlive()
                || target.level() != level || target instanceof Player player && player.isSpectator()) return;

        int ticks = requestedDurationTicks(stats);
        int amplification = amplification(stats);
        NativeBridge bridge = nativeBridge();
        if (bridge == null) {
            // An unknown installed Chronomancy API must not bypass that mod's native immunities.
            if (ModList.get().isLoaded("chronomancy")) return;
            if (target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,
                    ticks, 2 + amplification, false, true, true), shooter)) {
                emitOnset(level, target, false);
            }
            return;
        }

        boolean added = false;
        try {
            if ((boolean) bridge.isImmune().invoke(null, target)) return;
            // initializeStasis resets buffered damage. Never reinitialize an existing stasis.
            if (target.hasEffect(bridge.effect())) return;
            added = target.addEffect(new MobEffectInstance(bridge.effect(), ticks,
                    amplification, false, false, true), shooter);
            if (!added || !target.hasEffect(bridge.effect())) return;
            long actualTicks = (long) bridge.initialize().invoke(null, target,
                    1 + amplification, damageCapacity(amplification), (long) ticks);
            // Zero is native resistance/fatigue rejection, not a reason to apply another debuff.
            if (actualTicks > 0 && target.hasEffect(bridge.effect())) emitOnset(level, target, true);
        } catch (ReflectiveOperationException | LinkageError error) {
            if (added) target.removeEffect(bridge.effect());
            if (!warnedInvocation) {
                warnedInvocation = true;
                ArcanumVisualBridge.LOGGER.warn("Chronomancy local stasis invocation failed; application cancelled", error);
            }
        }
    }

    /** Uses the same signed duration statistic as Ars potion glyphs, then enforces a finite deadline. */
    public int requestedDurationTicks(SpellStats stats) {
        double duration = 20.0 * getBaseDuration()
                + getExtendTimeDuration() * (double) stats.getDurationInTicks();
        if (!Double.isFinite(duration)) duration = 60;
        return (int) Math.max(MIN_DURATION_TICKS, Math.min(MAX_DURATION_TICKS, duration));
    }

    private static int amplification(SpellStats stats) {
        double amount = stats.getAmpMultiplier();
        return Double.isFinite(amount) ? (int) Math.max(0, Math.min(2, amount)) : 0;
    }

    private float damageCapacity(int amplification) {
        double base = GENERIC_DOUBLE == null ? 8 : GENERIC_DOUBLE.get();
        double increment = AMP_VALUE == null ? 4 : AMP_VALUE.get();
        double capacity = base + increment * amplification;
        return (float) (Double.isFinite(capacity) ? Math.max(1, Math.min(32, capacity)) : 8);
    }

    private static void emitOnset(ServerLevel level, LivingEntity target, boolean nativeStasis) {
        SimpleParticleType particle = ParticleTypes.ENCHANT;
        if (nativeStasis) {
            ParticleType<?> registered = BuiltInRegistries.PARTICLE_TYPE.get(ONSET_PARTICLE);
            if (registered instanceof SimpleParticleType simple) particle = simple;
        }
        // One bounded burst per successful resolve; registered Chronomancy providers own their atlas.
        level.sendParticles(particle, target.getX(), target.getY() + target.getBbHeight() * .55,
                target.getZ(), 6, target.getBbWidth() * .45, target.getBbHeight() * .35,
                target.getBbWidth() * .45, .02);
    }

    /** Safe to query after registries are ready. No compile-time dependency on Chronomancy. */
    public static boolean chronomancyAvailable() { return nativeBridge() != null; }

    private static synchronized NativeBridge nativeBridge() {
        if (lookedUpNativeBridge) return nativeBridge;
        lookedUpNativeBridge = true;
        if (!ModList.get().isLoaded("chronomancy")) return null;
        Holder<MobEffect> effect = BuiltInRegistries.MOB_EFFECT.getHolder(STASIS_EFFECT).orElse(null);
        if (effect == null) {
            ArcanumVisualBridge.LOGGER.warn("Chronomancy is installed but temporal_stasis is missing; glyph disabled");
            return null;
        }
        try {
            ClassLoader loader = EffectTemporalStasis.class.getClassLoader();
            Method initialize = Class.forName("com.chronomancy.effect.TemporalStasisEvents", false, loader)
                    .getMethod("initializeStasis", LivingEntity.class, int.class, float.class, long.class);
            Method isImmune = Class.forName("com.chronomancy.temporal.TimeMagicImmunity", false, loader)
                    .getMethod("isImmune", Entity.class);
            if (initialize.getReturnType() != long.class || isImmune.getReturnType() != boolean.class) {
                throw new NoSuchMethodException("Unsupported Chronomancy stasis API return type");
            }
            nativeBridge = new NativeBridge(effect, initialize, isImmune);
        } catch (ReflectiveOperationException | LinkageError error) {
            ArcanumVisualBridge.LOGGER.warn("Unsupported Chronomancy local stasis API; glyph disabled", error);
        }
        return nativeBridge;
    }

    @Override
    public void buildConfig(ModConfigSpec.Builder builder) {
        super.buildConfig(builder);
        addPotionConfig(builder, 3);
        addExtendTimeConfig(builder, 1);
        addGenericDouble(builder, 8, "Damage buffered before native temporal stasis breaks.", "stasis_capacity");
        addAmpConfig(builder, 4);
    }

    @Override
    public int getBaseDuration() { return POTION_TIME == null ? 3 : POTION_TIME.get(); }

    @Override
    public int getExtendTimeDuration() { return EXTEND_TIME == null ? 1 : EXTEND_TIME.get(); }

    @Override
    public int getDefaultManaCost() { return 60; }

    @Override
    public SpellTier defaultTier() { return SpellTier.TWO; }

    @Override
    public @NotNull Set<AbstractAugment> getCompatibleAugments() {
        return getPotionAugments();
    }

    @Override
    protected void addDefaultAugmentLimits(Map<ResourceLocation, Integer> defaults) {
        defaults.put(AugmentAmplify.INSTANCE.getRegistryName(), 2);
        defaults.put(AugmentExtendTime.INSTANCE.getRegistryName(), 3);
    }

    @Override
    public @NotNull Set<SpellSchool> getSchools() { return setOf(SpellSchools.MANIPULATION); }

    @Override
    public String getBookDescription() {
        return "Briefly freezes a living target with Chronomancy, preserving its temporal immunities and fatigue. "
                + "Incoming damage is stored and released when stasis ends or its capacity is reached. "
                + "An active stasis is not refreshed. Without Chronomancy, applies Slowness instead. "
                + "Base duration: 3 seconds; maximum: 6 seconds. Ars owns casting and mana costs.";
    }

    @Override
    public void addAugmentDescriptions(Map<AbstractAugment, String> descriptions) {
        super.addAugmentDescriptions(descriptions);
        descriptions.put(AugmentAmplify.INSTANCE, "Raises native stasis capacity and level, or Slowness strength; maximum two.");
        descriptions.put(AugmentExtendTime.INSTANCE, "Adds one second by default, up to six seconds total before temporal resistance.");
        descriptions.put(AugmentDurationDown.INSTANCE, "Shortens the effect; minimum requested duration is one second.");
    }

    private record NativeBridge(Holder<MobEffect> effect, Method initialize, Method isImmune) {}
}
