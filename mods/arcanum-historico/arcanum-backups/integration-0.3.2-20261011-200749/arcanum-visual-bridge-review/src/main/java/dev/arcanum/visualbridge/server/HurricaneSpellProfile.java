package dev.arcanum.visualbridge.server;

import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.api.spell.SpellContext;
import com.hollingsworth.arsnouveau.api.spell.SpellStats;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectIgnite;
import dev.arcanum.visualbridge.visual.ElementalStyle;
import dev.arcanum.visualbridge.visual.SpellSemantics;
import dev.arcanum.visualbridge.visual.VisualProfiles;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;

/** Element mask and the actual Ars Ignite duration for one recipe. */
public record HurricaneSpellProfile(int elements, int fireDurationTicks, boolean hasIgnite) {
    public static HurricaneSpellProfile from(Spell spell, LivingEntity caster, ServerLevel level, SpellContext context) {
        if (spell == null || caster == null || level == null || context == null)
            return new HurricaneSpellProfile(ElementalStyle.WIND, 0, false);
        ElementalStyle style = ElementalStyle.fromElements(SpellSemantics.classify(VisualProfiles.describe(spell)).elements());
        int elements = style == null ? ElementalStyle.WIND : style.mask();
        boolean hasHurricane = false;
        int fireDurationTicks = 0;
        boolean hasIgnite = false;
        for (int index = 0; index < spell.size(); index++) {
            if (spell.get(index) == dev.arcanum.visualbridge.common.spell.EffectHurricane.INSTANCE) {
                hasHurricane = true;
                continue;
            }
            if (spell.get(index) != EffectIgnite.INSTANCE) continue;
            hasIgnite = true;
            SpellStats stats = new SpellStats.Builder().setAugments(spell.getAugments(index, caster))
                    .addItemsFromEntity(caster).build(EffectIgnite.INSTANCE, null, level, caster, context);
            fireDurationTicks = igniteDurationTicks(stats);
        }
        // Only Ars Ignite currently supplies the mechanics for Hurricane's fire layer.
        // Other elements keep their own Ars effect and do not silently recolor the field.
        if (hasHurricane) elements = ElementalStyle.WIND | (hasIgnite ? ElementalStyle.FIRE : 0);
        return new HurricaneSpellProfile(elements, fireDurationTicks, hasIgnite);
    }

    public static int igniteDurationTicks(SpellStats stats) {
        if (stats == null || EffectIgnite.INSTANCE.POTION_TIME == null || EffectIgnite.INSTANCE.EXTEND_TIME == null) return 0;
        double seconds = EffectIgnite.INSTANCE.POTION_TIME.get()
                + EffectIgnite.INSTANCE.EXTEND_TIME.get() * stats.getDurationMultiplier();
        // Match EffectIgnite's cast-to-seconds behavior, then convert to the entity's int fire ticks.
        int durationSeconds = Double.isFinite(seconds) ? (int) seconds : 0;
        long ticks = (long) durationSeconds * 20;
        return (int) Math.clamp(ticks, 0, Integer.MAX_VALUE);
    }
}
