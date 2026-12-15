package dev.arcanum.visualbridge.client;

import com.hollingsworth.arsnouveau.api.registry.GlyphRegistry;
import com.hollingsworth.arsnouveau.common.items.Glyph;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Map;
import java.util.function.Supplier;

/** Maps passive-tree themes to the actual Ars glyph item sprites loaded at runtime. */
public final class SkillTreeIconRenderer {
    private static final Map<String, String> GLYPHS = Map.ofEntries(
            Map.entry("arcanum_core", "self"),
            Map.entry("arcanum_agility", "leap"),
            Map.entry("arcanum_weapons", "harm"),
            Map.entry("arcanum_schools", "amplify"),
            Map.entry("arcanum_wind_control", "wind_shear"),
            Map.entry("arcanum_element_arcane", "projectile"),
            Map.entry("arcanum_element_earth", "crush"),
            Map.entry("arcanum_element_fire", "ignite"),
            Map.entry("arcanum_element_gravity", "gravity"),
            Map.entry("arcanum_element_holy", "heal"),
            Map.entry("arcanum_element_ice", "freeze"),
            Map.entry("arcanum_element_lightning", "lightning"),
            Map.entry("arcanum_element_nature", "grow"),
            Map.entry("arcanum_element_necromancy", "summon_undead"),
            Map.entry("arcanum_element_summoning", "summon_vex"),
            Map.entry("arcanum_element_time", "delay"),
            Map.entry("arcanum_element_void", "wither"),
            Map.entry("arcanum_element_water", "conjure_water"),
            Map.entry("arcanum_element_wind", "gust")
    );

    private static final Map<String, Integer> COLORS = Map.ofEntries(
            Map.entry("arcanum_core", 0xFFB78CFF),
            Map.entry("arcanum_agility", 0xFF74D8B3),
            Map.entry("arcanum_weapons", 0xFFD7B477),
            Map.entry("arcanum_schools", 0xFFAC83F2),
            Map.entry("arcanum_wind_control", 0xFF91E4E9),
            Map.entry("arcanum_element_arcane", 0xFFB78CFF),
            Map.entry("arcanum_element_earth", 0xFFB18A5A),
            Map.entry("arcanum_element_fire", 0xFFFF7048),
            Map.entry("arcanum_element_gravity", 0xFF8B78C8),
            Map.entry("arcanum_element_holy", 0xFFFFE27A),
            Map.entry("arcanum_element_ice", 0xFF76D9F4),
            Map.entry("arcanum_element_lightning", 0xFFFFE34F),
            Map.entry("arcanum_element_nature", 0xFF78D46E),
            Map.entry("arcanum_element_necromancy", 0xFF9D83C4),
            Map.entry("arcanum_element_summoning", 0xFF6FB8A2),
            Map.entry("arcanum_element_time", 0xFFD6B06A),
            Map.entry("arcanum_element_void", 0xFF9674C8),
            Map.entry("arcanum_element_water", 0xFF579EED),
            Map.entry("arcanum_element_wind", 0xFF9FE6D1)
    );

    private SkillTreeIconRenderer() {}

    public static boolean isArcanumTree(ResourceLocation id) {
        return id != null && "arcanum_visual_bridge".equals(id.getNamespace()) && GLYPHS.containsKey(id.getPath());
    }

    public static ItemStack glyphStack(ResourceLocation treeId) {
        if (!isArcanumTree(treeId)) return ItemStack.EMPTY;
        ResourceLocation glyphId = ResourceLocation.fromNamespaceAndPath("ars_nouveau", "glyph_" + GLYPHS.get(treeId.getPath()));
        Supplier<Glyph> glyphSupplier = GlyphRegistry.getGlyphItemMap().get(glyphId);
        if (glyphSupplier != null) {
            Glyph glyph = glyphSupplier.get();
            if (glyph != null && glyph != Items.AIR) return new ItemStack(glyph);
        }

        var item = BuiltInRegistries.ITEM.get(glyphId);
        return item == Items.AIR ? new ItemStack(Items.AIR) : new ItemStack(item);
    }

    public static int color(ResourceLocation treeId) {
        return isArcanumTree(treeId) ? COLORS.getOrDefault(treeId.getPath(), 0xFFB78CFF) : 0xFFB78CFF;
    }

    public static Position position(ResourceLocation treeId, int width, int height) {
        String path = treeId.getPath();
        boolean element = path.startsWith("arcanum_element_");
        int ringIndex;
        int ringCount;
        double radius;

        if (element) {
            ringIndex = switch (path) {
                case "arcanum_element_arcane" -> 0;
                case "arcanum_element_earth" -> 1;
                case "arcanum_element_fire" -> 2;
                case "arcanum_element_gravity" -> 3;
                case "arcanum_element_holy" -> 4;
                case "arcanum_element_ice" -> 5;
                case "arcanum_element_lightning" -> 6;
                case "arcanum_element_nature" -> 7;
                case "arcanum_element_necromancy" -> 8;
                case "arcanum_element_summoning" -> 9;
                case "arcanum_element_time" -> 10;
                case "arcanum_element_void" -> 11;
                case "arcanum_element_water" -> 12;
                case "arcanum_element_wind" -> 13;
                default -> -1;
            };
            ringCount = 14;
            radius = Math.max(24.0, Math.min(width * 0.32, height * 0.36));
        } else {
            ringIndex = switch (path) {
                case "arcanum_core" -> 0;
                case "arcanum_agility" -> 1;
                case "arcanum_weapons" -> 2;
                case "arcanum_schools" -> 3;
                case "arcanum_wind_control" -> 4;
                default -> -1;
            };
            ringCount = 5;
            radius = Math.max(12.0, Math.min(width * 0.15, height * 0.18));
        }

        if (ringIndex < 0) return new Position((width - 19) / 2, (height - 19) / 2);
        double angle = -Math.PI / 2.0 + 2.0 * Math.PI * ringIndex / ringCount;
        int x = (int) Math.round(width / 2.0 + Math.cos(angle) * radius - 9.5);
        int y = (int) Math.round(height / 2.0 + Math.sin(angle) * radius - 9.5);
        x = Math.max(0, Math.min(width - 19, x));
        y = Math.max(0, Math.min(height - 19, y));
        return new Position(x, y);
    }

    public record Position(int x, int y) {}
}
