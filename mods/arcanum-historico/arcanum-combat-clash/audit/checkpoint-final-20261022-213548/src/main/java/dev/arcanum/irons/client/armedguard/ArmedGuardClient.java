package dev.arcanum.irons.client.armedguard;

import dev.arcanum.irons.armedguard.ArmedGuardHeldPayload;
import dev.arcanum.irons.armedguard.ArmedGuardModule;
import dev.arcanum.irons.armedguard.ArmedGuardSpellEngineCompat;
import dev.arcanum.irons.armedguard.ArmedGuardNetwork;
import dev.arcanum.irons.armedguard.ArmedGuardStatePayload;
import io.redspace.ironsspellbooks.player.ClientMagicData;
import java.util.LinkedHashMap;
import java.util.UUID;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.Connection;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.lwjgl.glfw.GLFW;

/** Authoritative, expiring snapshots; the client sends intent and never invents a successful block. */
public final class ArmedGuardClient {
    private static final int MAX_PLAYERS = 256;
    private static final int SNAPSHOT_TTL = 60;
    private static final KeyMapping GUARD = new KeyMapping("key.arcanum.armed_guard", GLFW.GLFW_KEY_UNKNOWN,
            "key.categories.arcanum");
    private static final LinkedHashMap<UUID, Snapshot> STATES = new LinkedHashMap<>();
    private static Connection activeConnection;
    private static ClientLevel activeLevel;
    private static long tick;
    private static boolean sentHeld;
    private static long lastSend;

