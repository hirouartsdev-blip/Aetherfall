package dev.arcanum.irons.client.grimoire;

import dev.arcanum.irons.tuning.TuningStatePayload.ParameterDescriptor;
import dev.arcanum.irons.tuning.TuningStatePayload.SpellPage;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.PageButton;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** A client-only view of server-provided spell tuning pages. */
public final class ArcanumGrimoireScreen extends Screen {
    private static final ResourceLocation PAPER = ResourceLocation.fromNamespaceAndPath(
            "irons_spellbooks", "textures/gui/inscription_table.png");
    private static final ResourceLocation FIREBALL_ICON = ResourceLocation.fromNamespaceAndPath(
            "irons_spellbooks", "textures/gui/spell_icons/fireball.png");
    private static final ResourceLocation ARCANUM_FIREBALL = ResourceLocation.fromNamespaceAndPath("arcanum", "fireball");
    private static final int BORDER = 6;
    private static final int ROW_HEIGHT = 24;
    private static final int HEADER_HEIGHT = 52;
    private static final int FOOTER_HEIGHT = 90;
    private static final int MAX_ROWS = 16;

    private final GrimoireUiSession session;
    private final List<Button> minusButtons = new ArrayList<>();
    private final List<Button> plusButtons = new ArrayList<>();
    private PageButton previousPage;
    private PageButton nextPage;
    private Button resetButton;
    private Button saveButton;
    private Button catalogButton;
    private int panelX, panelY, panelWidth, panelHeight, visibleRows, scrollOffset;
    private int minusX, valueX, valueWidth, plusX;
    private ResourceLocation cachedSpellId;
    private ResourceLocation cachedIcon;
    private boolean iconResolved;
    private boolean closeRequested;

    public ArcanumGrimoireScreen(GrimoireUiSession session) {
        super(Component.literal("Grimório arcano"));
        this.session = session;
    }

    @Override
    protected void init() {
        panelHeight = Math.max(1, Math.min(360, height - 12));
        panelWidth = Math.max(1, Math.min(Math.min(244, (int) (panelHeight * 0.86)), width - 16));
        panelX = (width - panelWidth) / 2;
        panelY = (height - panelHeight) / 2;
        visibleRows = Math.max(1, Math.min(MAX_ROWS,
                (panelHeight - HEADER_HEIGHT - FOOTER_HEIGHT) / ROW_HEIGHT));
        scrollOffset = clampScroll(scrollOffset);

        minusButtons.clear();
        plusButtons.clear();
        for (int row = 0; row < visibleRows; row++) {
            int rowIndex = row;
            minusButtons.add(addRenderableWidget(Button.builder(Component.literal("−"),
                            button -> changeVisibleRow(rowIndex, -1))
                    .size(20, 18).build()));
            plusButtons.add(addRenderableWidget(Button.builder(Component.literal("+"),
                            button -> changeVisibleRow(rowIndex, 1))
                    .size(20, 18).build()));
        }
        previousPage = addRenderableWidget(new PageButton(0, 0, false,
                button -> navigatePage(-1), true));
        nextPage = addRenderableWidget(new PageButton(0, 0, true,
                button -> navigatePage(1), true));
        resetButton = addRenderableWidget(Button.builder(Component.literal("R"),
                        button -> session.reset())
                .size(24, 18).tooltip(Tooltip.create(Component.literal("Restaurar valores padrão"))).build());
        saveButton = addRenderableWidget(Button.builder(Component.literal("Salvar"),
                        button -> session.flush())
                .size(54, 18).tooltip(Tooltip.create(Component.literal("Salvar ajustes no grimório"))).build());
        catalogButton = addRenderableWidget(Button.builder(Component.literal("Magias"),
                        button -> GrimoireClientEntry.openCatalog(session))
                .size(62, 18).tooltip(Tooltip.create(Component.literal("Abrir catálogo após confirmar os ajustes"))).build());
        positionWidgets();
    }

