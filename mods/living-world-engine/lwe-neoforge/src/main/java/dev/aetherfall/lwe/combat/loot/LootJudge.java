package dev.aetherfall.lwe.combat.loot;

import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.jetbrains.annotations.Nullable;

/**
 * O aventureiro olha o item achado na masmorra: para que serve (armadura de que parte, arma), quanto vale (proteção,
 * dano, encantamentos) e se tem maldição. Item com maldição não é vestido: vai para alguém tirar a maldição.
 */
public final class LootJudge {
    private LootJudge() {}

    /** Tem maldição (de ligação, de desaparecimento ou qualquer maldição de mod). */
    public static boolean cursed(ItemStack st) {
        ItemEnchantments e = st.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        for (var entry : e.entrySet()) if (entry.getKey().is(EnchantmentTags.CURSE)) return true;
        return false;
    }

    /** Tira todas as maldições do item (o mago da vila faz isso). Devolve se tirou alguma. */
    public static boolean purify(ItemStack st) {
        if (!cursed(st)) return false;
        EnchantmentHelper.updateEnchantments(st, m -> m.removeIf(h -> h.is(EnchantmentTags.CURSE)));
        return true;
    }

    /** Onde o item vai no corpo: parte da armadura, mão principal (arma) ou nulo (não é de vestir). */
    @Nullable
    public static EquipmentSlot slot(ItemStack st) {
        if (st.isEmpty()) return null;
        // Só armadura de gente (cabeça, peito, pernas, pés): armadura de cavalo e de lobo vai para o estoque.
        if (st.getItem() instanceof ArmorItem a)
            return a.getEquipmentSlot().getType() == EquipmentSlot.Type.HUMANOID_ARMOR ? a.getEquipmentSlot() : null;
        if (st.getItem() instanceof net.minecraft.world.item.ShieldItem) return EquipmentSlot.OFFHAND; // escudo na outra mão
        if (attr(st, EquipmentSlot.MAINHAND, true) > 1.5) return EquipmentSlot.MAINHAND; // arma: dá dano na mão
        return null;
    }

    /** Valor do item naquela parte: proteção (armadura) ou dano (arma), mais meio ponto por nível de encantamento. */
    public static double value(ItemStack st, EquipmentSlot slot) {
        if (st.isEmpty()) return 0;
        double v = attr(st, slot, slot == EquipmentSlot.MAINHAND);
        int levels = 0;
        for (var e : st.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY).entrySet())
            if (!e.getKey().is(EnchantmentTags.CURSE)) levels += e.getIntValue();
        return v + 0.5 * levels;
    }

    /** Vale trocar: o novo é melhor (com folga) e não tem maldição. */
    public static boolean better(ItemStack found, ItemStack current, EquipmentSlot slot) {
        if (found.isEmpty() || cursed(found)) return false;
        if (slot == EquipmentSlot.OFFHAND) // escudo: vale se a outra mão não tem escudo (ou o novo é encantado e o velho não)
            return !(current.getItem() instanceof net.minecraft.world.item.ShieldItem) || value(found, slot) > value(current, slot) + 0.25;
        return value(found, slot) > value(current, slot) + 0.25;
    }

    /** Soma dos atributos do item naquela parte: dano (arma) ou proteção e dureza (armadura). */
    static double attr(ItemStack st, EquipmentSlot slot, boolean weapon) {
        ItemAttributeModifiers mods = st.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        if (mods.modifiers().isEmpty()) mods = st.getItem().getDefaultAttributeModifiers(st);
        double[] sum = {0};
        mods.forEach(slot, (attr, mod) -> {
            if (weapon ? attr.is(Attributes.ATTACK_DAMAGE) : attr.is(Attributes.ARMOR) || attr.is(Attributes.ARMOR_TOUGHNESS))
                sum[0] += mod.amount();
        });
        return sum[0];
    }
}
