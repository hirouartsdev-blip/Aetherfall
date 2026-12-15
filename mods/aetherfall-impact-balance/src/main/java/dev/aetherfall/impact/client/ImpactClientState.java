package dev.aetherfall.impact.client;

import dev.aetherfall.impact.ImpactStatePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.Connection;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Rendering reads server snapshots; no local damage estimate can start a ragdoll. */
public final class ImpactClientState {
    private static Connection activeConnection;
    private static ClientLevel currentLevel;
    private static int percent;
    private static boolean ragdolled;

    public static void receive(ImpactStatePayload payload, IPayloadContext context) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (activeConnection == null || activeConnection != context.connection()
                || minecraft.getConnection() == null
                || minecraft.getConnection().getConnection() != activeConnection
                || minecraft.level == null || player == null || !player.isAlive() || player.isSpectator()
                || player.getId() != payload.entityId() || !player.getUUID().equals(payload.playerId())
                || !minecraft.level.dimension().location().equals(payload.dimension())) {
            return;
        }
        currentLevel = minecraft.level;
        percent = payload.percent();
        ragdolled = payload.ragdolled();
    }

    static void login(ClientPlayerNetworkEvent.LoggingIn event) {
        clearMeter();
        activeConnection = event.getConnection();
        currentLevel = Minecraft.getInstance().level;
    }

    static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clearMeter();
        activeConnection = null;
        currentLevel = null;
    }

    static void clonePlayer(ClientPlayerNetworkEvent.Clone event) {
        clearMeter();
        currentLevel = Minecraft.getInstance().level;
    }

    static void joinLevel(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() && event.getEntity() instanceof LocalPlayer) {
            clearMeter();
            currentLevel = (ClientLevel) event.getLevel();
        }
    }

    static void tick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null || minecraft.getConnection() == null
                || minecraft.getConnection().getConnection() != activeConnection) {
            clearMeter();
            return;
        }
        if (currentLevel != minecraft.level || !minecraft.player.isAlive() || minecraft.player.isSpectator()) {
            clearMeter();
            currentLevel = minecraft.level;
        }
    }

    public static int percent() {
        return percent;
    }

    public static boolean ragdolled() {
        return ragdolled;
    }

    private static void clearMeter() {
        percent = 0;
        ragdolled = false;
    }

    private ImpactClientState() {}
}
