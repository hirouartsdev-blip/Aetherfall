package dev.aetherfall.mana.smoke;

import com.google.gson.GsonBuilder;
import dev.aetherfall.mana.DayRestSystem;
import dev.aetherfall.mana.ManaConfig;
import dev.aetherfall.mana.ManaEconomy;
import dev.aetherfall.mana.mixin.PlayerSleepCounterAccess;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.SleepStatus;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.player.CanContinueSleepingEvent;
import net.neoforged.neoforge.event.entity.player.CanPlayerSleepEvent;
import net.neoforged.neoforge.event.level.SleepFinishedTimeEvent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/** Native bed attempts in the isolated development world, with an accelerated accounting clock. */
public final class DayRestChecks {
    private static final List<String> PASSED = new ArrayList<>();
    private static final AtomicLong NOW = new AtomicLong();
    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
        PASSED.add(description);
    }
    private static void exact(double actual, double expected, String description) {
        check(Math.abs(actual - expected) < 0.0001, description + " (" + actual + " == " + expected + ")");
    }
    private static void resetClock() { ManaEconomy.testClock(NOW::get); }
    private static void advance(long millis) { NOW.addAndGet(millis); resetClock(); }
    private static void zero(ServerPlayer player) { MagicData.getPlayerMagicData(player).setMana(0); resetClock(); ManaEconomy.settle(player); }

    public static int run(MinecraftServer server) throws Exception {
        PASSED.clear(); NOW.set(System.currentTimeMillis()); resetClock();
        ServerLevel level = server.overworld();
        long originalTime = level.getDayTime();
        var player = ManaTestPlayers.create(server, "DayRestMana", 400);
        var awake = ManaTestPlayers.create(server, "DayRestAwake", 100);
        player.setGameMode(GameType.SURVIVAL); awake.setGameMode(GameType.SURVIVAL);
        var head = new BlockPos(161, 201, 160);
        try {
            setDay(level); bed(level, head, Blocks.RED_BED); near(player, head); near(awake, head);
            var entered = player.startSleepInBed(head);
            check(entered.right().isPresent() && player.isSleeping(), "Native vanilla bed accepts safe daytime rest");
            check(DayRestSystem.isDayRest(player) && DayRestSystem.isResting(player), "Only successful daytime bed entry is marked as resting");
            ((PlayerSleepCounterAccess) player).aetherfall$setSleepCounter(100);
            // Comforts attaches the owning level in ServerLevel's constructor. A standalone
            // SleepStatus lacks that context, so exercise the real, already initialized object.
            var statusField = ServerLevel.class.getDeclaredField("sleepStatus");
            statusField.setAccessible(true);
            var status = (SleepStatus) statusField.get(level);
            status.update(List.of(player, awake));
            check(status.amountSleeping() == 0, "Daytime rest is excluded from sleeping-player count");
            check(status.sleepersNeeded(100) == 2, "Daytime resting player remains in active-player denominator");
            check(!status.areEnoughDeepSleeping(50, List.of(player, awake)), "Accumulated daytime pose never qualifies as deep nighttime sleep");
            long beforeDay = level.getDayTime(); level.tick(() -> true);
            check(level.getDayTime() >= beforeDay && level.getDayTime() <= beforeDay + 1,
                    "A real level tick does not skip the day while the player rests");
            check(player.isSleeping() && DayRestSystem.isDayRest(player), "Native daytime continue-sleep check retains the bed pose");

            level.getBlockState(head).useWithoutItem(level, awake,
                    new BlockHitResult(Vec3.atCenterOf(head), Direction.UP, head, false));
            check(!awake.isSleeping() && player.isSleeping(), "Occupied native bed cannot be taken by another player");

            player.stopSleepInBed(true, true);
            float rain = level.getRainLevel(1f), thunder = level.getThunderLevel(1f);
            try {
                level.setRainLevel(1f); level.setThunderLevel(1f); level.updateSkyBrightness();
                check(!level.isDay() && DayRestSystem.isDaytime(level),
                        "Thunderstorm fixture darkens native isDay while the solar phase remains daytime");
                near(player, head);
                check(player.startSleepInBed(head).right().isPresent() && DayRestSystem.isDayRest(player),
                        "A noon thunderstorm still creates daytime rest rather than nighttime sleep");
                ((PlayerSleepCounterAccess) player).aetherfall$setSleepCounter(100);
                DayRestSystem.tick(server); status.update(List.of(player, awake));
                check(DayRestSystem.isDayRest(player) && status.amountSleeping() == 0
                                && !status.areEnoughDeepSleeping(50, List.of(player, awake)),
                        "Thunderstorm rest cannot accidentally count toward skipping the day in multiplayer");
            } finally {
                level.setRainLevel(rain); level.setThunderLevel(thunder); level.updateSkyBrightness();
            }

            zero(player);
            long wake = (Math.floorDiv(level.getDayTime(), 24000) + 1) * 24000;
            NeoForge.EVENT_BUS.post(new SleepFinishedTimeEvent(level, wake, level.getDayTime()));
            exact(ManaEconomy.snapshot(player).balance, 0, "Day rest never receives skipped-night recovery");

            player.getFoodData().setFoodLevel(19); resetClock(); ManaEconomy.settle(player); advance(3_600_000);
            exact(ManaEconomy.snapshot(player).balance, 400 / 8d * (1 + ManaConfig.DAY_REST_BONUS.get()),
                    "Rest-only regeneration adds the configured bonus to normal rate");
            zero(player); player.getFoodData().setFoodLevel(20); resetClock(); ManaEconomy.settle(player); advance(3_600_000);
            exact(ManaEconomy.snapshot(player).balance, 400 / 8d * (ManaConfig.HUNGER.get() + ManaConfig.DAY_REST_BONUS.get()),
                    "Full hunger plus bed rest stacks increments rather than multiplying factors");

            zero(player); ((PlayerSleepCounterAccess) player).aetherfall$setSleepCounter(100);
            level.setDayTime(18000); level.updateSkyBrightness(); DayRestSystem.tick(server);
            check(player.isSleeping() && !DayRestSystem.isDayRest(player) && DayRestSystem.isResting(player),
                    "Nightfall converts daytime rest into genuine nighttime sleep");
            check(player.getSleepTimer() == 0, "Night conversion resets the one-hundred-tick deep-sleep threshold");
            status.update(List.of(player, awake));
            check(status.amountSleeping() == 1 && !status.areEnoughDeepSleeping(50, List.of(player, awake)),
                    "Newly converted night sleeper cannot immediately skip the night");
            ((PlayerSleepCounterAccess) player).aetherfall$setSleepCounter(100);
            check(status.areEnoughDeepSleeping(50, List.of(player, awake)), "After one hundred nighttime ticks the normal sleep threshold applies");
            check(!status.areEnoughDeepSleeping(100, List.of(player, awake)),
                    "An awake friend still prevents a full-participation night skip");
            advance(100_000); level.setDayTime(20_000); level.updateSkyBrightness();
            double fullRate = ManaConfig.HUNGER.get() + ManaConfig.DAY_REST_BONUS.get();
            double alreadyRecovered = 400 * 100d / ManaConfig.FULL_SECONDS.get() * fullRate;
            exact(ManaEconomy.snapshot(player).balance, alreadyRecovered,
                    "Waiting for an awake friend receives only ordinary real-time resting recovery");
            NeoForge.EVENT_BUS.post(new SleepFinishedTimeEvent(level, wake, level.getDayTime()));
            double remainingNight = 400 * (wake - level.getDayTime()) * ManaConfig.SLEEP_SECONDS_PER_TICK.get()
                    / ManaConfig.FULL_SECONDS.get() * fullRate;
            exact(ManaEconomy.snapshot(player).balance, alreadyRecovered + remainingNight,
                    "Valid nighttime skip credits only the remaining night, without crediting the awake-friend interval twice");
            NeoForge.EVENT_BUS.post(new SleepFinishedTimeEvent(level, wake, level.getDayTime()));
            exact(ManaEconomy.snapshot(player).balance, alreadyRecovered + remainingNight,
                    "Repeating the same night-skip event cannot credit the skipped segment twice");

            zero(player); player.getFoodData().setFoodLevel(19); resetClock(); ManaEconomy.settle(player);
            level.setDayTime(47_000); level.updateSkyBrightness();
            NeoForge.EVENT_BUS.post(new SleepFinishedTimeEvent(level, 48_000, level.getDayTime()));
            double partial = 400 * 1000 * ManaConfig.SLEEP_SECONDS_PER_TICK.get()
                    / ManaConfig.FULL_SECONDS.get() * (1 + ManaConfig.DAY_REST_BONUS.get());
            exact(ManaEconomy.snapshot(player).balance, partial,
                    "Joining late in the next night credits only 1,000 skipped ticks and excludes the absent hunger bonus");
            NeoForge.EVENT_BUS.post(new SleepFinishedTimeEvent(level, 48_000, level.getDayTime()));
            exact(ManaEconomy.snapshot(player).balance, partial, "Repeated partial-night skip cannot grant another recovery credit");
            player.stopSleepInBed(true, true); setDay(level); near(player, head); zero(player);

            Consumer<CanPlayerSleepEvent> veto = event -> { if (event.getEntity() == player) event.setProblem(Player.BedSleepingProblem.OTHER_PROBLEM); };
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, veto);
            try {
                check(player.startSleepInBed(head).left().isPresent() && !player.isSleeping() && !DayRestSystem.isResting(player),
                        "Another mod can veto daytime bed entry without granting the rest rate");
            } finally { NeoForge.EVENT_BUS.unregister(veto); }
            NeoForge.EVENT_BUS.post(new SleepFinishedTimeEvent(level, wake + 24000, level.getDayTime()));
            exact(ManaEconomy.snapshot(player).balance, 0, "Canceled daytime bed entry awards no mana");
            player.startSleeping(head);
            check(!DayRestSystem.isResting(player), "A forced daytime pose without a successful native bed attempt gains no rest bonus");
            player.stopSleepInBed(true, true);

            player.setPos(head.getX() + 100, head.getY(), head.getZ());
            check(player.startSleepInBed(head).left().filter(problem -> problem == Player.BedSleepingProblem.TOO_FAR_AWAY).isPresent(),
                    "Native distance restriction is preserved during daytime");
            near(player, head); check(player.startSleepInBed(head).right().isPresent(), "Daytime bed can be entered again after leaving");
            Consumer<CanContinueSleepingEvent> stop = event -> { if (event.getEntity() == player) event.setContinueSleeping(false); };
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, stop);
            try {
                check(!EventHooks.canEntityContinueSleeping(player, Player.BedSleepingProblem.NOT_POSSIBLE_NOW),
                        "Another mod can still veto continued daytime rest");
            } finally { NeoForge.EVENT_BUS.unregister(stop); }
            player.stopSleepInBed(true, true);

            Block modded = BuiltInRegistries.BLOCK.entrySet().stream()
                    .filter(entry -> !entry.getKey().location().getNamespace().equals("minecraft") && entry.getValue() instanceof BedBlock)
                    .map(java.util.Map.Entry::getValue).findFirst().orElse(null);
            if (modded != null) {
                bed(level, head, modded); near(player, head);
                check(player.startSleepInBed(head).right().isPresent() && DayRestSystem.isDayRest(player),
                        "Installed modded BedBlock supports native daytime rest: " + BuiltInRegistries.BLOCK.getKey(modded));
                player.stopSleepInBed(true, true);
            } else {
                var subclass = new BedBlock(DyeColor.CYAN, BlockBehaviour.Properties.ofFullCopy(Blocks.CYAN_BED)) {};
                check(subclass.defaultBlockState().isBed(level, head, player),
                        "BedBlock subclass is recognized by the native isBed compatibility hook (no registered modded bed in this pack)");
            }
            comfortsInteractions(server, level, player, awake, head, status);
            Files.writeString(Path.of("../audit/runtime-day-rest-tests.json"), new GsonBuilder().setPrettyPrinting().create().toJson(PASSED));
            return PASSED.size();
        } finally {
            if (player.isSleeping()) player.stopSleepInBed(true, true);
            ManaEconomy.close(player); ManaEconomy.close(awake);
            level.setDayTime(originalTime); level.updateSkyBrightness(); DayRestSystem.tick(server);
            level.updateSleepingPlayerList();
            ManaEconomy.testClock(System::currentTimeMillis);
        }
    }

    private static void comfortsInteractions(MinecraftServer server, ServerLevel level, ServerPlayer player,
            ServerPlayer awake, BlockPos head, SleepStatus status) {
        for (String name : List.of("sleeping_bag_red", "hammock_red")) {
            var id = ResourceLocation.fromNamespaceAndPath("comforts", name);
            if (!BuiltInRegistries.BLOCK.containsKey(id)) continue;
            var block = BuiltInRegistries.BLOCK.get(id);
            setDay(level); bed(level, head, block); near(player, head);
            click(level, player, head);
            check(player.isSleeping() && DayRestSystem.isDayRest(player) && DayRestSystem.isResting(player),
                    "Real modded block interaction accepts daytime rest: " + id);
            ((PlayerSleepCounterAccess) player).aetherfall$setSleepCounter(100);
            status.update(List.of(player, awake));
            check(status.amountSleeping() == 0 && !status.areEnoughDeepSleeping(50, List.of(player, awake)),
                    "Real Comforts interaction cannot count as daytime deep sleep: " + id);
            long before = level.getDayTime(); level.tick(() -> true);
            check(player.isSleeping() && DayRestSystem.isDayRest(player)
                            && level.getDayTime() >= before && level.getDayTime() <= before + 1,
                    "Real level tick keeps modded rest without skipping the day: " + id);
            player.stopSleepInBed(true, true);

            Consumer<CanPlayerSleepEvent> veto = event -> {
                if (event.getEntity() == player) event.setProblem(Player.BedSleepingProblem.OTHER_PROBLEM);
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, veto);
            try {
                near(player, head); click(level, player, head);
                check(!player.isSleeping() && !DayRestSystem.isResting(player),
                        "Comforts daytime interaction preserves another mod's final veto: " + id);
            } finally { NeoForge.EVENT_BUS.unregister(veto); }

            near(player, head); click(level, player, head);
            check(player.isSleeping() && DayRestSystem.isDayRest(player),
                    "Comforts daytime bed can be used again after a canceled attempt: " + id);
            ((PlayerSleepCounterAccess) player).aetherfall$setSleepCounter(100);
            level.setDayTime(18000); level.updateSkyBrightness(); DayRestSystem.tick(server);
            if (name.startsWith("sleeping_bag")) {
                check(player.isSleeping() && !DayRestSystem.isDayRest(player) && player.getSleepTimer() == 0,
                        "Comforts sleeping bag converts to normal nighttime sleep with a fresh counter");
                ((PlayerSleepCounterAccess) player).aetherfall$setSleepCounter(100);
                status.update(List.of(player, awake));
                check(status.amountSleeping() == 1 && status.areEnoughDeepSleeping(50, List.of(player, awake)),
                        "Comforts nighttime sleeping bag participates in ordinary night skipping");
                player.stopSleepInBed(true, true);
            } else {
                check(!player.isSleeping() && !DayRestSystem.isResting(player),
                        "Comforts day-only hammock preserves its configured nighttime veto");
            }
        }
    }

    private static void click(ServerLevel level, ServerPlayer player, BlockPos head) {
        level.getBlockState(head).useWithoutItem(level, player,
                new BlockHitResult(Vec3.atCenterOf(head), Direction.UP, head, false));
    }

    private static void setDay(ServerLevel level) { level.setDayTime(6000); level.updateSkyBrightness(); }
    private static void near(ServerPlayer player, BlockPos head) { player.setPos(head.getX() + .5, head.getY(), head.getZ() + .5); }
    private static void bed(ServerLevel level, BlockPos head, Block bed) {
        var foot = head.relative(Direction.WEST);
        for (var pos : List.of(foot, head)) {
            level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(pos.above(2), Blocks.AIR.defaultBlockState());
        }
        var state = bed.defaultBlockState().setValue(BedBlock.FACING, Direction.EAST).setValue(BedBlock.OCCUPIED, false);
        level.setBlock(foot, state.setValue(BedBlock.PART, BedPart.FOOT), Block.UPDATE_CLIENTS);
        level.setBlock(head, state.setValue(BedBlock.PART, BedPart.HEAD), Block.UPDATE_CLIENTS);
    }
    private DayRestChecks() {}
}
