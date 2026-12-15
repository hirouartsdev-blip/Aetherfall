package dev.arcanum.clashvisualprobe;

import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import dev.arcanum.irons.client.combatclash.CombatClashClient;
import dev.arcanum.irons.client.combatclash.CombatClashPose;
import dev.arcanum.irons.client.combatclash.slam.GroundSlamClient;
import dev.arcanum.irons.combatclash.CombatClashPulsePayload;
import dev.arcanum.irons.combatclash.WeaponStyles;
import dev.arcanum.irons.combatclash.slam.GroundSlamNetwork;
import dev.arcanum.irons.combatclash.slam.GroundSlamChargePayload;
import dev.arcanum.irons.mixin.client.armedguard.MinecraftArmedGuardAttackInvoker;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Native framebuffer captures and actual client intent packets, gated to the isolated QA process. */
@EventBusSubscriber(modid = ClashVisualProbe.MOD_ID, value = Dist.CLIENT)
public final class ClashVisualCapture {
    private static final Map<String, Object> REPORT = new LinkedHashMap<>();
    private static final ArrayList<Map<String, Object>> IMAGES = new ArrayList<>();
    private static final ArrayDeque<Capture> PENDING = new ArrayDeque<>();
    private static final Set<String> REQUESTED = new HashSet<>();
    private static int ticks, started, attempts, sequence, lockSince = -1, doneSince = -1, cameraFrames, sideCameraFrames;
    private static long lastPulseServerTick = -100;
    private static boolean ready, begun, done;
    private static boolean jumpReleased, slamReleased, plungeRequested;
    private static long jumpChargeAt = -1, slamChargeAt = -1;
    private static int slamFlightAt = -1;
    private static CameraType originalCamera;
    private static int originalFov;
    private static Capture current;
    private static final WeaponStyles.Style[] IDLE_STYLES = { WeaponStyles.Style.HEAVY, WeaponStyles.Style.HEAVY,
            WeaponStyles.Style.RAPIER, WeaponStyles.Style.ONE_HANDED };
    private static final ArrayList<Map<String, Object>> STANCES = new ArrayList<>();
    private static int stanceIndex, stanceEquippedAt = -1, stanceMatchedAt = -1;
    private static boolean stanceEquipPending;
    private static StanceSelection stanceSelection;