    public static void register(IEventBus modBus) {
        ArmedGuardAttackClient.register();
        ArmedGuardMovement.register();
        modBus.addListener((RegisterKeyMappingsEvent event) -> event.register(GUARD));
        modBus.addListener(ArmedGuardHud::registerLayers);
        modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(() -> {
            if (ModList.get().isLoaded("entity_model_features")) ArmedGuardEmfCompat.register();
        }));
        ArmedGuardNetwork.CLIENT_STATE = ArmedGuardClient::receive;
        ArmedGuardNetwork.SERVER_SUPPORT = ArmedGuardClient::serverSupportsGuard;
        NeoForge.EVENT_BUS.addListener(ArmedGuardClient::onTick);
        NeoForge.EVENT_BUS.addListener(ArmedGuardClient::onLogout);
        NeoForge.EVENT_BUS.addListener(ArmedGuardClient::onLogin);
        NeoForge.EVENT_BUS.addListener(ArmedGuardClient::onClone);
        NeoForge.EVENT_BUS.addListener(ArmedGuardClient::onAttackInput);
    }

    private static boolean serverSupportsGuard() {
        var connection = Minecraft.getInstance().getConnection();
        return connection != null && NetworkRegistry.hasChannel(connection, ArmedGuardHeldPayload.TYPE.id());
    }

    private static void receive(ArmedGuardStatePayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null || minecraft.getConnection() == null
                || activeConnection != minecraft.getConnection().getConnection() || activeLevel != minecraft.level
                || !minecraft.level.dimension().location().equals(payload.dimension()) || payload.owner() == null
                || !Float.isFinite(payload.capacity()) || payload.capacity() <= 0 || payload.capacity() > 1_000_000
                || !Float.isFinite(payload.load()) || payload.load() < 0 || payload.load() > payload.capacity()
                || payload.brokenTicks() < 0 || payload.brokenTicks() > 72_000 || payload.blockSerial() < 0) return;
        Player owner = minecraft.level.getPlayerByUUID(payload.owner());
        if (owner == null || !owner.isAlive() || owner.isSpectator()) return;
        Snapshot previous = STATES.get(payload.owner());
        long raised = previous != null && previous.payload.guarding() && payload.guarding()
                ? previous.raisedAt : tick;
        long blocked = previous == null ? tick - (long) ArmedGuardMotion.RECOIL_TICKS
                : previous.payload.blockSerial() == payload.blockSerial() ? previous.blockedAt : tick;
        STATES.put(payload.owner(), new Snapshot(payload, tick, raised, blocked));
        ArmedGuardMovement.received(owner, payload);
        while (STATES.size() > MAX_PLAYERS) STATES.remove(STATES.keySet().iterator().next());
    }

    private static void onTick(ClientTickEvent.Post ignored) {
        tick++;
        Minecraft minecraft = Minecraft.getInstance();
        Connection current = minecraft.getConnection() == null ? null : minecraft.getConnection().getConnection();
        if (current != activeConnection || activeLevel != minecraft.level) {
            // Release before a dimension transition where the same connection still exists.
            if (sentHeld && current != null && current == activeConnection) ArmedGuardNetwork.sendHeld(false);
            clear();
            activeConnection = current;
            activeLevel = minecraft.level;
        }
        STATES.entrySet().removeIf(entry -> tick - entry.getValue().receivedAt > SNAPSHOT_TTL);
        boolean desired = wantsGuard(minecraft);
        if (desired != sentHeld || desired && tick - lastSend >= 5) {
            ArmedGuardNetwork.sendHeld(desired);
            sentHeld = desired;
            lastSend = tick;
        }
    }

    static boolean wantsGuard(Minecraft minecraft) {
        Player player = minecraft.player;
        if (dev.arcanum.irons.client.combatclash.CombatClashClient.blocksActions(player)) return false;
        if (player == null || minecraft.level == null || minecraft.screen != null || minecraft.isPaused() || !minecraft.isWindowActive()
                || !player.isAlive() || player.isSpectator() || player.isUsingItem() || ClientMagicData.isCasting()
                || ArmedGuardSpellEngineCompat.isBusy(player)
                || ArmedGuardAttackClient.isBusy()
                || minecraft.options.keyAttack.isDown()
                || ArmedGuardCombatCompat.isWeaponSwingInProgress(player)
                || !ArmedGuardNetwork.hasServerSupport() || !ArmedGuardModule.canOwnUse(player)
                || player.getMainHandItem().getUseAnimation() != UseAnim.NONE
                || player.getOffhandItem().getUseAnimation() != UseAnim.NONE) return false;
        Snapshot state = snapshot(player.getUUID());
        if (state == null || !state.payload.unlocked() || state.payload.brokenTicks() > 0) return false;
        if (GUARD.isDown()) return true;
        return ArmedGuardClientConfig.USE_RIGHT_MOUSE.get() && minecraft.options.keyUse.isDown()
                && (!(minecraft.hitResult instanceof BlockHitResult block)
                    || ArmedGuardModule.canGuardAtBlock(player, block.getBlockPos()));
    }

    private static void onAttackInput(InputEvent.InteractionKeyMappingTriggered event) {
        if (event.isAttack()) releaseForAttack();
    }

    static void releaseForAttack() {
        if (sentHeld) {
            ArmedGuardNetwork.sendHeld(false);
            sentHeld = false;
            lastSend = tick;
        }
    }

    private static void onLogin(ClientPlayerNetworkEvent.LoggingIn event) {
        clear();
        activeConnection = event.getConnection();
        activeLevel = Minecraft.getInstance().level;
    }
    private static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear(); activeConnection = null; activeLevel = null;
    }
    private static void onClone(ClientPlayerNetworkEvent.Clone event) {
        clear(); activeLevel = Minecraft.getInstance().level;
    }
    private static void clear() { STATES.clear(); sentHeld = false; lastSend = 0; ArmedGuardAttackClient.reset(); ArmedGuardMovement.reset(); }

    static Snapshot snapshot(UUID owner) {
        Snapshot snapshot = STATES.get(owner);
        return snapshot != null && tick - snapshot.receivedAt <= SNAPSHOT_TTL ? snapshot : null;
    }

    public static ArmedGuardMotion.Pose motion(Player player, float partialTick) {
        if (dev.arcanum.irons.client.combatclash.CombatClashClient.blocksActions(player)) return null;
        Snapshot state = snapshot(player.getUUID());
        if (state == null || !state.payload.unlocked() || !player.isAlive() || player.isSpectator() || player.isUsingItem()
                || ArmedGuardSpellEngineCompat.isBusy(player)
                || player == Minecraft.getInstance().player && ArmedGuardAttackClient.isBusy()
                || !ArmedGuardModule.isEligibleWeapon(player.getMainHandItem())) return null;
        float sinceBlock = tick - state.blockedAt + partialTick;
        boolean breaking = state.payload.brokenTicks() > 0 && sinceBlock < ArmedGuardMotion.RECOIL_TICKS;
        if (!state.payload.guarding() && !breaking) return null;
        var pose = ArmedGuardMotion.sample(state.payload.blockSerial(), sinceBlock,
                tick - state.raisedAt + partialTick);
        return breaking ? new ArmedGuardMotion.Pose(1 - sinceBlock / ArmedGuardMotion.RECOIL_TICKS,
                pose.side(), pose.recoil()) : pose;
    }

    record Snapshot(ArmedGuardStatePayload payload, long receivedAt, long raisedAt, long blockedAt) {}
    private ArmedGuardClient() {}
}
