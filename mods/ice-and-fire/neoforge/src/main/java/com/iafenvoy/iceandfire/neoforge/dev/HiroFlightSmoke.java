package com.iafenvoy.iceandfire.neoforge.dev;

import com.iafenvoy.iceandfire.IceAndFire;
import com.iafenvoy.iceandfire.entity.DragonBaseEntity;
import com.iafenvoy.iceandfire.entity.util.dragon.HiroDragonFlight;
import com.iafenvoy.iceandfire.event.ClientEvents;
import com.iafenvoy.iceandfire.registry.IafEntities;
import com.iafenvoy.iceandfire.registry.IafKeybindings;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.option.KeyBinding;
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
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.Heightmap;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.level.LevelInfo;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.UUID;

/**
 * Development-only automatic test of Hiro immersive flight. Active only with -Diaf.flightSmoke=true.
 * Creates a world, mounts the player on a tamed adult fire dragon high in the air and drives the controls
 * (keys + look pitch) through hover, powered flight, dive, climb, barrel roll, inverted flight, tuck and brake.
 * Writes per-tick telemetry and screenshots to run/hiro-flight-smoke/ and closes the game.
 */
public final class HiroFlightSmoke {
    private static final int TIMEOUT_TICKS = 20 * 60 * 6;
    private final Path out;
    private Writer telemetry;
    private boolean worldRequested, setupRequested;
    private volatile UUID dragonUuid;
    private int clientTicks, phaseTick, phase = -1, waitTicks;
    private String phaseName = "setup";
    private boolean done;

    private HiroFlightSmoke() {
        this.out = MinecraftClient.getInstance().runDirectory.toPath().resolve("hiro-flight-smoke");
        NeoForge.EVENT_BUS.addListener(this::onClientTick);
        IceAndFire.LOGGER.info("HIRO_FLIGHT_SMOKE: enabled, output {}", this.out);
    }

    public static void initIfEnabled() {
        if (Boolean.getBoolean("iaf.flightSmoke")) new HiroFlightSmoke();
    }

    private void onClientTick(ClientTickEvent.Post event) {
        MinecraftClient client = MinecraftClient.getInstance();
        this.clientTicks++;
        if (this.done) return;
        if (this.clientTicks > TIMEOUT_TICKS) {
            this.log("TIMEOUT in phase " + this.phaseName);
            this.finish(client);
            return;
        }
        if (!this.worldRequested && client.currentScreen instanceof TitleScreen) {
            this.worldRequested = true;
            this.createWorld(client);
            return;
        }
        if (client.player == null || client.world == null || client.getServer() == null) return;
        if (!this.setupRequested) {
            this.setupRequested = true;
            client.options.pauseOnLostFocus = false;
            client.options.setPerspective(Perspective.THIRD_PERSON_BACK);
            ClientEvents.currentView = 2;
            MinecraftServer server = client.getServer();
            server.execute(() -> this.setupServer(server));
            return;
        }
        if (this.dragonUuid == null || !(client.player.getVehicle() instanceof DragonBaseEntity dragon)) {
            if (++this.waitTicks % 100 == 0) this.log("waiting for mount, ticks=" + this.waitTicks);
            return;
        }
        if (this.phase < 0) {
            if (++this.waitTicks < 60) return; // let chunks and the dragon render
            this.nextPhase(0);
        }
        // A manoeuvre must never be "tested" on the ground: if the dragon lands, put it back high in the air and say so.
        if (this.phase > 0 && !"brake".equals(this.phaseName) && !"end".equals(this.phaseName) && !dragon.isFlying() && !dragon.isHovering()) {
            if (++this.groundTicks == 10) {
                this.resets++;
                this.log("RESET altitude #" + this.resets + " in phase " + this.phaseName + " at y=" + String.format(java.util.Locale.ROOT, "%.1f", dragon.getY()));
                MinecraftServer server = client.getServer();
                UUID id = this.dragonUuid;
                server.execute(() -> {
                    ServerWorld world = server.getOverworld();
                    if (world.getEntity(id) instanceof DragonBaseEntity d) {
                        double y = Math.min(d.getY() + 120, world.getTopY() - 20);
                        d.refreshPositionAndAngles(d.getX(), y, d.getZ(), d.getYaw(), 0);
                        d.setVelocity(net.minecraft.util.math.Vec3d.ZERO);
                        d.setHovering(true);
                    }
                });
            }
        } else this.groundTicks = 0;
        this.drive(client, dragon);
        if (!this.done) this.record(client, dragon);
    }

