package dev.arcanum.irons.client.combatclash.slam;

import dev.arcanum.irons.armedguard.ArmedGuardSpellEngineCompat;
import dev.arcanum.irons.client.combatclash.CombatClashClient;
import dev.arcanum.irons.combatclash.WeaponStyles;
import dev.arcanum.irons.combatclash.slam.*;
import io.redspace.ironsspellbooks.player.ClientMagicData;
import java.util.LinkedHashMap;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Captures native remapped jump. Client duration selects tap/hold intent; server times every charged launch. */
public final class GroundSlamClient {
    private static final LinkedHashMap<UUID, Snapshot> STATES = new LinkedHashMap<>();
    private static ClientLevel activeLevel;
    private static Connection activeConnection;
    private static long ticks, chargeStarted, lastHoldSent, awaitingLaunchUntil, nextChargeAt, lastPlungeSent = -100;
    private static boolean locallyCharging, jumpWasDown, requireRelease, fallbackJump;
    private static String lastIntentDiagnostic = "never-called";
    public static void register(IEventBus bus) {
        bus.addListener(GroundSlamHud::register);
        GroundSlamNetwork.CLIENT_STATE = GroundSlamClient::receive;
        GroundSlamNetwork.CLIENT_IMPACT = GroundSlamDebris::receive;
        GroundSlamNetwork.SERVER_SUPPORT = () -> Minecraft.getInstance().getConnection() != null
                && NetworkRegistry.hasChannel(Minecraft.getInstance().getConnection(), GroundSlamChargePayload.TYPE.id())
                && NetworkRegistry.hasChannel(Minecraft.getInstance().getConnection(), GroundSlamRequestPayload.TYPE.id());
        NeoForge.EVENT_BUS.addListener(GroundSlamClient::tick);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, true, InputEvent.InteractionKeyMappingTriggered.class, GroundSlamClient::input);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, GroundSlamClient::movement);
        NeoForge.EVENT_BUS.addListener(GroundSlamDebris::render);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> clear());
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.Clone event) -> clear());
    }
    private static void ensureContext() {
        Minecraft m = Minecraft.getInstance();
        Connection connection = m.getConnection() == null ? null : m.getConnection().getConnection();
        if (activeLevel != m.level || activeConnection != connection) { clear(); activeLevel = m.level; activeConnection = connection; }
    }
    private static void clear() {
        STATES.clear(); GroundSlamDebris.clear(); activeLevel = null; activeConnection = null;
        locallyCharging = false; jumpWasDown = false; requireRelease = false; fallbackJump = false;
        awaitingLaunchUntil = 0; nextChargeAt = 0; lastPlungeSent = -100;
    }
    private static void receive(GroundSlamStatePayload p) {
        ensureContext(); Minecraft m = Minecraft.getInstance();
        if (m.player == null || m.level == null || !m.level.dimension().location().equals(p.dimension())
                || p.phase() < 0 || p.phase() > 4 || p.phaseAge() < 0 || p.phaseAge() > 240 || p.impactKind() == null) return;
        boolean local = p.owner().equals(m.player.getUUID());
        if (p.phase() == 0) {
            STATES.remove(p.owner());
            if (local) {
                if (awaitingLaunchUntil > 0) fallbackJump = m.player.onGround();
                awaitingLaunchUntil = 0;
                if (locallyCharging) { locallyCharging = false; requireRelease = true; }
            }
            return;
        }
        var owner = m.level.getPlayerByUUID(p.owner());
        if (owner == null || !owner.isAlive() || owner.isSpectator()) return;
        Snapshot old = STATES.get(p.owner());
        if (old == null || old.payload.phase() != p.phase())
            dev.arcanum.irons.client.combatclash.CombatClashPose.interruptAttack(owner);
        STATES.put(p.owner(), new Snapshot(p, ticks));
        if (local && p.phase() == GroundSlamModel.RISING) {
            // Start this local input hint once per confirmed launch; periodic flight snapshots never renew it.
            if (old == null || old.payload.phase() != GroundSlamModel.RISING)
                nextChargeAt = ticks + Math.max(0, GroundSlamConfig.COOLDOWN.get() - p.phaseAge());
            awaitingLaunchUntil = 0; fallbackJump = false;
        }
        while (STATES.size() > 128) STATES.remove(STATES.keySet().iterator().next());
    }
    private static void tick(ClientTickEvent.Post event) {
        ensureContext(); Minecraft m = Minecraft.getInstance();
        if (!m.isPaused()) { ticks++; STATES.entrySet().removeIf(e -> ticks - e.getValue().received > 20); GroundSlamDebris.tick(); }
        // Protocol fixtures can hold remotely; only our own captured gesture is canceled by local input/focus.
        if (locallyCharging && !interactionReady(m)) cancelLocal(true);
    }
    private static boolean interactionReady(Minecraft m) {
        return m.player != null && m.level != null && m.screen == null && !m.isPaused() && m.isWindowActive()
                && m.player.isAlive() && !m.player.isSpectator() && !m.player.isUsingItem()
                && !ClientMagicData.isCasting() && !ArmedGuardSpellEngineCompat.isBusy(m.player)
                && !CombatClashClient.isLocked(m.player) && !CombatClashClient.isStaggered(m.player)
                && GroundSlamWeapons.eligible(m.player) && GroundSlamNetwork.SERVER_SUPPORT.getAsBoolean();
    }
    private static boolean canCapture(Minecraft m) {
        return interactionReady(m) && GroundSlamConfig.ENABLED.get() && m.player.onGround()
                && !m.player.isPassenger() && !m.player.getAbilities().flying && !m.player.isFallFlying()
                && !m.player.isInWaterOrBubble() && !m.player.isInLava() && !m.player.onClimbable()
                && !isActive(m.player) && awaitingLaunchUntil == 0 && ticks >= nextChargeAt;
    }
    private static void cancelLocal(boolean releaseRequired) {
        if (locallyCharging) GroundSlamNetwork.charge(0, 0, 0);
        locallyCharging = false; awaitingLaunchUntil = 0; fallbackJump = false; requireRelease = releaseRequired;
    }
    private static void movement(MovementInputUpdateEvent event) {
        Minecraft m = Minecraft.getInstance(); if (event.getEntity() != m.player) return;
        ensureContext(); var in = event.getInput(); boolean down = m.options.keyJump.isDown();
        int forward = (int) Math.signum(in.forwardImpulse), strafe = (int) Math.signum(in.leftImpulse);
        boolean pressed = down && !jumpWasDown; jumpWasDown = down;
        if (requireRelease) { if (down) { in.jumping = false; return; } requireRelease = false; }
        if (pressed && canCapture(m)) {
            locallyCharging = true; chargeStarted = ticks; lastHoldSent = ticks; GroundSlamNetwork.charge(1, forward, strafe);
        }
        if (locallyCharging) {
            if (!interactionReady(m) || !m.player.onGround()) { cancelLocal(down); in.jumping = false; return; }
            if (!down) {
                locallyCharging = false; in.jumping = false;
                if (ticks - chargeStarted < GroundSlamConfig.CHARGE_MIN_TICKS.get()) {
                    GroundSlamNetwork.charge(0, 0, 0); in.jumping = true; return;
                }
                sendCurrentRotation(m); GroundSlamNetwork.charge(2, forward, strafe); awaitingLaunchUntil = ticks + 12;
            } else {
                if (ticks - lastHoldSent >= 4) { GroundSlamNetwork.charge(1, forward, strafe); lastHoldSent = ticks; }
                in.jumping = false; in.forwardImpulse *= .30f; in.leftImpulse *= .30f; m.player.setSprinting(false); return;
            }
        }
        if (awaitingLaunchUntil > 0) {
            in.jumping = false;
            if (ticks >= awaitingLaunchUntil) { awaitingLaunchUntil = 0; fallbackJump = m.player.onGround(); }
        }
        if (fallbackJump && m.player.onGround()) { fallbackJump = false; in.jumping = true; return; }
        int phase = phase(m.player);
        if (phase == GroundSlamModel.PLUNGE || phase == GroundSlamModel.RECOVERY) { in.leftImpulse = 0; in.forwardImpulse = 0; }
        else if (phase == GroundSlamModel.RISING || phase == GroundSlamModel.CHARGING) { in.leftImpulse *= .35f; in.forwardImpulse *= .35f; }
        if (phase != 0) { in.jumping = false; m.player.setSprinting(false); }
    }
    private static void input(InputEvent.InteractionKeyMappingTriggered event) {
        if (event.isAttack()) tryAttackIntent();
        if (isActive(Minecraft.getInstance().player)) { event.setCanceled(true); event.setSwingHand(false); }
    }
    /** Called on an actual attack press. An invalid/late press never queues an automatic plunge. */
    public static boolean tryAttackIntent() {
        Minecraft m = Minecraft.getInstance(); Snapshot s = snapshot(m.player);
        if (s == null || s.payload.phase() != GroundSlamModel.RISING) { diagnosticIntent(m, s, "not-flight"); return false; }
        long age = s.payload.phaseAge() + ticks - s.received;
        if (interactionReady(m) && !m.player.onGround() && age <= GroundSlamConfig.PLUNGE_WINDOW_TICKS.get()
                && m.player.getXRot() >= GroundSlamConfig.PLUNGE_MIN_PITCH.get() && ticks - lastPlungeSent >= 2) {
            sendCurrentRotation(m); GroundSlamNetwork.request(); lastPlungeSent = ticks;
            diagnosticIntent(m, s, "sent");
        } else diagnosticIntent(m, s, "rejected-local-gate");
        return true;
    }
    /** Read-only diagnostic used only by the separately gated native QA add-on. */
    public static String diagnosticLastIntent() { return lastIntentDiagnostic; }
    private static void diagnosticIntent(Minecraft m, Snapshot s, String result) {
        if (!Boolean.getBoolean("arcanum.clashVisualProbe")) return;
        var p = m.player;
        lastIntentDiagnostic = "tick=" + ticks + " result=" + result + " phase=" + (s == null ? -1 : s.payload.phase())
                + " age=" + (s == null ? -1 : s.payload.phaseAge() + ticks - s.received)
                + " window=" + GroundSlamConfig.PLUNGE_WINDOW_TICKS.get() + " focus=" + m.isWindowActive()
                + " paused=" + m.isPaused() + " screen=" + (m.screen == null ? "none" : m.screen.getClass().getSimpleName())
                + " alive=" + (p != null && p.isAlive()) + " using=" + (p != null && p.isUsingItem())
                + " grounded=" + (p != null && p.onGround()) + " pitch=" + (p == null ? "none" : p.getXRot())
                + " ironsCast=" + ClientMagicData.isCasting() + " spellBusy=" + (p != null && ArmedGuardSpellEngineCompat.isBusy(p))
                + " locked=" + CombatClashClient.isLocked(p) + " staggered=" + CombatClashClient.isStaggered(p)
                + " weapon=" + (p != null && GroundSlamWeapons.eligible(p)) + " serverSupport=" + GroundSlamNetwork.SERVER_SUPPORT.getAsBoolean();
        com.mojang.logging.LogUtils.getLogger().info("ARCANUM_SLAM_CLIENT_INTENT {}", lastIntentDiagnostic);
    }
    private static void sendCurrentRotation(Minecraft m) {
        // Flush genuine current look through vanilla movement before the intent; our skill packet contains no pitch/yaw.
        if (m.player != null) m.player.connection.send(new ServerboundMovePlayerPacket.Rot(m.player.getYRot(), m.player.getXRot(), m.player.onGround()));
    }
    public static boolean isActive(LivingEntity entity) { return phase(entity) != GroundSlamModel.IDLE; }
    public static boolean isRecovery(LivingEntity entity) { return phase(entity) == GroundSlamModel.RECOVERY; }
    public static boolean isCharging(LivingEntity entity) { return phase(entity) == GroundSlamModel.CHARGING; }
    public static float chargingProgress() { return isCharging(Minecraft.getInstance().player) ? progress(Minecraft.getInstance().player, 0) : 0; }
    public static int phase(LivingEntity entity) { Snapshot s = snapshot(entity); return s == null ? 0 : s.payload.phase(); }
    /** Active visuals follow the server-selected kind; inactive callers receive no invented skill state. */
    public static GroundSlamImpactKind impactKind(LivingEntity entity) {
        Snapshot s = snapshot(entity); return s == null ? null : s.payload.impactKind();
    }
    public static float progress(LivingEntity entity, float partialTick) {
        Snapshot s = snapshot(entity); if (s == null) return 0;
        float duration = switch (s.payload.phase()) {
            case GroundSlamModel.CHARGING -> Math.max(GroundSlamConfig.CHARGE_FULL_TICKS.get(), GroundSlamConfig.CHARGE_MIN_TICKS.get() + 1);
            case GroundSlamModel.RISING -> GroundSlamModel.RISE_TICKS;
            case GroundSlamModel.RECOVERY -> s.payload.impactKind().recoveryTicks();
            default -> 6;
        };
        return Math.clamp((s.payload.phaseAge() + ticks - s.received + partialTick) / duration, 0, 1);
    }
    private static Snapshot snapshot(LivingEntity entity) {
        if (entity == null || !entity.isAlive() || entity.level() != activeLevel) return null;
        Snapshot s = STATES.get(entity.getUUID()); return s == null || ticks - s.received > 20 ? null : s;
    }
    private record Snapshot(GroundSlamStatePayload payload, long received) {}
    private GroundSlamClient() {}
}
