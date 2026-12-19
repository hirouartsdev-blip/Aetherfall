package daripher.skilltree.client.screen;

import daripher.skilltree.client.widget.SkillTreeSelectionButton;
import daripher.skilltree.data.reloader.SkillTreesReloader;
import daripher.skilltree.skill.PassiveSkillTree;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Comparator;

public class SkillTreeSelectionScreen extends Screen {
    public static final int BUTTONS_SIZE = 19;
    public static final int BUTTONS_SPACING = 5;

    public SkillTreeSelectionScreen() {
        super(Component.empty());
    }

    @Override
    protected void init() {
        clearWidgets();
        addSkillTreeButtons();
    }

    private void addSkillTreeButtons() {
        List<PassiveSkillTree> skillTrees = getNonEmptySkillTrees();
        int buttonCount = skillTrees.size();
        int columns = Math.max(1, Math.min(6, (width - 40) / (BUTTONS_SIZE + BUTTONS_SPACING)));
        int rows = (buttonCount + columns - 1) / columns;
        int gridHeight = rows * BUTTONS_SIZE + Math.max(0, rows - 1) * BUTTONS_SPACING;
        int top = (height - gridHeight) / 2;
        for (int index = 0; index < buttonCount; index++) {
            int row = index / columns;
            int rowCount = Math.min(columns, buttonCount - row * columns);
            int rowWidth = rowCount * BUTTONS_SIZE + (rowCount - 1) * BUTTONS_SPACING;
            int x = (width - rowWidth) / 2 + (index % columns) * (BUTTONS_SIZE + BUTTONS_SPACING);
            int y = top + row * (BUTTONS_SIZE + BUTTONS_SPACING);
            PassiveSkillTree skillTree = skillTrees.get(index);
            Button button = new SkillTreeSelectionButton(x, y, BUTTONS_SIZE, BUTTONS_SIZE, skillTree.getId());
            addRenderableWidget(button);
        }
    }

    @NotNull
    private static List<PassiveSkillTree> getNonEmptySkillTrees() {
        return SkillTreesReloader.getSkillTrees().values().stream()
                .filter(skillTree -> !skillTree.getSkillIds().isEmpty())
                .sorted(Comparator.comparingInt(SkillTreeSelectionScreen::selectionOrder))
                .toList();
    }

    private static int selectionOrder(PassiveSkillTree tree) {
        if (!tree.getId().getNamespace().equals("arcanum_visual_bridge")) return 100;
        return switch (tree.getId().getPath()) {
            case "arcanum_core" -> 0;
            case "arcanum_agility" -> 1;
            case "arcanum_weapons" -> 2;
            case "arcanum_schools" -> 3;
            case "arcanum_wind_control" -> 4;
            case "arcanum_element_fire" -> 5;
            case "arcanum_element_ice" -> 6;
            case "arcanum_element_nature" -> 7;
            case "arcanum_element_wind" -> 8;
            case "arcanum_element_water" -> 9;
            case "arcanum_element_holy" -> 10;
            case "arcanum_element_void" -> 11;
            case "arcanum_element_lightning" -> 12;
            case "arcanum_element_earth" -> 13;
            case "arcanum_element_gravity" -> 14;
            case "arcanum_element_summoning" -> 15;
            case "arcanum_element_necromancy" -> 16;
            case "arcanum_element_arcane" -> 17;
            case "arcanum_element_time" -> 18;
            default -> 99;
        };
    }

    @Override
    public void render(@NotNull GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        renderTreeBackground(guiGraphics);
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        for (Renderable widget : renderables) {
            if (!(widget instanceof SkillTreeSelectionButton button)) {
                continue;
            }
            if (!button.isMouseOver(mouseX, mouseY)) {
                continue;
            }
            guiGraphics.renderTooltip(font, button.getMessage(), mouseX, mouseY);
        }
    }

    private void renderTreeBackground(GuiGraphics guiGraphics) {
        ResourceLocation texture = ResourceLocation.parse("skilltree:textures/screen/skill_tree_background.png");
        int size = SkillTreeScreen.BACKGROUND_SIZE;
        guiGraphics.blit(texture, (width - size) / 2, (height - size) / 2, 0, 0F, 0F, size, size, size, size);
    }
}
