package dev.arcanum.irons.client.catalog;

import dev.arcanum.irons.tuning.catalog.Availability;
import dev.arcanum.irons.tuning.catalog.KnowledgeState;
import dev.arcanum.irons.tuning.catalog.PlayerCatalogEntry;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Read-only catalog view; selection and casting remain explicit server requests. */
public final class ArcanumSpellCatalogScreen extends Screen {
    private static final int HEADER_HEIGHT = 44;
    private static final int FULL_FOOTER_HEIGHT = 84;
    private static final int ROW_HEIGHT = 30;
    private final PlayerCatalogUiSession session;
    private final List<PlayerCatalogEntry> displayedEntries = new ArrayList<>();
    private ResourceLocation focusedSpellId;
    private List<ResourceLocation> lastPageIds = List.of();
    private int panelX, panelY, panelWidth, panelHeight;
    private int listX, listY, listWidth, listClipBottom, visibleRows, scrollOffset, footerHeight;
    private int detailX, detailY, detailWidth, detailHeight;
    private boolean sideDetails, closeRequested;
    private PageButton previousPage, nextPage;
    private Button selectButton, castButton, moveUpButton, moveDownButton, bookButton;
    private ResourceLocation cachedIconId, cachedIcon;
    private boolean iconResolved;

    public ArcanumSpellCatalogScreen(PlayerCatalogUiSession session) {
        super(Component.literal("Catálogo de magias"));
        this.session = session;
    }