    private void positionWidgets() {
        int buttonWidth = panelWidth < 230 ? 18 : 22;
        int compactValueWidth = Math.max(36, Math.min(70, panelWidth / 4));
        plusX = panelX + panelWidth - 10 - buttonWidth;
        valueWidth = compactValueWidth;
        valueX = plusX - 3 - valueWidth;
        minusX = valueX - 3 - buttonWidth;

        for (int i = 0; i < visibleRows; i++) {
            int y = panelY + HEADER_HEIGHT + i * ROW_HEIGHT + 2;
            Button minus = minusButtons.get(i);
            Button plus = plusButtons.get(i);
            setWidgetBounds(minus, minusX, y, buttonWidth, 18);
            setWidgetBounds(plus, plusX, y, buttonWidth, 18);
        }

        int footerY = panelY + panelHeight - 24;
        setWidgetBounds(previousPage, panelX + 8, footerY + 2, 23, 13);
        setWidgetBounds(nextPage, panelX + 34, footerY + 2, 23, 13);
        boolean compact = panelWidth < 270;
        resetButton.setMessage(Component.literal(compact ? "R" : "Padrão"));
        setWidgetBounds(resetButton, compact ? panelX + panelWidth - 79 : panelX + panelWidth - 154,
                footerY, compact ? 24 : 62, 18);
        setWidgetBounds(saveButton, panelX + panelWidth - (compact ? 51 : 82), footerY,
                compact ? 43 : 72, 18);
        setWidgetBounds(catalogButton, panelX + 12, panelY + panelHeight - 50, 62, 18);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        scrollOffset = clampScroll(scrollOffset);
        positionWidgets();
        graphics.fill(0, 0, width, height, 0xAA17120F);
        drawPaperPanel(graphics, panelX, panelY, panelWidth, panelHeight);
        drawContents(graphics, mouseX, mouseY);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    /** Avoid the vanilla world blur; the page uses a plain dim overlay and its parchment panel. */
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
    }

    private void drawContents(GuiGraphics graphics, int mouseX, int mouseY) {
        List<SpellPage> pages = session.pages();
        SpellPage page = session.currentPage();
        int count = pages == null ? 0 : pages.size();
        boolean editable = page != null && page.editable() && session.canEdit();
        for (Button button : minusButtons) button.visible = false;
        for (Button button : plusButtons) button.visible = false;

        if (page == null) {
            drawClipped(graphics, Component.literal("Nenhuma página de magia disponível."),
                    panelX + 14, panelY + HEADER_HEIGHT + 4, panelWidth - 28, 0xFF392A20);
        } else {
            drawSpellIcon(graphics, page, panelX + 31, panelY + 28);
            drawClipped(graphics, session.currentUnknown() ? Component.literal("Magia incompreendida") : spellName(page),
                    panelX + 54, panelY + 14,
                    Math.max(1, panelWidth - 68), 0xFF33251D);
            String pageLabel = "Página " + (session.pageIndex() + 1) + "/" + count
                    + (session.currentUnknown() ? "" : " · nível " + page.level());
            drawClipped(graphics, Component.literal(pageLabel), panelX + 54, panelY + 34,
                    Math.max(1, panelWidth - 68), 0xFF65503C);
            graphics.fill(panelX + 10, panelY + HEADER_HEIGHT - 2,
                    panelX + panelWidth - 10, panelY + HEADER_HEIGHT - 1, 0x664B3422);
            if (session.currentUnknown()) {
                drawClipped(graphics, Component.literal("Aprenda esta magia na árvore."),
                        panelX + 14, panelY + HEADER_HEIGHT + 8, panelWidth - 28, 0xFF65503C);
                drawClipped(graphics, Component.literal("A inscrição do livro foi preservada."),
                        panelX + 14, panelY + HEADER_HEIGHT + 24, panelWidth - 28, 0xFF65503C);
            } else drawParameters(graphics, page, editable);
        }

        Integer cost = session.currentCost();
        String costText = session.currentUnknown() ? "Ajustes indisponíveis para esta magia"
                : cost == null ? "Custo de mana: aguardando cotação"
                : "Custo de mana: " + cost;
        drawClipped(graphics, Component.literal(costText), panelX + 12,
                panelY + panelHeight - 85, panelWidth - 24, 0xFF45301F);

        String feedback = session.feedback();
        if (feedback == null || feedback.isBlank()) {
            feedback = cost == null ? "Pendente: validação do servidor"
                    : "Pendente: use Salvar para confirmar";
        }
        int feedbackColor = session.hasError() ? 0xFF9D2924
                : isSavedFeedback(feedback) ? 0xFF236340 : 0xFF8A5B1D;
        if (session.hasError() && !feedback.regionMatches(true, 0, "Erro", 0, 4)) {
            feedback = "Erro: " + feedback;
        }
        drawClipped(graphics, Component.literal(feedback), panelX + 12,
                panelY + panelHeight - 70, panelWidth - 24, feedbackColor);

        boolean hasPages = count > 0;
        previousPage.active = hasPages && session.pageIndex() > 0;
        nextPage.active = hasPages && session.pageIndex() + 1 < count;
        resetButton.active = editable;
        saveButton.active = editable;
        catalogButton.active = !session.isClosing() && !session.hasError() && !session.isNavigating();
    }

