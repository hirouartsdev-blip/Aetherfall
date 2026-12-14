package dev.arcanum.clashvisualprobe;

import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import dev.arcanum.irons.combatclash.CombatClashModule;
import dev.arcanum.irons.combatclash.CombatClashNetwork;
import dev.arcanum.irons.combatclash.WeaponStyles;
import dev.arcanum.irons.combatclash.slam.GroundSlamModule;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Test-only native integration fixture. It never inserts or edits a clash/slam session. */
@Mod(ClashVisualProbe.MOD_ID)
@EventBusSubscriber(modid = ClashVisualProbe.MOD_ID)
public final class ClashVisualProbe {
    public static final String MOD_ID = "arcanum_clash_visual_probe", WORLD = "Arcanum-Clash-QA";
    private static final String FIXTURE_TAG = "arcanum_clash_probe_fixture";
    public static final Path QA = Path.of("D:\\ALTERAÇÕES DE MODS\\mine magic\\arcanum-combat-clash\\runs\\clash-qa").toAbsolutePath().normalize();
    public static final Path OUTPUT = QA.resolve("validation/combat-clash");
    private static Run run;
    private static volatile View view = new View("INACTIVE", -1, 0, 0, false, false, 0);
    public record View(String phase, int targetId, int sessionId, long age, boolean locked, boolean staggered, int slamPhase) {}
    public static View view() { return view; }
    public ClashVisualProbe() { LogUtils.getLogger().info("ARCANUM_CLASH_QA probe loaded; requires exact QA path/world and -Darcanum.clashVisualProbe=true"); }
    public static boolean allowed(MinecraftServer server) {
        return Boolean.getBoolean("arcanum.clashVisualProbe") && server != null && !server.isDedicatedServer()
                && WORLD.equals(server.getWorldData().getLevelName())
                && server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(QA.resolve("saves").resolve(WORLD));
    }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !allowed(p.server) || !"ArcanumClashQA".equals(p.getGameProfile().getName())) return;
        try {
            var level = p.server.overworld(); var spawn = level.getSharedSpawnPos();
            double y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spawn.getX(), spawn.getZ()) + .01;
            p.server.setDifficulty(Difficulty.NORMAL, true);
            level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, p.server);
            level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, p.server);
            level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, p.server);
            level.setDayTime(6000); level.setWeatherParameters(12000, 0, false, false);
            p.setGameMode(GameType.SURVIVAL); p.removeAllEffects();
            p.setHealth(p.getMaxHealth()); p.getFoodData().setFoodLevel(20); p.invulnerableTime = 0;
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
            p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            p.teleportTo(level, spawn.getX() + .5, y, spawn.getZ() + .5, 0, 0);
            // Only this fixture's actors are removed, only inside the exact isolated QA world/profile gate.
            for (Zombie old : level.getEntitiesOfClass(Zombie.class, p.getBoundingBox().inflate(24),
                    z -> z.getTags().contains(FIXTURE_TAG) || z.hasCustomName() && "Combat QA".equals(z.getCustomName().getString()))) old.discard();
            Zombie zombie = new FixtureZombie(level);
            zombie.addTag(FIXTURE_TAG);
            zombie.setPersistenceRequired(); zombie.setNoAi(false); zombie.setTarget(p);
            zombie.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
            zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            zombie.setCustomName(Component.literal("Combat QA")); zombie.setCustomNameVisible(false);
            zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(3);
            zombie.moveTo(p.getX(), y, p.getZ() + 1.8, 180, 0); zombie.setYHeadRot(180); zombie.yBodyRot = 180;
            level.addFreshEntity(zombie); run = new Run(p, zombie);
            run.report.put("fixture", "Tracked armed Zombie.doHurtTarget -> native BMC pending attack, genuine BC client startAttack, fixture-adjusted windup alignment; no direct clash state or synthetic hurt calls.");
            run.report.put("proofBoundary", "One integrated client and one tracked humanoid mob. Not two-client PvP or spontaneous combat coverage. Native screenshots require separate visual review.");
            run.report.put("profileGate", QA.toString()); run.report.put("worldGate", WORLD);
            run.report.put("playerHealthBefore", p.getHealth()); run.report.put("mobHealthBefore", zombie.getHealth());
            run.report.put("mobNoAi", false); run.report.put("fixtureGoalsRemoved", true); run.report.put("mobRegistered", true);
            publish("BASELINE"); write();
        } catch (Throwable t) { fail(t); }
    }
    public static void begin(UUID owner) {
        if (run == null || !allowed(run.player.server) || !run.player.getUUID().equals(owner)) return;
        if (!run.player.server.isSameThread()) { run.player.server.execute(() -> begin(owner)); return; }
        if (!run.phase.equals("BASELINE")) return;
        try {
            run.report.put("gatesBeforeRangePlacement", gates(run));
            if (!placeInsideNativeRange(run)) {
                run.report.put("clashFailure", "No non-overlapping face-to-face fixture position passed native BMC start range");
                transition("CLASH_DONE"); return;
            }
            // A real reposition is followed by ordinary gravity/collision ticks before any attack.
            transition("RANGE_SETTLE");
        } catch (Throwable t) { fail(t); }
    }
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void incomingDamage(LivingIncomingDamageEvent event) {
        Run r = run;
        if (r == null || r.done || !allowed(r.player.server) || event.getEntity() != r.player && event.getEntity() != r.mob) return;
        if (r.damageEvents.size() >= 20) return;
        Map<String, Object> observation = new LinkedHashMap<>();
        observation.put("tick", r.player.level().getGameTime());
        observation.put("target", event.getEntity() == r.player ? "player" : "mob");
        observation.put("source", event.getSource().getMsgId());
        observation.put("amount", event.getAmount());
        observation.put("canceledAtObserver", event.isCanceled());
        observation.put("lockAtObserver", CombatClashModule.isLocked(r.player));
        r.damageEvents.add(observation); r.report.put("nativeDamageObservations", r.damageEvents);
    }
    @SubscribeEvent public static void tick(ServerTickEvent.Post e) {
        if (run == null || !allowed(e.getServer()) || run.done) return;
        try {
            Run r = run; long now = e.getServer().overworld().getGameTime(), age = now - r.started;
            if (age > 1000) { r.report.put("timeout", true); finish("TIMEOUT"); return; }
            if (r.phase.equals("BASELINE")) return;
            if (r.phase.equals("RANGE_SETTLE")) {
                faceOpponent(r);
                if (now - r.phaseAt >= 8 && r.mob.onGround() && r.player.onGround()) {
                    r.report.put("gatesBeforeNativeAttack", gates(r));
                    if (!nativeInStartRange(r)) {
                        r.report.put("clashFailure", "Native range gate changed after physical settling");
                        transition("CLASH_DONE");
                    } else {
                        boolean vanillaReturn = r.mob.doHurtTarget(r.player);
                        r.report.put("nativeMobAttackRequested", true); r.report.put("nativeDoHurtTargetReturn", vanillaReturn);
                        r.report.put("gatesAfterNativeAttack", gates(r)); transition("MOB_WINDUP");
                    }
                } else if (now - r.phaseAt > 40) {
                    r.report.put("clashFailure", "Measured fixture position did not naturally settle on the floor");
                    r.report.put("gatesAtClashFailure", gates(r)); transition("CLASH_DONE");
                }
            } else if (r.phase.equals("MOB_WINDUP") || r.phase.equals("ATTACK")) {
                // Only fixture locomotion is frozen; BMC's native attack tick and animation continue.
                Vec3 motion = r.mob.getDeltaMovement();
                r.mob.setDeltaMovement(new Vec3(0, motion.y, 0)); r.mob.setYRot(180); r.mob.setYHeadRot(180); r.mob.yBodyRot = 180;
                Object pending = bmc(r.mob, "bmc$getPendingAttack"); int delay = number(r.mob, "bmc$getAttackStartDelayTicks");
                if (pending != null && delay <= 0) {
                    long playerImpact = CombatClashModule.pendingImpactTick(r.player);
                    if (playerImpact < now && !r.aligned) {
                        setBmc(r.mob, "bmc$setWindupTicks", 20);
                        if (!r.phase.equals("ATTACK")) transition("ATTACK");
                    } else if (playerImpact >= now && !r.aligned) {
                        int windup = (int) Math.max(1, playerImpact - now); setBmc(r.mob, "bmc$setWindupTicks", windup); r.aligned = true;
                        r.report.put("alignmentServerTick", now); r.report.put("playerNativeImpactTick", playerImpact);
                        r.report.put("fixtureBmcWindupTicks", windup); r.report.put("bmcPendingNative", true);
                        r.report.put("gatesAtAlignment", gates(r)); write();
                    }
                }
                var state = CombatClashModule.currentState(r.player);
                if (state != null) {
                    r.session = state.sessionId(); r.everLocked = true; r.lockedAt = now; r.report.put("serverLockConfirmed", true);
                    r.report.put("playerHealthAtLock", r.player.getHealth()); r.report.put("mobHealthAtLock", r.mob.getHealth());
                    r.report.put("playerPositionAtLock", r.player.position().toString());
                    r.report.put("mobPositionAtLock", r.mob.position().toString());
                    r.report.put("horizontalSpacingAtLock", r.player.position().subtract(r.mob.position()).multiply(1, 0, 1).length());
                    r.report.put("lockSpacingMeaning", "Horizontal centre-to-centre metres; target 2.0 leaves one middle block between the occupied block centres.");
                    r.bothCanceled = r.player.getHealth() == r.playerHealth && r.mob.getHealth() == r.mobHealth;
                    r.report.put("bothInitialHitsCanceled", r.bothCanceled);
                    transition("LOCKED");
                } else if (now - r.phaseAt > 140 || r.aligned && CombatClashModule.pendingImpactTick(r.player) < 0 && now - r.phaseAt > 30) {
                    r.report.put("clashFailure", "native attacks did not enter a verified lock");
                    r.report.put("gatesAtClashFailure", gates(r)); transition("CLASH_DONE");
                }
            } else if (r.phase.equals("LOCKED")) {
                r.healthPreserved &= r.player.getHealth() == r.playerHealth && r.mob.getHealth() == r.mobHealth;
                r.report.put("healthPreservedDuringLock", r.healthPreserved);
                if (!CombatClashModule.isLocked(r.player)) {
                    r.won = CombatClashModule.isStaggered(r.mob) && !CombatClashModule.isStaggered(r.player);
                    r.report.put("playerWon", r.won); r.report.put("mobStaggered", CombatClashModule.isStaggered(r.mob));
                    r.report.put("playerStaggered", CombatClashModule.isStaggered(r.player)); r.report.put("lockDurationTicks", now - r.lockedAt);
                    r.report.put("mobKnockbackMotion", r.mob.getDeltaMovement().toString()); transition("CLASH_DONE");
                }
            } else if (r.phase.equals("CLASH_DONE") && now - r.phaseAt >= 40) {
                r.player.setHealth(r.player.getMaxHealth()); r.player.invulnerableTime = 0; r.mob.setHealth(r.mob.getMaxHealth()); r.mob.invulnerableTime = 0;
                r.mob.moveTo(r.player.getX() + 1.8, r.player.getY(), r.player.getZ(), 90, 0); r.mob.setDeltaMovement(Vec3.ZERO); r.mob.hurtMarked = true;
                r.jumpHealth = r.mob.getHealth(); r.jumpPlayerHealth = r.player.getHealth(); r.jumpOrigin = r.player.position();
                for (BlockPos pos : BlockPos.betweenClosed(r.player.blockPosition().offset(-5, -2, -5), r.player.blockPosition().offset(5, 5, 5)))
                    r.blocks.put(pos.immutable(), r.player.level().getBlockState(pos));
                r.report.put("jumpWithoutAttackTargetHealthBefore", r.jumpHealth);
                r.report.put("jumpInputProof", "Real charge packets, twenty client ticks holding, release with backward input; no plunge intent or attack during first flight.");
                r.report.put("sampledBlocks", r.blocks.size()); transition("JUMP_READY");
            } else if (r.phase.equals("JUMP_READY") || r.phase.equals("JUMP")) {
                int phase = GroundSlamModule.phase(r.player);
                if (phase == 4) r.jumpChargeSeen = true;
                if (phase == 1) {
                    if (!r.jumpSeen) r.jumpLaunchedAt = now;
                    r.jumpSeen = true;
                }
                if (phase == 2) r.jumpUnexpectedPlunge = true;
                if (phase == 3) r.jumpUnexpectedRecovery = true;
                if (phase > 0 && !r.phase.equals("JUMP")) transition("JUMP");
                r.jumpMaxHeight = Math.max(r.jumpMaxHeight, r.player.getY() - r.jumpOrigin.y);
                double horizontal = r.player.position().subtract(r.jumpOrigin).multiply(1, 0, 1).length();
                r.jumpMaxHorizontal = Math.max(r.jumpMaxHorizontal, horizontal);
                if (r.jumpSeen && phase == 0 && r.player.onGround() || now - r.phaseAt > 180) {
                    boolean landed = r.jumpSeen && phase == 0 && r.player.onGround();
                    boolean healthUnchanged = r.mob.getHealth() == r.jumpHealth && r.player.getHealth() == r.jumpPlayerHealth;
                    boolean blocksUnchanged = r.blocks.entrySet().stream().allMatch(b -> r.player.level().getBlockState(b.getKey()).equals(b.getValue()));
                    boolean backwardDirection = r.player.getZ() - r.jumpOrigin.z < -.25;
                    r.jumpPassed = r.jumpChargeSeen && landed && r.jumpMaxHeight > .5 && r.jumpMaxHorizontal > .25
                        && backwardDirection && !r.jumpUnexpectedPlunge && !r.jumpUnexpectedRecovery && healthUnchanged && blocksUnchanged;
                    r.report.put("jumpWithoutAttackPassed", r.jumpPassed); r.report.put("jumpChargingSeen", r.jumpChargeSeen);
                    r.report.put("jumpWithoutAttackLanded", landed); r.report.put("jumpWithoutAttackMaximumHeight", r.jumpMaxHeight);
                    r.report.put("jumpWithoutAttackMaximumHorizontalDisplacement", r.jumpMaxHorizontal);
                    r.report.put("jumpWithoutAttackLandingDisplacement", r.player.position().subtract(r.jumpOrigin).toString());
                    r.report.put("jumpBackwardDirectionConfirmed", backwardDirection);
                    r.report.put("jumpUnexpectedAutomaticPlunge", r.jumpUnexpectedPlunge); r.report.put("jumpUnexpectedImpactRecovery", r.jumpUnexpectedRecovery);
                    r.report.put("jumpWithoutAttackHealthUnchanged", healthUnchanged); r.report.put("jumpWithoutAttackBlocksUnchanged", blocksUnchanged);
                    transition("JUMP_DONE");
                }
            } else if (r.phase.equals("JUMP_DONE") && GroundSlamModule.phase(r.player) == 0
                    && now >= Math.max(r.jumpLaunchedAt + 170, r.phaseAt + 20)) {
                if (r.repositionAt == 0) {
                    // Restore the original verified floor location, then wait for real collision grounding.
                    r.player.teleportTo(r.player.server.overworld(), r.jumpOrigin.x, r.jumpOrigin.y, r.jumpOrigin.z, 0, -90);
                    r.player.setDeltaMovement(Vec3.ZERO);
                    r.mob.moveTo(r.jumpOrigin.x + 1.8, r.jumpOrigin.y, r.jumpOrigin.z, 90, 0);
                    r.mob.setDeltaMovement(Vec3.ZERO); r.mob.hurtMarked = true; r.repositionAt = now;
                    r.report.put("betweenFlightRepositionTick", now); write();
                } else if (now - r.repositionAt >= 8 && r.player.onGround() && r.mob.onGround()) {
                    r.player.setHealth(r.player.getMaxHealth()); r.player.invulnerableTime = 0;
                    r.mob.setHealth(r.mob.getMaxHealth()); r.mob.invulnerableTime = 0;
                    r.slamHealth = r.mob.getHealth(); r.slamPlayerHealth = r.player.getHealth(); r.slamOrigin = r.player.position();
                    r.blocks.clear();
                    for (BlockPos pos : BlockPos.betweenClosed(r.player.blockPosition().offset(-5, -2, -5), r.player.blockPosition().offset(5, 5, 5)))
                        r.blocks.put(pos.immutable(), r.player.level().getBlockState(pos));
                    r.report.put("slamTargetHealthBefore", r.slamHealth); r.report.put("gatesBeforeExplicitDiveFlight", gates(r));
                    transition("SLAM_READY");
                } else if (now - r.repositionAt > 50) {
                    r.report.put("repositionFailure", "Actors did not naturally ground after returning to original QA floor"); finish("INCOMPLETE");
                }
            } else if (r.phase.equals("SLAM_READY") || r.phase.equals("SLAM")) {
                int phase = GroundSlamModule.phase(r.player);
                if (phase > 0) {
                    if (phase == 4) r.slamChargeSeen = true;
                    if (phase >= 1 && phase <= 3) r.slamSeen = true;
                    r.slamMaxHeight = Math.max(r.slamMaxHeight, r.player.getY() - r.slamOrigin.y);
                    if (phase == 2) {
                        if (!r.plungeSeen) { r.report.put("serverGatesAtExplicitPlunge", gates(r)); write(); }
                        r.plungeSeen = true;
                    }
                    if (phase == 3) r.impactSeen = true;
                    if (!r.phase.equals("SLAM")) transition("SLAM");
                }
                if (r.slamSeen && phase == 0 || now - r.phaseAt > 180) {
                    r.report.put("slamChargingSeen", r.slamChargeSeen);
                    r.report.put("plungeServerIntentDiagnosis", GroundSlamModule.diagnosticLastPlunge());
                    r.report.put("slamServerActivated", r.slamSeen); r.report.put("slamPlungeSeen", r.plungeSeen);
                    r.report.put("slamLandingRecoverySeen", r.impactSeen); r.report.put("slamMaximumHeight", r.slamMaxHeight);
                    r.report.put("slamTargetHealthAfter", r.mob.getHealth()); r.report.put("slamDamagedTarget", r.mob.getHealth() < r.slamHealth);
                    boolean selfHealthUnchanged = r.player.getHealth() == r.slamPlayerHealth;
                    boolean blocksUnchanged = r.blocks.entrySet().stream().allMatch(b -> r.player.level().getBlockState(b.getKey()).equals(b.getValue()));
                    r.report.put("slamPlayerHealthUnchanged", selfHealthUnchanged);
                    r.report.put("sampledWorldBlocksUnchanged", blocksUnchanged);
                    finish(r.everLocked && r.won && r.bothCanceled && r.healthPreserved && r.jumpPassed && r.slamChargeSeen && r.plungeSeen && r.impactSeen
                        && r.mob.getHealth() < r.slamHealth && selfHealthUnchanged && blocksUnchanged ? "MECHANICS_PASS" : "INCOMPLETE");
                }
            }
            publish(r.phase);
        } catch (Throwable t) { fail(t); }
    }
    private static Object bmc(Zombie mob, String name) throws Exception { return Class.forName("bmc_re.better_mob_combat.api.MobCombatState").getMethod(name).invoke(mob); }
    private static int number(Zombie mob, String name) throws Exception { return ((Number) bmc(mob, name)).intValue(); }
    private static void setBmc(Zombie mob, String name, int value) throws Exception { Class.forName("bmc_re.better_mob_combat.api.MobCombatState").getMethod(name, int.class).invoke(mob, value); }
    private static Object selectedAttack(Run r) throws Exception {
        return Class.forName("bmc_re.better_mob_combat.logic.MobAttackSelector")
            .getMethod("select", net.minecraft.world.entity.LivingEntity.class, int.class)
            .invoke(null, r.mob, number(r.mob, "bmc$getComboCount"));
    }
    private static boolean nativeInStartRange(Run r) throws Exception {
        return Boolean.TRUE.equals(Class.forName("bmc_re.better_mob_combat.logic.MobCombatLogic")
            .getMethod("isWithinWeaponRange", net.minecraft.world.entity.Mob.class, net.minecraft.world.entity.LivingEntity.class)
            .invoke(null, r.mob, r.player));
    }
    private static double nativeRange(Run r, Object hand) throws Exception {
        return ((Number) Class.forName("bmc_re.better_mob_combat.logic.MobCombatMath")
            .getMethod("attackRange", net.minecraft.world.entity.Mob.class, Class.forName("net.bettercombat.api.AttackHand"))
            .invoke(null, r.mob, hand)).doubleValue();
    }
    private static void faceOpponent(Run r) {
        Vec3 direction = r.player.position().subtract(r.mob.position());
        float yaw = (float) (Math.toDegrees(Math.atan2(direction.z, direction.x)) - 90);
        r.mob.setYRot(yaw); r.mob.setYHeadRot(yaw); r.mob.yBodyRot = yaw; r.mob.setXRot(0);
        Vec3 motion = r.mob.getDeltaMovement(); r.mob.setDeltaMovement(0, motion.y, 0);
    }
    private static boolean placeInsideNativeRange(Run r) throws Exception {
        Object hand = selectedAttack(r);
        if (hand == null) { r.report.put("nativeRangeSelectionFailure", "MobAttackSelector.select returned null"); return false; }
        double range = nativeRange(r, hand);
        if (!Double.isFinite(range) || range <= 0) return false;
        Vec3 previous = r.mob.position();
        List<Map<String, Object>> samples = new ArrayList<>();
        r.report.put("nativeRangePlacementSamples", samples);
        // Test the installed mod's full shape+angle predicate; this does not rewrite range or bypass hit detection.
        // The minimum keeps the actors' bounding boxes separate and exceeds production clash's 0.6-block floor.
        double minimum = Math.max(.65, (r.mob.getBbWidth() + r.player.getBbWidth()) * .5 + .05);
        double maximum = Math.min(3.2, range);
        for (double distance = maximum; distance >= minimum - .0001; distance = Math.max(minimum, distance - .10)) {
            r.mob.setPos(r.player.getX(), r.player.getY(), r.player.getZ() + distance);
            faceOpponent(r);
            boolean clear = r.player.level().noCollision(r.mob, r.mob.getBoundingBox())
                && !r.mob.getBoundingBox().intersects(r.player.getBoundingBox());
            boolean accepted = nativeInStartRange(r);
            samples.add(Map.of("distance", distance, "noCollision", clear, "nativeAccepted", accepted));
            if (clear && accepted) {
                r.mob.hurtMarked = true;
                r.report.put("nativeRangePlacementDistance", distance);
                r.report.put("gatesAtMeasuredPosition", gates(r)); return true;
            }
            if (distance <= minimum + .0001) break;
        }
        r.mob.setPos(previous); faceOpponent(r); return false;
    }
    private static Map<String, Object> gates(Run r) throws Exception {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("serverTick", r.player.level().getGameTime());
        result.put("playerOnGround", r.player.onGround()); result.put("mobOnGround", r.mob.onGround());
        result.put("playerPosition", r.player.position().toString()); result.put("mobPosition", r.mob.position().toString());
        result.put("distance", r.player.distanceTo(r.mob)); result.put("sameLevel", r.player.level() == r.mob.level());
        result.put("playerYaw", r.player.getYRot()); result.put("mobYaw", r.mob.getYRot());
        result.put("mobPitch", r.mob.getXRot()); result.put("mobHeadYaw", r.mob.getYHeadRot());
        result.put("playerPitch", r.player.getXRot()); result.put("playerVelocity", r.player.getDeltaMovement().toString());
        result.put("groundSkillPhase", GroundSlamModule.phase(r.player));
        result.put("playerStyle", WeaponStyles.of(r.player.getMainHandItem()).name());
        result.put("mobStyle", WeaponStyles.of(r.mob.getMainHandItem()).name());
        result.put("humanoidAllowed", r.mob.getType().is(CombatClashModule.HUMANOIDS));
        result.put("networkSupported", CombatClashNetwork.hasSupport(r.player));
        result.put("playerImpact", CombatClashModule.pendingImpactTick(r.player));
        result.put("nativePending", bmc(r.mob, "bmc$getPendingAttack") != null);
        Class<?> nativeLogic = Class.forName("bmc_re.better_mob_combat.logic.MobCombatLogic");
        result.put("nativeEligible", nativeLogic.getMethod("isEligible", net.minecraft.world.entity.Mob.class).invoke(null, r.mob));
        result.put("nativeInStartRange", nativeInStartRange(r));
        Object selected = selectedAttack(r);
        result.put("nativeAttackSelected", selected != null);
        if (selected != null) {
            Object attack = selected.getClass().getMethod("attack").invoke(selected);
            result.put("nativeAttackRange", nativeRange(r, selected));
            result.put("nativeAttackAnimation", attack.getClass().getMethod("animation").invoke(attack));
            result.put("nativeAttackAngle", attack.getClass().getMethod("angle").invoke(attack));
            result.put("nativeAttackHitbox", String.valueOf(attack.getClass().getMethod("hitbox").invoke(attack)));
            Object multiplier = Class.forName("bmc_re.better_mob_combat.config.BMCConfig").getField("ATTACK_START_RANGE_MULTIPLIER").get(null);
            result.put("nativeStartRangeMultiplier", multiplier.getClass().getMethod("get").invoke(multiplier));
        }
        result.put("nativeTarget", number(r.mob, "bmc$getIntendedTargetId"));
        result.put("nativeDelay", number(r.mob, "bmc$getAttackStartDelayTicks"));
        result.put("nativeWindup", number(r.mob, "bmc$getWindupTicks"));
        result.put("playerInvulnerableTicks", r.player.invulnerableTime); result.put("mobInvulnerableTicks", r.mob.invulnerableTime);
        result.put("playerLineOfSight", r.player.hasLineOfSight(r.mob)); result.put("mobLineOfSight", r.mob.hasLineOfSight(r.player));
        return result;
    }
    private static void transition(String next) {
        run.phase = next; run.phaseAt = run.player.server.overworld().getGameTime(); publish(next); write();
        LogUtils.getLogger().info("ARCANUM_CLASH_QA phase={} age={}", next, view.age());
    }
    private static void publish(String phase) {
        if (run == null) return; run.phase = phase;
        view = new View(phase, run.mob.getId(), run.session, run.player.server.overworld().getGameTime() - run.started,
                CombatClashModule.isLocked(run.player), CombatClashModule.isStaggered(run.mob), GroundSlamModule.phase(run.player));
    }
    private static void finish(String result) { run.done = true; run.report.put("result", result); transition("DONE"); LogUtils.getLogger().info("ARCANUM_CLASH_QA {} report={}", result, OUTPUT.resolve("server-report.json")); }
    private static void fail(Throwable failure) {
        LogUtils.getLogger().error("ARCANUM_CLASH_QA fixture failed", failure);
        if (run != null) { run.report.put("failure", failure.toString()); finish("FAILED"); }
    }
    private static void write() {
        if (run == null) return;
        try { Files.createDirectories(OUTPUT); run.report.put("phase", run.phase); Files.writeString(OUTPUT.resolve("server-report.json"), new GsonBuilder().setPrettyPrinting().create().toJson(run.report), StandardCharsets.UTF_8); }
        catch (Exception e) { LogUtils.getLogger().error("ARCANUM_CLASH_QA cannot write report", e); }
    }
    private static final class Run {
        final ServerPlayer player; final Zombie mob; final long started;
        final Map<String, Object> report = new LinkedHashMap<>(); final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        final List<Map<String, Object>> damageEvents = new ArrayList<>();
        final float playerHealth, mobHealth;
        String phase = "BASELINE"; long phaseAt, lockedAt, jumpLaunchedAt, repositionAt; int session;
        boolean done, aligned, everLocked, won, slamSeen, plungeSeen, impactSeen, bothCanceled, healthPreserved = true;
        boolean jumpChargeSeen, jumpSeen, jumpUnexpectedPlunge, jumpUnexpectedRecovery, jumpPassed, slamChargeSeen;
        float slamHealth, slamPlayerHealth, jumpHealth, jumpPlayerHealth;
        double slamMaxHeight, jumpMaxHeight, jumpMaxHorizontal; Vec3 slamOrigin, jumpOrigin;
        Run(ServerPlayer player, Zombie mob) { this.player = player; this.mob = mob; started = player.server.overworld().getGameTime(); phaseAt = started; playerHealth = player.getHealth(); mobHealth = mob.getHealth(); }
    }
    /** No automatic goals; ordinary living-entity movement, gravity, collisions and native BMC ticks remain enabled. */
    private static final class FixtureZombie extends Zombie {
        FixtureZombie(Level level) { super(level); }
        @Override protected void registerGoals() { }
    }
}