    private int groundTicks, resets;

    private void createWorld(MinecraftClient client) {
        String name = "hiro-flight-smoke-" + System.currentTimeMillis();
        GameRules rules = new GameRules();
        rules.get(GameRules.DO_DAYLIGHT_CYCLE).set(false, null);
        rules.get(GameRules.DO_WEATHER_CYCLE).set(false, null);
        rules.get(GameRules.DO_MOB_SPAWNING).set(false, null);
        LevelInfo info = new LevelInfo(name, GameMode.CREATIVE, false, Difficulty.PEACEFUL, true, rules, DataConfiguration.SAFE_MODE);
        this.log("creating world " + name);
        client.createIntegratedServerLoader().createAndStart(name, info, new GeneratorOptions(20261129L, false, false), WorldPresets::createDemoOptions, new TitleScreen());
    }

    private void setupServer(MinecraftServer server) {
        ServerWorld world = server.getOverworld();
        ServerPlayerEntity player = server.getPlayerManager().getPlayerList().getFirst();
        player.changeGameMode(GameMode.SURVIVAL);
        int ground = world.getTopY(Heightmap.Type.MOTION_BLOCKING, player.getBlockX(), player.getBlockZ());
        double y = world.getTopY() - 40;
        DragonBaseEntity dragon = IafEntities.FIRE_DRAGON.get().create(world);
        if (dragon == null) {
            this.log("FAIL could not create dragon");
            return;
        }
        dragon.setAgeInDays(75);
        dragon.setGender(true);
        dragon.updateAttributes();
        dragon.setTamed(true, true);
        dragon.setOwner(player);
        dragon.refreshPositionAndAngles(player.getX(), y, player.getZ(), 0, 0);
        dragon.setHovering(true);
        world.spawnEntity(dragon);
        player.teleport(world, player.getX(), y + 3, player.getZ(), 0, 0);
        boolean mounted = player.startRiding(dragon, true);
        dragon.setHovering(true);
        this.dragonUuid = dragon.getUuid();
        this.log("dragon spawned age=" + dragon.getAgeInDays() + " stage=" + dragon.getDragonStage() + " y=" + y + " mounted=" + mounted
                + " speedScale=" + HiroDragonFlight.speedScale(dragon));
    }

    // ---- scripted controls ----------------------------------------------------------------------------------

    // Aeroplane-style test: pitch targets are flown with the mouse (relative to the dragon), rolls with A/D.
    private static final String[] PHASES = {"hover", "powered", "dive", "climb", "glide", "barrelRoll", "level1", "bank60", "bankPull", "level2",
            "climbBack", "toInverted", "inverted", "level3", "climbBack2", "loop", "level4", "tuck", "brake", "end"};
    private static final int[] LENGTHS = {40, 80, 60, 45, 30, 44, 30, 20, 50, 40, 80, 30, 30, 40, 80, 90, 40, 40, 70, 1};

    private void nextPhase(int index) {
        this.phase = index;
        this.phaseTick = 0;
        this.phaseName = PHASES[index];
        this.log("PHASE " + this.phaseName);
    }

