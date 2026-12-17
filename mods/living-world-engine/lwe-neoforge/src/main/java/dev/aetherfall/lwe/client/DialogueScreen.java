package dev.aetherfall.lwe.client;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.talk.DialoguePage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * A tela de conversa com um NPC. O mundo continua aparecendo atrás (nada de escurecer ou borrar),
 * o NPC que está na frente do jogador é desenhado ao vivo no retrato (acompanha o mouse com o olhar)
 * e a fala aparece aos poucos. As escolhas são botões do próprio Minecraft, com teclas 1 a 9.
 */
public final class DialogueScreen extends Screen {
    private static final int GOLD = 0xFFE8C77A, BORDER = 0xFFB08850, TEXT = 0xFFF2EAD8, DIM = 0xFFB4A890;
    /** Letras por tick na fala que aparece aos poucos. */
    private static final float SPEED = 2.2f;

    private DialoguePage.Payload page;
    private List<FormattedCharSequence> wrapped = List.of();
    private int totalChars;
    private float shown;
    private int px, py, pw, ph, textX, textY, textW;

    /** Conversa automática (sessão do servidor) mostrada nesta tela; -1 = conversa de clique de sempre. */
    long convoSession = -1;
    /** A conversa automática já acabou do lado do servidor (ou ele mandou fechar): fechar não avisa nada. */
    boolean convoQuiet;

    private DialogueScreen(DialoguePage.Payload page) {
        super(Component.literal(page.name()));
        this.page = page;
    }

