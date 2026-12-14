package dev.arcanum.irons.robes.client;

import dev.arcanum.irons.robes.MageRobesComponents;
import dev.arcanum.irons.robes.item.MageRobeSchool;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Colored concept atlases retain their authored palette; explicit dyes select grayscale companions. */
public final class ConceptRobeMaterials {
    public record Material(ResourceLocation texture, int tint) { }

    public static boolean usesConcept(MageRobeSchool school) {
        return school == MageRobeSchool.NATURE || school == MageRobeSchool.ICE || school == MageRobeSchool.WIND;
    }

    public static boolean isDyed(MageRobeSchool school, ItemStack stack, String channel) {
        if (!usesConcept(school) || stack == null) return false;
        return switch (channel) {
            case "cloth" -> (stack.getOrDefault(MageRobesComponents.MAIN_TINT.get(), school.defaultTint()) & 0xFFFFFF)
                    != school.defaultTint();
            case "trim" -> (stack.getOrDefault(MageRobesComponents.DETAIL_TINT.get(), school.detailTint()) & 0xFFFFFF)
                    != school.detailTint();
            case "accessory" -> stack.getOrDefault(MageRobesComponents.ACCESSORY_TINT.get(), -1) != -1;
            case "fixed" -> false;
            default -> throw new IllegalArgumentException("Unknown concept color channel: " + channel);
        };
    }

    public static int tint(MageRobeSchool school, ItemStack stack, String channel) {
        if (!isDyed(school, stack, channel)) return 0xFFFFFF;
        return switch (channel) {
            case "cloth" -> stack.getOrDefault(MageRobesComponents.MAIN_TINT.get(), school.defaultTint());
            case "trim" -> stack.getOrDefault(MageRobesComponents.DETAIL_TINT.get(), school.detailTint());
            case "accessory" -> stack.getOrDefault(MageRobesComponents.ACCESSORY_TINT.get(), -1);
            default -> 0xFFFFFF;
        };
    }

    public static Material forBone(String name, MageRobeSchool school, ItemStack stack) {
        if (!name.startsWith("concept.")) return null;
        if (!usesConcept(school)) throw new IllegalArgumentException("Concept bone on a native robe: " + name);
        String[] parts = name.split("\\.", 4);
        if (parts.length != 4) throw new IllegalArgumentException("Malformed concept bone: " + name);
        String texture = switch (parts[2]) {
            case "cloth" -> "cloth";
            case "detail" -> "details";
            default -> throw new IllegalArgumentException("Unknown concept atlas: " + parts[2]);
        };
        boolean dyed = isDyed(school, stack, parts[1]);
        return new Material(ResourceLocation.fromNamespaceAndPath("arcanum",
                "textures/models/armor/concept/" + texture + (dyed ? "_gray" : "") + ".png"),
                tint(school, stack, parts[1]));
    }

    private ConceptRobeMaterials() { }
}
