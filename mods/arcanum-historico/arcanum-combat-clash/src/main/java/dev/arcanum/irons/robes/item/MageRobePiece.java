package dev.arcanum.irons.robes.item;

import net.minecraft.world.item.ArmorItem;

public enum MageRobePiece {
    HAT(ArmorItem.Type.HELMET, "hat"),
    ROBE(ArmorItem.Type.CHESTPLATE, "chestplate"),
    LEGGINGS(ArmorItem.Type.LEGGINGS, "leggings"),
    BOOTS(ArmorItem.Type.BOOTS, "boots");

    private final ArmorItem.Type armorType;
    private final String path;

    MageRobePiece(ArmorItem.Type armorType, String path) {
        this.armorType = armorType;
        this.path = path;
    }

    public ArmorItem.Type armorType() { return armorType; }
    public String path() { return path; }
}
