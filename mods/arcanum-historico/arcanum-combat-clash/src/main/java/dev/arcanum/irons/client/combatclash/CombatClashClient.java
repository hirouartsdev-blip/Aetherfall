package dev.arcanum.irons.client.combatclash;

import dev.arcanum.irons.client.armedguard.ArmedGuardAttackClient;
import dev.arcanum.irons.combatclash.*;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.Connection;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.lwjgl.glfw.GLFW;

/** Display only. Server snapshots determine lock, pressure, outcome and their expiry. */
public final class CombatClashClient {
    private static final Map<UUID, Snapshot> STATES = new HashMap<>();
    private static ClientLevel level;
    private static Connection connection;
    private static long tick, lastPulse = -100;
    private static int pulseSession, sequence;
    private static boolean suppressUntilRelease, attackPhysicallyDown;

    public static void register(IEventBus bus) {
        CombatClashNetwork.CLIENT_STATE = CombatClashClient::receive;
        bus.addListener(CombatClashHud::register);
        CombatClashPose.register(bus);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, true, InputEvent.MouseButton.Pre.class, CombatClashClient::mouse);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, CombatClashClient::key);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, CombatClashClient::interaction);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, CombatClashClient::movement);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, CombatClashClient::tick);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> clear());
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.Clone e) -> clear());
    }

    private static void receive(CombatClashStatePayload p) {
        Minecraft mc = Minecraft.getInstance();
        refreshWorld(mc);
        if (mc.level == null || mc.player == null || !mc.level.dimension().location().equals(p.dimension())
                || p.first().equals(p.second()) || p.firstId() == p.secondId() || !Float.isFinite(p.advantage())
                || Math.abs(p.advantage()) > 1 || p.ticksRemaining() < 0 || p.ticksRemaining() > 1200 || p.phase() < 0 || p.phase() > 3) return;
        if (p.phase() == 0) {
            remove(p.first(), p.sessionId()); remove(p.second(), p.sessionId()); return;
        }
        // Either actor may be outside the tracking range. UUID checking at render time prevents ID reuse.
        Snapshot previous = STATES.get(p.first());
        long began = previous != null && previous.payload.sessionId() == p.sessionId() && previous.payload.phase() == p.phase()
                ? previous.began : tick;
        if (previous == null || previous.payload.sessionId() != p.sessionId() || previous.payload.phase() != p.phase()) {
            var first = mc.level.getEntity(p.firstId()); var second = mc.level.getEntity(p.secondId());
            if (first instanceof LivingEntity actor && actor.getUUID().equals(p.first())) CombatClashPose.interruptAttack(actor);
            if (second instanceof LivingEntity actor && actor.getUUID().equals(p.second())) CombatClashPose.interruptAttack(actor);
        }
        Snapshot snapshot = new Snapshot(p, tick, began);
        STATES.put(p.first(), snapshot); STATES.put(p.second(), snapshot);
        if (STATES.size() > 256) STATES.entrySet().removeIf(e -> tick - e.getValue().received > 5);
        if ((p.first().equals(mc.player.getUUID()) || p.second().equals(mc.player.getUUID())) && blocksActions(mc.player)) {
            ArmedGuardAttackClient.resetForClash();
            if (previous == null || previous.payload.sessionId() != p.sessionId() || previous.payload.phase() != p.phase())
                suppressUntilRelease = attackPhysicallyDown || mc.options.keyAttack.isDown();
            neutralize(mc);
        }
    }

    private static void remove(UUID id, int sessionId) {
        Snapshot s = STATES.get(id);
        if (s != null && s.payload.sessionId() == sessionId) STATES.remove(id);
    }
    private static void refreshWorld(Minecraft mc) {
        Connection now = mc.getConnection() == null ? null : mc.getConnection().getConnection();
        if (level != mc.level || now != connection) { clear(); level = mc.level; connection = now; }
    }
    private static void clear() {
        STATES.clear(); level = null; connection = null; suppressUntilRelease = false; attackPhysicallyDown = false;
        sequence = 0; pulseSession = 0; lastPulse = -100;
    }
    private static void tick(ClientTickEvent.Pre ignored) {
        Minecraft mc = Minecraft.getInstance();
        refreshWorld(mc);
        if (!mc.isPaused()) { tick++; STATES.entrySet().removeIf(e -> expired(e.getValue())); }
        if (blocksActions(mc.player)) ArmedGuardAttackClient.resetForClash();
        if (blocksAttackInput(mc.player)) neutralize(mc);
        if (isLocked(mc.player)) {
            Snapshot s = snapshot(mc.player);
            int otherId = s.payload.first().equals(mc.player.getUUID()) ? s.payload.secondId() : s.payload.firstId();
            var other = mc.level.getEntity(otherId);
            if (other != null) {
                var direction = other.position().subtract(mc.player.position());
                float yaw = (float)(Math.toDegrees(Math.atan2(direction.z, direction.x)) - 90);
                mc.player.setYRot(yaw); mc.player.setYHeadRot(yaw); mc.player.yBodyRot = yaw;
                mc.player.setXRot(mc.player.getXRot() * .6f);
            }
        }
    }
    private static boolean expired(Snapshot s) {
        long elapsed = tick - s.received;
        return elapsed > (s.payload.phase() == 1 ? 15 : Math.min(60, s.payload.ticksRemaining()))
                || elapsed >= s.payload.ticksRemaining();
    }
    static Snapshot snapshot(LivingEntity entity) {
        if (entity == null || !entity.isAlive() || entity.level() != level) return null;
        Snapshot s = STATES.get(entity.getUUID());
        if (s == null || expired(s)) return null;
        int id = s.payload.first().equals(entity.getUUID()) ? s.payload.firstId() : s.payload.secondId();
        return id == entity.getId() ? s : null;
    }
    public static boolean isLocked(LivingEntity entity) { Snapshot s = snapshot(entity); return s != null && s.payload.phase() == 1; }
    public static boolean isStaggered(LivingEntity entity) {
        Snapshot s = snapshot(entity);
        return s != null && (s.payload.phase() == 2 && s.payload.second().equals(entity.getUUID())
                || s.payload.phase() == 3 && s.payload.first().equals(entity.getUUID()));
    }
    public static boolean blocksActions(LivingEntity entity) {
        return isLocked(entity) || isStaggered(entity)
            || dev.arcanum.irons.client.combatclash.slam.GroundSlamClient.isActive(entity);
    }
    public static boolean blocksAttackInput(LivingEntity entity) {
        return blocksActions(entity) || entity != null && entity == Minecraft.getInstance().player && suppressUntilRelease;
    }
    public static float strain(LivingEntity entity) {
        Snapshot s = snapshot(entity);
        return s == null ? 0 : s.payload.advantage() * (s.payload.first().equals(entity.getUUID()) ? 1 : -1);
    }
    public static int phaseTicks(LivingEntity entity) { Snapshot s = snapshot(entity); return s == null ? 0 : (int)(tick - s.began); }

    private static void mouse(InputEvent.MouseButton.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.options.keyAttack.matchesMouse(e.getButton())) return;
        if (e.getAction() == GLFW.GLFW_RELEASE) attackPhysicallyDown = false;
        if (e.getAction() == GLFW.GLFW_PRESS) { attackPhysicallyDown = true; if (!blocksActions(mc.player)) suppressUntilRelease = false; }
        if (e.getAction() == GLFW.GLFW_PRESS && mc.screen == null
                && dev.arcanum.irons.client.combatclash.slam.GroundSlamClient.tryAttackIntent()) {
            e.setCanceled(true); suppressUntilRelease = true; neutralize(mc); return;
        }
        if (blocksActions(mc.player) && mc.screen == null) {
            if (e.getAction() == GLFW.GLFW_PRESS) pulse(mc);
            e.setCanceled(true); suppressUntilRelease = e.getAction() != GLFW.GLFW_RELEASE; neutralize(mc);
        } else if (suppressUntilRelease && e.getAction() == GLFW.GLFW_RELEASE) {
            e.setCanceled(true); suppressUntilRelease = false; neutralize(mc);
        }
    }
    private static void key(InputEvent.Key e) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.options.keyAttack.matches(e.getKey(), e.getScanCode())) return;
        if (e.getAction() == GLFW.GLFW_RELEASE) attackPhysicallyDown = false;
        if (e.getAction() == GLFW.GLFW_PRESS) { attackPhysicallyDown = true; if (!blocksActions(mc.player)) suppressUntilRelease = false; }
        if (e.getAction() == GLFW.GLFW_PRESS && mc.screen == null
                && dev.arcanum.irons.client.combatclash.slam.GroundSlamClient.tryAttackIntent()) {
            suppressUntilRelease = true; neutralize(mc); return;
        }
        if (blocksActions(mc.player) && mc.screen == null) {
            if (e.getAction() == GLFW.GLFW_PRESS) pulse(mc);
            suppressUntilRelease = e.getAction() != GLFW.GLFW_RELEASE; neutralize(mc);
        } else if (suppressUntilRelease) {
            if (e.getAction() == GLFW.GLFW_RELEASE) suppressUntilRelease = false;
            neutralize(mc);
        }
    }
    private static void interaction(InputEvent.InteractionKeyMappingTriggered e) {
        if (blocksActions(Minecraft.getInstance().player) && (e.isAttack() || e.isUseItem())) {
            e.setCanceled(true); e.setSwingHand(false);
        }
    }
    private static void movement(MovementInputUpdateEvent e) {
        if (!isLocked(e.getEntity())) return;
        var in = e.getInput(); in.forwardImpulse = 0; in.leftImpulse = 0; in.jumping = false;
        e.getEntity().setSprinting(false);
    }
    private static void neutralize(Minecraft mc) {
        mc.options.keyAttack.setDown(false);
        while (mc.options.keyAttack.consumeClick()) {}
        if (blocksActions(mc.player)) { mc.options.keyUse.setDown(false); while (mc.options.keyUse.consumeClick()) {} }
    }
    private static void pulse(Minecraft mc) {
        Snapshot s = snapshot(mc.player);
        if (s == null || s.payload.phase() != 1 || mc.screen != null || mc.isPaused() || !mc.isWindowActive()
                || mc.getConnection() == null || !NetworkRegistry.hasChannel(mc.getConnection(), CombatClashPulsePayload.TYPE.id())) return;
        if (pulseSession != s.payload.sessionId()) { pulseSession = s.payload.sessionId(); sequence = 0; lastPulse = -100; }
        if (tick - lastPulse < 2) return;
        lastPulse = tick;
        PacketDistributor.sendToServer(new CombatClashPulsePayload(pulseSession, ++sequence));
    }
    record Snapshot(CombatClashStatePayload payload, long received, long began) {}
    private CombatClashClient() {}
}
