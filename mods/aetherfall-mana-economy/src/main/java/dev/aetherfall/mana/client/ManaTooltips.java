package dev.aetherfall.mana.client;

import dev.aetherfall.mana.ManaConfig;
import dev.aetherfall.mana.ManaEconomy;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.registries.MobEffectRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.LingeringPotionItem;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.SplashPotionItem;
import net.minecraft.world.item.alchemy.PotionContents;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

import java.util.List;

/** Short corrections for effects whose native description predates this economy. */
public final class ManaTooltips {
    public static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ManaTooltips::tooltip);
    }

    public static void tooltip(ItemTooltipEvent event) {
        if (ManaEconomy.BASELINE) return;
        append(event.getItemStack(), event.getToolTip());
    }

    /** Public for the isolated client acceptance addon; does not mutate the item. */
    public static void append(ItemStack stack, List<Component> lines) {
        var contents = stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        double total = 0, first = -1;
        boolean gluttony = false;
        for (var effect : contents.getAllEffects()) {
            if (effect.getEffect().is(MobEffectRegistry.INSTANT_MANA.getKey())) {
                double amount = amount(effect.getAmplifier());
                total += amount;
                if (first < 0) first = amount;
            }
            if (effect.getEffect().is(MobEffectRegistry.GLUTTONY.getKey())) gluttony = true;
        }
        if (first >= 0 && stack.getItem() instanceof PotionItem) {
            if (stack.getItem() instanceof LingeringPotionItem) {
                add(lines, "tooltip.aetherfall_mana.potion_cloud", number(first * 0.5));
                add(lines, "tooltip.aetherfall_mana.cloud_once");
            } else if (stack.getItem() instanceof SplashPotionItem) {
                add(lines, "tooltip.aetherfall_mana.potion_splash", number(total));
            } else {
                add(lines, "tooltip.aetherfall_mana.potion", number(total));
            }
        }

        String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        if (itemId.equals("chronomancy:hourglass_of_focus")) {
            // The native curio may render its translated line as styled literal text.
            String nativeKey = "item.chronomancy.hourglass_of_focus.effect";
            String nativeText = Component.translatable(nativeKey).getString().replace("|", "");
            lines.removeIf(line -> translation(line, nativeKey) || line.getString().equals(nativeText));
            add(lines, "tooltip.aetherfall_mana.hourglass_disabled");
        }

        if (gluttony || containsGluttony(stack)) add(lines, "tooltip.aetherfall_mana.gluttony_disabled");
        if (hasRegen(stack, lines)) {
            add(lines, "tooltip.aetherfall_mana.regen_legacy", duration(normalSeconds()));
        }
    }

    private static boolean hasRegen(ItemStack stack, List<Component> lines) {
        if (lines.stream().anyMatch(line -> translation(line, AttributeRegistry.MANA_REGEN.get().getDescriptionId()))) return true;
        // ItemStack includes NeoForge's modifier event, covering native and dynamically added equipment modifiers.
        return stack.getAttributeModifiers().modifiers().stream()
                .anyMatch(entry -> entry.attribute().is(AttributeRegistry.MANA_REGEN.getKey()) && entry.modifier().amount() != 0);
    }

    private static boolean containsGluttony(ItemStack stack) {
        if (!ISpellContainer.isSpellContainer(stack)) return false;
        var spells = ISpellContainer.get(stack);
        for (int i = 0, count = Math.clamp(spells.getMaxSpellCount(), 0, 256); i < count; i++) {
            var data = spells.getSpellAtIndex(i);
            if (data != null && data.getLevel() > 0 && data.getSpell().getSpellId().equals("irons_spellbooks:gluttony")) return true;
        }
        return false;
    }

    private static boolean translation(Component line, String key) {
        if (line.getContents() instanceof TranslatableContents translated) {
            if (translated.getKey().equals(key)) return true;
            for (Object argument : translated.getArgs()) {
                if (argument instanceof Component component && translation(component, key)) return true;
            }
        }
        return line.getSiblings().stream().anyMatch(sibling -> translation(sibling, key));
    }

    private static double amount(int amplifier) {
        int level = Math.clamp(amplifier, 0, 3);
        try {
            return switch (level) {
                case 0 -> ManaConfig.POTION_I.get(); case 1 -> ManaConfig.POTION_II.get();
                case 2 -> ManaConfig.POTION_III.get(); default -> ManaConfig.POTION_IV.get();
            };
        } catch (IllegalStateException notConnected) { return (level + 1) * 2; }
    }

    private static double normalSeconds() {
        try { return ManaConfig.FULL_SECONDS.get(); }
        catch (IllegalStateException notConnected) { return 28_800; }
    }

    private static String number(double value) {
        return value == Math.rint(value) ? Long.toString((long) value) : Double.toString(value);
    }

    private static String duration(double seconds) {
        long minutes = Math.max(0, Math.round(seconds / 60));
        return minutes % 60 == 0 ? minutes / 60 + " h" : minutes / 60 + " h " + minutes % 60 + " min";
    }

    private static void add(List<Component> lines, String key, Object... arguments) {
        if (lines.stream().noneMatch(line -> translation(line, key)))
            lines.add(Component.translatable(key, arguments).withStyle(ChatFormatting.AQUA));
    }

    private ManaTooltips() {}
}
