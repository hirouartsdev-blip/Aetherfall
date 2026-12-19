package dev.arcanum.irons.client.grimoire;

import dev.arcanum.irons.tuning.TuningStatePayload.ParameterDescriptor;
import dev.arcanum.irons.tuning.TuningStatePayload.SpellPage;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.PageButton;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Items;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** A client-only view of the existing server-provided spell tuning pages. */
public final class ArcanumGrimoireScreen extends Screen {
    private static final ResourceLocation FIREBALL_ICON = ResourceLocation.fromNamespaceAndPath(
            "irons_spellbooks", "textures/gui/spell_icons/fireball.png");
    private static final ResourceLocation ARCANUM_FIREBALL = ResourceLocation.fromNamespaceAndPath("arcanum", "fireball");
    private static final int BOOK_WIDTH = 390, BOOK_HEIGHT = 245;
    private static final int LEFT_X = 18, RIGHT_X = 212, PAGE_WIDTH = 160;
    private static final int ROW_TOP = 49, ROW_HEIGHT = 26, VISIBLE_ROWS = 5;
    private static final int DESCRIPTION_TOP = 151, DESCRIPTION_BOTTOM = 190;
    private static final int MINUS_X = 293, VALUE_X = 313, VALUE_WIDTH = 39, PLUS_X = 354;

    private final GrimoireUiSession session;
    private final GrimoireBookBackground bookBackground = new GrimoireBookBackground();
    private final List<Button> minusButtons = new ArrayList<>();
    private final List<Button> plusButtons = new ArrayList<>();
    private PageButton previousPage, nextPage;
    private Button resetButton, saveButton, equipButton;
    private int bookX, bookY, scrollOffset, descriptionOffset;
    private double bookScale;
    private ResourceLocation cachedSpellId, cachedIcon;
    private boolean iconResolved, closeRequested;

    public ArcanumGrimoireScreen(GrimoireUiSession session) {
        super(Component.literal("Grimório arcano"));
        this.session = session;
    }

    @Override
    protected void init() {
        bookScale = Math.max(0.01, Math.min(1.0, Math.min((width - 16.0) / BOOK_WIDTH, (height - 16.0) / BOOK_HEIGHT)));
        bookX = (width - (int) Math.round(BOOK_WIDTH * bookScale)) / 2;
        bookY = (height - (int) Math.round(BOOK_HEIGHT * bookScale)) / 2;
        scrollOffset = clampScroll(scrollOffset);
        minusButtons.clear();
        plusButtons.clear();
        for (int row = 0; row < VISIBLE_ROWS; row++) {
            int rowIndex = row;
            int y = ROW_TOP + row * ROW_HEIGHT + 4;
            minusButtons.add(addRenderableWidget(Button.builder(Component.literal("−"),
                            button -> changeVisibleRow(rowIndex, -1)).bounds(MINUS_X, y, 18, 18).build()));
            plusButtons.add(addRenderableWidget(Button.builder(Component.literal("+"),
                            button -> changeVisibleRow(rowIndex, 1)).bounds(PLUS_X, y, 18, 18).build()));
        }
        previousPage = addRenderableWidget(new PageButton(16, 223, false, button -> navigatePage(-1), true));
        nextPage = addRenderableWidget(new PageButton(351, 223, true, button -> navigatePage(1), true));
        resetButton = addRenderableWidget(Button.builder(Component.literal("Padrão"), button -> session.reset())
                .bounds(RIGHT_X, 218, 56, 18)
                .tooltip(Tooltip.create(Component.literal("Restaurar valores padrão"))).build());
        saveButton = addRenderableWidget(Button.builder(Component.literal("Salvar"), button -> session.flush())
                .bounds(274, 218, 68, 18)
                .tooltip(Tooltip.create(Component.literal("Salvar ajustes no grimório"))).build());
        equipButton = addRenderableWidget(Button.builder(Component.literal("Usar este grimório"), button -> session.requestEquip())
                .bounds(32, 203, 132, 18)
                .tooltip(Tooltip.create(Component.literal("Salva os ajustes e equipa este livro. O anterior volta para a mesma mão."))).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        scrollOffset = clampScroll(scrollOffset);
        graphics.fill(0, 0, width, height, 0xAA17120F);
        graphics.pose().pushPose();
        graphics.pose().translate(bookX, bookY, 0);
        graphics.pose().scale((float) bookScale, (float) bookScale, 1);
        bookBackground.draw(graphics);
        drawContents(graphics);
        super.render(graphics, (int) localX(mouseX), (int) localY(mouseY), partialTick);
        graphics.pose().popPose();
    }

    /** Keep the existing plain dim overlay without introducing vanilla world blur. */
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) { }

