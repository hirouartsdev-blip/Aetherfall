package dev.arcanum.visualbridge.common.spell;

import com.hollingsworth.arsnouveau.api.spell.AbstractAugment;
import com.hollingsworth.arsnouveau.api.spell.AbstractEffect;
import com.hollingsworth.arsnouveau.api.spell.SpellContext;
import com.hollingsworth.arsnouveau.api.spell.SpellResolver;
import com.hollingsworth.arsnouveau.api.spell.SpellSchool;
import com.hollingsworth.arsnouveau.api.spell.SpellSchools;
import com.hollingsworth.arsnouveau.api.spell.SpellStats;
import com.hollingsworth.arsnouveau.api.spell.SpellTier;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentAOE;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentAmplify;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentDampen;
import java.util.Map;
import dev.arcanum.visualbridge.ArcanumVisualBridge;
import dev.arcanum.visualbridge.sustained.SustainedController;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.NotNull;
import java.util.Set;

/** Sustained Self/Touch effect; the server owns admission, mana and every interception. */
public final class EffectWindWard extends AbstractEffect {
    public static final EffectWindWard INSTANCE = new EffectWindWard();
    private EffectWindWard() {
        super(ResourceLocation.fromNamespaceAndPath(ArcanumVisualBridge.MOD_ID, "glyph_wind_ward"), "Wind Ward");
    }
    @Override public void onResolve(HitResult hit, Level world, @NotNull LivingEntity shooter,
                                    SpellStats stats, SpellContext context, SpellResolver resolver) {
        if (!world.isClientSide && shooter instanceof ServerPlayer player)
            SustainedController.resolveNativeWard(player, context);
    }
    @Override public int getDefaultManaCost() { return 20; }
    @Override public SpellTier defaultTier() { return SpellTier.ONE; }
    @Override public @NotNull Set<AbstractAugment> getCompatibleAugments() {
        return augmentSetOf(AugmentAOE.INSTANCE, AugmentAmplify.INSTANCE, AugmentDampen.INSTANCE);
    }
    @Override public @NotNull Set<SpellSchool> getSchools() { return setOf(SpellSchools.ELEMENTAL_AIR, SpellSchools.ABJURATION); }
    @Override public void addAugmentDescriptions(Map<AbstractAugment, String> descriptions) {
        super.addAugmentDescriptions(descriptions);
        descriptions.put(AugmentAOE.INSTANCE, "Expands the wind sphere's protected area.");
        descriptions.put(AugmentAmplify.INSTANCE, "Strengthens the ward's interception and falling protection.");
        descriptions.put(AugmentDampen.INSTANCE, "Reduces the ward's radius and protection strength.");
    }
    @Override public String getBookDescription() {
        return "Hold normal spellbook use with Self or Touch to sustain a wind sphere. Touch locks a player "
                + "selected by the server at activation. Players admitted at activation remain sheltered only "
                + "while inside. Deflects supported incoming projectiles, blocks external melee attacks and "
                + "slows admitted players' falls. Consumes Ars mana continuously and again for each intercepted attack.";
    }
}
