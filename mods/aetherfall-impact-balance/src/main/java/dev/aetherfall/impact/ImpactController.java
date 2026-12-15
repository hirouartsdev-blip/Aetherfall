package dev.aetherfall.impact;

import dev.leo.sableplayerragdoll.api.DespawnCondition;
import dev.leo.sableplayerragdoll.api.RagdollAPI;
import dev.leo.sableplayerragdoll.api.RagdollEndEvent;
import dev.leo.sableplayerragdoll.api.RagdollLaunchOptions;
import dev.leo.sableplayerragdoll.api.RagdollStartEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Physical damage is confirmed by the server; clients only receive the resulting meter. */
public final class ImpactController {
    private static final int POSE_REQUEST_WINDOW_TICKS = 15;
    private static final Map<UUID, PlayerState> PLAYERS = new HashMap<>();

    public static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ImpactController::fall);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ImpactController::beforeDamage);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ImpactController::damaged);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ImpactController::ragdollStarted);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ImpactController::ragdollEnded);
        NeoForge.EVENT_BUS.addListener(ImpactController::tick);
        NeoForge.EVENT_BUS.addListener(ImpactController::login);
        NeoForge.EVENT_BUS.addListener(ImpactController::logout);
        NeoForge.EVENT_BUS.addListener(ImpactController::respawn);
        NeoForge.EVENT_BUS.addListener(ImpactController::dimension);
        NeoForge.EVENT_BUS.addListener(ImpactController::serverStopped);
    }

    private static PlayerState state(ServerPlayer player) {
        var settings = ImpactConfig.settings();
        var state = PLAYERS.computeIfAbsent(player.getUUID(), ignored -> new PlayerState(settings));
        if (!state.settings.equals(settings)) {
            state.settings = settings;
            state.meter = new ImpactMeter(settings);
        }
        return state;
    }

    private static long now(ServerPlayer player) { return player.serverLevel().getGameTime(); }

    private static boolean eligible(ServerPlayer player) {
        return !(player instanceof FakePlayer) && !player.isDeadOrDying() && !player.isSpectator()
                && !player.isSleeping() && !player.isPassenger() && !player.getAbilities().flying
                && (!player.isCreative() || ImpactConfig.affectCreative())
                && !RagdollAPI.isRagdolled(player);
    }

    private static void fall(LivingFallEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !ImpactConfig.enabled()) return;
        if (!Float.isFinite(event.getDistance()) || event.getDistance() < 0) return;
        var state = state(player);
        if (state.fallTick != now(player)) state.fallDistance = 0;
        state.fallDistance = Math.max(state.fallDistance, event.getDistance());
        state.fallTick = now(player);
    }

    private static void beforeDamage(LivingDamageEvent.Pre event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !ImpactConfig.enabled()
                || !PhysicalImpactSources.isFall(event.getSource())) return;
        var state = state(player);
        long tick = now(player);
        if (state.fallTick != tick) state.fallDistance = 0;
        if (Float.isFinite(player.fallDistance)) {
            state.fallDistance = Math.max(state.fallDistance, player.fallDistance);
        }
        state.fallTick = tick;
    }

    private static void damaged(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !ImpactConfig.enabled()
                || !eligible(player) || !PhysicalImpactSources.accepts(event.getSource())) return;
        double damage = event.getNewDamage();
        if (!Double.isFinite(damage) || damage <= 0) return;
        long tick = now(player);
        var state = state(player);
        if (state.pendingUntil >= tick) return;
        boolean severeFall = PhysicalImpactSources.isFall(event.getSource())
                && state.fallTick == tick && state.fallDistance >= ImpactConfig.instantFallDistance();
        if (state.meter.hit(damage, tick, severeFall)) {
            Vec3 velocity = launchVelocity(player, event.getSource(), damage, state.fallDistance);
            var options = RagdollLaunchOptions.builder().autoSeat(true).despawnConditions(List.of(
                    DespawnCondition.any(
                            DespawnCondition.belowSpeedAfterTicks(ImpactConfig.releaseSpeed(), ImpactConfig.recoveryMinTicks()),
                            DespawnCondition.afterTicks(ImpactConfig.recoveryMaxTicks())))).build();
            state.pendingUntil = tick + POSE_REQUEST_WINDOW_TICKS;
            state.pendingVelocity = velocity;
            state.startedFromRequest = false;
            // Sable 0.7.2 returns null while requesting the client pose. Completion arrives later.
            RagdollAPI.launch(player, velocity, options);
        }
        sync(player, state, false);
    }

    private static Vec3 launchVelocity(ServerPlayer player, DamageSource source, double damage, double distance) {
        Vec3 motion = player.getDeltaMovement().scale(20.0);
        Vec3 velocity;
        if (PhysicalImpactSources.isFall(source)) {
            double downward = Math.max(4.0, Math.sqrt(64.0 * Math.max(0.0, distance)) * 0.35);
            velocity = new Vec3(motion.x, -downward, motion.z);
        } else {
            Vec3 origin = source.getSourcePosition();
            Vec3 away = origin == null ? new Vec3(motion.x, 0, motion.z)
                    : player.position().subtract(origin).multiply(1, 0, 1);
            if (away.lengthSqr() < 1.0e-6) {
                away = player.getLookAngle().multiply(-1, 0, -1);
            }
            if (away.lengthSqr() < 1.0e-6) away = new Vec3(0, 0, 1);
            double speed = Math.max(5.0, damage * 1.25);
            velocity = away.normalize().scale(speed).add(0, Math.min(6.0, speed * 0.25), 0);
        }
        double maximum = ImpactConfig.maxLaunchSpeed();
        if (!Double.isFinite(velocity.x) || !Double.isFinite(velocity.y) || !Double.isFinite(velocity.z)) {
            return new Vec3(0, Math.min(2.0, maximum), 0);
        }
        return velocity.lengthSqr() > maximum * maximum ? velocity.normalize().scale(maximum) : velocity;
    }

    private static void ragdollStarted(RagdollStartEvent event) {
        if (!ImpactConfig.enabled() || event.isCanceled()) return;
        var player = event.player();
        var state = PLAYERS.get(player.getUUID());
        long tick = now(player);
        if (state != null && state.pendingUntil >= tick && state.pendingVelocity != null
                && state.pendingVelocity.distanceToSqr(event.velocity()) < 1.0e-6) {
            // This event precedes assembly. Do not consume the meter until the API confirms a body exists.
            state.startedFromRequest = true;
        }
    }

    private static void ragdollEnded(RagdollEndEvent event) {
        if (!ImpactConfig.enabled()) return;
        var player = event.player();
        var state = state(player);
        state.pendingUntil = -1;
        state.pendingVelocity = null;
        state.startedFromRequest = false;
        state.meter.triggered(now(player));
        sync(player, state, true);
    }

    private static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        var state = state(player);
        long tick = now(player);
        if (!ImpactConfig.enabled() || player.isDeadOrDying() || player.isSpectator()) {
            state.meter.clear();
            state.pendingUntil = -1;
            state.pendingVelocity = null;
            state.startedFromRequest = false;
        } else {
            state.meter.tick(tick);
            if (state.pendingUntil >= tick && state.startedFromRequest && RagdollAPI.isRagdolled(player)) {
                state.meter.triggered(tick);
                state.pendingUntil = -1;
                state.pendingVelocity = null;
                state.startedFromRequest = false;
            } else if (state.pendingUntil < tick) {
                state.pendingVelocity = null;
                state.startedFromRequest = false;
            }
        }
        if (state.fallTick < tick) state.fallDistance = 0;
        sync(player, state, false);
    }

    private static void sync(ServerPlayer player, PlayerState state, boolean force) {
        int percent = state.meter.percent();
        boolean ragdolled = RagdollAPI.isRagdolled(player);
        if (force || percent != state.lastPercent || ragdolled != state.lastRagdolled) {
            ImpactNetwork.send(player, Math.max(0, Math.min(100, percent)), ragdolled);
            state.lastPercent = percent;
            state.lastRagdolled = ragdolled;
        }
    }

    private static void login(PlayerEvent.PlayerLoggedInEvent event) { clearAndSync(event); }
    private static void respawn(PlayerEvent.PlayerRespawnEvent event) { clearAndSync(event); }
    private static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) { clearAndSync(event); }
    private static void logout(PlayerEvent.PlayerLoggedOutEvent event) { PLAYERS.remove(event.getEntity().getUUID()); }
    private static void serverStopped(ServerStoppedEvent event) { PLAYERS.clear(); }

    private static void clearAndSync(PlayerEvent event) {
        PLAYERS.remove(event.getEntity().getUUID());
        if (event.getEntity() instanceof ServerPlayer player && !(player instanceof FakePlayer)) {
            sync(player, state(player), true);
        }
    }

    private static final class PlayerState {
        ImpactMeter.Settings settings;
        ImpactMeter meter;
        double fallDistance;
        long fallTick = -1;
        long pendingUntil = -1;
        Vec3 pendingVelocity;
        boolean startedFromRequest;
        int lastPercent = -1;
        boolean lastRagdolled;

        PlayerState(ImpactMeter.Settings settings) {
            this.settings = settings;
            this.meter = new ImpactMeter(settings);
        }
    }

    private ImpactController() {}
}