    private void drive(MinecraftClient client, DragonBaseEntity dragon) {
        var o = client.options;
        KeyBinding[] all = {o.forwardKey, o.backKey, o.leftKey, o.rightKey, o.jumpKey, IafKeybindings.DRAGON_DOWN};
        for (KeyBinding k : all) k.setPressed(false);
        HiroDragonFlight f = dragon.hiroFlight;
        Float pitchTarget = null;   // world pitch to fly (degrees, + = nose down), via mouse in the dragon frame
        Float rollTarget = null;    // bank to reach with A/D
        double pull = 0;            // raw mouse Y per tick (negative = pull nose up)
        switch (this.phaseName) {
            case "hover" -> { }
            case "powered" -> { o.forwardKey.setPressed(true); pitchTarget = -5f; rollTarget = 0f; }
            case "dive" -> { pitchTarget = 50f; rollTarget = 0f; }
            case "climb" -> { pitchTarget = -35f; rollTarget = 0f; }
            case "glide" -> { pitchTarget = 0f; rollTarget = 0f; }
            case "barrelRoll" -> o.rightKey.setPressed(true);
            case "level1", "level2", "level3", "level4" -> { o.forwardKey.setPressed(true); pitchTarget = -5f; rollTarget = 0f; }
            case "bank60" -> rollTarget = 60f;
            case "bankPull" -> { rollTarget = 60f; pull = -20; }
            case "climbBack", "climbBack2" -> { o.forwardKey.setPressed(true); pitchTarget = -25f; rollTarget = 0f; }
            case "toInverted" -> rollTarget = 180f;
            case "inverted" -> rollTarget = 180f;
            case "loop" -> { o.forwardKey.setPressed(this.phaseTick < 20); pull = -40; }
            case "tuck" -> { IafKeybindings.DRAGON_DOWN.setPressed(true); pitchTarget = 45f; rollTarget = 0f; }
            case "brake" -> { o.backKey.setPressed(true); rollTarget = 0f; pitchTarget = 0f; }
            default -> { }
        }
        // After a reset the dragon hovers: W takes off again so the manoeuvre is flown.
        if (dragon.isHovering() && !"hover".equals(this.phaseName) && !"brake".equals(this.phaseName)) o.forwardKey.setPressed(true);
        if (dragon.isFlying()) {
            if (rollTarget != null) {
                float err = MathHelper.wrapDegrees(rollTarget - f.roll);
                if (Math.abs(err) > 6) (err > 0 ? o.rightKey : o.leftKey).setPressed(true);
            }
            if (pitchTarget != null && pull == 0) {
                // Convert the world pitch error into a pull in the dragon frame (cos(roll) handles inverted flight).
                float err = pitchTarget - f.pitch;
                double c = Math.cos(Math.toRadians(f.roll));
                if (Math.abs(c) > 0.3) pull = MathHelper.clamp(err / c, -6, 6) / HiroDragonFlight.MOUSE_TO_DEGREES;
            }
            f.mouseDY += pull;
        }

        // Camera: first person in some manoeuvres, locked third person in the others (both must stay on the rider).
        boolean firstPerson = switch (this.phaseName) {
            case "level1", "bankPull", "toInverted", "loop" -> true;
            default -> false;
        };
        Perspective wanted = firstPerson ? Perspective.FIRST_PERSON : Perspective.THIRD_PERSON_BACK;
        if (client.options.getPerspective() != wanted) client.options.setPerspective(wanted);

        String shot = switch (this.phaseName) {
            case "hover" -> this.phaseTick == 30 ? "01_hover_3p" : null;
            case "powered" -> this.phaseTick == 70 ? "02_powered_3p" : null;
            case "dive" -> this.phaseTick == 45 ? "03_dive_fast_3p" : null;
            case "barrelRoll" -> this.phaseTick == 10 ? "04_roll_90_3p" : this.phaseTick == 20 ? "05_roll_180_3p" : null;
            case "level1" -> this.phaseTick == 20 ? "06_level_1p" : null;
            case "bank60" -> this.phaseTick == 18 ? "07_bank_3p" : null;
            case "bankPull" -> this.phaseTick == 30 ? "08_bank_turn_1p" : null;
            case "toInverted" -> this.phaseTick == 25 ? "09_inverted_1p" : null;
            case "inverted" -> this.phaseTick == 15 ? "10_inverted_3p" : null;
            case "loop" -> this.phaseTick == 15 ? "11_loop_up_1p" : this.phaseTick == 35 ? "12_loop_top_1p" : this.phaseTick == 55 ? "13_loop_down_1p" : null;
            case "tuck" -> this.phaseTick == 30 ? "14_tuck_fast_3p" : null;
            case "brake" -> this.phaseTick == 65 ? "15_brake_3p" : null;
            default -> null;
        };
        if (shot != null) this.screenshot(client, shot);

        if (++this.phaseTick >= LENGTHS[this.phase]) {
            if (this.phase + 1 >= PHASES.length || "end".equals(this.phaseName)) {
                this.finish(client);
                return;
            }
            this.nextPhase(this.phase + 1);
        }
    }