    private static boolean allowed(Minecraft m) {
        return !done && m.player != null && m.level != null && ClashVisualProbe.allowed(m.getSingleplayerServer())
                && m.gameDirectory.toPath().toAbsolutePath().normalize().equals(ClashVisualProbe.QA)
                && "ArcanumClashQA".equals(m.getUser().getName());
    }
    @SubscribeEvent public static void tick(ClientTickEvent.Post e) {
        Minecraft m = Minecraft.getInstance();
        if (!allowed(m)) return;
        try {
            ticks++;
            m.options.pauseOnLostFocus = false;
            if (m.screen instanceof PauseScreen) m.setScreen(null);
            if (m.screen != null || m.getOverlay() != null || m.player.tickCount < 100) return;
            var view = ClashVisualProbe.view();
            if (!ready) {
                ready = true; started = ticks; originalCamera = m.options.getCameraType(); originalFov = m.options.fov().get();
                m.options.fov().set(60); m.player.setYRot(0); m.player.setXRot(0); m.gui.getChat().clearMessages(false);
                REPORT.put("nativeFramebuffer", true); REPORT.put("profile", m.gameDirectory.toString());
                REPORT.put("fixtureInput", "Native Minecraft startAttack invoker for combat and plunge; clash pulses and jump hold/release use actual client-to-server channels. Does not prove physical keyboard input.");
                request("baseline-first-person", CameraType.FIRST_PERSON, "BASELINE");
            }
            if (!begun && REQUESTED.contains("saved:baseline-first-person")) {
                begun = true; var owner = m.player.getUUID(); m.getSingleplayerServer().execute(() -> ClashVisualProbe.begin(owner));
            }
            if (view.phase().equals("ATTACK") && attempts < 3 && (attempts == 0 || ticks % 25 == 0)) {
                m.player.setYRot(0); m.player.setXRot(0);
                boolean accepted = ((MinecraftArmedGuardAttackInvoker) m).arcanum$startOrdinaryAttack();
                attempts++; REPORT.put("nativeAttackAttempts", attempts); REPORT.put("lastStartAttackReturned", accepted);
            }
            boolean clientLocked = CombatClashClient.isLocked(m.player);
            if (clientLocked) {
                if (lockSince < 0) { lockSince = ticks; REPORT.put("clientLockSnapshotConfirmed", true); }
                if (ticks - lockSince >= 8) {
                    // Let native position interpolation and pose blending settle before any LOCK capture.
                    request("clash-first-person", CameraType.FIRST_PERSON, "LOCK");
                    request("clash-third-person-back", CameraType.THIRD_PERSON_BACK, "LOCK");
                    request("clash-third-person-side", CameraType.THIRD_PERSON_BACK, "LOCK");
                }
                boolean lockViewsCaptured = REQUESTED.contains("saved:clash-first-person")
                        && REQUESTED.contains("saved:clash-third-person-back") && REQUESTED.contains("saved:clash-third-person-side");
                // Capture the settled lock before the first pulse; subsequent pulses keep the normal rate ceiling.
                if (ticks - lockSince >= 8 && lockViewsCaptured && view.sessionId() > 0 && view.age() - lastPulseServerTick >= 2) {
                    PacketDistributor.sendToServer(new CombatClashPulsePayload(view.sessionId(), ++sequence));
                    lastPulseServerTick = view.age(); REPORT.put("networkPulsesSent", sequence);
                }
            }
            var target = m.level.getEntity(view.targetId());
            if (target instanceof LivingEntity living && CombatClashClient.isStaggered(living)) {
                REPORT.put("clientMobStaggerSnapshotConfirmed", true);
                request("parry-stagger-third-person", CameraType.THIRD_PERSON_BACK, "STAGGER");
            }
            int slamPhase = GroundSlamClient.phase(m.player);
            if ((view.phase().equals("JUMP_READY") || view.phase().equals("JUMP")) && !jumpReleased) {
                m.player.setYRot(0); m.player.setXRot(-35);
                if (jumpChargeAt < 0) jumpChargeAt = view.age();
                if (view.age() - jumpChargeAt < 22) {
                    if (view.age() % 4 == 0) PacketDistributor.sendToServer(new GroundSlamChargePayload((byte)1, (byte)-1, (byte)0));
                } else {
                    PacketDistributor.sendToServer(new GroundSlamChargePayload((byte)2, (byte)-1, (byte)0));
                    jumpReleased = true; REPORT.put("networkBackwardJumpReleased", true);
                }
                if (slamPhase == 4) request("jump-charging-third-person-front", CameraType.THIRD_PERSON_FRONT, "CHARGE");
            }
            if (view.phase().equals("JUMP") && slamPhase == 1) {
                REPORT.put("clientJumpFlightSnapshot", true);
                request("jump-flight-third-person-front", CameraType.THIRD_PERSON_FRONT, "RISE");
            }
            if ((view.phase().equals("SLAM_READY") || view.phase().equals("SLAM")) && !slamReleased) {
                m.player.setYRot(0); m.player.setXRot(-90);
                if (slamChargeAt < 0) slamChargeAt = view.age();
                if (view.age() - slamChargeAt < 22) {
                    if (view.age() % 4 == 0) PacketDistributor.sendToServer(new GroundSlamChargePayload((byte)1, (byte)0, (byte)0));
                } else {
                    PacketDistributor.sendToServer(new GroundSlamChargePayload((byte)2, (byte)0, (byte)0));
                    slamReleased = true; REPORT.put("networkVerticalJumpReleased", true);
                }
            }
            if (view.phase().equals("SLAM") && slamPhase == 1) {
                if (slamFlightAt < 0) slamFlightAt = ticks;
                REPORT.put("clientSlamRisingSnapshot", true);
                request("slam-rising-third-person", CameraType.THIRD_PERSON_FRONT, "RISE");
                m.player.setXRot(ticks - slamFlightAt >= 2 ? 80 : 0);
                if (ticks - slamFlightAt >= 4 && !plungeRequested) {
                    plungeRequested = true;
                    boolean returned = ((MinecraftArmedGuardAttackInvoker)m).arcanum$startOrdinaryAttack();
                    REPORT.put("nativePlungeAttackInvoked", true); REPORT.put("plungeStartAttackReturned", returned);
                    REPORT.put("plungeClientPitch", m.player.getXRot()); REPORT.put("plungeWindowActive", m.isWindowActive());
                    if (!m.isWindowActive()) {
                        // A background diagnostic cannot assert physical input. Exercise the same server intent explicitly.
                        m.player.connection.send(new ServerboundMovePlayerPacket.Rot(m.player.getYRot(), m.player.getXRot(), m.player.onGround()));
                        GroundSlamNetwork.request();
                        REPORT.put("backgroundPlungeProtocolFallback", true);
                        REPORT.put("plungeInputProof", "Window inactive: native input gate retained; validated ordinary movement rotation plus registered plunge request, not a physical click.");
                    }
                }
            }
            if (slamPhase == 2) { REPORT.put("clientSlamPlungeSnapshot", true); request("slam-plunge-first-person", CameraType.FIRST_PERSON, "PLUNGE"); }
            if (slamPhase == 3) { REPORT.put("clientSlamRecoverySnapshot", true); request("slam-impact-debris-third-person", CameraType.THIRD_PERSON_BACK, "IMPACT"); }
            if (view.phase().equals("DONE")) {
                if (doneSince < 0) doneSince = ticks;
                // Mechanics are already finalized. These later equipment changes affect only the gated QA scene.
                if (ticks - doneSince >= 8) idleStances(m);
                if (stanceIndex >= IDLE_STYLES.length && current == null && PENDING.isEmpty()) finish(m, "SERVER_COMPLETE");
                else if (ticks - doneSince >= 180) finish(m, "SERVER_COMPLETE_STANCE_TIMEOUT");
            }
            if (ticks - started > 1000) finish(m, "CLIENT_TIMEOUT");
        } catch (Throwable failure) {
            REPORT.put("failure", failure.toString()); LogUtils.getLogger().error("ARCANUM_CLASH_QA client failure", failure);
            finish(m, "CLIENT_FAILED");
        }
    }
    private static void request(String name, CameraType camera, String condition) {
        if (REQUESTED.add(name)) PENDING.addLast(new Capture(name, camera, condition));
    }
    @SubscribeEvent public static void beforeFrame(RenderFrameEvent.Pre e) {
        Minecraft m = Minecraft.getInstance();
        if (allowed(m) && ready && ClashVisualProbe.view().phase().equals("DONE")
                && current != null && current.condition.startsWith("STANCE_")) idleCamera(m);
    }
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void cameraAngles(ViewportEvent.ComputeCameraAngles event) {
        Minecraft m = Minecraft.getInstance();
        if (!allowed(m) || !ready || current == null || !current.name.equals("clash-third-person-side")
                || !CombatClashClient.isLocked(m.player) || m.options.getCameraType() != CameraType.THIRD_PERSON_BACK) return;
        // Camera.setup posts this before its native collision-clipped third-person orbit. Changing only
        // this render event leaves entity look, body/head yaw and all outgoing movement packets untouched.
        event.setYaw(m.player.yBodyRot - 90F); event.setPitch(0); event.setRoll(0); sideCameraFrames++;
    }
    @SubscribeEvent public static void frame(RenderFrameEvent.Post e) {
        Minecraft m = Minecraft.getInstance();
        if (!allowed(m) || !ready || m.screen != null || m.getOverlay() != null) return;
        try {
            if (current == null) {
                current = PENDING.pollFirst(); if (current == null) return;
                m.options.setCameraType(current.camera); m.gui.getChat().clearMessages(false); cameraFrames = 0; return;
            }
            if (++cameraFrames < 2) return;
            var view = ClashVisualProbe.view();
            var target = m.level.getEntity(view.targetId());
            boolean condition = switch (current.condition) {
                case "CHARGE" -> GroundSlamClient.phase(m.player) == 4;
                case "LOCK" -> CombatClashClient.isLocked(m.player);
                case "STAGGER" -> target instanceof LivingEntity living && CombatClashClient.isStaggered(living);
                case "RISE" -> GroundSlamClient.phase(m.player) == 1;
                case "PLUNGE" -> GroundSlamClient.phase(m.player) == 2;
                case "IMPACT" -> GroundSlamClient.phase(m.player) == 3;
                case "STANCE_HEAVY" -> stanceReady(m, WeaponStyles.Style.HEAVY);
                case "STANCE_RAPIER" -> stanceReady(m, WeaponStyles.Style.RAPIER);
                case "STANCE_ONE_HANDED" -> stanceReady(m, WeaponStyles.Style.ONE_HANDED);
                default -> view.phase().equals("BASELINE");
            };
            Map<String, Object> image = new LinkedHashMap<>(); image.put("name", current.name); image.put("camera", current.camera.name());
            image.put("conditionObserved", condition); image.put("serverPhase", view.phase()); image.put("playerTicks", m.player.tickCount);
            image.put("elapsedLockClientTicks", lockSince < 0 ? -1 : ticks - lockSince);
            image.put("clashClientLocked", CombatClashClient.isLocked(m.player)); image.put("slamClientPhase", GroundSlamClient.phase(m.player));
            if (current.condition.equals("LOCK")) {
                image.put("player", participant(m.player));
                if (target instanceof LivingEntity living) {
                    image.put("opponent", participant(living));
                    image.put("horizontalCenterSpacing", Math.sqrt(m.player.position().subtract(living.position()).horizontalDistanceSqr()));
                }
                var camera = m.gameRenderer.getMainCamera();
                image.put("cameraPosition", coordinates(camera.getPosition()));
                image.put("cameraYaw", camera.getYRot()); image.put("cameraPitch", camera.getXRot());
                image.put("cameraMethod", current.name.endsWith("-side")
                        ? "QA-only ComputeCameraAngles yaw offset -90; native collision-clipped third-person orbit, unchanged entity look/body/head and no server state edits"
                        : "Unmodified native camera");
                if (current.name.endsWith("-side")) image.put("sideCameraFrames", sideCameraFrames);
            }
            if (current.condition.startsWith("STANCE_")) {
                image.put("weaponId", BuiltInRegistries.ITEM.getKey(m.player.getMainHandItem().getItem()).toString());
                image.put("weaponStyle", WeaponStyles.of(m.player.getMainHandItem()).name());
                var pose = CombatClashPose.sample(m.player, 0, true);
                image.put("poseKind", pose == null ? "NONE" : pose.kind().name());
                image.put("onGround", m.player.onGround());
                image.put("inventorySettledClientTicks", stanceMatchedAt < 0 ? -1 : ticks - stanceMatchedAt);
                image.put("cameraEntityYaw", m.player.getYRot()); image.put("bodyYaw", m.player.yBodyRot);
                image.put("headYaw", m.player.getYHeadRot());
                image.put("cameraMethod", "Native third-person orbit with QA-only independent camera yaw; native body/head remain at zero, unchanged pose and meshes");
            }
            if (condition) {
                Files.createDirectories(ClashVisualProbe.OUTPUT);
                var path = ClashVisualProbe.OUTPUT.resolve(current.name + ".png");
                try (var screenshot = Screenshot.takeScreenshot(m.getMainRenderTarget())) { screenshot.writeToFile(path); }
                image.put("path", path.toString()); REQUESTED.add("saved:" + current.name);
                LogUtils.getLogger().info("ARCANUM_CLASH_QA nativeScreenshot={} camera={} livePhase={}", path, current.camera, view.phase());
            } else image.put("missed", "Phase expired before a complete rendered frame; no mislabeled screenshot emitted.");
            IMAGES.add(image); current = null; write();
        } catch (Throwable failure) {
            REPORT.put("captureFailure", failure.toString()); current = null; write();
            LogUtils.getLogger().error("ARCANUM_CLASH_QA capture failure", failure);
        }
    }