    @Override
    protected void init() {
        panelWidth = Math.max(1, Math.min(620, width - 16));
        panelHeight = Math.max(1, Math.min(440, height - 12));
        panelX = (width - panelWidth) / 2;
        panelY = (height - panelHeight) / 2;
        footerHeight = panelHeight < 190 ? 58 : FULL_FOOTER_HEIGHT;
        sideDetails = panelWidth >= 480 && panelHeight >= 260;
        listX = panelX + 10;
        listY = panelY + HEADER_HEIGHT;
        listWidth = sideDetails ? Math.max(190, (panelWidth - 34) * 57 / 100) : panelWidth - 20;
        if (sideDetails) {
            detailX = listX + listWidth + 8;
            detailY = listY;
            detailWidth = panelX + panelWidth - 10 - detailX;
            detailHeight = Math.max(1, panelHeight - HEADER_HEIGHT - footerHeight - 2);
        } else {
            detailX = listX;
            detailWidth = listWidth;
            detailHeight = panelHeight < 190 ? 28 : 34;
            detailY = Math.max(listY + 1, panelY + panelHeight - footerHeight - detailHeight - 2);
        }
        int listBottom = sideDetails ? panelY + panelHeight - footerHeight - 4 : detailY - 4;
        listClipBottom = Math.max(listY + ROW_HEIGHT, listBottom);
        visibleRows = Math.max(1, (listBottom - listY) / ROW_HEIGHT);
        scrollOffset = clampScroll(scrollOffset);

        previousPage = addRenderableWidget(new PageButton(0, 0, false,
                button -> navigatePage(-1), true));
        nextPage = addRenderableWidget(new PageButton(0, 0, true,
                button -> navigatePage(1), true));
        selectButton = addRenderableWidget(Button.builder(Component.literal("Selecionar"),
                        button -> selectFocused())
                .size(60, 18).tooltip(Tooltip.create(Component.literal("Pedir ao servidor para selecionar esta magia"))).build());
        castButton = addRenderableWidget(Button.builder(Component.literal("Conjurar"),
                        button -> castSelected())
                .size(60, 18).tooltip(Tooltip.create(Component.literal("Conjurar a magia selecionada"))).build());
        moveUpButton = addRenderableWidget(Button.builder(Component.literal("↑"),
                        button -> moveFocused(-1))
                .size(22, 18).tooltip(Tooltip.create(Component.literal("Mover antes da magia anterior"))).build());
        moveDownButton = addRenderableWidget(Button.builder(Component.literal("↓"),
                        button -> moveFocused(1))
                .size(22, 18).tooltip(Tooltip.create(Component.literal("Mover depois da magia seguinte"))).build());
        bookButton = addRenderableWidget(Button.builder(Component.literal("Livro"),
                        button -> PlayerCatalogClientEntry.openBook(session))
                .size(56, 18).tooltip(Tooltip.create(Component.literal("Voltar ao livro de magias"))).build());
        positionWidgets();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        syncPage();
        scrollOffset = clampScroll(scrollOffset);
        positionWidgets();
        graphics.fill(0, 0, width, height, 0xAA17120F);
        graphics.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, 0xFFE9D9B4);
        graphics.fill(panelX + 2, panelY + 2, panelX + panelWidth - 2, panelY + panelHeight - 2, 0xFFF2E7CA);
        drawHeader(graphics);
        drawRows(graphics);
        drawDetails(graphics);
        drawFooter(graphics);
        updateWidgetStates();
        super.render(graphics, mouseX, mouseY, partialTick);
        drawHoveredEntryTooltip(graphics, mouseX, mouseY);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Use a plain dim overlay and parchment panel; do not invoke a world blur.
    }

    private void drawHeader(GuiGraphics graphics) {
        graphics.drawString(font, Component.literal("Catálogo de magias"), panelX + 12, panelY + 10,
                0xFF38291E, false);
        String total = panelHeight < 190
                ? session.totalEntries() + " magias · " + session.feedback()
                : "Magias no catálogo: " + session.totalEntries();
        if (total == null || total.isBlank()) total = "Magias no catálogo: " + session.totalEntries();
        drawClipped(graphics, Component.literal(total), panelX + 12, panelY + 25,
                panelWidth - 24, 0xFF69543D);
        graphics.fill(panelX + 9, panelY + HEADER_HEIGHT - 2,
                panelX + panelWidth - 9, panelY + HEADER_HEIGHT - 1, 0x664B3422);
    }

    private void drawRows(GuiGraphics graphics) {
        graphics.enableScissor(listX, listY, listX + listWidth,
                listClipBottom);
        for (int row = 0; row < visibleRows; row++) {
            int index = scrollOffset + row;
            if (index >= displayedEntries.size()) break;
            PlayerCatalogEntry entry = displayedEntries.get(index);
            int y = listY + row * ROW_HEIGHT;
            boolean focused = entry.spellId().equals(focusedSpellId);
            boolean selected = entry.spellId().equals(session.selectedSpellId());
            int color = focused ? 0x665F432C : ((row & 1) == 0 ? 0x332F241A : 0x221B1712);
            graphics.fill(listX, y, listX + listWidth, y + ROW_HEIGHT - 1, color);
            if (selected) graphics.fill(listX, y, listX + 2, y + ROW_HEIGHT - 1, 0xFF4B815E);
            drawSpellIcon(graphics, entry, listX + 16, y + ROW_HEIGHT / 2, 9);
            int textX = listX + 31;
            int textWidth = Math.max(1, listWidth - 36);
            Component title = spellName(entry);
            drawClipped(graphics, title, textX, y + 3, textWidth,
                    entry.knowledge() == KnowledgeState.UNKNOWN ? 0xFF6B563F : 0xFF38291E);
            String detail = compactDetails(entry);
            drawClipped(graphics, Component.literal(detail), textX, y + 17,
                    textWidth, 0xFF725B43);
        }
        graphics.disableScissor();
    }

    private void drawDetails(GuiGraphics graphics) {
        graphics.fill(detailX, detailY, detailX + detailWidth, detailY + detailHeight, 0x332F241A);
        PlayerCatalogEntry entry = focusedEntry();
        int pad = 7;
        if (entry == null) {
            drawClipped(graphics, Component.literal("Escolha uma magia da lista."),
                    detailX + pad, detailY + pad, detailWidth - 2 * pad, 0xFF584432);
            return;
        }
        if (!sideDetails) {
            if (entry.knowledge() == KnowledgeState.UNKNOWN) {
                drawClipped(graphics, Component.literal("Magia incompreendida"), detailX + 6,
                        detailY + 8, detailWidth - 12, 0xFF785D43);
            } else {
                drawClipped(graphics, Component.literal(knowledgeName(entry.knowledge()) + " · " + originName(entry)),
                        detailX + 6, detailY + 2, detailWidth - 12, 0xFF69543D);
                drawClipped(graphics, Component.literal("Disponibilidade: " + availabilityName(entry.availability())),
                        detailX + 6, detailY + 16, detailWidth - 12, 0xFF69543D);
            }
            return;
        }
        int iconX = detailX + Math.min(detailWidth / 2, 26);
        int iconY = detailY + 23;
        drawSpellIcon(graphics, entry, iconX, iconY, sideDetails ? 17 : 12);
        int textX = sideDetails ? detailX + 48 : detailX + 38;
        int textWidth = Math.max(1, detailWidth - (textX - detailX) - pad);
        drawClipped(graphics, spellName(entry), textX, detailY + 8, textWidth,
                entry.knowledge() == KnowledgeState.UNKNOWN ? 0xFF6B563F : 0xFF38291E);
        if (entry.knowledge() == KnowledgeState.UNKNOWN) return;
        int y = detailY + 42;
        drawDetailLine(graphics, "Conhecimento: " + knowledgeName(entry.knowledge()), y, textX, textWidth);
        drawDetailLine(graphics, "Origem: " + originName(entry), y += 15, textX, textWidth);
        drawDetailLine(graphics, "Livro: " + entry.bookBaseLevel()
                + " · Aprendida: " + entry.learnedBaseLevel(), y += 15, textX, textWidth);
        drawDetailLine(graphics, "Autorizada: " + entry.authorizedBaseLevel()
                + " · Resolvida: " + entry.resolvedCastBaseLevel(), y += 15, textX, textWidth);
        drawDetailLine(graphics, "Disponibilidade: " + availabilityName(entry.availability()),
                y += 15, textX, textWidth);
        if (entry.spellId().equals(session.selectedSpellId())
                && y + 15 + font.lineHeight < detailY + detailHeight - 2)
            drawDetailLine(graphics, "Selecionada pelo servidor", y + 15, textX, textWidth, 0xFF236340);
    }

    private void drawFooter(GuiGraphics graphics) {
        String feedback = session.feedback();
        if (feedback == null || feedback.isBlank()) feedback = "Selecione uma magia para ver ações.";
        int color = session.hasError() ? 0xFF9D2924 : session.busy() ? 0xFF8A5B1D : 0xFF65503C;
        if (footerHeight == FULL_FOOTER_HEIGHT) {
            drawClipped(graphics, Component.literal(feedback), panelX + 12,
                    panelY + panelHeight - footerHeight + 1, panelWidth - 24, color);
        }
        int pageLabelY = panelY + panelHeight - (footerHeight == FULL_FOOTER_HEIGHT ? 24 : 19);
        drawClipped(graphics, Component.literal(pageLabel()), panelX + 64,
                pageLabelY, Math.max(1, panelWidth - 74), 0xFF65503C);
    }

    private void drawSpellIcon(GuiGraphics graphics, PlayerCatalogEntry entry, int centerX, int centerY, int radius) {
        drawCircle(graphics, centerX, centerY, radius + 2, 0xFF72583D);
        drawCircle(graphics, centerX, centerY, radius, 0xFFE9D9B4);
        if (entry.knowledge() == KnowledgeState.UNKNOWN) {
            graphics.drawCenteredString(font, "?", centerX, centerY - font.lineHeight / 2, 0xFF56402A);
            return;
        }
        ResourceLocation icon = spellIcon(entry);
        if (icon != null) {
            int size = Math.min(16, radius * 2 - 2);
            graphics.blit(icon, centerX - size / 2, centerY - size / 2,
                    size, size, 0, 0, 16, 16, 16, 16);
        } else {
            graphics.renderItem(Items.BOOK.getDefaultInstance(), centerX - 8, centerY - 8);
        }
    }

    private ResourceLocation spellIcon(PlayerCatalogEntry entry) {
        if (iconResolved && entry.spellId().equals(cachedIconId)
                && (cachedIcon == null || Minecraft.getInstance().getResourceManager().getResource(cachedIcon).isPresent()))
            return cachedIcon;
        iconResolved = true;
        cachedIconId = entry.spellId();
        cachedIcon = null;
        var spell = SpellRegistry.getSpell(entry.spellId());
        if (spell == SpellRegistry.none()) return null;
        ResourceLocation candidate = spell.getSpellIconResource();
        if (candidate != null && Minecraft.getInstance().getResourceManager().getResource(candidate).isPresent())
            cachedIcon = candidate;
        return cachedIcon;
    }

    private Component spellName(PlayerCatalogEntry entry) {
        if (entry.knowledge() == KnowledgeState.UNKNOWN) return Component.literal("Magia incompreendida");
        var spell = SpellRegistry.getSpell(entry.spellId());
        return spell == SpellRegistry.none()
                ? Component.literal(humanize(entry.spellId().getPath()))
                : spell.getDisplayName(Minecraft.getInstance().player);
    }

    private String compactDetails(PlayerCatalogEntry entry) {
        if (entry.knowledge() == KnowledgeState.UNKNOWN) return "Conhecimento desconhecido";
        return originName(entry) + " · Livro " + entry.bookBaseLevel()
                + " · Aprendida " + entry.learnedBaseLevel() + " · Resolvida " + entry.resolvedCastBaseLevel();
    }

    private String originName(PlayerCatalogEntry entry) {
        boolean book = (entry.originFlags() & PlayerCatalogEntry.BOOK) != 0;
        boolean learned = (entry.originFlags() & PlayerCatalogEntry.PLAYER_UNLOCK) != 0;
        if (book && learned) return "Livro + Aprendida";
        if (book) return "Livro";
        if (learned) return "Aprendida";
        return "Origem desconhecida";
    }

    private static String knowledgeName(KnowledgeState knowledge) {
        return switch (knowledge) {
            case UNGATED -> "Sem requisito";
            case UNKNOWN -> "Desconhecida";
            case KNOWN -> "Conhecida";
        };
    }

    private static String availabilityName(Availability availability) {
        return switch (availability) {
            case AVAILABLE -> "Disponível";
            case UNKNOWN -> "Desconhecida";
            case CONDITION_UNMET -> "Condição não atendida";
            case DISABLED -> "Desativada";
            case INVALID_LEVEL -> "Nível inválido";
            case NO_BOOK -> "Sem grimório";
            case NOT_LEARNED -> "Não aprendida";
        };
    }

    private void drawDetailLine(GuiGraphics graphics, String text, int y, int x, int maxWidth) {
        drawDetailLine(graphics, text, y, x, maxWidth, 0xFF69543D);
    }

    private void drawDetailLine(GuiGraphics graphics, String text, int y, int x, int maxWidth, int color) {
        drawClipped(graphics, Component.literal(text), x, y, maxWidth, color);
    }

    private void drawRowTooltip(GuiGraphics graphics, PlayerCatalogEntry entry, int rowY, int mouseX, int mouseY) {
        if (mouseX < listX || mouseX >= listX + listWidth || mouseY < rowY || mouseY >= rowY + ROW_HEIGHT) return;
        if (entry.knowledge() == KnowledgeState.UNKNOWN) {
            graphics.renderTooltip(font, List.of(Component.literal("Magia incompreendida")), Optional.empty(), mouseX, mouseY);
            return;
        }
        // The full row details stay available even when the narrow layout clips them.
        String levels = "Livro " + entry.bookBaseLevel() + " · Aprendida " + entry.learnedBaseLevel()
                + " · Autorizada " + entry.authorizedBaseLevel() + " · Resolvida " + entry.resolvedCastBaseLevel();
        graphics.renderTooltip(font, List.of(Component.literal(knowledgeName(entry.knowledge())),
                Component.literal(originName(entry)), Component.literal(levels),
                Component.literal("Disponibilidade: " + availabilityName(entry.availability()))), Optional.empty(), mouseX, mouseY);
    }

    private void drawHoveredEntryTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        if (mouseX < listX || mouseX >= listX + listWidth || mouseY < listY
                || mouseY >= Math.min(listClipBottom, listY + visibleRows * ROW_HEIGHT)) return;
        int index = scrollOffset + (int) ((mouseY - listY) / ROW_HEIGHT);
        if (index >= 0 && index < displayedEntries.size())
            drawRowTooltip(graphics, displayedEntries.get(index), listY + (index - scrollOffset) * ROW_HEIGHT,
                    mouseX, mouseY);
    }

    private void updateWidgetStates() {
        PlayerCatalogEntry focused = focusedEntry();
        boolean idle = session.usable() && !session.busy();
        boolean known = focused != null && focused.knowledge() != KnowledgeState.UNKNOWN;
        boolean available = focused != null && focused.availability() == Availability.AVAILABLE;
        selectButton.active = idle && known && available;
        castButton.active = idle && known && available && focusedSpellId != null
                && focusedSpellId.equals(session.selectedSpellId());
        moveUpButton.active = canMove(-1, focused, idle);
        moveDownButton.active = canMove(1, focused, idle);
        bookButton.active = session.usable() && !session.busy();
        previousPage.active = session.usable() && !session.busy() && session.hasPrevious();
        nextPage.active = session.usable() && !session.busy() && session.hasNext();
    }

    private boolean canMove(int direction, PlayerCatalogEntry entry, boolean idle) {
        if (!idle || entry == null || entry.knowledge() == KnowledgeState.UNKNOWN) return false;
        int index = indexOfFocused();
        if (index < 0) return false;
        if (direction < 0) return index > 0;
        if (index + 1 >= displayedEntries.size()) return false;
        return index + 2 < displayedEntries.size() || !session.hasNext();
    }

    private void selectFocused() {
        PlayerCatalogEntry entry = focusedEntry();
        if (entry != null && entry.knowledge() != KnowledgeState.UNKNOWN
                && entry.availability() == Availability.AVAILABLE && session.usable() && !session.busy())
            session.select(entry.spellId());
    }

    private void castSelected() {
        PlayerCatalogEntry entry = focusedEntry();
        ResourceLocation selected = session.selectedSpellId();
        if (entry != null && selected != null && selected.equals(entry.spellId())
                && entry.knowledge() != KnowledgeState.UNKNOWN && entry.availability() == Availability.AVAILABLE
                && session.usable() && !session.busy()) session.cast(entry.spellId());
    }

    private void moveFocused(int direction) {
        PlayerCatalogEntry entry = focusedEntry();
        if (!canMove(direction, entry, session.usable() && !session.busy())) return;
        int index = indexOfFocused();
        ResourceLocation before;
        if (direction < 0) before = displayedEntries.get(index - 1).spellId();
        else if (index + 2 < displayedEntries.size()) before = displayedEntries.get(index + 2).spellId();
        else before = null; // Null means append, allowed only at the actual end of the catalog.
        session.move(entry.spellId(), before);
    }

    private void navigatePage(int direction) {
        if (!session.usable() || session.busy()) return;
        session.page(direction);
        scrollOffset = 0;
    }

    private void syncPage() {
        displayedEntries.clear();
        List<PlayerCatalogEntry> entries = session.entries();
        if (entries != null) displayedEntries.addAll(entries);
        List<ResourceLocation> ids = displayedEntries.stream().map(PlayerCatalogEntry::spellId).toList();
        if (!ids.equals(lastPageIds)) {
            lastPageIds = ids;
            scrollOffset = 0;
            if (focusedSpellId == null || displayedEntries.stream().noneMatch(e -> e.spellId().equals(focusedSpellId))) {
                ResourceLocation serverSelected = session.selectedSpellId();
                focusedSpellId = ids.contains(serverSelected) ? serverSelected
                        : displayedEntries.isEmpty() ? null : displayedEntries.getFirst().spellId();
            }
            int focusedIndex = indexOfFocused();
            if (focusedIndex >= visibleRows) scrollOffset = focusedIndex - visibleRows + 1;
        }
    }

    private void positionWidgets() {
        int innerWidth = Math.max(1, panelWidth - 20);
        int gap = innerWidth >= 240 ? 3 : 1;
        int arrowWidth = Math.min(22, Math.max(12, (innerWidth - 4 * gap) / 9));
        int remaining = Math.max(1, innerWidth - 2 * arrowWidth - 4 * gap);
        int selectWidth = Math.min(64, remaining / 3);
        int bookWidth = Math.min(62, remaining / 3);
        int castWidth = Math.min(76, Math.max(44, remaining - selectWidth - bookWidth));
        int groupWidth = selectWidth + castWidth + 2 * arrowWidth + bookWidth + 4 * gap;
        int x = panelX + Math.max(10, (panelWidth - groupWidth) / 2);
        boolean compact = footerHeight < FULL_FOOTER_HEIGHT;
        selectButton.setMessage(Component.literal(selectWidth < 48 ? "Sel." : "Selecionar"));
        castButton.setMessage(Component.literal(castWidth < 56 ? "Usar" : "Conjurar"));
        bookButton.setMessage(Component.literal(bookWidth < 42 ? "L." : "Livro"));
        int buttonsY = panelY + panelHeight - (compact ? 39 : 56);
        setBounds(selectButton, x, buttonsY, selectWidth, 18); x += selectWidth + gap;
        setBounds(castButton, x, buttonsY, castWidth, 18); x += castWidth + gap;
        setBounds(moveUpButton, x, buttonsY, arrowWidth, 18); x += arrowWidth + gap;
        setBounds(moveDownButton, x, buttonsY, arrowWidth, 18); x += arrowWidth + gap;
        setBounds(bookButton, Math.min(x, panelX + panelWidth - 10 - bookWidth), buttonsY, bookWidth, 18);
        int pageButtonsY = panelY + panelHeight - (compact ? 16 : 28);
        setBounds(previousPage, panelX + 10, pageButtonsY, 23, 13);
        setBounds(nextPage, panelX + 36, pageButtonsY, 23, 13);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        if (button == 0 && mouseX >= listX && mouseX < listX + listWidth
                && mouseY >= listY && mouseY < Math.min(listClipBottom, listY + visibleRows * ROW_HEIGHT)) {
            int row = (int) ((mouseY - listY) / ROW_HEIGHT);
            int index = scrollOffset + row;
            if (index >= 0 && index < displayedEntries.size()) {
                focusedSpellId = displayedEntries.get(index).spellId();
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        if (deltaY != 0 && mouseX >= listX && mouseX <= listX + listWidth
                && mouseY >= listY && mouseY < Math.min(listClipBottom, listY + visibleRows * ROW_HEIGHT)
                && displayedEntries.size() > visibleRows) {
            scrollOffset = clampScroll(scrollOffset + (deltaY < 0 ? 1 : -1));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
    }

    @Override
    public void removed() {
        if (!closeRequested) {
            closeRequested = true;
            session.requestClose();
        }
        super.removed();
    }

    @Override
    public void onClose() {
        PlayerCatalogClientEntry.cancelBookNavigation(session);
        super.onClose();
    }

    private PlayerCatalogEntry focusedEntry() {
        if (focusedSpellId == null) return null;
        return displayedEntries.stream().filter(entry -> entry.spellId().equals(focusedSpellId)).findFirst().orElse(null);
    }

    private int indexOfFocused() {
        for (int i = 0; i < displayedEntries.size(); i++)
            if (displayedEntries.get(i).spellId().equals(focusedSpellId)) return i;
        return -1;
    }

    private String pageLabel() {
        if (displayedEntries.isEmpty()) return "0 / " + session.totalEntries();
        int first = displayedEntries.getFirst().logicalIndex() + 1;
        int last = displayedEntries.getLast().logicalIndex() + 1;
        return first + "–" + last + " / " + session.totalEntries();
    }

    private int clampScroll(int offset) {
        return Math.max(0, Math.min(offset, Math.max(0, displayedEntries.size() - visibleRows)));
    }

    private void drawClipped(GuiGraphics graphics, Component text, int x, int y, int maxWidth, int color) {
        int right = x + Math.max(1, maxWidth);
        graphics.enableScissor(Math.max(0, x), Math.max(0, y - 1), Math.min(width, right), Math.min(height, y + font.lineHeight + 1));
        graphics.drawString(font, text, x, y, color, false);
        graphics.disableScissor();
    }

    private static void setBounds(AbstractWidget widget, int x, int y, int w, int h) {
        widget.setX(x); widget.setY(y); widget.setWidth(w); widget.setHeight(h);
    }

    private static void drawCircle(GuiGraphics graphics, int centerX, int centerY, int radius, int color) {
        for (int dy = -radius; dy <= radius; dy++) {
            int half = (int) Math.floor(Math.sqrt(radius * radius - dy * dy));
            graphics.fill(centerX - half, centerY + dy, centerX + half + 1, centerY + dy + 1, color);
        }
    }

    private static String humanize(String path) {
        String value = path.replace('_', ' ').replace('-', ' ');
        return value.isEmpty() ? value : Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }

}
