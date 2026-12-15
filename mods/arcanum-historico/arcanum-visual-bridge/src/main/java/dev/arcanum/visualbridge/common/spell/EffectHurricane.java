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
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentExtendTime;
import dev.arcanum.visualbridge.ArcanumVisualBridge;
import dev.arcanum.visualbridge.server.TornadoController;
import dev.arcanum.visualbridge.server.HurricaneSpellProfile;
import dev.arcanum.visualbridge.visual.SpellSemantics;
import dev.arcanum.visualbridge.visual.VisualProfiles;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.Set;

/** A normal Ars effect: the Ars resolver owns casting, modifiers and the one-time mana cost. */
public final class EffectHurricane extends AbstractEffect {
    public static final EffectHurricane INSTANCE = new EffectHurricane();

    private EffectHurricane() {
        super(ResourceLocation.fromNamespaceAndPath(ArcanumVisualBridge.MOD_ID, "glyph_hurricane"), "Hurricane");
    }

    @Override
    public void onResolve(HitResult hit, Level world, @NotNull LivingEntity shooter,
                          SpellStats stats, SpellContext context, SpellResolver resolver) {
        if (!(world instanceof ServerLevel level) || shooter == null || hit == null) return;
        Vec3 center = hit instanceof EntityHitResult entityHit
                ? entityHit.getEntity().position() : hit.getLocation();
        // Projectile casts already created their travelling field when the Ars
        // projectile joined. Deduplicate only that cast, so a second paid cast
        // from the same caster can use the configured per-caster field limit.
        if (TornadoController.hasFieldForCast(resolver)) return;
        HurricaneParameters parameters = HurricaneParameters.from(stats).forCaster(shooter);
        HurricaneSpellProfile profile = HurricaneSpellProfile.from(resolver.spell, shooter, level, resolver.spellContext);
        SpellSemantics semantics = SpellSemantics.classify(VisualProfiles.describe(resolver.spell));

        // Self/Touch/Underfoot create a centred field. A targeted cast travels
        // from shoulder height toward its resolved point and grows en route.
        String castForm = semantics.castForm();
        if ("ars_nouveau:glyph_self".equals(castForm)
                || "ars_nouveau:glyph_touch".equals(castForm)
                || "ars_nouveau:glyph_underfoot".equals(castForm)) {
            TornadoController.spawn(level, shooter, center, profile.elements(), profile.fireDurationTicks(), resolver,
                    parameters.power(), parameters.radius(), parameters.height(), parameters.duration());
            return;
        }

        Vec3 direction = center.subtract(shooter.position());
        if (direction.lengthSqr() < 1.0) direction = shooter.getLookAngle().scale(18);
        double distance = Math.min(40, direction.length());
        int travelTicks = Math.clamp((int) Math.ceil(distance / 0.70), 18, 64);
        Vec3 origin = shooter.position().add(0, shooter.getBbHeight() * 0.70, 0)
                .add(direction.normalize().scale(0.35));
        // This is presentation/field placement only; Ars still owns the hit,
        // damage, glyph resolution and single mana payment.
        TornadoController.spawnTraveling(level, shooter, origin, center, travelTicks, profile.elements(),
                profile.fireDurationTicks(), resolver, parameters.power(), parameters.radius(),
                parameters.height(), parameters.duration());
    }

    @Override
    public int getDefaultManaCost() { return 80; }

    @Override
    public SpellTier defaultTier() { return SpellTier.TWO; }

    @Override
    public @NotNull Set<AbstractAugment> getCompatibleAugments() {
        return augmentSetOf(AugmentAmplify.INSTANCE, AugmentDampen.INSTANCE,
                AugmentAOE.INSTANCE, AugmentExtendTime.INSTANCE);
    }

    @Override
    public @NotNull Set<SpellSchool> getSchools() { return setOf(SpellSchools.ELEMENTAL_AIR); }

    @Override
    public String getBookDescription() {
        return "Creates a persistent hurricane at the resolved target. Its rotating wind draws in and lifts "
                + "living entities and applies bounded forces to Sable structures. Uses the Ars casting method "
                + "and a single mana payment. Carries loose items and falling blocks too. Strength depends on effective weight; "
                + "the weakening outer edge allows escape. Base duration: 10 seconds; base radius: 3 blocks.";
    }

    @Override
    public void addAugmentDescriptions(Map<AbstractAugment, String> descriptions) {
        super.addAugmentDescriptions(descriptions);
        descriptions.put(AugmentAmplify.INSTANCE, "Increases hurricane strength.");
        descriptions.put(AugmentDampen.INSTANCE, "Reduces hurricane strength.");
        descriptions.put(AugmentAOE.INSTANCE, "Increases radius and height. Server settings control the increments.");
        descriptions.put(AugmentExtendTime.INSTANCE, "Adds five seconds by default; maximum total duration is bounded.");
    }
}
