package dev.aetherfall.lwe.client;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweClientConfig;
import dev.aetherfall.lwe.talk.ConvoNet;
import net.minecraft.client.Minecraft;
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
 * A conversa no cliente: abre a tela ({@link ConvoScreen}) e vira a câmera suavemente para o NPC.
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

    static void onPage(ConvoNet.Page p) {
        Minecraft mc = Minecraft.getInstance();
        try {
            if (mc.player == null) throw new IllegalStateException("sem jogador");
            if (p.session() != session) {
                if (session >= 0 && mc.screen instanceof ConvoScreen old) old.closeQuietly(); // conversa velha
                session = p.session();
                seq = 0;
            }
            entity = p.entity();
            focus = LweClientConfig.CONVERSATION_CAMERA.get();
            if (mc.screen instanceof ConvoScreen s && s.session == p.session()) {
                s.update(p); // pacote repetido ou página nova: a mesma tela, sem abrir outra
            } else {
                mc.setScreen(new ConvoScreen(p));
            }
        } catch (RuntimeException e) {
            // Falha fechada: avisa o servidor, fecha tudo e devolve a câmera.
            LivingWorld.LOG.error("Conversa: a tela não abriu", e);
            sendChoice(p.session(), ConvoNet.FAIL);
            reset();
            if (mc.screen instanceof ConvoScreen s) s.closeQuietly();
        }
    }

    static void onClose(ConvoNet.Close c) {
        if (c.session() != session) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof ConvoScreen s) s.closeQuietly();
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

    /** A tela fechou. {@code leave}: foi o jogador (Esc / "Deixa pra lá"), então avisa o servidor. */
    static void screenClosed(ConvoScreen s, boolean leave) {
        if (s.session != session) return;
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
        Entity npc = focus && mc.level != null && entity >= 0 ? mc.level.getEntity(entity) : null;
        boolean want = focus && npc != null && npc.isAlive() && LweClientConfig.CONVERSATION_CAMERA.get();
        // ~0,4 s para virar e para voltar, com saída e chegada macias.
        blend = Mth.clamp(blend + (want ? dt : -dt) * 2.5f, 0f, 1f);
        if (blend <= 0f) return;
        if (want) {
            Vec3 eye = e.getCamera().getPosition();
            // Mira no meio entre os olhos e o peito do NPC...
            Vec3 target = npc.getEyePosition((float) e.getPartialTick()).subtract(0, npc.getBbHeight() * 0.18, 0);
            Vec3 d = target.subtract(eye);
            double flat = Math.sqrt(d.x * d.x + d.z * d.z);
            npcYaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90f;
            // ...e põe esse ponto no centro da parte da tela que o painel deixa livre (acima dele), para o painel
            // nunca cobrir o NPC. Conta com o campo de visão do jogador.
            float free = mc.screen instanceof ConvoScreen cs ? cs.freeFraction() : 0.55f;
            float y = free / 2f; // centro da área livre, em fração da altura (0 = topo)
            double halfFov = Math.toRadians(mc.options.fov().get() * mc.player.getFieldOfViewModifier() / 2.0);
            float shift = (float) Math.toDegrees(Math.atan((1 - 2 * y) * Math.tan(halfFov)));
            npcPitch = Mth.clamp((float) -(Mth.atan2(d.y, flat) * Mth.RAD_TO_DEG) + shift, -90f, 90f);
        }
        float t = blend * blend * (3 - 2 * blend); // suave
        e.setYaw(Mth.rotLerp(t, e.getYaw(), npcYaw));
        e.setPitch(Mth.lerp(t, e.getPitch(), npcPitch));
    }
}
