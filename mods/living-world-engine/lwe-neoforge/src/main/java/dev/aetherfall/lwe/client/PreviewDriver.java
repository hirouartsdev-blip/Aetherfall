package dev.aetherfall.lwe.client;

import dev.aetherfall.lwe.LivingWorld;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Ferramenta de desenvolvimento: roda um roteiro dentro do cliente (comandos, espera, captura de
 * tela) para gerar prévias dos modelos sem ninguém na frente do jogo. Só liga com
 * {@code -Dlivingworld.preview=<arquivo>}; sem isso não faz nada.
 *
 * <p>Roteiro, uma instrução por linha: {@code wait <ticks>}, {@code cmd <comando sem barra>},
 * {@code shot <nome>}, {@code hud on|off}, {@code camera third|front|first}, {@code sprintwait} (espera o {@code /tick sprint} do mundo local acabar), {@code quit}.
 */
@EventBusSubscriber(modid = LivingWorld.MOD_ID, value = Dist.CLIENT)
public final class PreviewDriver {
    private static final String SCRIPT = System.getProperty("livingworld.preview");
    private static Deque<String> steps;
    private static int waitTicks = 100;
    private static boolean sprintWait;
    /** Esperando a tela de conversa abrir (no máximo até este tick do cliente). */
    private static int convoWaitLeft;

    private PreviewDriver() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (SCRIPT == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        if (steps == null) {
            try {
                steps = new ArrayDeque<>(Files.readAllLines(Path.of(SCRIPT)));
            } catch (IOException e) {
                LivingWorld.LOG.error("Prévia: não consegui ler {}", SCRIPT, e);
                steps = new ArrayDeque<>();
            }
        }
        if (waitTicks-- > 0) return;
        if (convoWaitLeft > 0) {
            if (!(mc.screen instanceof DialogueScreen) && --convoWaitLeft > 0) return;
            convoWaitLeft = 0;
        }
        if (sprintWait) {
            var srv = mc.getSingleplayerServer();
            if (srv != null && srv.tickRateManager().isSprinting()) return;
            sprintWait = false;
            waitTicks = 60;
            return;
        }
        while (!steps.isEmpty()) {
            String line = steps.poll().trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String arg = line.indexOf(' ') > 0 ? line.substring(line.indexOf(' ') + 1) : "";
            switch (line.split(" ")[0]) {
                case "wait" -> {
                    waitTicks = Integer.parseInt(arg);
                    return;
                }
                case "cmd" -> mc.player.connection.sendCommand(arg);
                // Comando rodado direto no servidor local (permissão máxima), com o jogador como origem.
                case "scmd" -> {
                    var srv = mc.getSingleplayerServer();
                    if (srv != null) {
                        var sp = srv.getPlayerList().getPlayer(mc.player.getUUID());
                        srv.execute(() -> srv.getCommands().performPrefixedCommand(
                                srv.createCommandSourceStack().withEntity(sp).withPosition(sp.position()).withLevel(sp.serverLevel())
                                        .withRotation(sp.getRotationVector()), arg));
                    }
                }
                // Conversa: escolhe a opção N (1 = primeira) ou fecha com Esc.
                case "convo" -> {
                    if (mc.screen instanceof DialogueScreen ds) ds.pickIndex(Integer.parseInt(arg) - 1);
                    else LivingWorld.LOG.warn("Prévia: nenhuma conversa aberta");
                }
                case "waitconvo" -> {
                    convoWaitLeft = arg.isEmpty() ? 600 : Integer.parseInt(arg);
                    return;
                }
                case "esc" -> {
                    if (mc.screen != null) mc.screen.onClose();
                }
                case "sprintwait" -> {
                    sprintWait = true;
                    waitTicks = 20;
                    return;
                }
                case "hud" -> mc.options.hideGui = arg.equals("off");
                // Câmera: "camera third" (atrás de quem a câmera segue, como o F5), "camera front" ou "camera first".
                case "camera" -> mc.options.setCameraType(switch (arg) {
                    case "third" -> net.minecraft.client.CameraType.THIRD_PERSON_BACK;
                    case "front" -> net.minecraft.client.CameraType.THIRD_PERSON_FRONT;
                    default -> net.minecraft.client.CameraType.FIRST_PERSON;
                });
                case "shot" -> {
                    Screenshot.grab(mc.gameDirectory, arg + ".png", mc.getMainRenderTarget(),
                            msg -> LivingWorld.LOG.info("Prévia: {}", msg.getString()));
                    waitTicks = 2;
                    return;
                }
                case "quit" -> {
                    mc.stop();
                    return;
                }
                default -> LivingWorld.LOG.warn("Prévia: instrução desconhecida '{}'", line);
            }
        }
    }
}
