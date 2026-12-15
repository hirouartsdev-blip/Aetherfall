package dev.aetherfall.lwe.core;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.phys.Vec3;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

/**
 * Jogadores falsos para o servidor de teste ({@code /lwe testplayer add <nome>}), do mesmo jeito que o GameTest do
 * próprio Minecraft cria o jogador de mentira: uma conexão que não vai a lugar nenhum. Servem para a rodada longa sem
 * ninguém conectado: carregam os chunks em volta, as vilas surgem perto deles e os NPCs ganham corpo. Ficam no modo
 * espectador-criativo (monstros não os atacam). Só funciona com {@code debug.testPlayers = true} na configuração.
 */
public final class TestPlayers {
    private TestPlayers() {}

    public static ServerPlayer add(MinecraftServer server, ServerLevel level, String name, Vec3 at) {
        UUID id = UUID.nameUUIDFromBytes(("lwe-test:" + name).getBytes(StandardCharsets.UTF_8));
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(id, name), false);
        ServerPlayer p = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation()) {
            @Override public boolean isSpectator() { return false; }
            @Override public boolean isCreative() { return true; }
        };
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        // Combina todos os canais dos mods com a conexão falsa (senão um mod do pack que manda dados ao jogador que
        // entra, como o Accessories, derruba a entrada: "Payload ... may not be sent to the client").
        net.neoforged.neoforge.network.registration.NetworkRegistry.configureMockConnection(connection);
        server.getPlayerList().placeNewPlayer(connection, p, cookie);
        p.teleportTo(level, at.x, at.y, at.z, 0, 0);
        // A conexão falsa não roda o tick de movimento do jogador: sem isto o mapa carregado continua em volta do
        // ponto de nascimento, não de onde ele está (achado no teste da vila antiga, 2026-12-15).
        level.getChunkSource().move(p);
        p.getAbilities().invulnerable = true;
        p.getAbilities().mayfly = true;
        p.getAbilities().flying = true;
        dev.aetherfall.lwe.LivingWorld.LOG.info("Living World: jogador de teste {} entrou em {}", name, at);
        return p;
    }

    public static Optional<ServerPlayer> remove(MinecraftServer server, String name) {
        ServerPlayer p = server.getPlayerList().getPlayerByName(name);
        if (p == null) return Optional.empty();
        server.getPlayerList().remove(p);
        return Optional.of(p);
    }
}
