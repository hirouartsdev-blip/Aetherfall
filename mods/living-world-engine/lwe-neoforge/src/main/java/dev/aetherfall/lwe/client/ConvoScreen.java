package dev.aetherfall.lwe.client;

import dev.aetherfall.lwe.talk.ConvoNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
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

    private int panelTop() {
        int rows = page.closing() ? 1 : page.choices().size();
        return height - 12 - rows * 22 - 12 - 4 * 11 - 22;
    }

    @Override
    protected void init() {
        icons.clear();
        choiceButtons.clear();
        int w = Math.min(320, width - 40);
        int x = (width - w) / 2;
        int y = height - 12;
        if (page.closing()) {
            y -= 22;
            addRenderableWidget(Button.builder(Component.literal("Fechar"), b -> onClose()).bounds(x, y, w, 20).build());
            return;
        }
        List<ConvoNet.Choice> cs = page.choices();
        y -= cs.size() * 22;
        for (int i = 0; i < cs.size(); i++) {
            ConvoNet.Choice c = cs.get(i);
            ItemStack icon = icon(c.item());
            icons.add(icon);
            String label = (i + 1) + ". " + (icon.isEmpty() || !c.label().isEmpty() && c.item().isEmpty() ? c.label()
                    : icon.getHoverName().getString());
            if (!icon.isEmpty()) label = "    " + label;
            String id = c.id();
            Button b = Button.builder(Component.literal(label), btn -> pick(id)).bounds(x, y + i * 22, w, 20).build();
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
        int w = Math.min(340, width - 24);
        int x = (width - w) / 2;
        int top = panelTop();
        g.fill(x, top, x + w, height - 6, 0xB0101018);
        g.fill(x, top, x + w, top + 1, 0xFFE0B040);
        g.drawString(font, page.npcName(), x + 8, top + 6, 0xFFE0B040);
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
        int max = 4;
        int from = Math.max(0, rows.size() - max);
        int y = top + 20;
        for (int i = from; i < rows.size(); i++) {
            g.drawString(font, rows.get(i), x + 8, y, colors.get(i));
            y += 11;
        }
        super.render(g, mouseX, mouseY, partial);
        for (int i = 0; i < choiceButtons.size() && i < icons.size(); i++) {
            ItemStack st = icons.get(i);
            if (!st.isEmpty()) g.renderItem(st, choiceButtons.get(i).getX() + 4, choiceButtons.get(i).getY() + 2);
        }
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
