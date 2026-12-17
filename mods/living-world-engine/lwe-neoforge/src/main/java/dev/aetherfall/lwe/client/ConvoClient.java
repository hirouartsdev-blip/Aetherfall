package dev.aetherfall.lwe.client;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweClientConfig;
import dev.aetherfall.lwe.talk.ConvoNet;
import dev.aetherfall.lwe.talk.DialoguePage;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * A conversa no cliente: mostra a conversa automática no painel de conversa ({@link DialogueScreen}) e vira a câmera
 * suavemente para quem fala (em qualquer conversa do painel).
 *
 * <p>A câmera NÃO mexe na rotação do jogador: só o ângulo de desenho é misturado ({@code ComputeCameraAngles}) entre
 * para onde o jogador olha e o rosto do NPC. No fim a mistura volta a zero — a câmera fica exatamente como estava,
 * em qualquer caminho (fim normal, erro, desconexão, troca de mundo).
 */
@EventBusSubscriber(modid = LivingWorld.MOD_ID, value = Dist.CLIENT)
public final class ConvoClient {
    /** Conversa mostrada agora (-1 = nenhuma). */
    static long session = -1;
    private static int seq;
    private static int entity = -1;
    /** Mistura da câmera: 0 = câmera do jogador, 1 = olhando o NPC. */
    private static float blend;
    private static boolean focus;
    private static long lastNanos;
    /** Última direção do NPC (para a volta suave mesmo se o NPC sumiu). */
    private static float npcYaw, npcPitch;

    private ConvoClient() {}

    static void init() {
        ConvoNet.clientPage = ConvoClient::onPage;
        ConvoNet.clientClose = ConvoClient::onClose;
    }

    /** Prefixo dos botões da conversa automática no painel (não vira comando: volta como escolha). */
    static final String CHOICE = "!convo:";

    /** Uma página da conversa automática vira uma página do painel de conversa (DialogueScreen). */
    static void onPage(ConvoNet.Page p) {
        Minecraft mc = Minecraft.getInstance();
        try {
            if (mc.player == null) throw new IllegalStateException("sem jogador");
            if (p.session() != session) {
                session = p.session();
                seq = 0;
            }
            entity = p.entity();
            focus = LweClientConfig.CONVERSATION_CAMERA.get();
            DialogueScreen d = DialogueScreen.openConvo(toPanel(p), p.session());
            if (p.closing()) d.convoQuiet = true; // o NPC encerrou: fechar não avisa nada
        } catch (RuntimeException e) {
            // Falha fechada: avisa o servidor, fecha tudo e devolve a câmera.
            LivingWorld.LOG.error("Conversa: a tela não abriu", e);
            sendChoice(p.session(), ConvoNet.FAIL);
            reset();
            if (mc.screen instanceof DialogueScreen d && d.convoSession == p.session()) {
                d.convoQuiet = true;
                mc.setScreen(null);
            }
        }
    }

    static DialoguePage.Payload toPanel(ConvoNet.Page p) {
        List<Component> lines = new ArrayList<>();
        for (ConvoNet.Line l : p.lines()) {
            lines.add(l.npc() ? Component.literal(l.text())
                    : Component.literal("Você: ").withStyle(s -> s.withColor(0x9FC8FF)).append(
                            Component.literal(l.text()).withStyle(s -> s.withColor(0xC8DCFF))));
        }
        List<DialoguePage.Option> opts = new ArrayList<>();
        for (ConvoNet.Choice c : p.choices()) {
            String label = c.label();
            if (!c.item().isEmpty()) {
                // Item do inventário: o nome traduzido no idioma do jogador.
                ResourceLocation rl = ResourceLocation.tryParse(c.item());
                if (rl != null && BuiltInRegistries.ITEM.containsKey(rl)) label = new ItemStack(BuiltInRegistries.ITEM.get(rl)).getHoverName().getString();
            }
            opts.add(new DialoguePage.Option(label, CHOICE + c.id(), 0));
        }
        if (p.closing()) opts.add(new DialoguePage.Option("Até logo", "!fechar", 0));
        return new DialoguePage.Payload(p.entity(), p.npcName(), p.subtitle(), p.mood(), p.moodColor(), lines, opts);
    }

