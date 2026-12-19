package com.iafenvoy.iceandfire.neoforge.dev;

import com.iafenvoy.iceandfire.IceAndFire;
import com.iafenvoy.iceandfire.entity.DragonBaseEntity;
import com.iafenvoy.iceandfire.registry.IafEntities;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.option.Perspective;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.entity.Entity;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.Heightmap;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.level.LevelInfo;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.UUID;

/**
 * Development-only test of the wild dragon temperament. Active only with -Diaf.temperamentSmoke=true.
 * A wild adult ice dragon is placed near a survival player: it must not attack; after the player hits it, it must;
 * after the player dies it must calm down, drop the target and leave, and not retarget the respawned player.
 * Breath start/stop ticks are logged to measure duration and cooldown. Output: run/hiro-temperament-smoke/.
 */
public final class HiroTemperamentSmoke {
    private final Path out;
    private boolean worldRequested, setupDone, done;
    private volatile UUID dragonId;
    private int tick, stageTick, stage = -1;
    private boolean wasBreathing;
    private int breathStart = -1, lastBreathEnd = -1;
    private int failures;

    private HiroTemperamentSmoke() {
        this.out = MinecraftClient.getInstance().runDirectory.toPath().resolve("hiro-temperament-smoke");
        NeoForge.EVENT_BUS.addListener(this::onClientTick);
    }

    public static void initIfEnabled() {
        if (Boolean.getBoolean("iaf.temperamentSmoke")) new HiroTemperamentSmoke();
    }

