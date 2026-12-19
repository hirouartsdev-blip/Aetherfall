package dev.aetherfall.lwe.core;

import dev.aetherfall.lwe.LivingWorld;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

/**
 * Avisos de administração da simulação (fera avistada, guerra, expedição, dragão contra nave).
 * Vão sempre para o log; no chat só quando o administrador liga {@code simulation.adminChat}.
 * Notícias para o jogador saem pela crônica e pela conversa com NPCs, nunca por aqui.
 */
public final class LweChat {
    private LweChat() {}

    public static void ops(MinecraftServer server, String text) {
        LivingWorld.LOG.info("Living World: {}", text.replaceAll("§.", ""));
        if (!LweConfig.ADMIN_CHAT.get()) return;
        for (var p : server.getPlayerList().getPlayers())
            if (server.getPlayerList().isOp(p.getGameProfile())) p.sendSystemMessage(Component.literal(text));
    }
}
