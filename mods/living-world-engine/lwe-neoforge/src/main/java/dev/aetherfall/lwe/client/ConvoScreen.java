package dev.aetherfall.lwe.client;

import dev.aetherfall.lwe.talk.ConvoNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * A tela da conversa: painel embaixo com o nome do NPC, as últimas falas e as opções (botões, ou teclas 1–9).
 * Não pausa o jogo e não escurece o mundo (dá para ver o NPC). Esc = "Deixa pra lá".
 */
public final class ConvoScreen extends Screen {
    final long session;
    private ConvoNet.Page page;
    /** Fechada pelo servidor ou já encerrada: não manda "Deixa pra lá". */
    private boolean quiet;
    private final List<ItemStack> icons = new ArrayList<>();
    private final List<Button> choiceButtons = new ArrayList<>();

    ConvoScreen(ConvoNet.Page page) {
        super(Component.literal(page.npcName()));
        this.session = page.session();
        this.page = page;
    }

    void update(ConvoNet.Page p) {
        this.page = p;
        if (minecraft != null) rebuildWidgets();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** Quantas linhas de botões (duas colunas quando há mais de 3 opções). */
    private int buttonRows() {
        if (page.closing()) return 1;
        int n = page.choices().size();
        return n > 3 ? (n + 1) / 2 : n;
    }

    /** Fração da altura da tela acima do painel (onde o NPC deve aparecer). */
    float freeFraction() {
        return height <= 0 ? 0.55f : Mth.clamp(panelTop() / (float) height, 0.25f, 1f);
    }

    private int panelTop() {
        return height - 8 - buttonRows() * 18 - 6 - TEXT_ROWS * 10 - 18;
    }

    /** Linhas de fala visíveis (as mais novas). */
    private static final int TEXT_ROWS = 3;

    @Override
    protected void init() {
        icons.clear();
        choiceButtons.clear();
        int w = Math.min(330, width - 24) - 16;
        int x = (width - w) / 2;
        int bottom = height - 8;
        if (page.closing()) {
            addRenderableWidget(Button.builder(Component.literal("Fechar"), b -> onClose()).bounds(x, bottom - 16, w, 16).build());
            return;
        }
        List<ConvoNet.Choice> cs = page.choices();
        int rows = buttonRows();
        boolean two = cs.size() > 3;
        int bw = two ? (w - 4) / 2 : w;
        int top = bottom - rows * 18 + 2;
        for (int i = 0; i < cs.size(); i++) {
            ConvoNet.Choice c = cs.get(i);
            ItemStack icon = icon(c.item());
            icons.add(icon);
            String text = icon.isEmpty() || !c.item().isEmpty() && c.label().isEmpty() ? c.label() : icon.getHoverName().getString();
            if (!icon.isEmpty()) text = icon.getHoverName().getString();
            String label = (i + 1) + ". " + text;
            int room = bw - 8 - (icon.isEmpty() ? 0 : 18);
            if (font.width(label) > room) label = font.plainSubstrByWidth(label, room - font.width("…")) + "…";
            if (!icon.isEmpty()) label = "    " + label;
            int col = two ? i % 2 : 0, row = two ? i / 2 : i;
            String id = c.id();
            Button b = Button.builder(Component.literal(label), btn -> pick(id))
                    .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(text)))
                    .bounds(x + col * (bw + 4), top + row * 18, bw, 16).build();
            choiceButtons.add(addRenderableWidget(b));
        }
    }

    private static ItemStack icon(String id) {
        if (id == null || id.isEmpty()) return ItemStack.EMPTY;
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null || !BuiltInRegistries.ITEM.containsKey(rl)) return ItemStack.EMPTY;
        return new ItemStack(BuiltInRegistries.ITEM.get(rl));
    }

    private void pick(String id) {
        if (id.equals(ConvoNet.LEAVE)) {
            onClose();
            return;
        }
        ConvoClient.choose(id);
        for (Button b : choiceButtons) b.active = false; // espera a resposta (sem clique duplo)
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        // Sem desfoque nem escurecer o mundo: o NPC fica à vista.
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        int w = Math.min(330, width - 24);
        int x = (width - w) / 2;
        int top = panelTop();
        g.fill(x, top, x + w, height - 6, 0xB0101018);
        g.fill(x, top, x + w, top + 1, 0xFFE0B040);
        g.drawString(font, page.npcName(), x + 8, top + 5, 0xFFE0B040);
        // As últimas falas que cabem (as mais novas embaixo).
        List<FormattedCharSequence> rows = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        for (ConvoNet.Line l : page.lines()) {
            String text = l.npc() ? l.text() : "Você: " + l.text();
            for (FormattedCharSequence s : font.split(Component.literal(text), w - 16)) {
                rows.add(s);
                colors.add(l.npc() ? 0xFFFFFFFF : 0xFFA0C8FF);
            }
        }
        int from = Math.max(0, rows.size() - TEXT_ROWS);
        int y = top + 17;
        for (int i = from; i < rows.size(); i++) {
            g.drawString(font, rows.get(i), x + 8, y, colors.get(i));
            y += 10;
        }
        super.render(g, mouseX, mouseY, partial);
        for (int i = 0; i < choiceButtons.size() && i < icons.size(); i++) {
            ItemStack st = icons.get(i);
            if (!st.isEmpty()) g.renderItem(st, choiceButtons.get(i).getX() + 3, choiceButtons.get(i).getY());
        }
    }

    /** Escolhe a opção {@code i} (0 = primeira), como um clique. */
    void pickIndex(int i) {
        if (page.closing()) {
            onClose();
            return;
        }
        if (i >= 0 && i < page.choices().size()) pick(page.choices().get(i).id());
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (!page.closing() && key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_9) {
            int i = key - GLFW.GLFW_KEY_1;
            if (i < page.choices().size() && (i >= choiceButtons.size() || choiceButtons.get(i).active)) {
                pick(page.choices().get(i).id());
                return true;
            }
        }
        return super.keyPressed(key, scan, mods);
    }

    /** Esc, "Fechar" ou "Deixa pra lá". */
    @Override
    public void onClose() {
        boolean leave = !quiet && !page.closing();
        quiet = true;
        ConvoClient.screenClosed(this, leave);
        super.onClose();
    }

    /** O servidor mandou fechar (ou a conversa já acabou): fecha sem avisar. */
    void closeQuietly() {
        quiet = true;
        if (minecraft != null && minecraft.screen == this) minecraft.setScreen(null);
        ConvoClient.screenClosed(this, false);
    }

    @Override
    public void removed() {
        // Fechada por fora (outra tela abriu por cima, morte, menu): a conversa não fica pendurada.
        if (!quiet) {
            quiet = true;
            ConvoClient.screenClosed(this, !page.closing());
        }
        super.removed();
    }
}
