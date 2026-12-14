package dev.aetherfall.mana;

import dev.aetherfall.mana.mixin.PlayerSleepCounterAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerWakeUpEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Daytime uses the native bed pose and safety checks, but never participates in night skipping. */
public final class DayRestSystem {
    private static final Map<ServerPlayer, BlockPos> DAY_REST = new IdentityHashMap<>();
    private static final ThreadLocal<Attempt> ATTEMPT = new ThreadLocal<>();

    public static void register() {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Pre event) -> tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener((PlayerWakeUpEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) DAY_REST.remove(player);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) DAY_REST.remove(player);
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> { DAY_REST.clear(); ATTEMPT.remove(); });
    }

    /** Total resting rate without the separate hunger increment. */
    public static double multiplier(ServerPlayer player) {
        return 1 + (isResting(player) ? ManaConfig.DAY_REST_BONUS.get() : 0);
    }

    /** Both a successful daytime rest and genuine nighttime sleep qualify for the additional rate. */
    public static boolean isResting(ServerPlayer player) {
        return player.isAlive() && player.isSleeping() && (!isDaytime(player.level()) || isDayRest(player)) && player.getSleepingPos()
                .filter(pos -> isCompatibleBed(player, pos)).isPresent();
    }

    /** Native clear-sky daylight threshold; a thunderstorm must not turn noon rest into night skipping. */
    public static boolean isDaytime(Level level) {
        return !level.dimensionType().hasFixedTime()
                && Mth.cos(level.getTimeOfDay(1f) * (float) (Math.PI * 2)) > 3d / 44d;
    }

    /** Remains true through the night boundary until the sleep counter is explicitly reset. */
    public static boolean isDayRest(ServerPlayer player) {
        return player.isSleeping() && (DAY_REST.containsKey(player) || daytimeAttempt(player));
    }

    public static boolean isCompatibleBed(ServerPlayer player, BlockPos position) {
        return player.level().getBlockState(position).isBed(player.level(), position, player);
    }

    public static boolean daytimeAttempt(ServerPlayer player) {
        Attempt attempt = ATTEMPT.get();
        return attempt != null && attempt.player == player && attempt.daytime;
    }

    public static Attempt beginAttempt(ServerPlayer player, BlockPos bed) {
        boolean daytime = !ManaEconomy.BASELINE && isDaytime(player.level()) && !player.isSleeping()
                && player.isAlive() && player.level().dimensionType().natural()
                && BedBlock.canSetSpawn(player.level()) && isCompatibleBed(player, bed);
        var attempt = new Attempt(player, bed.immutable(), daytime, ATTEMPT.get());
        ATTEMPT.set(attempt);
        return attempt;
    }

    public static void tick(MinecraftServer server) {
        for (ServerPlayer player : List.copyOf(DAY_REST.keySet())) {
            if (player.getServer() != server) continue;
            BlockPos bed = DAY_REST.get(player);
            if (!player.isAlive() || !player.isSleeping()) {
                DAY_REST.remove(player);
                player.serverLevel().updateSleepingPlayerList();
            } else if (!player.getSleepingPos().filter(bed::equals).isPresent() || !isCompatibleBed(player, bed)) {
                DAY_REST.remove(player);
                player.stopSleepInBed(true, true);
            } else if (!isDaytime(player.level())) {
                // A modded daytime bed may reject nighttime use (e.g. a Comforts DAY hammock).
                // Ask the original continuation event before promoting rest to nighttime sleep.
                if (!EventHooks.canEntityContinueSleeping(player, null)) {
                    DAY_REST.remove(player);
                    player.stopSleepInBed(true, true);
                    continue;
                }
                // Daytime's accumulated pose duration cannot satisfy nighttime's 100-tick sleep threshold.
                ((PlayerSleepCounterAccess) player).aetherfall$setSleepCounter(0);
                DAY_REST.remove(player);
                player.resetStat(Stats.CUSTOM.get(Stats.TIME_SINCE_REST));
                player.awardStat(Stats.SLEEP_IN_BED);
                CriteriaTriggers.SLEPT_IN_BED.trigger(player);
                player.serverLevel().updateSleepingPlayerList();
            }
        }
    }

    public static final class Attempt implements AutoCloseable {
        private final ServerPlayer player;
        private final BlockPos bed;
        private final boolean daytime;
        private final Attempt previous;
        private boolean closed;

        private Attempt(ServerPlayer player, BlockPos bed, boolean daytime, Attempt previous) {
            this.player = player; this.bed = bed; this.daytime = daytime; this.previous = previous;
        }

        public void finished(boolean success) {
            if (daytime && success && player.isSleeping() && player.getSleepingPos().filter(bed::equals).isPresent()) {
                DAY_REST.put(player, bed);
                player.serverLevel().updateSleepingPlayerList();
            }
        }

        @Override public void close() {
            if (closed) return;
            closed = true;
            if (previous == null) ATTEMPT.remove(); else ATTEMPT.set(previous);
        }
    }

    private DayRestSystem() {}
}