    @Override
    public void setTooltipForNextRenderPass(Tooltip tooltip, ClientTooltipPositioner positioner, boolean override) {
        super.setTooltipForNextRenderPass(tooltip, DefaultTooltipPositioner.INSTANCE, override);
    }

    private void drawContents(GuiGraphics graphics) {
        List<SpellPage> pages = session.pages();
        SpellPage page = session.currentPage();
        int count = pages == null ? 0 : pages.size();
        boolean editable = page != null && page.editable() && session.canEdit();
        for (Button button : minusButtons) button.visible = false;
        for (Button button : plusButtons) button.visible = false;
        drawClipped(graphics, Component.literal(session.bookName()), LEFT_X, 15, PAGE_WIDTH, 0xFF33251D);
        drawClipped(graphics, Component.literal(session.equipped() ? "Equipado para conjurar" : "Livro na mão · não equipado"),
                LEFT_X, 28, PAGE_WIDTH, session.equipped() ? 0xFF236340 : 0xFF80501D);
        equipButton.setMessage(Component.literal(session.equipped() ? "Grimório equipado" : "Usar este grimório"));
        equipButton.active = session.canEquip();
        drawClipped(graphics, Component.literal("Ajustes da magia"), RIGHT_X, 17, PAGE_WIDTH, 0xFF33251D);
        graphics.fill(RIGHT_X, 43, RIGHT_X + PAGE_WIDTH, 44, 0x664B3422);
        if (page == null) {
            drawWrapped(graphics, Component.literal("Nenhuma página de magia disponível."), LEFT_X, 55, PAGE_WIDTH, 0xFF392A20);
            drawWrapped(graphics, Component.literal("As opções aparecem aqui ao selecionar uma magia do grimório."),
                    RIGHT_X, ROW_TOP + 6, PAGE_WIDTH, 0xFF65503C);
        } else {
            drawCenteredClipped(graphics, spellName(page), LEFT_X, 47, PAGE_WIDTH, 0xFF33251D);
            drawCenteredClipped(graphics, Component.literal("Página " + (session.pageIndex() + 1) + "/" + count),
                    LEFT_X + 28, 225, PAGE_WIDTH - 56, 0xFF65503C);
            drawSpellIcon(graphics, page, LEFT_X + PAGE_WIDTH / 2, 94);
            drawClipped(graphics, Component.literal("Descrição"), LEFT_X, 139, PAGE_WIDTH, 0xFF45301F);
            drawDescription(graphics, page);
            drawClipped(graphics, Component.literal("Nível " + page.level()), RIGHT_X, 31, PAGE_WIDTH, 0xFF65503C);
            drawParameters(graphics, page, editable);
        }
        Integer cost = session.currentCost();
        String costText = cost == null ? "Custo de mana: aguardando" : "Custo de mana: " + cost;
        drawClipped(graphics, Component.literal(costText), RIGHT_X, 183, PAGE_WIDTH, 0xFF45301F);
        String feedback = session.feedback();
        if (feedback == null || feedback.isBlank()) feedback = cost == null ? "Aguardando confirmação" : "Use Salvar para confirmar";
        int feedbackColor = session.hasError() ? 0xFF9D2924 : isSavedFeedback(feedback) ? 0xFF236340 : 0xFF80501D;
        if (session.hasError() && !feedback.regionMatches(true, 0, "Erro", 0, 4)) feedback = "Erro: " + feedback;
        drawClipped(graphics, Component.literal(feedback), RIGHT_X, 197, PAGE_WIDTH, feedbackColor);
        saveButton.setTooltip(Tooltip.create(Component.literal("Salvar ajustes no grimório\n" + feedback)));
        previousPage.active = count > 0 && session.pageIndex() > 0;
        nextPage.active = count > 0 && session.pageIndex() + 1 < count;
        resetButton.active = editable;
        saveButton.active = editable;
    }

