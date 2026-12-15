package dev.arcanum.visualbridge.progression;

import com.hollingsworth.arsnouveau.api.event.MaxManaCalcEvent;
import com.hollingsworth.arsnouveau.api.event.SpellCostCalcEvent;
import com.hollingsworth.arsnouveau.api.event.ManaRegenCalcEvent;
import com.hollingsworth.arsnouveau.api.event.SpellCastEvent;
import com.hollingsworth.arsnouveau.api.perk.PerkAttributes;
import com.hollingsworth.arsnouveau.setup.config.ServerConfig;
import dev.arcanum.visualbridge.ArcanumVisualBridge;
import dev.arcanum.visualbridge.visual.GlyphNode;
import dev.arcanum.visualbridge.visual.SpellSemantics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;

public final class ManaIntegration {
    private static final ResourceLocation BIRTH = ResourceLocation.fromNamespaceAndPath(ArcanumVisualBridge.MOD_ID, "birth_mana");
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void maximum(MaxManaCalcEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        ManaOrigin origin = ManaOrigins.get(player.getServer()).ensure(player.getUUID());
        if (!origin.hasMana()) { event.setMax(0); return; }
        var attribute = player.getAttribute(PerkAttributes.MAX_MANA);
        if (attribute == null) return;
        double amount = origin.birthMana() - ServerConfig.INIT_MAX_MANA.get();
        var existing = attribute.getModifier(BIRTH);
        double before = attribute.getValue();
        if (existing == null || existing.amount() != amount) {
            attribute.removeModifier(BIRTH);
            attribute.addTransientModifier(new AttributeModifier(BIRTH, amount, AttributeModifier.Operation.ADD_VALUE));
        }
        // Ars' attribute clamps at 10,000. Calculate its actual modifiers before that clamp,
        // then correct this fresh event once, preserving other listeners and familiar reserves.
        double additive = attribute.getBaseValue();
        for (var modifier : attribute.getModifiers()) if (modifier.operation() == AttributeModifier.Operation.ADD_VALUE) additive += modifier.amount();
        double result = additive;
        for (var modifier : attribute.getModifiers()) if (modifier.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_BASE) result += additive * modifier.amount();
        for (var modifier : attribute.getModifiers()) if (modifier.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL) result *= 1 + modifier.amount();
        event.setMax((int) Math.clamp(Math.round(event.getMax() + result - before), 1L, (long) ManaOrigin.MAX_SAFE_MANA));
    }
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void regeneration(ManaRegenCalcEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !ManaOrigins.get(player.getServer()).ensure(player.getUUID()).hasMana())
            event.setRegen(0);
    }
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void cast(SpellCastEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !ManaOrigins.get(player.getServer()).ensure(player.getUUID()).hasMana())
            event.setCanceled(true);
    }
    @SubscribeEvent public static void preview(SpellCostCalcEvent.Pre event) { discount(event); }
    @SubscribeEvent public static void expenditure(SpellCostCalcEvent.Post event) { discount(event); }
    private static void discount(SpellCostCalcEvent event) {
        if (!(event.context.getUnwrappedCaster() instanceof ServerPlayer player)) return;
        var descriptor = dev.arcanum.visualbridge.visual.VisualProfiles.describe(event.context.getSpell());
        var semantics = SpellSemantics.classify(descriptor);
        var elements = semantics.unknownGlyphs().isEmpty() ? semantics.elements() : java.util.Set.<dev.arcanum.visualbridge.visual.GlyphSemantics.Element>of();
        ManaOrigin origin = ManaOrigins.get(player.getServer()).ensure(player.getUUID());
        double elemental = elements.stream().mapToDouble(element -> BridgeAttributes.value(player,
                BridgeAttributes.ELEMENT_EFFICIENCY.get(element), 0)).max().orElse(0);
        double affinity = elements.contains(origin.affinity()) ? ManaConfig.AFFINITY_DISCOUNT.get() : 0;
        double multiplier = ManaCostPolicy.multiplierFor(descriptor.recipe().stream().map(GlyphNode::id).toList(),
                ManaConfig.RECIPE_COST_MULTIPLIERS.get(), ManaConfig.CAST_COST_MULTIPLIER.get());
        // Pre checks sufficiency; Post starts again from Ars' original recipe/equipment cost.
        // Change only the event value. Ars remains responsible for the successful cast's debit.
        event.currentCost = ManaRules.configuredCost(event.currentCost,
                BridgeAttributes.value(player, BridgeAttributes.MANA_EFFICIENCY, 0), elemental, affinity,
                ManaConfig.MAX_DISCOUNT.get(), multiplier);
    }
    private ManaIntegration() {}
}