    private void onClientTick(ClientTickEvent.Post event) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (this.done) return;
        if (++this.tick > 20 * 60 * 6) {
            this.log("TIMEOUT stage " + this.stage);
            this.finish(client);
            return;
        }
        if (!this.worldRequested && client.currentScreen instanceof TitleScreen) {
            this.worldRequested = true;
            GameRules rules = new GameRules();
            rules.get(GameRules.DO_DAYLIGHT_CYCLE).set(false, null);
            rules.get(GameRules.DO_MOB_SPAWNING).set(false, null);
            rules.get(GameRules.DO_IMMEDIATE_RESPAWN).set(true, null);
            client.createIntegratedServerLoader().createAndStart("hiro-temperament-" + System.currentTimeMillis(),
                    new LevelInfo("hiro-temperament", GameMode.SURVIVAL, false, Difficulty.NORMAL, true, rules, DataConfiguration.SAFE_MODE),
                    new GeneratorOptions(20261130L, false, false), WorldPresets::createDemoOptions, new TitleScreen());
            return;
        }
        if (client.player == null || client.getServer() == null) return;
        MinecraftServer server = client.getServer();
        if (!this.setupDone) {
            this.setupDone = true;
            client.options.setPerspective(Perspective.THIRD_PERSON_BACK);
            server.execute(() -> this.setup(server));
            return;
        }
        if (this.dragonId == null) return;
        server.execute(() -> this.serverStep(server));
    }

    private void setup(MinecraftServer server) {
        ServerWorld world = server.getOverworld();
        ServerPlayerEntity player = server.getPlayerManager().getPlayerList().getFirst();
        int ground = world.getTopY(Heightmap.Type.MOTION_BLOCKING, player.getBlockX(), player.getBlockZ());
        player.teleport(world, player.getX(), ground + 1, player.getZ(), 0, 0);
        DragonBaseEntity dragon = IafEntities.ICE_DRAGON.get().create(world);
        dragon.setAgeInDays(80);
        dragon.updateAttributes();
        dragon.refreshPositionAndAngles(player.getX() + 14, ground + 2, player.getZ() + 14, 0, 0);
        world.spawnEntity(dragon);
        this.dragonId = dragon.getUuid();
        this.log("setup: wild ice dragon stage " + dragon.getDragonStage() + " at 20 blocks from a survival player");
    }

    private void serverStep(MinecraftServer server) {
        ServerWorld world = server.getOverworld();
        ServerPlayerEntity player = server.getPlayerManager().getPlayerList().getFirst();
        Entity e = world.getEntity(this.dragonId);
        if (!(e instanceof DragonBaseEntity dragon)) return;
        // breath pacing telemetry
        boolean breathing = dragon.isBreathingFire();
        if (breathing && !this.wasBreathing) {
            this.breathStart = this.tick;
            this.log(String.format(Locale.ROOT, "breath START t=%d gapSinceLast=%s", this.tick, this.lastBreathEnd < 0 ? "-" : String.valueOf(this.tick - this.lastBreathEnd)));
        } else if (!breathing && this.wasBreathing) {
            this.lastBreathEnd = this.tick;
            this.log(String.format(Locale.ROOT, "breath END t=%d length=%d", this.tick, this.tick - this.breathStart));
        }
        this.wasBreathing = breathing;

        boolean targetsPlayer = dragon.getTarget() == player;
        this.stageTick++;
        switch (this.stage) {
            case -1 -> next("peaceful: player nearby, did nothing (30 s)");
            case 0 -> {
                if (targetsPlayer) fail("dragon targeted a player who did nothing");
                if (this.stageTick == 200) this.shot("01_peaceful");
                if (this.stageTick >= 600) {
                    player.attack(dragon);
                    dragon.damage(world.getDamageSources().playerAttack(player), 2.0F);
                    next("provoked: player hit the dragon (must fight)");
                }
            }
            case 1 -> {
                if (targetsPlayer && this.stageTick < 400) {
                    this.log("OK dragon fights back after " + this.stageTick + " ticks");
                    this.stageTick = 400;
                }
                if (this.stageTick == 300 && !targetsPlayer) fail("dragon did not fight back after being hit");
                if (this.stageTick >= 400 && this.stageTick < 1000 && !player.isAlive()) {
                    next("player died: dragon must calm down and leave");
                } else if (this.stageTick == 1000) {
                    player.kill();
                    next("player killed (forced): dragon must calm down and leave");
                }
            }
            case 2 -> {
                if (this.stageTick == 60) {
                    this.log(String.format(Locale.ROOT, "after death: target=%s calmFor=%ds mode=%s dist=%.1f",
                            dragon.getTarget() == null ? "none" : dragon.getTarget().getName().getString(),
                            Math.max(0, (dragon.hiroCalmUntil - world.getTime()) / 20), dragon.hiroEcologyMode, dragon.distanceTo(player)));
                    if (dragon.getTarget() == player) fail("dragon still targets the respawned player");
                }
                if (this.stageTick > 60 && targetsPlayer) fail("dragon retargeted the respawned player");
                if (this.stageTick == 400) {
                    this.log(String.format(Locale.ROOT, "20 s after death: dist=%.1f target=%s", dragon.distanceTo(player), dragon.getTarget() == null ? "none" : "set"));
                    this.shot("02_after_death");
                    this.log(this.failures == 0 ? "RESULT PASS" : "RESULT FAIL (" + this.failures + ")");
                    this.done = true;
                    MinecraftClient.getInstance().execute(() -> this.finish(MinecraftClient.getInstance()));
                }
            }
            default -> { }
        }
    }

    private void next(String what) {
        this.stage++;
        this.stageTick = 0;
        this.log("STAGE " + this.stage + ": " + what);
    }

    private void fail(String why) {
        this.failures++;
        this.log("FAIL " + why);
    }

    private void shot(String name) {
        MinecraftClient client = MinecraftClient.getInstance();
        client.execute(() -> ScreenshotRecorder.saveScreenshot(this.out.toFile(), name + ".png", client.getFramebuffer(), t -> { }));
    }

    private void finish(MinecraftClient client) {
        this.done = true;
        this.log("HIRO_TEMPERAMENT_SMOKE_DONE");
        client.scheduleStop();
    }

    private void log(String message) {
        IceAndFire.LOGGER.info("HIRO_TEMPERAMENT_SMOKE: {}", message);
        try {
            Files.createDirectories(this.out);
            Files.writeString(this.out.resolve("smoke.log"), message + System.lineSeparator(), StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ignored) {
        }
    }
}
