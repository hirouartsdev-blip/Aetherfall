package com.iafenvoy.iceandfire.entity.ai;

import com.iafenvoy.iceandfire.item.DragonEggItem;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.entity.player.PlayerEntity;

public final class HiroMineralResonance {
    private HiroMineralResonance() {}

    public static final int WARNING = 320;
    public static final int DANGEROUS = 640;
    public static final int BEACON = 1500;

    public static int scoreStack(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 0;
        Item item = stack.getItem();
        int count = stack.getCount();

        // Normal industry resources intentionally do not count: iron, copper, gold,
        // coal, redstone and lapis. This system is about excessive rare-hoard pressure.
        if (item == Items.DIAMOND) return count;
        if (item == Items.DIAMOND_BLOCK) return 9 * count;
        if (item == Items.DIAMOND_ORE || item == Items.DEEPSLATE_DIAMOND_ORE) return 2 * count;
        if (item == Items.NETHERITE_SCRAP) return 8 * count;
        if (item == Items.ANCIENT_DEBRIS) return 8 * count;
        if (item == Items.NETHERITE_INGOT) return 16 * count;
        if (item == Items.NETHERITE_BLOCK) return 144 * count;
        if (item instanceof DragonEggItem) return 250 * count;

        String id = Registries.ITEM.getId(item).toString();
        if (id.contains("dragon") && (id.contains("heart") || id.contains("blood") || id.contains("scale") || id.contains("egg"))) return 5 * count;
        return 0;
    }

    public static int scoreInventory(Inventory inventory) {
        if (inventory == null) return 0;
        int score = 0;
        for (int i = 0; i < inventory.size(); i++) score += scoreStack(inventory.getStackInSlot(i));
        return score;
    }

    public static int scorePlayerInventory(PlayerEntity player) {
        if (player == null) return 0;
        int score = 0;
        for (int i = 0; i < player.getInventory().size(); i++) score += scoreStack(player.getInventory().getStackInSlot(i));
        return score;
    }

    public static boolean isDangerous(int score) {
        return score >= DANGEROUS;
    }

    public static boolean isBeacon(int score) {
        return score >= BEACON;
    }

    public static String levelName(int score) {
        if (score >= BEACON) return "farol de tesouro";
        if (score >= DANGEROUS) return "ressonancia perigosa";
        if (score >= WARNING) return "cheiro mineral";
        return "normal";
    }
}
