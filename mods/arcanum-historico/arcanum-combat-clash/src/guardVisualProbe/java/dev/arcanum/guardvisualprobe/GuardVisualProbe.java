package dev.arcanum.guardvisualprobe;

import com.google.gson.GsonBuilder;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.arcanum.irons.armedguard.ArmedGuardAttributes;
import dev.arcanum.irons.armedguard.ArmedGuardModel;
import dev.arcanum.irons.armedguard.ArmedGuardModule;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Temporary visual test add-on. The exact new test world and integrated server are mandatory gates. */
@Mod(GuardVisualProbe.MOD_ID)
@EventBusSubscriber(modid = GuardVisualProbe.MOD_ID)
public final class GuardVisualProbe {
    public static final String MOD_ID = "arcanum_guard_visual_probe";
    private static final String TEST_WORLD = "Arcanum-Guarda-Teste-0.4.14";
    private static final int DURATION_TICKS = 2400;
    private static final Map<UUID, Run> RUNS = new ConcurrentHashMap<>();
    private static Method heldMethod;
    private static Field sessionsField;

    public GuardVisualProbe() {
        LogUtils.getLogger().info("ARCANUM_GUARD_VISUAL add-on loaded; only integrated world '{}' may activate", TEST_WORLD);
    }

    @SubscribeEvent
    public static void started(ServerStartedEvent event) {
        LogUtils.getLogger().info("ARCANUM_GUARD_VISUAL worldGate={} dedicated={} world='{}'",
            allowed(event.getServer()), event.getServer().isDedicatedServer(), event.getServer().getWorldData().getLevelName());
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !allowed(player.server)) return;
        try {
            var world = player.server.overworld();
            var spawn = world.getSharedSpawnPos();
            double y = world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spawn.getX(), spawn.getZ()) + .05;
            player.setGameMode(GameType.SURVIVAL);
            player.setHealth(player.getMaxHealth());
            player.getFoodData().setFoodLevel(20);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            player.getAttribute(ArmedGuardAttributes.ACCESS).setBaseValue(1);
            player.getAttribute(ArmedGuardAttributes.CAPACITY).setBaseValue(175);
            player.getAttribute(ArmedGuardAttributes.RECOVERY).setBaseValue(1.5);
            player.teleportTo(world, spawn.getX() + .5, y, spawn.getZ() + .5, 0, 0);
            world.setDayTime(6000);
            world.setWeatherParameters(12000, 0, false, false);
            Run run = new Run(player, world.getGameTime());
            RUNS.put(player.getUUID(), run);
            run.report.put("initialGuarding", ArmedGuardModule.isGuarding(player));
            run.report.put("waitingForClientBaseline", true);
            write(run);
            LogUtils.getLogger().info("ARCANUM_GUARD_VISUAL BASELINE_WAIT player={} ticks={} renewEvery=4 impactsAfterActivation=100,140,180 sword=diamond capacity={} recovery={} position={}",
                player.getGameProfile().getName(), DURATION_TICKS,
                player.getAttributeValue(ArmedGuardAttributes.CAPACITY), player.getAttributeValue(ArmedGuardAttributes.RECOVERY), player.position());
        } catch (Throwable failure) {
            LogUtils.getLogger().error("ARCANUM_GUARD_VISUAL activation failed in gated test world", failure);
            release(player);
        }
    }

    /** The temporary capture client schedules this on the integrated server thread, only after its baseline image. */
    public static void startGuard(UUID owner) {
        Run run = RUNS.get(owner);
        if (run == null || !allowed(run.player.server) || run.guardEnabled) return;
        if (!run.player.server.isSameThread()) {
            run.player.server.execute(() -> startGuard(owner));
            return;
        }
        try {
            run.started = run.player.server.overworld().getGameTime();
            run.guardEnabled = true;
            run.report.put("waitingForClientBaseline", false);
            run.report.put("guardEnabled", true);
            run.report.put("guardStartedAt", run.started);
            held(run.player, true);
            write(run);
            LogUtils.getLogger().info("ARCANUM_GUARD_VISUAL GUARD_STARTED player={} at={} impactsAfterActivation=100,140,180",
                run.player.getGameProfile().getName(), run.started);
        } catch (Throwable failure) {
            run.report.put("failure", failure.toString());
            LogUtils.getLogger().error("ARCANUM_GUARD_VISUAL guard activation after client baseline failed", failure);
            finish(run, 0, "activation-failed");
        }
    }

    /** Cross-thread read-only observation for the gated temporary capture client. */
    public static int confirmedBlocks(MinecraftServer server, UUID owner) {
        if (!allowed(server)) return 0;
        Run run = RUNS.get(owner);
        return run != null && run.player.server == server ? run.confirmedCount : 0;
    }

    /** Observe the actual server sound event; this does not assert client speakers or audio settings. */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void sound(PlayLevelSoundEvent.AtPosition event) {
        if (event.getLevel().isClientSide() || !allowed(event.getLevel().getServer())
                || !event.getSound().value().getLocation().equals(SoundEvents.ANVIL_HIT.getLocation())) return;
        for (Run run : RUNS.values()) {
            if (!run.guardEnabled || event.getLevel() != run.player.level()
                    || event.getPosition().distanceToSqr(run.player.position()) > 9) continue;
            Map<String, Object> sample = new LinkedHashMap<>();
            sample.put("tick", event.getLevel().getGameTime());
            sample.put("sound", event.getSound().value().getLocation().toString());
            sample.put("source", event.getSource().name());
            sample.put("volume", event.getNewVolume());
            sample.put("pitch", event.getNewPitch());
            sample.put("canceled", event.isCanceled());
            boolean valid = !event.isCanceled() && event.getSource() == SoundSource.PLAYERS
                && event.getNewVolume() >= .69f && Float.isFinite(event.getNewPitch())
                && event.getNewPitch() >= 1.69f && event.getNewPitch() <= 1.86f;
            sample.put("valid", valid);
            run.clangs.add(sample);
            if (valid) run.validClangCount++;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void incoming(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !allowed(player.server)) return;
        Run run = RUNS.get(player.getUUID());
        if (run == null || !run.guardEnabled) return;
        run.incomingCount++;
        run.lastIncomingAmount = event.getAmount();
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (!allowed(server)) return;
        for (Run run : List.copyOf(RUNS.values())) {
            ServerPlayer player = run.player;
            if (!run.guardEnabled) continue;
            long elapsed = server.overworld().getGameTime() - run.started;
            if (elapsed >= DURATION_TICKS || player.hasDisconnected()) {
                finish(run, elapsed, "completed");
                continue;
            }
            try {
                if (elapsed % 4 == 0) held(player, true);
                if (run.impacts.size() < 3 && elapsed >= 100L + 40L * run.impacts.size()) impact(run, elapsed);
                if (elapsed % 200 == 0) {
                    run.report.put("elapsedTicks", elapsed);
                    run.report.put("guarding", ArmedGuardModule.isGuarding(player));
                    run.report.put("load", state(player).load());
                    write(run);
                    LogUtils.getLogger().info("ARCANUM_GUARD_VISUAL progress ticks={}/{} guarding={} load={} impacts={}",
                        elapsed, DURATION_TICKS, ArmedGuardModule.isGuarding(player), state(player).load(), run.impacts.size());
                }
            } catch (Throwable failure) {
                run.report.put("failure", failure.toString());
                LogUtils.getLogger().error("ARCANUM_GUARD_VISUAL gated test failed", failure);
                finish(run, elapsed, "failed");
            }
        }
    }

    private static void impact(Run run, long elapsed) throws ReflectiveOperationException {
        ServerPlayer player = run.player;
        // This attacker never enters the entity manager, spawn lists, tracking, or world ticking.
        Zombie attacker = new Zombie(player.serverLevel());
        attacker.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(4);
        double yaw = Math.toRadians(player.getYRot());
        Vec3 front = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        Vec3 at = player.position().add(front.scale(1.6));
        attacker.setPos(at.x, at.y, at.z);
        attacker.setYRot(player.getYRot() + 180);
        float healthBefore = player.getHealth();
        ArmedGuardModel.State before = state(player);
        boolean guardingBefore = ArmedGuardModule.isGuarding(player);
        int soundsBefore = run.validClangCount;
        int incomingBefore = run.incomingCount;
        boolean damageAccepted = false;
        String method = "Zombie.doHurtTarget";
        String mobFailure = null;
        try { damageAccepted = attacker.doHurtTarget(player); }
        catch (Throwable failure) { mobFailure = failure.toString(); }
        boolean mobIncomingObserved = run.incomingCount > incomingBefore;
        // Better Mob Combat can queue a never-ticked, unregistered mob. Use a real native
        // player attack as an explicitly reported fallback, never a synthesized hurt call.
        if (!mobIncomingObserved) {
            ServerPlayer fallback = new ServerPlayer(player.server, player.serverLevel(),
                new GameProfile(UUID.randomUUID(), "GuardAttackProbe"), ClientInformation.createDefault());
            fallback.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
            fallback.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(4);
            fallback.setPos(at.x, at.y, at.z);
            fallback.setYRot(player.getYRot() + 180);
            method = "ServerPlayer.attack (mob produced no immediate incoming event)";
            fallback.attack(player);
        }
        ArmedGuardModel.State after = state(player);
        boolean mechanicsConfirmed = guardingBefore && after.blockSerial() > before.blockSerial()
            && after.load() > before.load() && player.getHealth() == healthBefore;
        boolean clangConfirmed = run.validClangCount == soundsBefore + 1;
        boolean confirmed = mechanicsConfirmed && clangConfirmed;
        Map<String, Object> sample = new LinkedHashMap<>();
        sample.put("tick", elapsed);
        sample.put("guardingBefore", guardingBefore);
        sample.put("attackMethod", method);
        sample.put("requestedMobDamage", 4);
        sample.put("observedIncomingAmount", run.lastIncomingAmount);
        sample.put("mobIncomingObserved", mobIncomingObserved);
        if (mobFailure != null) sample.put("mobAttackFailure", mobFailure);
        sample.put("damageAccepted", damageAccepted);
        sample.put("healthBefore", healthBefore);
        sample.put("healthAfter", player.getHealth());
        sample.put("loadBefore", before.load());
        sample.put("loadAfter", after.load());
        sample.put("blockSerial", after.blockSerial());
        sample.put("mechanicsConfirmed", mechanicsConfirmed);
        sample.put("clangConfirmed", clangConfirmed);
        sample.put("newValidClangEvents", run.validClangCount - soundsBefore);
        sample.put("newIncomingEvents", run.incomingCount - incomingBefore);
        sample.put("blockConfirmed", confirmed);
        sample.put("attackerAddedToWorld", false);
        run.impacts.add(sample);
        if (confirmed) run.confirmedCount++;
        run.report.put("confirmedCount", run.confirmedCount);
        write(run);
        LogUtils.getLogger().info("ARCANUM_GUARD_VISUAL impact={} tick={} method={} mobIncoming={} blockConfirmed={} clang={} health={}->{} load={}->{} blockSerial={}",
            run.impacts.size(), elapsed, method, mobIncomingObserved, confirmed, clangConfirmed,
            healthBefore, player.getHealth(), before.load(), after.load(), after.blockSerial());
    }

    private static void held(ServerPlayer player, boolean value) throws ReflectiveOperationException {
        if (!allowed(player.server)) return;
        if (heldMethod == null) {
            heldMethod = ArmedGuardModule.class.getDeclaredMethod("held", ServerPlayer.class, boolean.class);
            heldMethod.setAccessible(true);
        }
        heldMethod.invoke(null, player, value);
    }

    private static ArmedGuardModel.State state(ServerPlayer player) throws ReflectiveOperationException {
        if (sessionsField == null) {
            sessionsField = ArmedGuardModule.class.getDeclaredField("SESSIONS");
            sessionsField.setAccessible(true);
        }
        Object session = ((Map<?, ?>) sessionsField.get(null)).get(player.getUUID());
        if (session == null) return ArmedGuardModel.State.empty();
        Field model = session.getClass().getDeclaredField("model");
        model.setAccessible(true);
        return (ArmedGuardModel.State) model.get(session);
    }

    private static void finish(Run run, long elapsed, String reason) {
        release(run.player);
        run.report.put("elapsedTicks", elapsed);
        run.report.put("status", reason);
        run.report.put("inputReleased", true);
        write(run);
        RUNS.remove(run.player.getUUID());
        LogUtils.getLogger().info("ARCANUM_GUARD_VISUAL END reason={} ticks={} impacts={} inputReleased=true", reason, elapsed, run.impacts.size());
    }

    private static void release(ServerPlayer player) {
        try { held(player, false); }
        catch (ReflectiveOperationException failure) { LogUtils.getLogger().error("ARCANUM_GUARD_VISUAL could not release test guard", failure); }
    }

    private static void write(Run run) {
        if (!allowed(run.player.server)) return;
        try {
            var path = run.player.server.getWorldPath(LevelResource.ROOT).resolve("armed-guard-visual-probe.json");
            Files.writeString(path, new GsonBuilder().setPrettyPrinting().create().toJson(run.report), StandardCharsets.UTF_8);
        } catch (Exception failure) {
            LogUtils.getLogger().error("ARCANUM_GUARD_VISUAL could not write report inside the gated test save", failure);
        }
    }

    private static boolean allowed(MinecraftServer server) {
        return server != null && !server.isDedicatedServer() && TEST_WORLD.equals(server.getWorldData().getLevelName());
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !allowed(player.server)) return;
        Run run = RUNS.get(player.getUUID());
        if (run != null) finish(run, player.server.overworld().getGameTime() - run.started, "logout");
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) { RUNS.clear(); }

    private static final class Run {
        final ServerPlayer player;
        long started;
        volatile boolean guardEnabled;
        volatile int confirmedCount;
        int incomingCount;
        int validClangCount;
        float lastIncomingAmount;
        final List<Map<String, Object>> impacts = new ArrayList<>();
        final List<Map<String, Object>> clangs = new ArrayList<>();
        final Map<String, Object> report = new LinkedHashMap<>();
        Run(ServerPlayer player, long started) {
            this.player = player;
            this.started = started;
            report.put("world", TEST_WORLD);
            report.put("integratedServerOnly", true);
            report.put("temporaryAddon", MOD_ID);
            report.put("durationTicks", DURATION_TICKS);
            report.put("heldRenewalTicks", 4);
            report.put("nativeInputSynthesized", false);
            report.put("guardActivationFixture", "direct attribute fixture and held invocation; not native input or skill learning");
            report.put("clientAudibilityVerified", false);
            report.put("attackerAddedToWorld", false);
            report.put("status", "active");
            report.put("guardEnabled", false);
            report.put("impacts", impacts);
            report.put("clangEvents", clangs);
        }
    }
}