    private void drawParameters(GuiGraphics graphics, SpellPage page, boolean editable) {
        List<ParameterDescriptor> descriptors = page.descriptors();
        Map<String, Double> values = session.currentValues();
        if (descriptors.isEmpty()) {
            drawWrapped(graphics, Component.literal("Os ajustes desta magia ainda não foram implementados."),
                    RIGHT_X, ROW_TOP + 7, PAGE_WIDTH, 0xFF65503C);
        }
        for (int row = 0; row < VISIBLE_ROWS; row++) {
            int index = scrollOffset + row;
            int y = ROW_TOP + row * ROW_HEIGHT;
            Button minus = minusButtons.get(row), plus = plusButtons.get(row);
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
            double value = values == null ? descriptor.defaultValue() : values.getOrDefault(key, descriptor.defaultValue());
            if (!Double.isFinite(value)) value = descriptor.defaultValue();
            String unit = descriptor.unit() == null ? "" : descriptor.unit();
            String limits = "Mínimo: " + withUnit(descriptor.min(), unit) + " · Máximo: "
                    + withUnit(descriptor.max(), unit) + " · Passo: " + withUnit(descriptor.step(), unit);
            String help = labelFor(page, key) + "\n" + explanationFor(page, key) + "\n" + limits
                    + "\nPadrão: " + withUnit(descriptor.defaultValue(), unit);
            minus.setTooltip(Tooltip.create(Component.literal(help)));
            plus.setTooltip(Tooltip.create(Component.literal(help)));
            minus.active = editable && value > descriptor.min();
            plus.active = editable && value < descriptor.max();
            graphics.fill(RIGHT_X - 2, y + 1, RIGHT_X + PAGE_WIDTH + 2, y + ROW_HEIGHT - 1,
                    (row & 1) == 0 ? 0x332F241A : 0x221B1712);
            drawParameterLabel(graphics, labelFor(page, key), RIGHT_X + 3, y, MINUS_X - RIGHT_X - 7);
            drawCenteredClipped(graphics, Component.literal(withUnit(value, unit)), VALUE_X, y + 9, VALUE_WIDTH, 0xFF35281E);
        }
        if (descriptors.size() > VISIBLE_ROWS) {
            drawScrollBar(graphics, RIGHT_X + PAGE_WIDTH + 4, ROW_TOP, ROW_HEIGHT * VISIBLE_ROWS,
                    scrollOffset, descriptors.size(), VISIBLE_ROWS);
        }
    }

    private void drawDescription(GuiGraphics graphics, SpellPage page) {
        List<FormattedCharSequence> lines = font.split(spellDescription(page), PAGE_WIDTH - 5);
        int visibleLines = Math.max(1, (DESCRIPTION_BOTTOM - DESCRIPTION_TOP) / font.lineHeight);
        descriptionOffset = Math.clamp(descriptionOffset, 0, Math.max(0, lines.size() - visibleLines));
        for (int row = 0; row < visibleLines && descriptionOffset + row < lines.size(); row++) {
            graphics.drawString(font, lines.get(descriptionOffset + row), LEFT_X, DESCRIPTION_TOP + row * font.lineHeight,
                    0xFF45301F, false);
        }
        if (lines.size() > visibleLines) {
            drawScrollBar(graphics, LEFT_X + PAGE_WIDTH - 2, DESCRIPTION_TOP, DESCRIPTION_BOTTOM - DESCRIPTION_TOP,
                    descriptionOffset, lines.size(), visibleLines);
            drawClipped(graphics, Component.literal("Role para ler a descrição"), LEFT_X, 191, PAGE_WIDTH, 0xFF70563B);
        }
    }