    static void onClose(ConvoNet.Close c) {
        if (c.session() != session) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof DialogueScreen d && d.convoSession == c.session()) {
            d.convoQuiet = true;
            mc.setScreen(null);
        }
        reset();
    }

    /** O jogador escolheu uma opção. */
    static void choose(String id) {
        if (session < 0) return;
        sendChoice(session, id);
    }

    private static void sendChoice(long s, String id) {
        try {
            if (Minecraft.getInstance().getConnection() != null) PacketDistributor.sendToServer(new ConvoNet.Choose(s, ++seq, id));
        } catch (RuntimeException e) {
            LivingWorld.LOG.error("Conversa: não consegui mandar a escolha", e);
        }
    }

    /** O painel da conversa automática fechou. {@code leave}: foi o jogador (Esc / "Deixa pra lá"): avisa o servidor. */
    static void screenClosed(long s, boolean leave) {
        if (s != session) return;
        if (leave) choose(ConvoNet.LEAVE);
        reset();
    }

    static void reset() {
        session = -1;
        entity = -1;
        focus = false; // a mistura volta a zero suavemente
    }

    static boolean cameraBusy() {
        return blend > 0.001f;
    }

    @SubscribeEvent
    public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut e) {
        reset();
        blend = 0;
    }

    @SubscribeEvent
    public static void camera(ViewportEvent.ComputeCameraAngles e) {
        long nanos = System.nanoTime();
        float dt = lastNanos == 0 ? 0 : Math.min(0.1f, (nanos - lastNanos) / 1e9f);
        lastNanos = nanos;
        Minecraft mc = Minecraft.getInstance();
        // Qualquer conversa no painel (a de clique e a automática): a câmera centraliza quem fala.
        int talkingTo = mc.screen instanceof DialogueScreen ds ? ds.entityId() : focus ? entity : -1;
        Entity npc = mc.level != null && talkingTo >= 0 ? mc.level.getEntity(talkingTo) : null;
        boolean want = npc != null && npc.isAlive() && LweClientConfig.CONVERSATION_CAMERA.get();
        // ~0,4 s para virar e para voltar, com saída e chegada macias.
        blend = Mth.clamp(blend + (want ? dt : -dt) * 2.5f, 0f, 1f);
        if (blend <= 0f) return;
        if (want) {
            Vec3 eye = e.getCamera().getPosition();
            // Mira nos olhos do NPC...
            Vec3 target = npc.getEyePosition((float) e.getPartialTick());
            Vec3 d = target.subtract(eye);
            double flat = Math.sqrt(d.x * d.x + d.z * d.z);
            npcYaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90f;
            // ...e põe esse ponto no centro da parte da tela que o painel deixa livre (acima dele), para o painel
            // nunca cobrir o NPC. Conta com o campo de visão do jogador.
            float free = mc.screen instanceof DialogueScreen ds ? ds.freeFraction() : 0.55f;
            float y = free * 0.45f; // os olhos um pouco acima do meio da área livre (0 = topo): cabeça e corpo aparecem
            double halfFov = Math.toRadians(mc.options.fov().get() * mc.player.getFieldOfViewModifier() / 2.0);
            float shift = (float) Math.toDegrees(Math.atan((1 - 2 * y) * Math.tan(halfFov)));
            npcPitch = Mth.clamp((float) -(Mth.atan2(d.y, flat) * Mth.RAD_TO_DEG) + shift, -90f, 90f);
        }
        float t = blend * blend * (3 - 2 * blend); // suave
        e.setYaw(Mth.rotLerp(t, e.getYaw(), npcYaw));
        e.setPitch(Mth.lerp(t, e.getPitch(), npcPitch));
    }
}