    private void drawParameters(GuiGraphics graphics, SpellPage page, boolean editable) {
        List<ParameterDescriptor> descriptors = page.descriptors();
        Map<String, Double> values = session.currentValues();
        int first = scrollOffset;
        for (int row = 0; row < visibleRows; row++) {
            int index = first + row;
            int y = panelY + HEADER_HEIGHT + row * ROW_HEIGHT + 1;
            Button minus = minusButtons.get(row);
            Button plus = plusButtons.get(row);
            if (index >= descriptors.size()) {
                minus.active = false;
                plus.active = false;
                minus.setTooltip(null);
                plus.setTooltip(null);
                continue;
            }

            ParameterDescriptor descriptor = descriptors.get(index);
            minus.visible = true;
            plus.visible = true;
            String key = descriptor.key();
            double value = values == null ? descriptor.defaultValue()
                    : values.getOrDefault(key, descriptor.defaultValue());
            if (!Double.isFinite(value)) value = descriptor.defaultValue();
            String unit = descriptor.unit() == null ? "" : descriptor.unit();
            String limits = "Mínimo: " + withUnit(descriptor.min(), unit)
                    + " · Máximo: " + withUnit(descriptor.max(), unit)
                    + " · Passo: " + withUnit(descriptor.step(), unit);
            minus.setTooltip(Tooltip.create(Component.literal(labelFor(key) + "\n" + limits)));
            plus.setTooltip(Tooltip.create(Component.literal(labelFor(key) + "\n" + limits)));
            minus.active = editable && value > descriptor.min();
            plus.active = editable && value < descriptor.max();

            graphics.fill(panelX + 9, y, panelX + panelWidth - 9, y + ROW_HEIGHT - 2,
                    (row & 1) == 0 ? 0x332F241A : 0x221B1712);
            int labelX = panelX + 13;
            int labelRight = Math.max(labelX + 1, minusX - 7);
            graphics.enableScissor(labelX, y, labelRight, y + ROW_HEIGHT - 2);
            graphics.drawString(font, labelFor(key), labelX, y + 7, 0xFF38291E, false);
            graphics.disableScissor();

            String valueText = withUnit(value, unit);
            int valueTextX = valueX + Math.max(0, (valueWidth - font.width(valueText)) / 2);
            graphics.enableScissor(valueX, y, valueX + valueWidth, y + ROW_HEIGHT - 2);
            graphics.drawString(font, valueText, valueTextX, y + 7, 0xFF35281E, false);
            graphics.disableScissor();
        }
    }

    private void drawSpellIcon(GuiGraphics graphics, SpellPage page, int centerX, int centerY) {
        drawCircle(graphics, centerX, centerY, 18, 0xFF72583D);
        drawCircle(graphics, centerX, centerY, 16, 0xFFE9D9B4);
        if (session.currentUnknown()) {
            graphics.drawString(font, "?", centerX - font.width("?") / 2, centerY - 4, 0xFF65503C, false);
            return;
        }
        ResourceLocation icon = spellIcon(page);
        if (icon != null) {
            graphics.blit(icon, centerX - 8, centerY - 8, 16, 16, 0, 0, 16, 16, 16, 16);
        } else {
            graphics.renderItem(Items.BOOK.getDefaultInstance(), centerX - 8, centerY - 8);
        }
    }

    private ResourceLocation spellIcon(SpellPage page) {
        ResourceLocation spellId = page.spellId();
        if (iconResolved && spellId.equals(cachedSpellId) && cachedIcon != null
                && Minecraft.getInstance().getResourceManager().getResource(cachedIcon).isPresent()) return cachedIcon;
        iconResolved = true;
        cachedSpellId = spellId;
        cachedIcon = null;
        var spell = SpellRegistry.getSpell(spellId);
        ResourceLocation candidate = spell == SpellRegistry.none() ? null : spell.getSpellIconResource();
        if (candidate != null && Minecraft.getInstance().getResourceManager().getResource(candidate).isPresent()) {
            cachedIcon = candidate;
        } else if (ARCANUM_FIREBALL.equals(spellId)
                && Minecraft.getInstance().getResourceManager().getResource(FIREBALL_ICON).isPresent()) {
            cachedIcon = FIREBALL_ICON;
        }
        return cachedIcon;
    }

