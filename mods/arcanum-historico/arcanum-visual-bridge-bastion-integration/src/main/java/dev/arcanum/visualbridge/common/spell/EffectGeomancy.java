package dev.arcanum.visualbridge.common.spell;

import com.hollingsworth.arsnouveau.api.spell.*;
import com.hollingsworth.arsnouveau.common.spell.augment.*;
import dev.arcanum.visualbridge.ArcanumVisualBridge;
import dev.arcanum.visualbridge.server.BastionController;
import dev.arcanum.visualbridge.server.GeomancyController;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.NotNull;
import java.util.Set;
import java.util.Map;

/** Native Ars effects; Grounding executes only a complete, explicitly compatible control block. */
public final class EffectGeomancy extends AbstractEffect implements IDamageEffect {
    public enum Role { GROUNDING, FAULT, UPLIFT, FRACTURE, STONE_SPIRES, BASTION }
    public static final EffectGeomancy GROUNDING = new EffectGeomancy(Role.GROUNDING, "Grounding", 10);
    public static final EffectGeomancy FAULT = new EffectGeomancy(Role.FAULT, "Fault", 15);
    public static final EffectGeomancy UPLIFT = new EffectGeomancy(Role.UPLIFT, "Uplift", 15);
    public static final EffectGeomancy FRACTURE = new EffectGeomancy(Role.FRACTURE, "Fracture", 30);
    public static final EffectGeomancy STONE_SPIRES = new EffectGeomancy(Role.STONE_SPIRES, "Stone Spires", 35);
    public static final EffectGeomancy BASTION = new EffectGeomancy(Role.BASTION, "Bastion", 35);
    public final Role role;
    private final int cost;
    private EffectGeomancy(Role role, String name, int cost) {
        super(ResourceLocation.fromNamespaceAndPath(ArcanumVisualBridge.MOD_ID,
                "glyph_" + role.name().toLowerCase(java.util.Locale.ROOT)), name);
        this.role = role;
        this.cost = cost;
    }
    @Override public void onResolve(HitResult hit, Level world, @NotNull LivingEntity caster,
                                    SpellStats stats, SpellContext context, SpellResolver resolver) {
        if (role != Role.GROUNDING || !(world instanceof ServerLevel level) || caster == null) return;
        var plan = GeomancyRecipe.compile(resolver.spell).orElse(null);
        if (plan == null || context.getCurrentIndex() - 1 != plan.groundingIndex()) return;
        // Skip precisely this compiled block. Never cancel the complete spell or restart its resolver.
        context.setCurrentIndex(plan.endExclusive());
        if (plan.action() == BASTION) BastionController.start(level, caster, hit, resolver, plan);
        else GeomancyController.start(level, caster, hit, resolver, plan);
    }
    @Override public int getDefaultManaCost() { return cost; }
    @Override public SpellTier defaultTier() { return role == Role.GROUNDING ? SpellTier.ONE : SpellTier.TWO; }
    @Override public @NotNull Set<SpellSchool> getSchools() { return setOf(SpellSchools.ELEMENTAL_EARTH); }
    @Override public @NotNull Set<AbstractAugment> getCompatibleAugments() {
        // Ars calls this override from its superclass constructor, before our fields are assigned.
        return switch (roleAtConstruction()) {
            case GROUNDING -> augmentSetOf();
            case FAULT -> augmentSetOf(AugmentAOE.INSTANCE, AugmentAccelerate.INSTANCE, AugmentDecelerate.INSTANCE);
            case UPLIFT -> augmentSetOf(AugmentAOE.INSTANCE);
            case FRACTURE, STONE_SPIRES -> augmentSetOf(AugmentAmplify.INSTANCE, AugmentDampen.INSTANCE, AugmentAOE.INSTANCE);
            case BASTION -> augmentSetOf(AugmentExtendTime.INSTANCE, AugmentAOE.INSTANCE,
                    AugmentAmplify.INSTANCE, AugmentDampen.INSTANCE);
        };
    }
    private Role roleAtConstruction() {
        return role != null ? role : Role.valueOf(getRegistryName().getPath().substring(6).toUpperCase(java.util.Locale.ROOT));
    }
    @Override public void addAugmentDescriptions(Map<AbstractAugment, String> descriptions) {
        super.addAugmentDescriptions(descriptions);
        descriptions.put(AugmentAOE.INSTANCE, switch (roleAtConstruction()) {
            case FAULT -> "Widens only the travelling ground path.";
            case UPLIFT -> "Increases bounded stone geometry height, not damage or resistance.";
            case FRACTURE -> "Enlarges only the terminal pressure wave.";
            case STONE_SPIRES -> "Changes spacing between three spikes within the configured cap.";
            case BASTION -> "Widens only the temporary barrier within the configured cap.";
            default -> "No area modifier is supported.";
        });
        descriptions.put(AugmentAccelerate.INSTANCE, "Speeds up the bounded ground propagation, not damage.");
        descriptions.put(AugmentDecelerate.INSTANCE, "Slows the bounded ground propagation.");
        if (roleAtConstruction() == Role.BASTION) {
            descriptions.put(AugmentExtendTime.INSTANCE, "Extends only Bastion's finite lifetime within the server limit.");
            descriptions.put(AugmentAmplify.INSTANCE, "Increases barrier resistance within the configured cap; deals no damage.");
            descriptions.put(AugmentDampen.INSTANCE, "Reduces barrier resistance; deals no damage.");
        }
    }
    @Override public String getBookDescription() {
        return switch (role) {
            case GROUNDING -> "Anchors one compatible ground action. Follow with Fault + Fracture, Uplift + Stone Spires, or Underfoot + Grounding + Uplift + Bastion. Requires a loaded solid surface.";
            case FAULT -> "Propagates Fracture over a bounded ground path. AOE widens the path; acceleration changes travel timing, not damage.";
            case UPLIFT -> "Raises Stone Spires or Bastion from marked ground. AOE increases bounded geometry height, not damage or barrier resistance.";
            case FRACTURE -> "Ends Grounding + Fault with a travelling basalt fracture. Each creature can receive one main hit per action. AOE affects only the final wave.";
            case STONE_SPIRES -> "Ends Grounding + Uplift with three staggered stone spikes. Amplify changes damage; AOE changes spacing. One hit per creature for the complete action.";
            case BASTION -> "Ends Underfoot + Grounding + Uplift with a temporary crescent of solid stone plates. Extend Time prolongs only the barrier; AOE widens it; Amplify and Dampen change its bounded resistance, not damage. Requires loaded solid ground and free space.";
        };
    }
}
