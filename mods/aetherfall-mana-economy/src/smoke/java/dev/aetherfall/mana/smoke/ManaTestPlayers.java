package dev.aetherfall.mana.smoke;

import com.mojang.authlib.GameProfile;
import dev.aetherfall.mana.ManaEconomy;
import dev.arcanum.irons.manabirth.ManaBirthConfig;
import dev.arcanum.irons.manabirth.ManaBirthController;
import dev.arcanum.irons.manabirth.ManaBirthProfiles;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** Real server players and native mana attachments; only the transport uses an embedded channel. */
public final class ManaTestPlayers {
    public static ServerPlayer create(MinecraftServer server, String name, double maximum) {
        return create(server, UUID.randomUUID(), name, maximum);
    }

    public static ServerPlayer create(MinecraftServer server, UUID id, String name, double maximum) {
        return create(server, id, name, maximum, true);
    }

    public static ServerPlayer createUnopened(MinecraftServer server, UUID id, String name, double maximum) {
        return create(server, id, name, maximum, false);
    }

    @SuppressWarnings("unchecked")
    private static ServerPlayer create(MinecraftServer server, UUID id, String name, double maximum,
                                       boolean open) {
        var existing = server.getPlayerList().getPlayer(id);
        if (existing != null) {
            ManaEconomy.close(existing);
            server.getPlayerList().remove(existing);
        }
        var player = new ServerPlayer(server, server.overworld(), new GameProfile(id, name),
                ClientInformation.createDefault());
        player.connection = new TestConnection(player);
        player.setPos(.5, 200, -3.5);
        var profiles = ManaBirthProfiles.get(server);
        profiles.ensure(id, true, maximum, ManaBirthConfig.distribution(), new Random(1));
        ManaBirthController.apply(player, profiles.profileFor(id).orElseThrow());
        player.getAttribute(AttributeRegistry.MAX_MANA).setBaseValue(maximum);
        var magic = MagicData.getPlayerMagicData(player);
        magic.setServerPlayer(player);
        magic.setMana(0);
        player.getFoodData().setFoodLevel(10);
        server.overworld().addNewPlayer(player);
        try {
            var field = net.minecraft.server.players.PlayerList.class.getDeclaredField("players");
            field.setAccessible(true);
            ((List<ServerPlayer>) field.get(server.getPlayerList())).add(player);
            var byId = net.minecraft.server.players.PlayerList.class.getDeclaredField("playersByUUID");
            byId.setAccessible(true);
            ((Map<UUID, ServerPlayer>) byId.get(server.getPlayerList())).put(id, player);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
        if (open) ManaEconomy.open(player);
        return player;
    }

    private static final class TestConnection extends ServerGamePacketListenerImpl {
        private static Connection embedded() {
            var connection = new Connection(PacketFlow.SERVERBOUND);
            try {
                var channel = Connection.class.getDeclaredField("channel");
                channel.setAccessible(true);
                channel.set(connection, new io.netty.channel.embedded.EmbeddedChannel());
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException(error);
            }
            return connection;
        }
        TestConnection(ServerPlayer player) {
            super(player.getServer(), embedded(), player,
                    CommonListenerCookie.createInitial(player.getGameProfile(), false));
        }
        @Override public void send(Packet<?> packet) {}
        @Override public void disconnect(Component component) {}
        @Override public void tick() {}
    }
    private ManaTestPlayers() {}
}