    private void record(MinecraftClient client, DragonBaseEntity dragon) {
        try {
            if (this.telemetry == null) {
                Files.createDirectories(this.out);
                this.telemetry = Files.newBufferedWriter(this.out.resolve("telemetry.csv"), StandardCharsets.UTF_8);
                this.telemetry.write("tick,phase,y,speed_bt,vy,roll,pitchVis,flap,tuck,stamina,stalled,cFlying,cHover,sFlying,sHover,sRoll,sPitch,cycleStep,riderYaw,riderPitch,drawnUpDotQ,drawnUpSide\n");
            }
            HiroDragonFlight f = dragon.hiroFlight;
            Entity serverEntity = client.getServer().getOverworld().getEntity(this.dragonUuid);
            DragonBaseEntity s = serverEntity instanceof DragonBaseEntity d ? d : null;
            this.telemetry.write(String.format(Locale.ROOT, "%d,%s,%.2f,%.3f,%.3f,%.1f,%.1f,%.2f,%.2f,%.3f,%b,%b,%b,%s,%s,%s,%s,%d,%.1f,%.1f,%.3f,%.3f%n",
                    this.clientTicks, this.phaseName, dragon.getY(), dragon.getVelocity().length(), dragon.getVelocity().y, f.roll, f.pitch, f.flap, f.tuck,
                    f.stamina, f.stalled, dragon.isFlying(), dragon.isHovering(),
                    s == null ? "?" : s.isFlying(), s == null ? "?" : s.isHovering(),
                    s == null ? "?" : String.format(Locale.ROOT, "%.1f", s.getTrackedFlightRoll()),
                    s == null ? "?" : String.format(Locale.ROOT, "%.1f", s.getDragonPitch()),
                    dragon.flightCycleStep, client.player.getYaw(), client.player.getPitch(), this.upDot(dragon, true), this.upDot(dragon, false)));
        } catch (IOException e) {
            this.log("telemetry error " + e);
        }
    }

    /** Compares the drawn rider's up axis with the orientation's up axis: dot, and the signed side component (along the right axis). */
    private double upDot(DragonBaseEntity dragon, boolean dot) {
        HiroDragonFlight f = dragon.hiroFlight;
        if (f.riderUpAxis == null || !f.orientValid) return Double.NaN;
        net.minecraft.util.math.Vec3d u = HiroDragonFlight.up(f.orient);
        org.joml.Vector3f r = f.orient.transform(new org.joml.Vector3f(-1, 0, 0));
        return dot ? f.riderUpAxis.dotProduct(u) : f.riderUpAxis.x * r.x + f.riderUpAxis.y * r.y + f.riderUpAxis.z * r.z;
    }

    private void screenshot(MinecraftClient client, String name) {
        try {
            Files.createDirectories(this.out);
        } catch (IOException ignored) {
        }
        ScreenshotRecorder.saveScreenshot(this.out.toFile(), name + ".png", client.getFramebuffer(), text -> { });
        this.log("screenshot " + name);
    }

    private void finish(MinecraftClient client) {
        this.done = true;
        var o = client.options;
        for (KeyBinding k : new KeyBinding[]{o.forwardKey, o.backKey, o.leftKey, o.rightKey, o.jumpKey, IafKeybindings.DRAGON_DOWN})
            k.setPressed(false);
        try {
            if (this.telemetry != null) this.telemetry.close();
        } catch (IOException ignored) {
        }
        this.log("HIRO_FLIGHT_SMOKE_DONE");
        client.scheduleStop();
    }

    private void log(String message) {
        IceAndFire.LOGGER.info("HIRO_FLIGHT_SMOKE: {}", message);
        try {
            Files.createDirectories(this.out);
            Files.writeString(this.out.resolve("smoke.log"), message + System.lineSeparator(), StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (IOException ignored) {
        }
    }
}