    private Component spellDescription(SpellPage page) {
        var spell = SpellRegistry.getSpell(page.spellId());
        if (spell != SpellRegistry.none() && Minecraft.getInstance().player != null
                && spell.obfuscateStats(Minecraft.getInstance().player)) {
            return Component.literal("Conheça esta magia para revelar sua descrição.");
        }
        String componentId = spell == SpellRegistry.none()
                ? "spell." + page.spellId().getNamespace() + "." + page.spellId().getPath() : spell.getComponentId();
        String key = componentId + ".guide";
        if (I18n.exists(key)) return Component.translatable(key);
        if (ARCANUM_FIREBALL.equals(page.spellId())) return Component.translatable("spell.irons_spellbooks.fireball.guide");
        String action = componentId + ".action";
        if (I18n.exists(action)) return Component.translatable(action);
        return Component.literal("Esta magia ainda não possui uma descrição no grimório.");
    }

    private void drawSpellIcon(GuiGraphics graphics, SpellPage page, int centerX, int centerY) {
        drawCircle(graphics, centerX, centerY, 37, 0xFF72583D);
        drawCircle(graphics, centerX, centerY, 35, 0xFFD6BE96);
        ResourceLocation icon = spellIcon(page);
        if (icon != null) {
            // A 44-pixel square fits entirely inside the 35-pixel inner radius, including its corners.
            graphics.blit(icon, centerX - 22, centerY - 22, 44, 44, 0, 0, 16, 16, 16, 16);
        } else {
            graphics.pose().pushPose();
            graphics.pose().translate(centerX - 22, centerY - 22, 0);
            graphics.pose().scale(2.75f, 2.75f, 1);
            graphics.renderItem(Items.BOOK.getDefaultInstance(), 0, 0);
            graphics.pose().popPose();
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

    private void drawClipped(GuiGraphics graphics, Component text, int x, int y, int maxWidth, int color) {
        enableBookScissor(graphics, x, y - 1, x + Math.max(1, maxWidth), y + font.lineHeight + 1);
        graphics.drawString(font, text, x, y, color, false);
        graphics.disableScissor();
    }

    private void drawCenteredClipped(GuiGraphics graphics, Component text, int x, int y, int maxWidth, int color) {
        int textX = x + Math.max(0, (maxWidth - font.width(text)) / 2);
        enableBookScissor(graphics, x, y - 1, x + maxWidth, y + font.lineHeight + 1);
        graphics.drawString(font, text, textX, y, color, false);
        graphics.disableScissor();
    }

    private void enableBookScissor(GuiGraphics graphics, int x1, int y1, int x2, int y2) {
        // Minecraft 1.21.1 scissor rectangles use screen coordinates, independent of the pose stack.
        graphics.enableScissor((int) Math.floor(bookX + x1 * bookScale), (int) Math.floor(bookY + y1 * bookScale),
                (int) Math.ceil(bookX + x2 * bookScale), (int) Math.ceil(bookY + y2 * bookScale));
    }

    private void drawWrapped(GuiGraphics graphics, Component text, int x, int y, int maxWidth, int color) {
        for (FormattedCharSequence line : font.split(text, maxWidth)) {
            graphics.drawString(font, line, x, y, color, false);
            y += font.lineHeight;
        }
    }

    private void drawParameterLabel(GuiGraphics graphics, String label, int x, int rowY, int maxWidth) {
        List<FormattedCharSequence> lines = font.split(Component.literal(label), maxWidth);
        int count = Math.min(2, lines.size());
        int y = rowY + (ROW_HEIGHT - count * font.lineHeight) / 2;
        enableBookScissor(graphics, x, rowY, x + maxWidth, rowY + ROW_HEIGHT);
        for (int i = 0; i < count; i++) graphics.drawString(font, lines.get(i), x, y + i * font.lineHeight, 0xFF38291E, false);
        graphics.disableScissor();
    }

    private static void drawScrollBar(GuiGraphics graphics, int x, int y, int height, int offset, int total, int visible) {
        graphics.fill(x, y, x + 2, y + height, 0x446C5137);
        int thumb = Math.max(5, height * visible / total);
        int top = y + (height - thumb) * offset / Math.max(1, total - visible);
        graphics.fill(x, top, x + 2, top + thumb, 0xFF795B39);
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
            descriptionOffset = 0;
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return super.mouseClicked(localX(mouseX), localY(mouseY), button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return super.mouseReleased(localX(mouseX), localY(mouseY), button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return super.mouseDragged(localX(mouseX), localY(mouseY), button, dragX / bookScale, dragY / bookScale);
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        super.mouseMoved(localX(mouseX), localY(mouseY));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        double x = localX(mouseX), y = localY(mouseY);
        SpellPage page = session.currentPage();
        if (page != null && deltaY != 0) {
            int direction = deltaY < 0 ? 1 : -1;
            if (x >= RIGHT_X && x <= RIGHT_X + PAGE_WIDTH + 7 && y >= ROW_TOP && y < ROW_TOP + VISIBLE_ROWS * ROW_HEIGHT
                    && page.descriptors().size() > VISIBLE_ROWS) {
                scrollOffset = clampScroll(scrollOffset + direction);
                return true;
            }
            if (x >= LEFT_X && x <= LEFT_X + PAGE_WIDTH && y >= DESCRIPTION_TOP && y < 201) {
                int visible = Math.max(1, (DESCRIPTION_BOTTOM - DESCRIPTION_TOP) / font.lineHeight);
                int total = font.split(spellDescription(page), PAGE_WIDTH - 5).size();
                if (total > visible) {
                    descriptionOffset = Math.clamp(descriptionOffset + direction, 0, total - visible);
                    return true;
                }
            }
        }
        return super.mouseScrolled(x, y, deltaX, deltaY);
    }

    private double localX(double x) { return (x - bookX) / bookScale; }
    private double localY(double y) { return (y - bookY) / bookScale; }

    @Override
    public void removed() {
        bookBackground.close();
        if (!closeRequested) {
            closeRequested = true;
            session.requestClose();
        }
        super.removed();
    }

    private int clampScroll(int offset) {
        SpellPage page = session.currentPage();
        int count = page == null ? 0 : page.descriptors().size();
        return Math.max(0, Math.min(offset, Math.max(0, count - VISIBLE_ROWS)));
    }

    private Component spellName(SpellPage page) {
        if ("ironsable".equals(page.spellId().getNamespace()))
            return Component.literal(dev.arcanum.irons.nativeaddons.NativeAddonCatalog.name(page.spellId().toString()));
        if (ARCANUM_FIREBALL.equals(page.spellId())) return Component.literal("Bola de Fogo");
        var spell = SpellRegistry.getSpell(page.spellId());
        return spell == SpellRegistry.none() ? Component.literal(humanize(page.spellId().getPath()))
                : spell.getDisplayName(Minecraft.getInstance().player);
    }

    private String labelFor(SpellPage page, String key) {
        for (var descriptor : page.descriptors()) {
            if (descriptor.key().equals(key) && !descriptor.label().isBlank()) return descriptor.label();
        }
        String spell = page.spellId().getPath();
        if ("size".equals(key)) {
            if ("portal".equals(spell)) return "Tamanho do portal";
            if ("fireball".equals(spell)) return "Tamanho da bola";
        }
        return switch (key) {
            case "size" -> "Tamanho";
            case "speed" -> "Velocidade";
            case "range" -> "Alcance";
            default -> humanize(key);
        };
    }

    private String explanationFor(SpellPage page, String key) {
        for (var descriptor : page.descriptors()) {
            if (descriptor.key().equals(key) && !descriptor.help().isBlank()) return descriptor.help();
        }
        String spell = page.spellId().getPath();
        if ("size".equals(key)) {
            if ("portal".equals(spell)) return "Largura e altura dos dois portais conjurados, incluindo a área de passagem.";
            if ("fireball".equals(spell)) return "Tamanho da bola de fogo e raio da explosão no impacto.";
        }
        if ("speed".equals(key)) return "Velocidade de voo da bola de fogo.";
        if ("range".equals(key)) return "Distância máxima percorrida pela bola de fogo.";
        return "Ajuste específico desta magia.";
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

    private static void drawCircle(GuiGraphics graphics, int centerX, int centerY, int radius, int color) {
        for (int dy = -radius; dy <= radius; dy++) {
            int halfWidth = (int) Math.floor(Math.sqrt(radius * radius - dy * dy));
            graphics.fill(centerX - halfWidth, centerY + dy, centerX + halfWidth + 1, centerY + dy + 1, color);
        }
    }
}