    private static Map<String, Object> participant(LivingEntity entity) {
        Map<String, Object> participant = new LinkedHashMap<>();
        participant.put("entityId", entity.getId());
        participant.put("itemId", BuiltInRegistries.ITEM.getKey(entity.getMainHandItem().getItem()).toString());
        participant.put("offhandItemId", BuiltInRegistries.ITEM.getKey(entity.getOffhandItem().getItem()).toString());
        participant.put("weaponStyle", WeaponStyles.of(entity.getMainHandItem()).name());
        participant.put("position", coordinates(entity.position()));
        participant.put("yaw", entity.getYRot()); participant.put("bodyYaw", entity.yBodyRot);
        participant.put("headYaw", entity.getYHeadRot()); participant.put("pitch", entity.getXRot());
        var pose = CombatClashPose.sample(entity, 0, true);
        participant.put("poseKind", pose == null ? "NONE" : pose.kind().name());
        if (pose != null) {
            participant.put("twoHanded", pose.twoHanded());
            participant.put("usesSupportHand", pose.usesSupportHand());
        }
        return participant;
    }
    private static Map<String, Double> coordinates(Vec3 position) {
        return Map.of("x", position.x, "y", position.y, "z", position.z);
    }

    private static void idleStances(Minecraft m) {
        if (stanceIndex >= IDLE_STYLES.length) return;
        WeaponStyles.Style expected = IDLE_STYLES[stanceIndex];
        m.options.keyAttack.setDown(false); while (m.options.keyAttack.consumeClick()) { }
        m.options.keyUse.setDown(false); while (m.options.keyUse.consumeClick()) { }
        m.options.keyUp.setDown(false); m.options.keyDown.setDown(false);
        m.options.keyLeft.setDown(false); m.options.keyRight.setDown(false);
        m.options.keyJump.setDown(false); m.options.keyShift.setDown(false); m.options.keySprint.setDown(false);
        m.player.setSprinting(false); m.player.setShiftKeyDown(false);
        idleCamera(m);
        m.options.setCameraType(CameraType.THIRD_PERSON_FRONT); m.gui.getChat().clearMessages(false);
        if (stanceSelection == null && !stanceEquipPending) {
            stanceEquipPending = true;
            var owner = m.player.getUUID(); var server = m.getSingleplayerServer(); int index = stanceIndex;
            server.execute(() -> {
                if (!ClashVisualProbe.allowed(server) || !ClashVisualProbe.view().phase().equals("DONE")) return;
                var player = server.getPlayerList().getPlayer(owner);
                if (player == null || !"ArcanumClashQA".equals(player.getGameProfile().getName())) return;
                try {
                    Item item = selectIdleItem(expected, index == 0);
                    ResourceLocation id = item == null ? null : BuiltInRegistries.ITEM.getKey(item);
                    if (item != null) {
                        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
                        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                        player.setSprinting(false); player.setShiftKeyDown(false);
                        player.setDeltaMovement(new Vec3(0, player.getDeltaMovement().y, 0));
                        player.setYRot(0); player.setYHeadRot(0); player.yBodyRot = 0; player.setXRot(0);
                        player.getInventory().setChanged(); player.inventoryMenu.broadcastChanges();
                        // Move only this run's already-tested fixture out of the front camera's view.
                        var target = player.serverLevel().getEntity(ClashVisualProbe.view().targetId());
                        if (target != null && target.getTags().contains("arcanum_clash_probe_fixture")) {
                            target.moveTo(player.getX() + 8, player.getY(), player.getZ() + 8, 0, 0);
                            target.setDeltaMovement(Vec3.ZERO); target.hurtMarked = true;
                        }
                    }
                    m.execute(() -> {
                        if (done || index != stanceIndex) return;
                        stanceEquipPending = false; stanceEquippedAt = ticks; stanceMatchedAt = -1;
                        if (id == null) {
                            STANCES.add(Map.of("style", expected.name(), "result", "No registered item with this resolved category"));
                            stanceIndex++;
                        } else {
                            stanceSelection = new StanceSelection(expected, id);
                            STANCES.add(Map.of("style", expected.name(), "itemId", id.toString(),
                                    "selection", index == 0 ? "Required Arcanethyst regression item verified by registry and resolved style"
                                            : expected == WeaponStyles.Style.ONE_HANDED ? "Verified vanilla diamond sword"
                                            : "Conventional SimplySwords silhouette preferred after registry and resolved style validation"));
                        }
                        REPORT.put("idleStanceSelections", STANCES); write();
                    });
                } catch (Throwable error) {
                    m.execute(() -> {
                        stanceEquipPending = false; STANCES.add(Map.of("style", expected.name(), "failure", error.toString()));
                        stanceSelection = null; stanceIndex++; REPORT.put("idleStanceSelections", STANCES); write();
                    });
                }
            });
            return;
        }
        if (stanceSelection == null) return;
        String base = "idle-" + (stanceIndex == 1 ? "heavy-common" : expected.name().toLowerCase(java.util.Locale.ROOT).replace('_', '-')) + "-third-person-";
        String front = base + "front", side = base + "side";
        boolean matched = BuiltInRegistries.ITEM.getKey(m.player.getMainHandItem().getItem()).equals(stanceSelection.id)
                && WeaponStyles.of(m.player.getMainHandItem()) == expected;
        if (matched) { if (stanceMatchedAt < 0) stanceMatchedAt = ticks; }
        else stanceMatchedAt = -1;
        if (stanceMatchedAt >= 0 && ticks - stanceMatchedAt >= 10 && stanceReady(m, expected)) {
            request(front, CameraType.THIRD_PERSON_FRONT, "STANCE_" + expected.name());
            request(side, CameraType.THIRD_PERSON_FRONT, "STANCE_" + expected.name());
        }
        boolean bothCaptured = REQUESTED.contains("saved:" + front) && REQUESTED.contains("saved:" + side);
        if (bothCaptured || ticks - stanceEquippedAt >= 45) {
            if (!bothCaptured) {
                var pose = CombatClashPose.sample(m.player, 0, true);
                STANCES.add(Map.of("style", expected.name(), "result", "Idle pose not captured before stage timeout",
                        "actualItem", BuiltInRegistries.ITEM.getKey(m.player.getMainHandItem().getItem()).toString(),
                        "onGround", m.player.onGround(), "poseKind", pose == null ? "NONE" : pose.kind().name()));
            }
            stanceSelection = null; stanceMatchedAt = -1; stanceIndex++; write();
        }
    }

