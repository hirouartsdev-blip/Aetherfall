package dev.arcanum.visualbridge.client;

import dev.arcanum.visualbridge.network.DebugActionPayload;
import dev.arcanum.visualbridge.network.DebugStatePayload;
import dev.arcanum.visualbridge.progression.ManaOrigin;
import dev.arcanum.visualbridge.visual.GlyphSemantics.Element;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A view of server data; buttons send requests, never mutate the local mana capability. */
public final class DebugScreen extends Screen {
    private static final ResourceLocation ICON = ResourceLocation.fromNamespaceAndPath("arcanum_visual_bridge", "textures/item/debug_compass.png");
    private static final int CONTENT_Y = 82;
    private DebugStatePayload state;
    private int left, top, panelWidth, panelHeight, page, colorLabelY, manaLabelY, spiritLabelY;
    private EditBox bonus;
    private Button affinityTab, manaTab;
    private final List<AbstractWidget> affinityControls = new ArrayList<>(), manaControls = new ArrayList<>();
    private final List<Button> schoolButtons = new ArrayList<>(), colorButtons = new ArrayList<>();

    public DebugScreen(DebugStatePayload state) { super(Component.literal("Laboratório de Arcanum")); this.state = state; }

    public static void receive(DebugStatePayload payload) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !mc.player.getUUID().equals(payload.profile().player())
                || !mc.level.dimension().location().equals(payload.profile().dimension())) return;
        if (mc.screen instanceof DebugScreen screen) {
            screen.state = payload;
            if (screen.bonus != null) screen.bonus.setValue(Integer.toString(payload.bonus()));
        } else mc.setScreen(new DebugScreen(payload));
    }

    @Override protected void init() {
        String draft = bonus == null ? Integer.toString(state.bonus()) : bonus.getValue();
        affinityControls.clear(); manaControls.clear(); schoolButtons.clear(); colorButtons.clear();
        panelWidth = Math.min(340, width - 12);
        panelHeight = Math.min(232, height - 8);
        left = (width - panelWidth) / 2; top = (height - panelHeight) / 2;
        int contentWidth = panelWidth - 24;
        int tabWidth = (contentWidth - 4) / 2;
        affinityTab = button("Afinidade e cor", 12, 58, tabWidth, 18, () -> selectPage(0));
        manaTab = button("Mana e espírito", 16 + tabWidth, 58, contentWidth - tabWidth - 4, 18, () -> selectPage(1));
        button("×", panelWidth - 29, 8, 18, 18, this::onClose)
                .setTooltip(Tooltip.create(Component.literal("Fechar (Esc)")));

        var schools = Element.values();
        int columns = 4, columnWidth = (contentWidth - 3 * 4) / columns;
        int rowHeight = Math.min(18, Math.max(12, (panelHeight - 152) / 4));
        int rows = (schools.length + columns - 1) / columns;
        for (int n = 0; n < schools.length; n++) {
            final int index = n;
            Component label = Component.translatable("arcanum.school." + schools[n].name().toLowerCase(Locale.ROOT));
            Button control = addRenderableWidget(Button.builder(label, b -> send(0, index))
                    .bounds(left + 12 + n % columns * (columnWidth + 4), top + 96 + n / columns * (rowHeight + 2),
                            columnWidth, rowHeight).build());
            control.setTooltip(Tooltip.create(label));
            affinityControls.add(control); schoolButtons.add(control);
        }
        colorLabelY = 96 + rows * rowHeight + (rows - 1) * 2 + 7;
        int swatchWidth = (contentWidth - (ManaOrigin.PALETTE.length - 1) * 2) / ManaOrigin.PALETTE.length;
        for (int n = 0; n < ManaOrigin.PALETTE.length; n++) {
            final int index = n;
            Button control = addRenderableWidget(Button.builder(Component.literal("◆").withColor(ManaOrigin.PALETTE[n]), b -> send(1, index))
                    .bounds(left + 12 + n * (swatchWidth + 2), top + colorLabelY + 12, swatchWidth, 18).build());
            control.setTooltip(Tooltip.create(Component.literal(String.format(Locale.ROOT, "Cor #%06X", ManaOrigin.PALETTE[n]))));
            affinityControls.add(control); colorButtons.add(control);
        }

        int gap = Math.clamp((panelHeight - 200) / 4 + 2, 2, 6);
        manaLabelY = CONTENT_Y;
        int editY = manaLabelY + 13;
        bonus = new EditBox(font, left + 12, top + editY, contentWidth - 76, 18, Component.literal("Bônus de mana para teste"));
        bonus.setMaxLength(9); bonus.setValue(draft); addRenderableWidget(bonus); manaControls.add(bonus);
        manaControls.add(button("Aplicar", panelWidth - 84, editY, 72, 18,
                () -> { try { send(2, Integer.parseInt(bonus.getValue())); } catch (NumberFormatException ignored) { } }));
        int incrementsY = editY + 18 + gap, incrementWidth = (contentWidth - 12) / 4;
        String[] labels = {"−100", "+100", "+1000", "Limpar"};
        for (int n = 0; n < labels.length; n++) {
            final int index = n;
            manaControls.add(button(labels[n], 12 + n * (incrementWidth + 4), incrementsY, incrementWidth, 18,
                    () -> send(2, index == 0 ? state.bonus() - 100 : index == 1 ? state.bonus() + 100
                            : index == 2 ? state.bonus() + 1000 : 0)));
        }
        int fillY = incrementsY + 18 + gap;
        manaControls.add(button("Encher mana", 12, fillY, contentWidth, 18, () -> send(3, 0)));
        spiritLabelY = fillY + 18 + gap;
        int spiritY = spiritLabelY + 12, half = (contentWidth - 4) / 2;
        manaControls.add(button("Revelar espírito", 12, spiritY, half, 18, () -> send(4, 0)));
        manaControls.add(button("Mostrar / ocultar", 16 + half, spiritY, contentWidth - half - 4, 18, () -> send(5, 0)));
        selectPage(page);
    }

    private Button button(String label, int x, int y, int w, int h, Runnable action) {
        return addRenderableWidget(Button.builder(Component.literal(label), b -> action.run())
                .bounds(left + x, top + y, w, h).build());
    }

    private void selectPage(int selected) {
        page = selected;
        for (var control : affinityControls) { control.visible = page == 0; control.active = page == 0; }
        for (var control : manaControls) { control.visible = page == 1; control.active = page == 1; }
        affinityTab.active = page != 0; manaTab.active = page != 1;
        setFocused(null);
    }

    private static void send(int action, int value) { PacketDistributor.sendToServer(new DebugActionPayload((byte)action, value)); }

    /** Screen.render invokes this once; no native post-processing blur or persistent GUI setting change. */
    @Override public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
        g.fill(0, 0, width, height, 0x70000000);
        g.fill(left, top, left + panelWidth, top + panelHeight, 0xfa191b2b);
        g.fill(left, top, left + panelWidth, top + 2, 0xffb48aff);
        g.fill(left + 12, top + 53, left + panelWidth - 12, top + 54, 0xff35354b);
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
        super.render(g, mouseX, mouseY, partialTicks);
        g.blit(ICON, left + 12, top + 8, 0, 0, 24, 24, 24, 24);
        g.drawString(font, title, left + 43, top + 10, 0xffeadfff, false);
        var p = state.profile();
        g.drawString(font, String.format(Locale.ROOT, "Mana: %.0f / %.0f", p.currentMana(), p.maximumMana()),
                left + 43, top + 25, 0xfff0f0f7, false);
        g.drawString(font, "Nascimento: " + p.birthMana(), left + 12, top + 40, 0xffb9bed2, false);
        if (page == 0) {
            Component affinity = Component.translatable("arcanum.school." + p.affinity().toLowerCase(Locale.ROOT));
            g.drawString(font, Component.literal("Afinidade: ").append(affinity), left + 12, top + CONTENT_Y, p.color() | 0xff000000, false);
            g.drawString(font, "Cor da mana", left + 12, top + colorLabelY, 0xffcbd0e2, false);
            var schools = Element.values();
            for (int n = 0; n < schoolButtons.size(); n++)
                if (schools[n].name().equalsIgnoreCase(p.affinity())) selectedBorder(g, schoolButtons.get(n), 0xffb48aff);
            for (int n = 0; n < colorButtons.size(); n++)
                if (ManaOrigin.PALETTE[n] == p.color()) selectedBorder(g, colorButtons.get(n), 0xfff2ecff);
        } else {
            g.drawString(font, "Bônus temporário para teste", left + 12, top + manaLabelY, 0xffcbd0e2, false);
            g.drawString(font, "Espírito: " + (p.visible() ? "visível" : "oculto"), left + 12, top + spiritLabelY, 0xffcbd0e2, false);
        }
        g.drawString(font, "Somente operador · origem preservada", left + 12, top + panelHeight - 11, 0xff999eb6, false);
    }

    private static void selectedBorder(GuiGraphics g, AbstractWidget widget, int color) {
        int x = widget.getX(), y = widget.getY(), w = widget.getWidth(), h = widget.getHeight();
        g.fill(x, y, x + w, y + 1, color); g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color); g.fill(x + w - 1, y, x + w, y + h, color);
    }

    @Override public boolean isPauseScreen() { return false; }
}