    /** Abre a tela (ou troca a página, se ela já está aberta). */
    public static void open(DialoguePage.Payload page) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof DialogueScreen d) {
            d.page = page;
            d.shown = 0;
            d.rebuildWidgets();
        } else {
            mc.setScreen(new DialogueScreen(page));
        }
    }

    @EventBusSubscriber(modid = LivingWorld.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Setup {
        @SubscribeEvent
        public static void setup(FMLClientSetupEvent e) {
            DialoguePage.clientSink = DialogueScreen::open;
        }
    }

    /**
     * Abre (ou atualiza) a tela com uma página da conversa automática. A mesma sessão de novo (pacote repetido ou
     * página nova) troca só o conteúdo: nunca abre uma segunda tela.
     */
    static DialogueScreen openConvo(DialoguePage.Payload page, long session) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof DialogueScreen d && d.convoSession == session) {
            boolean same = d.page.equals(page);
            d.page = page;
            if (!same) {
                d.shown = 0;
                d.rebuildWidgets();
            }
            return d;
        }
        if (mc.screen instanceof DialogueScreen old) {
            old.convoQuiet = true; // a conversa velha acabou
        }
        DialogueScreen d = new DialogueScreen(page);
        d.convoSession = session;
        mc.setScreen(d);
        return d;
    }

    /** Número da entidade com quem se fala (a câmera vira para ela). */
    public int entityId() {
        return page.entity();
    }

    /** Fração da altura da tela acima do painel (onde o rosto do NPC deve ficar). */
    public float freeFraction() {
        return height <= 0 || ph <= 0 ? 0.55f : net.minecraft.util.Mth.clamp((py - 6) / (float) height, 0.25f, 1f);
    }

    /** Escolhe a opção {@code i} (0 = primeira), como um clique (ferramenta de fotos). */
    void pickIndex(int i) {
        choose(i);
    }

    @Override
    public void removed() {
        if (convoSession >= 0) {
            // Conversa automática: fechar a tela (Esc, "Deixa pra lá", outra tela por cima) avisa o servidor.
            ConvoClient.screenClosed(convoSession, !convoQuiet);
            convoQuiet = true;
            return;
        }
        // Avisa o NPC que a conversa acabou (ele volta ao que fazia).
        if (minecraft != null && minecraft.player != null) minecraft.player.connection.sendCommand("conversa " + page.entity() + " fim");
    }

    /** Enquanto conversa, esconde chat, barra de itens e vida: só o mundo e a conversa. */
    @EventBusSubscriber(modid = LivingWorld.MOD_ID, value = Dist.CLIENT)
    public static final class HideHud {
        @SubscribeEvent
        public static void layer(net.neoforged.neoforge.client.event.RenderGuiLayerEvent.Pre e) {
            if (Minecraft.getInstance().screen instanceof DialogueScreen) e.setCanceled(true);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        pw = Math.min(width - 16, 440);
        int portrait = 74;
        textX = (width - pw) / 2 + portrait + 14;
        textW = pw - portrait - 24;
        // A fala: cada parágrafo quebrado na largura, com uma linha em branco entre eles.
        List<FormattedCharSequence> lines = new ArrayList<>();
        int chars = 0;
        for (int i = 0; i < page.lines().size(); i++) {
            Component c = page.lines().get(i);
            if (i > 0) lines.add(FormattedCharSequence.EMPTY);
            for (FormattedCharSequence s : font.split(Component.literal("").append(c).withStyle(st -> st.getColor() == null
                    ? st.withColor(TEXT & 0xFFFFFF) : st), textW)) {
                lines.add(s);
                chars += length(s);
            }
        }
        wrapped = lines;
        totalChars = Math.max(1, chars);
        List<DialoguePage.Option> opts = page.options();
        int cols = 2, bh = 18, gap = 4;
        int rows = (opts.size() + cols - 1) / cols;
        int textH = Math.max(28, wrapped.size() * 10);
        ph = 34 + textH + 8 + rows * (bh + gap) + 6;
        ph = Math.max(ph, 104);
        px = (width - pw) / 2;
        py = height - ph - 10;
        textY = py + 32;
        int bw = (textW - gap) / cols;
        int by = py + ph - 6 - rows * (bh + gap) + gap;
        for (int i = 0; i < opts.size(); i++) {
            DialoguePage.Option o = opts.get(i);
            int col = i % cols, row = i / cols;
            String label = (i < 9 ? (i + 1) + "  " : "") + o.label();
            Component text = Component.literal(label).withStyle(o.tone() == 2 ? Style.EMPTY.withColor(0xFF8A7A)
                    : o.tone() == 1 ? Style.EMPTY.withColor(0x9BE07A) : Style.EMPTY);
            final int idx = i;
            addRenderableWidget(Button.builder(text, b -> choose(idx))
                    .bounds(textX + col * (bw + gap), by + row * (bh + gap), bw, bh).build());
        }
    }

    private static int length(FormattedCharSequence s) {
        int[] n = {0};
        s.accept((i, st, cp) -> { n[0]++; return true; });
        return n[0];
    }

    private void choose(int i) {
        if (i >= page.options().size()) return;
        String cmd = page.options().get(i).command();
        if (cmd.equals("!fechar")) {
            onClose();
            return;
        }
        if (cmd.startsWith(ConvoClient.CHOICE)) {
            String id = cmd.substring(ConvoClient.CHOICE.length());
            if (id.equals(dev.aetherfall.lwe.talk.ConvoNet.LEAVE)) {
                onClose(); // "Deixa pra lá"
                return;
            }
            ConvoClient.choose(id);
            return;
        }
        if (minecraft != null && minecraft.player != null) minecraft.player.connection.sendCommand(cmd);
    }

    @Override
    public void tick() {
        shown = Math.min(totalChars, shown + SPEED * 3);
        // O NPC sumiu ou ficou longe: a conversa acaba.
        if (minecraft != null && minecraft.player != null) {
            var e = minecraft.level == null ? null : minecraft.level.getEntity(page.entity());
            // Conversa automática: quem decide o fim é o servidor (andar uns blocos não encerra); só o NPC sumir fecha.
            boolean far = convoSession < 0 && e != null && e.distanceTo(minecraft.player) > 14;
            if (e == null || e.isRemoved() || far) onClose();
        }
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        // Sem escurecer nem borrar: o mundo fica visível. Só uma sombra suave embaixo, para o texto ler bem.
        g.fillGradient(0, py - 40, width, height, 0x00000000, 0x90000000);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g, mouseX, mouseY, partial);
        // Painel: madeira escura translúcida com borda dourada.
        g.fillGradient(px, py, px + pw, py + ph, 0xE8231A12, 0xF0120D09);
        frame(g, px, py, pw, ph, BORDER);
        frame(g, px + 2, py + 2, pw - 4, ph - 4, 0x40FFE0A0);
        // Retrato: close no rosto do NPC de verdade, desenhado ao vivo.
        int bw = 70, bx = px + 8, by = py + 8, bh = Math.min(bw, ph - 16);
        g.fillGradient(bx, by, bx + bw, by + bh, 0xC0182028, 0xC0302418);
        var e = minecraft == null || minecraft.level == null ? null : minecraft.level.getEntity(page.entity());
        if (e instanceof LivingEntity living) portrait(g, living, bx, by, bw, bh, mouseX, mouseY);
        frame(g, bx, by, bw, bh, BORDER);
        frame(g, bx + 1, by + 1, bw - 2, bh - 2, 0x30FFE0A0);
        // Nome, humor e quem é.
        g.drawString(font, Component.literal(page.name()).withStyle(s -> s.withBold(true)), textX, py + 9, GOLD, true);
        if (!page.mood().isEmpty()) {
            int nx = textX + font.width(Component.literal(page.name()).withStyle(s -> s.withBold(true))) + 6;
            int mw = font.width(page.mood()) + 8;
            g.fill(nx, py + 7, nx + mw, py + 19, page.moodColor());
            g.drawString(font, page.mood(), nx + 4, py + 9, 0xFFFFFFFF, false);
        }
        g.drawString(font, page.subtitle(), textX, py + 20, DIM, false);
        g.fill(textX, py + 30, textX + textW, py + 31, 0x50E8C77A);
        // A fala, aparecendo aos poucos.
        int left = (int) shown, y = textY;
        for (FormattedCharSequence line : wrapped) {
            if (left <= 0) break;
            int n = length(line);
            FormattedCharSequence part = left >= n ? line : cut(line, left);
            g.drawString(font, part, textX, y, TEXT, true);
            left -= n;
            y += 10;
        }
        super.render(g, mouseX, mouseY, partial);
    }

    /**
     * O rosto do NPC enchendo o quadro. O tamanho vem da altura do corpo e da altura dos olhos de cada um,
     * então Goblin pequeno, Villager e Ogro grande ficam todos com o rosto enquadrado.
     */
    private static void portrait(GuiGraphics g, LivingEntity living, int bx, int by, int bw, int bh, int mouseX, int mouseY) {
        float h = living.getBbHeight() / Math.max(0.01f, living.getScale());
        // Onde fica o rosto (fração da altura) e quanto do corpo aparece no quadro, por tipo de corpo.
        String type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(living.getType()).getPath();
        float face, frame;
        if (type.contains("goblin")) { face = 0.72f; frame = 0.60f; }       // cabeça grande, corpo pequeno
        else if (type.contains("ogre")) { face = 0.74f; frame = 0.42f; }    // curvado: a cabeça fica mais baixa
        else { face = living.getEyeHeight() / Math.max(0.01f, living.getBbHeight()); frame = 0.40f; }
        int scale = Math.max(16, Math.round(bh / (frame * h)));
        // Rosto um pouco acima do meio: cabeça inteira e um pedaço dos ombros.
        float faceAt = by + bh * 0.47f;
        int vy1 = Math.round(faceAt - 200), vy2 = Math.round(faceAt + 200); // caixa virtual centrada no rosto
        boolean over = mouseX >= bx && mouseX < bx + bw && mouseY >= by && mouseY < by + bh;
        float cx = bx + bw / 2f;
        float lx = over ? mouseX : cx + 14, ly = over ? mouseY : faceAt;
        g.enableScissor(bx + 1, by + 1, bx + bw - 1, by + bh - 1);
        InventoryScreen.renderEntityInInventoryFollowsMouse(g, bx, vy1, bx + bw, vy2, scale, h * face - h / 2f, lx, ly, living);
        g.disableScissor();
    }

    private static FormattedCharSequence cut(FormattedCharSequence s, int max) {
        return sink -> {
            int[] n = {0};
            return s.accept((i, st, cp) -> n[0]++ < max && sink.accept(i, st, cp));
        };
    }

    private static void frame(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (shown < totalChars && (key == GLFW.GLFW_KEY_SPACE || key == GLFW.GLFW_KEY_ENTER)) {
            shown = totalChars;
            return true;
        }
        if (key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_9) {
            choose(key - GLFW.GLFW_KEY_1);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (shown < totalChars && y >= textY && y < textY + wrapped.size() * 10) {
            shown = totalChars;
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    /** Fala inteira (para testes do cliente). */
    String text() {
        StringBuilder b = new StringBuilder();
        for (Component c : page.lines()) b.append(FormattedText.of(c.getString()).getString()).append('\n');
        return b.toString();
    }
}
