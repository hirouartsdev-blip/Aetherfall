package dev.aetherfall.impact;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;

/** A datapack-extensible allow list instead of treating every spell projectile as a physical hit. */
public final class PhysicalImpactSources {
    public static final TagKey<DamageType> PHYSICAL_IMPACTS = TagKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath("aetherfall_impact_balance", "physical_impacts"));

    public static boolean accepts(DamageSource source) {
        return source.is(PHYSICAL_IMPACTS)
                && !source.is(DamageTypeTags.IS_FIRE)
                && !source.is(DamageTypeTags.IS_LIGHTNING)
                && !source.is(DamageTypes.MAGIC)
                && !source.is(DamageTypes.INDIRECT_MAGIC)
                && !source.is(DamageTypes.WITHER)
                && !source.is(DamageTypes.STARVE)
                && !source.is(DamageTypes.DROWN)
                && !source.is(DamageTypes.FREEZE);
    }

    public static boolean isFall(DamageSource source) {
        return source.is(DamageTypes.FALL);
    }

    private PhysicalImpactSources() {}
}