    private void drawPaperPanel(GuiGraphics graphics, int x, int y, int w, int h) {
        if (Minecraft.getInstance().getResourceManager().getResource(PAPER).isEmpty()) {
            graphics.fill(x, y, x + w, y + h, 0xFF6D5033);
            graphics.fill(x + 2, y + 2, x + w - 2, y + h - 2, 0xFFE7D8B5);
            return;
        }
        int middleW = Math.max(0, w - BORDER * 2);
        int middleH = Math.max(0, h - BORDER * 2);
        blitPart(graphics, x, y, BORDER, BORDER, 176, 0, 6, 6);
        blitPart(graphics, x + BORDER, y, middleW, BORDER, 182, 0, 68, 6);
        blitPart(graphics, x + w - BORDER, y, BORDER, BORDER, 250, 0, 6, 6);
        blitPart(graphics, x, y + BORDER, BORDER, middleH, 176, 6, 6, 122);
        blitPart(graphics, x + BORDER, y + BORDER, middleW, middleH, 182, 6, 68, 122);
        blitPart(graphics, x + w - BORDER, y + BORDER, BORDER, middleH, 250, 6, 6, 122);
        blitPart(graphics, x, y + h - BORDER, BORDER, BORDER, 176, 160, 6, 6);
        blitPart(graphics, x + BORDER, y + h - BORDER, middleW, BORDER, 182, 160, 68, 6);
        blitPart(graphics, x + w - BORDER, y + h - BORDER, BORDER, BORDER, 250, 160, 6, 6);
    }

    private void blitPart(GuiGraphics graphics, int x, int y, int w, int h,
                          int u, int v, int sourceW, int sourceH) {
        if (w > 0 && h > 0) graphics.blit(PAPER, x, y, w, h, u, v, sourceW, sourceH, 256, 256);
    }

    private void drawClipped(GuiGraphics graphics, Component text, int x, int y, int maxWidth, int color) {
        graphics.enableScissor(x, y - 1, x + Math.max(1, maxWidth), y + font.lineHeight + 1);
        graphics.drawString(font, text, x, y, color, false);
        graphics.disableScissor();
    }

    private void changeVisibleRow(int row, int direction) {
        SpellPage page = session.currentPage();
        int index = scrollOffset + row;
        if (page != null && index >= 0 && index < page.descriptors().size() && session.canEdit()) {
            session.change(page.descriptors().get(index).key(), direction);
        }
    }

    private void navigatePage(int direction) {
        int next = session.pageIndex() + direction;
        List<SpellPage> pages = session.pages();
        if (pages != null && next >= 0 && next < pages.size()) {
            session.page(next);
            scrollOffset = 0;
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        int top = panelY + HEADER_HEIGHT;
        int bottom = panelY + panelHeight - FOOTER_HEIGHT;
        SpellPage page = session.currentPage();
        if (page != null && !session.currentUnknown() && page.descriptors().size() > visibleRows
                && mouseX >= panelX && mouseX <= panelX + panelWidth && mouseY >= top && mouseY < bottom
                && deltaY != 0) {
            scrollOffset = clampScroll(scrollOffset + (deltaY < 0 ? 1 : -1));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
    }

    @Override
    public void removed() {
        if (!closeRequested) {
            closeRequested = true;
            GrimoireClientEntry.bookRemoved(session);
            session.requestClose();
        }
        super.removed();
    }

    private int clampScroll(int offset) {
        SpellPage page = session.currentPage();
        int count = page == null ? 0 : page.descriptors().size();
        return Math.max(0, Math.min(offset, Math.max(0, count - visibleRows)));
    }

    private Component spellName(SpellPage page) {
        if (ARCANUM_FIREBALL.equals(page.spellId())) return Component.literal("Bola de Fogo");
        var spell = SpellRegistry.getSpell(page.spellId());
        return spell == SpellRegistry.none() ? Component.literal(humanize(page.spellId().getPath()))
                : spell.getDisplayName(Minecraft.getInstance().player);
    }

    private String labelFor(String key) {
        return switch (key) {
            case "size" -> "Tamanho";
            case "speed" -> "Velocidade";
            case "range" -> "Alcance";
            default -> humanize(key);
        };
    }

    private static String humanize(String key) {
        String value = key.replace('_', ' ').replace('-', ' ');
        return value.isEmpty() ? value : Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }

    private String withUnit(double value, String unit) {
        NumberFormat format = NumberFormat.getNumberInstance(Locale.getDefault());
        format.setMaximumFractionDigits(3);
        format.setMinimumFractionDigits(0);
        String visibleUnit = "multiplier".equalsIgnoreCase(unit) ? "×" : unit;
        return format.format(value) + (visibleUnit.isBlank() ? "" : " " + visibleUnit);
    }

    private boolean isSavedFeedback(String feedback) {
        return "Salvo no grimório".equalsIgnoreCase(feedback.trim());
    }

    private static void setWidgetBounds(AbstractWidget widget, int x, int y, int w, int h) {
        widget.setX(x);
        widget.setY(y);
        widget.setWidth(w);
        widget.setHeight(h);
    }

    private static void drawCircle(GuiGraphics graphics, int centerX, int centerY, int radius, int color) {
        for (int dy = -radius; dy <= radius; dy++) {
            int halfWidth = (int) Math.floor(Math.sqrt(radius * radius - dy * dy));
            graphics.fill(centerX - halfWidth, centerY + dy, centerX + halfWidth + 1, centerY + dy + 1, color);
        }
    }
}