    private static void idleCamera(Minecraft m) {
        // Free-look only inside the gated, already completed QA scene. Camera.setup orbits using YRot;
        // LivingEntityRenderer uses body/head yaw, held fixed, so the same authored pose is seen sideways.
        float yaw = current != null && current.name.startsWith("idle-") && current.name.endsWith("-side") ? -90 : 0;
        m.player.setYRot(yaw); m.player.yRotO = yaw; m.player.setYHeadRot(0); m.player.yHeadRotO = 0;
        m.player.yBodyRot = 0; m.player.yBodyRotO = 0; m.player.setXRot(0); m.player.xRotO = 0;
    }

    private static Item selectIdleItem(WeaponStyles.Style expected, boolean arcanethystRegression) {
        if (arcanethystRegression) {
            Item item = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("simplyswords", "arcanethyst"));
            return WeaponStyles.of(new ItemStack(item)) == expected ? item : null;
        }
        if (expected == WeaponStyles.Style.ONE_HANDED)
            return WeaponStyles.of(new ItemStack(Items.DIAMOND_SWORD)) == expected ? Items.DIAMOND_SWORD : null;
        return BuiltInRegistries.ITEM.stream()
                .filter(item -> BuiltInRegistries.ITEM.getKey(item).getNamespace().equals("simplyswords"))
                .filter(item -> WeaponStyles.of(new ItemStack(item)) == expected)
                // Prefer a conventional silhouette over the unique animated weapons, after real category validation.
                .sorted(Comparator.<Item, Boolean>comparing(item -> {
                    String path = BuiltInRegistries.ITEM.getKey(item).getPath();
                    return expected == WeaponStyles.Style.HEAVY ? !(path.endsWith("_greatsword") || path.endsWith("_claymore"))
                            : !path.endsWith("_rapier");
                })
                        .thenComparing(item -> BuiltInRegistries.ITEM.getKey(item).toString()))
                .findFirst().orElse(null);
    }

    private static boolean stanceReady(Minecraft m, WeaponStyles.Style expected) {
        if (stanceSelection == null || stanceSelection.style != expected || m.player == null
                || !ClashVisualProbe.view().phase().equals("DONE") || !m.player.onGround()
                || CombatClashClient.isLocked(m.player) || CombatClashClient.isStaggered(m.player)
                || GroundSlamClient.isActive(m.player) || stanceMatchedAt < 0 || ticks - stanceMatchedAt < 10
                || !BuiltInRegistries.ITEM.getKey(m.player.getMainHandItem().getItem()).equals(stanceSelection.id)
                || WeaponStyles.of(m.player.getMainHandItem()) != expected) return false;
        var pose = CombatClashPose.sample(m.player, 0, true);
        return pose != null && pose.kind().name().equals(expected.name());
    }

    private static void finish(Minecraft m, String result) {
        if (done) return;
        done = true; REPORT.put("result", result); REPORT.put("images", IMAGES);
        REPORT.put("plungeClientIntentDiagnosis", GroundSlamClient.diagnosticLastIntent());
        REPORT.put("requiredClashImagesCaptured", REQUESTED.contains("saved:clash-first-person")
                && REQUESTED.contains("saved:clash-third-person-back") && REQUESTED.contains("saved:clash-third-person-side"));
        REPORT.put("clashSideImageCaptured", REQUESTED.contains("saved:clash-third-person-side"));
        REPORT.put("impactImageCaptured", REQUESTED.contains("saved:slam-impact-debris-third-person"));
        REPORT.put("requiredIdleStanceImagesCaptured", REQUESTED.contains("saved:idle-heavy-third-person-front")
                && REQUESTED.contains("saved:idle-rapier-third-person-front") && REQUESTED.contains("saved:idle-one-handed-third-person-front"));
        REPORT.put("arcanethystFrontAndSideCaptured", REQUESTED.contains("saved:idle-heavy-third-person-front")
                && REQUESTED.contains("saved:idle-heavy-third-person-side"));
        if (originalCamera != null) { m.options.setCameraType(originalCamera); m.options.fov().set(originalFov); }
        write();
        LogUtils.getLogger().info("ARCANUM_CLASH_QA clientResult={} report={} stoppingOnlyExactQaProfile=true", result, ClashVisualProbe.OUTPUT.resolve("client-report.json"));
        // allowed() gates were checked before this path; never stop another profile or a production client.
        m.execute(m::stop);
    }
    private static void write() {
        try { Files.createDirectories(ClashVisualProbe.OUTPUT); REPORT.put("images", IMAGES);
            Files.writeString(ClashVisualProbe.OUTPUT.resolve("client-report.json"), new GsonBuilder().setPrettyPrinting().create().toJson(REPORT), StandardCharsets.UTF_8); }
        catch (Exception error) { LogUtils.getLogger().error("ARCANUM_CLASH_QA client report error", error); }
    }
    private record Capture(String name, CameraType camera, String condition) {}
    private record StanceSelection(WeaponStyles.Style style, ResourceLocation id) {}
    private ClashVisualCapture() {}
}
