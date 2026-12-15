package daripher.skilltree.client.widget;

import daripher.skilltree.client.screen.SkillTreeScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.NotNull;

import java.util.Map;

public class SkillTreeSelectionButton extends Button {
    private record TreeIcon(String item, int color, String art) {}

    // Optional Arcanum artwork falls back to registered items when its resource is absent.
    private static final Map<String, TreeIcon> ARCANUM_ICONS = Map.ofEntries(
            Map.entry("arcanum_core", new TreeIcon("minecraft:golden_apple", 0xDB8F94, "health")),
            Map.entry("arcanum_agility", new TreeIcon("minecraft:leather_boots", 0xC9C77E, "movement")),
            Map.entry("arcanum_weapons", new TreeIcon("minecraft:iron_sword", 0xDCA979, "attack")),
            Map.entry("arcanum_schools", new TreeIcon("ars_nouveau:source_gem", 0x9CABEB, "schools")),
            Map.entry("arcanum_wind_control", new TreeIcon("minecraft:feather", 0xBDE0E4, "wind_control")),
            Map.entry("arcanum_element_fire", new TreeIcon("minecraft:fire_charge", 0xE57357, "fire")),
            Map.entry("arcanum_element_ice", new TreeIcon("minecraft:blue_ice", 0x83CFF3, "ice")),
            Map.entry("arcanum_element_nature", new TreeIcon("minecraft:wheat_seeds", 0x88BD70, "nature")),
            Map.entry("arcanum_element_wind", new TreeIcon("minecraft:feather", 0xD7E6EF, "wind")),
            Map.entry("arcanum_element_water", new TreeIcon("minecraft:water_bucket", 0x64ACDD, "water")),
            Map.entry("arcanum_element_holy", new TreeIcon("minecraft:golden_apple", 0xE4CF77, "holy")),
            Map.entry("arcanum_element_void", new TreeIcon("minecraft:ender_pearl", 0xB994DD, "void")),
            Map.entry("arcanum_element_lightning", new TreeIcon("minecraft:trident", 0xE5DC6D, "lightning")),
            Map.entry("arcanum_element_earth", new TreeIcon("minecraft:clay_ball", 0xBD9671, "earth")),
            Map.entry("arcanum_element_gravity", new TreeIcon("minecraft:black_dye", 0x9F9BAD, "gravity")),
            Map.entry("arcanum_element_summoning", new TreeIcon("minecraft:egg", 0xA5D19C, "summoning")),
            Map.entry("arcanum_element_necromancy", new TreeIcon("minecraft:bone", 0xC4C2B1, "necromancy")),
            Map.entry("arcanum_element_arcane", new TreeIcon("minecraft:enchanted_book", 0xB7A1EA, "arcane")),
            Map.entry("arcanum_element_time", new TreeIcon("minecraft:clock", 0xDABCF1, "time")));

    private final ResourceLocation skillTreeId;
    private final TreeIcon arcanumIcon;
    private final ItemStack iconStack;
    private final ResourceLocation arcanumArt;

    public SkillTreeSelectionButton(int x, int y, int width, int height, ResourceLocation skillTreeId) {
        super(x, y, width, height, Component.translatable(skillTreeId.toString()));
        setPressFunc(b -> onPress(skillTreeId));
        this.skillTreeId = skillTreeId;
        arcanumIcon = skillTreeId.getNamespace().equals("arcanum_visual_bridge")
                ? ARCANUM_ICONS.get(skillTreeId.getPath()) : null;
        arcanumArt = arcanumIcon == null ? null : ResourceLocation.fromNamespaceAndPath("arcanum",
                "textures/skill_tree/icons/" + arcanumIcon.art() + ".png");
        if (arcanumIcon != null) {
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(arcanumIcon.item()));
            iconStack = new ItemStack(item == Items.AIR ? Items.BOOK : item);
        } else {
            iconStack = ItemStack.EMPTY;
        }
    }

    private static void onPress(ResourceLocation skillTreeId) {
        getMinecraft().setScreen(new SkillTreeScreen(skillTreeId));
    }

    protected void renderBackground(@NotNull GuiGraphics graphics) {
        if (arcanumIcon != null) {
            int x = getX();
            int y = getY();
            int border = 0xFF000000 | arcanumIcon.color();
            graphics.fill(x, y, x + width, y + height, border);
            graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1,
                    isHoveredOrFocused() ? 0xFF35334C : 0xFF191B2D);
            if (isHoveredOrFocused()) {
                graphics.fill(x + 1, y, x + width - 1, y + 1, 0xFFF4EAD6);
            }
            int iconX = x + (width - 16) / 2;
            int iconY = y + (height - 16) / 2;
            if (getMinecraft().getResourceManager().getResource(arcanumArt).isPresent()) {
                graphics.blit(arcanumArt, iconX, iconY, 16, 16, 0, 0, 32, 32, 32, 32);
            } else {
                graphics.renderItem(iconStack, iconX, iconY);
            }
            return;
        }
        String texturesFolder = "textures/icons/skill_tree/";
        ResourceLocation texture = skillTreeId.withPrefix(texturesFolder).withSuffix(".png");
        int v = getTextureVariant() * 19;
        graphics.blit(texture, getX(), getY(), 0, v, width, height, 19, 57);
    }

    protected void renderText(@NotNull GuiGraphics graphics) {
    }

    private static Minecraft getMinecraft() {
        return Minecraft.getInstance();
    }
}
