package dev.arcanum.irons.combatclash;

import dev.arcanum.irons.armedguard.ArmedGuardModule;
import dev.arcanum.irons.armedguard.ArmedGuardSpellEngineCompat;
import dev.arcanum.irons.combatclash.slam.GroundSlamModule;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.events.SpellPreCastEvent;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** A short, server-owned contest entered only by overlapping validated Better Combat attacks. */
public final class CombatClashModule {
    public static final TagKey<EntityType<?>> HUMANOIDS = TagKey.create(Registries.ENTITY_TYPE, id("combat_clash_humanoids"));
    private static final Map<UUID, Session> ACTIVE = new HashMap<>();
    private static final Map<UUID, Swing> SWINGS = new HashMap<>();
    private static final Map<UUID, Long> NEXT_SWING = new HashMap<>();
    private static final Map<UUID, Long> COOLDOWN = new HashMap<>();
    private static final Map<UUID, Stagger> STAGGER = new HashMap<>();
    // Two metres between actor centres: one actor, an empty middle block, then the other actor.
    private static final double LOCK_SPACING = 2.0;
    private static final double MAX_RETREAT = .75;
    private static int serial;

    public static void register(IEventBus bus) {
        bus.addListener(CombatClashNetwork::register);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, AttackEntityEvent.class, CombatClashModule::playerAttack);
        // A contest must follow earlier ward, claim and damage-protection cancellation.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, LivingIncomingDamageEvent.class, CombatClashModule::damage);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (SpellPreCastEvent e) -> {
            if (isLocked(e.getEntity()) || isStaggered(e.getEntity())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.RightClickItem e) -> {
            if (isLocked(e.getEntity()) || isStaggered(e.getEntity())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.RightClickBlock e) -> {
            if (isLocked(e.getEntity()) || isStaggered(e.getEntity())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(CombatClashModule::tick);
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> abort(e.getEntity()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> forget(e.getEntity()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> forget(e.getEntity()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e) -> forget(e.getEntity()));
        NeoForge.EVENT_BUS.addListener((EntityTeleportEvent e) -> {
            if (e.getEntity() instanceof LivingEntity living) abort(living);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.StartTracking e) -> {
            Session s = ACTIVE.get(e.getTarget().getUUID());
            if (s != null && e.getEntity() instanceof ServerPlayer recipient) CombatClashNetwork.send(recipient, payload(s, 1));
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> {
            ACTIVE.clear(); SWINGS.clear(); NEXT_SWING.clear(); COOLDOWN.clear(); STAGGER.clear();
        });
    }

    public static boolean isLocked(LivingEntity entity) {
        return entity != null && !entity.level().isClientSide && ACTIVE.containsKey(entity.getUUID());
    }
    public static boolean isStaggered(LivingEntity entity) {
        if (entity == null || entity.level().isClientSide) return false;
        Stagger value = STAGGER.get(entity.getUUID());
        return value != null && value.entity == entity && value.until > now(entity);
    }
    public static boolean suppressAttack(LivingEntity entity) {
        return isLocked(entity) || isStaggered(entity) || GroundSlamModule.isActive(entity);
    }
    /** Read-only diagnostics for the server HUD and isolated acceptance fixtures. */
    public static CombatClashStatePayload currentState(LivingEntity entity) {
        Session s = ACTIVE.get(entity.getUUID());
        return s == null ? null : payload(s, 1);
    }
    public static long pendingImpactTick(ServerPlayer player) {
        Swing s = SWINGS.get(player.getUUID());
        return s == null || s.used ? -1 : s.impact;
    }
    public static void abort(LivingEntity entity) {
        if (entity == null || entity.level().isClientSide) return;
        Session session = ACTIVE.get(entity.getUUID());
        if (session != null) finish(session, CombatClashModel.ABORTED);
        SWINGS.remove(entity.getUUID());
    }
    private static void forget(LivingEntity entity) {
        abort(entity);
        STAGGER.remove(entity.getUUID());
        // Retain the short cooldown across reconnects; expiry pruning removes it naturally.
    }

    public static void pulse(ServerPlayer player, int sessionId, int sequence) {
        if (!player.server.isSameThread()) return;
        Session s = ACTIVE.get(player.getUUID());
        if (s == null || s.id != sessionId || !CombatClashNetwork.hasSupport(player) || !valid(s)) return;
        s.model = CombatClashModel.pulse(s.model, player == s.first, sequence, now(player), CombatClashConfig.MIN_PULSE_TICKS.get());
    }

    /** Called from the installed BC animation handler; client animation durations never authorize a hit. */
    public static void attackAnimation(ServerPlayer player, Object packet) {
        if (!player.server.isSameThread()) return;
        if (!enabled() || suppressAttack(player)) return;
        try {
            String animation = (String) WeaponStyles.call(packet, "animationName");
            if (animation == null || animation.equals("!STOP!")) { SWINGS.remove(player.getUUID()); return; }
            if (!eligible(player)) return;
            Object hand = WeaponStyles.call(packet, "animatedHand");
            if (Boolean.TRUE.equals(WeaponStyles.call(hand, "isOffHand"))) return;
            Object attributes = WeaponStyles.attributes(player.getMainHandItem());
            if (attributes == null) return;
            Object[] attacks = (Object[]) WeaponStyles.call(attributes, "attacks");
            Class<?> helper = Class.forName("net.bettercombat.logic.PlayerAttackHelper");
            float duration = ((Number) helper.getMethod("getAttackCooldownTicksCapped", Player.class).invoke(null, player)).floatValue();
            Object config = Class.forName("net.bettercombat.BetterCombatMod").getMethod("getConfig").invoke(null);
            float multiplier = ((Number) WeaponStyles.call(config, "getUpswingMultiplier")).floatValue();
            float announcedLength = ((Number) WeaponStyles.call(packet, "length")).floatValue();
            float announcedRate = ((Number) WeaponStyles.call(packet, "upswing")).floatValue();
            if (!Float.isFinite(duration) || duration < 1 || duration > 100 || !Float.isFinite(announcedLength)
                || Math.abs(announcedLength - duration) > 2 || !Float.isFinite(announcedRate)) return;
            long now = now(player);
            if (now < NEXT_SWING.getOrDefault(player.getUUID(), 0L)) return;
            for (Object attack : attacks) {
                if (!animation.equals(WeaponStyles.call(attack, "animation"))) continue;
                double base = ((Number) WeaponStyles.call(attack, "upswing")).doubleValue();
                float rate = (float) (Math.clamp(base, 0, 1) * multiplier);
                if (!Float.isFinite(rate) || Math.abs(rate - announcedRate) > .025) continue;
                int windup = Math.max(1, Math.round(duration * rate));
                if (windup > 80) return;
                double range = ((Number) helper.getMethod("getRangeForItem", Player.class, ItemStack.class)
                    .invoke(null, player, player.getMainHandItem())).doubleValue();
                if (!Double.isFinite(range) || range <= 0) return;
                SWINGS.put(player.getUUID(), new Swing(now + windup, now + Math.max(2, (int) Math.floor(duration * .75)),
                    Math.min(CombatClashConfig.MAX_DISTANCE.get(), range), player.getMainHandItem().copy(), false));
                NEXT_SWING.put(player.getUUID(), now + Math.max(2, (int) Math.floor(duration * .75)));
                return;
            }
            // BC's stop packet deliberately has no registered weapon animation.
            SWINGS.remove(player.getUUID());
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) { SWINGS.remove(player.getUUID()); }
    }

    private static void playerAttack(AttackEntityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (suppressAttack(player)) { event.setCanceled(true); return; }
        if (event.isCanceled()) consumeSwing(player);
        // A permitted attack is consumed inside the real incoming-damage event, after trying the clash.
    }

    /** BMC performAttack HEAD suppresses already locked actors before temporary attributes and hit processing. */
    public static boolean beforeMobAttack(Mob mob, Entity intendedTarget) {
        return suppressAttack(mob);
    }

    private static boolean tryStart(LivingEntity first, LivingEntity second) {
        if (!enabled() || first == second || !(first instanceof ServerPlayer || second instanceof ServerPlayer)
            || !eligible(first) || !eligible(second) || first.level() != second.level()
            || !WeaponStyles.clashEligibleWeapon(first.getMainHandItem()) || !WeaponStyles.clashEligibleWeapon(second.getMainHandItem())
            || suppressAttack(first) || suppressAttack(second) || cooldown(first) || cooldown(second)) return false;
        if (first instanceof ServerPlayer a && second instanceof ServerPlayer b
            && (!a.server.isPvpAllowed() || !a.canHarmPlayer(b) || !b.canHarmPlayer(a))) return false;
        if (first.isAlliedTo(second) || second.isAlliedTo(first)) return false;
        Swing a = swing(first, second), b = swing(second, first);
        if (a == null || b == null || a.used || b.used) return false;
        long now = now(first);
        int window = CombatClashConfig.WINDOW_TICKS.get();
        if (Math.abs(a.impact - b.impact) > window || Math.abs(now - a.impact) > window || Math.abs(now - b.impact) > window) return false;
        double range = Math.min(a.range, b.range);
        if (first.distanceToSqr(second) > range * range || first.distanceToSqr(second) < .36
            || !first.hasLineOfSight(second) || !second.hasLineOfSight(first) || !faces(first, second) || !faces(second, first)) return false;
        if (!sameWeapon(first, a.weapon) || !sameWeapon(second, b.weapon)) return false;
        Anchors anchors = lockAnchors(first, second);
        if (anchors == null) return false;
        if (++serial <= 0) serial = 1;
        Session session = new Session(serial, first, second, anchors);
        ACTIVE.put(first.getUUID(), session); ACTIVE.put(second.getUUID(), session);
        SWINGS.remove(first.getUUID()); SWINGS.remove(second.getUUID());
        clearMobAttack(first); clearMobAttack(second);
        pin(first, session.firstAnchor, second, true); pin(second, session.secondAnchor, first, true);
        ServerLevel level = (ServerLevel) first.level();
        Vec3 center = first.position().add(second.position()).scale(.5).add(0, 1.2, 0);
        level.sendParticles(ParticleTypes.CRIT, center.x, center.y, center.z, 12, .15, .15, .15, .1);
        clashSparks(session, true);
        level.playSound(null, first.blockPosition(), SoundEvents.ANVIL_HIT, SoundSource.PLAYERS, .7f, 1.8f);
        CombatClashNetwork.broadcast(first, payload(session, 1));
        return true;
    }

    /** Contact range is checked before this small presentation retreat; it never authorizes a remote hit. */
    private static Anchors lockAnchors(LivingEntity first, LivingEntity second) {
        Vec3 firstPosition = first.position(), secondPosition = second.position();
        Vec3 between = secondPosition.subtract(firstPosition).multiply(1, 0, 1);
        double distance = between.length();
        if (!Double.isFinite(distance) || distance < .0001) return null;
        if (distance >= LOCK_SPACING) return new Anchors(firstPosition, secondPosition);
        double retreat = (LOCK_SPACING - distance) * .5;
        if (retreat > MAX_RETREAT) return null;
        Vec3 offset = between.scale(retreat / distance);
        Vec3 firstAnchor = firstPosition.subtract(offset), secondAnchor = secondPosition.add(offset);
        // Validate both entire swept volumes before either actor moves. Never search for a position
        // through walls, over an edge, across a liquid, or outside the loaded world/border.
        return safeAnchors(first, second, firstAnchor, secondAnchor) ? new Anchors(firstAnchor, secondAnchor) : null;
    }

    /** Validate both paths and their shared destination before mutating either actor or anchor. */
    private static boolean safeAnchors(LivingEntity first, LivingEntity second, Vec3 firstAnchor, Vec3 secondAnchor) {
        Vec3 firstPosition = first.position(), secondPosition = second.position();
        if (!safeTranslation(first, firstAnchor) || !safeTranslation(second, secondAnchor)) return false;
        AABB firstBox = first.getBoundingBox().move(firstAnchor.subtract(firstPosition));
        AABB secondBox = second.getBoundingBox().move(secondAnchor.subtract(secondPosition));
        if (firstBox.intersects(secondBox)) return false;
        Vec3 firstEye = firstAnchor.add(0, first.getEyeY() - first.getY(), 0);
        Vec3 secondEye = secondAnchor.add(0, second.getEyeY() - second.getY(), 0);
        if (first.level().clip(new ClipContext(firstEye, secondEye, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, first)).getType() != HitResult.Type.MISS
            || second.level().clip(new ClipContext(secondEye, firstEye, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, second)).getType() != HitResult.Type.MISS) return false;
        return true;
    }

    private static boolean safeTranslation(LivingEntity entity, Vec3 anchor) {
        ServerLevel level = (ServerLevel) entity.level();
        Vec3 offset = anchor.subtract(entity.position());
        AABB swept = entity.getBoundingBox().expandTowards(offset);
        if (!level.hasChunksAt(BlockPos.containing(swept.minX, swept.minY - .1, swept.minZ),
                BlockPos.containing(swept.maxX, swept.maxY, swept.maxZ))
            || !level.getWorldBorder().isWithinBounds(swept) || !level.noCollision(entity, swept)
            || level.containsAnyLiquid(swept)) return false;
        int steps = Math.max(1, (int) Math.ceil(offset.length() / .10));
        for (int step = 0; step <= steps; step++) {
            AABB feet = entity.getBoundingBox().move(offset.scale((double) step / steps));
            // Require support under the centre and each inset corner throughout the translation.
            double inset = Math.min(.05, (feet.maxX - feet.minX) * .2);
            if (!floorAt(entity, (feet.minX + feet.maxX) * .5, feet.minY, (feet.minZ + feet.maxZ) * .5)) return false;
            for (double x : new double[]{feet.minX + inset, feet.maxX - inset})
                for (double z : new double[]{feet.minZ + inset, feet.maxZ - inset})
                    if (!floorAt(entity, x, feet.minY, z)) return false;
        }
        return true;
    }

    private static boolean floorAt(LivingEntity entity, double x, double y, double z) {
        var hit = entity.level().clip(new ClipContext(new Vec3(x, y + .05, z), new Vec3(x, y - .08, z),
            ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity));
        return hit.getType() == HitResult.Type.BLOCK && Math.abs(hit.getLocation().y - y) < .025;
    }

    private static Swing swing(LivingEntity entity, LivingEntity opponent) {
        if (entity instanceof ServerPlayer) return SWINGS.get(entity.getUUID());
        if (!(entity instanceof Mob mob) || !version("better_mob_combat_reimagined", "1.1.17")) return null;
        try {
            Object pending = WeaponStyles.call(mob, "bmc$getPendingAttack");
            if (pending == null || ((Number) WeaponStyles.call(mob, "bmc$getIntendedTargetId")).intValue() != opponent.getId()
                || ((Number) WeaponStyles.call(mob, "bmc$getAttackStartDelayTicks")).intValue() > 0
                || Boolean.TRUE.equals(WeaponStyles.call(pending, "isOffHand"))) return null;
            int windup = ((Number) WeaponStyles.call(mob, "bmc$getWindupTicks")).intValue();
            Class<?> hand = Class.forName("net.bettercombat.api.AttackHand");
            double range = ((Number) Class.forName("bmc_re.better_mob_combat.logic.MobCombatMath")
                .getMethod("attackRange", Mob.class, hand).invoke(null, mob, pending)).doubleValue();
            if (!Double.isFinite(range) || range <= 0) return null;
            ItemStack weapon = (ItemStack) WeaponStyles.call(pending, "itemStack");
            return new Swing(now(mob) + windup, 0, Math.min(range, CombatClashConfig.MAX_DISTANCE.get()), weapon.copy(), false);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) { return null; }
    }

    private static void clearMobAttack(LivingEntity entity) {
        if (!(entity instanceof Mob mob)) return;
        try {
            Class<?> state = Class.forName("bmc_re.better_mob_combat.api.MobCombatState");
            state.getMethod("bmc$setPendingAttack", Class.forName("net.bettercombat.api.AttackHand")).invoke(mob, new Object[]{null});
            for (String name : new String[]{"bmc$setWindupTicks", "bmc$setAttackStartDelayTicks"})
                state.getMethod(name, int.class).invoke(mob, 0);
            state.getMethod("bmc$setIntendedTargetId", int.class).invoke(mob, -1);
            state.getMethod("bmc$setAttackCooldown", int.class).invoke(mob, CombatClashConfig.STAGGER_TICKS.get());
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) { }
        mob.getNavigation().stop();
    }

    private static void damage(LivingIncomingDamageEvent event) {
        if (event.getEntity().level().isClientSide || !Float.isFinite(event.getAmount()) || event.getAmount() <= 0) return;
        LivingEntity target = event.getEntity();
        boolean melee = event.getSource().is(DamageTypes.PLAYER_ATTACK) || event.getSource().is(DamageTypes.MOB_ATTACK)
            || event.getSource().is(DamageTypes.MOB_ATTACK_NO_AGGRO);
        if (event.isCanceled()) {
            if (melee && event.getSource().getDirectEntity() instanceof LivingEntity attacker) consumeSwing(attacker);
            return;
        }
        if (melee && event.getSource().getDirectEntity() instanceof LivingEntity attacker) {
            if (isLocked(attacker) || isStaggered(attacker)) { event.setCanceled(true); return; }
            boolean started = tryStart(attacker, target);
            consumeSwing(attacker);
            if (started) { event.setCanceled(true); return; }
        }
        // Third parties, projectiles, magic and hazards break the contest and retain normal damage.
        if (isLocked(target)) abort(target);
    }
    private static void consumeSwing(LivingEntity attacker) {
        Swing swing = SWINGS.get(attacker.getUUID());
        if (swing != null) SWINGS.put(attacker.getUUID(), swing.consumed());
    }

    private static void tick(ServerTickEvent.Post event) {
        long now = event.getServer().overworld().getGameTime();
        for (Session s : new ArrayList<>(ACTIVE.values()).stream().distinct().toList()) {
            if (!valid(s)) { finish(s, 0); continue; }
            pin(s.first, s.firstAnchor, s.second); pin(s.second, s.secondAnchor, s.first);
            // A deterministic five presses/second opponent. No RNG or fabricated client input.
            if ((now - s.started) % 4 == 0) {
                int sequence = (int) (now - s.started + 1);
                if (s.first instanceof Mob) s.model = CombatClashModel.pulse(s.model, true, sequence, now, 2);
                if (s.second instanceof Mob) s.model = CombatClashModel.pulse(s.model, false, sequence, now, 2);
            }
            s.model = CombatClashModel.tick(s.model, CombatClashConfig.PULSE_STRENGTH.get());
            if (s.model.phase() != 1) { finish(s, s.model.phase()); continue; }
            pressureMovement(s);
            if (now > s.started && (now - s.started) % 8 == 0) clashSparks(s, false);
            if (now % 2 == 0) CombatClashNetwork.broadcast(s.first, payload(s, 1));
        }
        STAGGER.entrySet().removeIf(e -> e.getValue().until <= now || !e.getValue().entity.isAlive() || e.getValue().entity.isRemoved());
        COOLDOWN.entrySet().removeIf(e -> e.getValue() <= now);
        NEXT_SWING.entrySet().removeIf(e -> e.getValue() <= now);
        SWINGS.entrySet().removeIf(e -> e.getValue().impact + CombatClashConfig.WINDOW_TICKS.get() + 2 < now);
    }

    private static void pressureMovement(Session session) {
        // Positive advantage belongs to the first actor, whose forward direction is A -> B.
        // Both destinations derive from the original anchors and the same scalar: no gap drift.
        double next = CombatClashMotion.step(session.pressureOffset, session.model.advantage(),
            CombatClashConfig.PUSH_DISTANCE.get(), CombatClashConfig.PUSH_STEP.get(), candidate -> {
                Vec3 offset = session.pressureAxis.scale(candidate);
                return safeAnchors(session.first, session.second,
                    session.firstOrigin.add(offset), session.secondOrigin.add(offset));
            });
        if (next == session.pressureOffset) return;
        Vec3 offset = session.pressureAxis.scale(next);
        // The server tick is single-threaded; every floor/path/collision test above completed first.
        session.firstAnchor = session.firstOrigin.add(offset);
        session.secondAnchor = session.secondOrigin.add(offset);
        session.pressureOffset = next;
        // Small exact corrections avoid accumulating four ticks into the usual 0.05-block pin threshold.
        pin(session.first, session.firstAnchor, session.second, true);
        pin(session.second, session.secondAnchor, session.first, true);
    }

    private static void clashSparks(Session session, boolean entering) {
        Vec3 contact = session.first.getEyePosition().add(session.second.getEyePosition()).scale(.5).add(0, -.25, 0);
        double spread = entering ? .06 : .025;
        session.level.sendParticles(ParticleTypes.ELECTRIC_SPARK, contact.x, contact.y, contact.z,
                entering ? 8 : 3, spread, spread, spread, entering ? .045 : .015);
    }

    private static void finish(Session s, int phase) {
        if (ACTIVE.remove(s.first.getUUID()) != s) return;
        ACTIVE.remove(s.second.getUUID());
        if (Boolean.getBoolean("arcanum.clashVisualProbe")) {
            // Opt-in isolated fixture diagnostics only; no extra session state or normal gameplay logging.
            com.mojang.logging.LogUtils.getLogger().info(
                "ARCANUM_CLASH_QA session={} endPhase={} age={} invalid={} firstGround={} secondGround={} firstWear={}/{} secondWear={}/{}",
                s.id, phase, now(s.first) - s.started, invalidReason(s), s.first.onGround(), s.second.onGround(),
                s.firstWeapon.getDamageValue(), s.first.getMainHandItem().getDamageValue(),
                s.secondWeapon.getDamageValue(), s.second.getMainHandItem().getDamageValue());
        }
        long now = now(s.first);
        COOLDOWN.put(s.first.getUUID(), now + CombatClashConfig.COOLDOWN_TICKS.get());
        COOLDOWN.put(s.second.getUUID(), now + CombatClashConfig.COOLDOWN_TICKS.get());
        clearMobAttack(s.first); clearMobAttack(s.second);
        if (phase == 2 || phase == 3) {
            LivingEntity winner = phase == 2 ? s.first : s.second;
            LivingEntity loser = phase == 2 ? s.second : s.first;
            STAGGER.put(loser.getUUID(), new Stagger(loser, now + CombatClashConfig.STAGGER_TICKS.get()));
            Vec3 away = loser.position().subtract(winner.position()).multiply(1, 0, 1).normalize();
            loser.knockback(.8, -away.x, -away.z);
            loser.hurtMarked = true;
            ((ServerLevel) winner.level()).playSound(null, winner.blockPosition(), SoundEvents.SHIELD_BREAK, SoundSource.PLAYERS, .7f, 1.35f);
        }
        CombatClashNetwork.broadcast(s.first, payload(s, phase));
        if (s.second.level() != s.first.level() && s.second instanceof ServerPlayer p) CombatClashNetwork.send(p, payload(s, phase));
    }

    private static boolean valid(Session s) {
        return invalidReason(s) == null;
    }
    private static String invalidReason(Session s) {
        if (!enabled()) return "disabled";
        if (s.first.level() != s.level || s.second.level() != s.level) return "dimension";
        boolean firstGrounded = groundedInSession(s.first, s.firstAnchor);
        boolean secondGrounded = groundedInSession(s.second, s.secondAnchor);
        if (!firstGrounded) return "first-not-grounded";
        if (!secondGrounded) return "second-not-grounded";
        if (!eligible(s.first, firstGrounded)) return "first-ineligible";
        if (!eligible(s.second, secondGrounded)) return "second-ineligible";
        if (!sameWeapon(s.first, s.firstWeapon)) return "first-equipment";
        if (!sameWeapon(s.second, s.secondWeapon)) return "second-equipment";
        if (s.first.position().distanceToSqr(s.firstAnchor) > .64) return "first-moved";
        if (s.second.position().distanceToSqr(s.secondAnchor) > .64) return "second-moved";
        if (!s.first.hasLineOfSight(s.second) || !s.second.hasLineOfSight(s.first)) return "line-of-sight";
        return null;
    }
    private static boolean groundedInSession(LivingEntity entity, Vec3 anchor) {
        if (entity.onGround()) return true;
        // Vanilla acknowledges a position correction with onGround=false. Verify actual floor
        // contact at the locked anchor instead of trusting that transient packet flag or forcing it.
        return entity instanceof ServerPlayer && entity.position().distanceToSqr(anchor) < .0025
            && entity.getDeltaMovement().y <= .01 && entity.level().noCollision(entity)
            && floorAt(entity, entity.getX(), entity.getBoundingBox().minY, entity.getZ());
    }
    private static boolean eligible(LivingEntity entity) {
        return eligible(entity, entity.onGround());
    }
    private static boolean eligible(LivingEntity entity, boolean grounded) {
        if (!entity.isAlive() || entity.isRemoved() || entity.isSpectator() || entity.isSleeping() || entity.isPassenger()
            || entity.isVehicle() || !grounded || entity.isUsingItem() || !entity.getOffhandItem().isEmpty()
            || !WeaponStyles.clashEligibleWeapon(entity.getMainHandItem())
            || GroundSlamModule.isActive(entity)) return false;
        if (entity instanceof ServerPlayer player) return !(player instanceof FakePlayer) && CombatClashNetwork.hasSupport(player)
            && player.containerMenu == player.inventoryMenu && !player.getAbilities().flying
            && !MagicData.getPlayerMagicData(player).isCasting() && !ArmedGuardSpellEngineCompat.isBusy(player)
            && !ArmedGuardModule.isGuarding(player);
        if (!(entity instanceof Mob mob) || !entity.getType().is(HUMANOIDS)
                || !version("better_mob_combat_reimagined", "1.1.17")) return false;
        try {
            return Boolean.TRUE.equals(Class.forName("bmc_re.better_mob_combat.logic.MobCombatLogic").getMethod("isEligible", Mob.class).invoke(null, mob));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) { return false; }
    }
    private static boolean faces(LivingEntity entity, LivingEntity other) {
        Vec3 towards = other.position().subtract(entity.position()).multiply(1, 0, 1).normalize();
        Vec3 forward = Vec3.directionFromRotation(0, entity.getYRot());
        return towards.dot(forward) > .35;
    }
    private static void pin(LivingEntity entity, Vec3 anchor, LivingEntity opponent) {
        pin(entity, anchor, opponent, false);
    }
    private static void pin(LivingEntity entity, Vec3 anchor, LivingEntity opponent, boolean entering) {
        Vec3 delta = opponent.position().subtract(entity.position());
        float yaw = (float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90);
        entity.setSprinting(false);
        // BMC can start this contest at Mob.tick HEAD, before vanilla movement. Entity.move recomputes
        // onGround from a downward collision; a zero Y velocity would clear it later in this same tick.
        // Preserve native falling velocity and a small downward contact so the real floor maintains it.
        entity.setDeltaMovement(0, Math.min(-.01, entity.getDeltaMovement().y), 0);
        entity.setYRot(yaw); entity.setYHeadRot(yaw); entity.yBodyRot = yaw;
        entity.hurtMarked = true;
        if (entity instanceof Mob mob) mob.getNavigation().stop();
        if (entity.position().distanceToSqr(anchor) > (entering ? .00000001 : .0025)) {
            if (entity instanceof ServerPlayer player) player.connection.teleport(anchor.x, anchor.y, anchor.z, yaw, player.getXRot());
            else entity.setPos(anchor.x, anchor.y, anchor.z);
        }
    }
    private static boolean sameWeapon(LivingEntity entity, ItemStack weapon) {
        return entity.getOffhandItem().isEmpty() && ItemStack.isSameItemSameComponents(entity.getMainHandItem(), weapon);
    }
    private static boolean cooldown(LivingEntity entity) { return COOLDOWN.getOrDefault(entity.getUUID(), 0L) > now(entity); }
    private static boolean enabled() { return CombatClashConfig.ENABLED.get() && version("bettercombat", "2.4.0+1.21.1"); }
    private static boolean version(String mod, String expected) {
        return ModList.get().getModContainerById(mod).map(c -> c.getModInfo().getVersion().toString().equals(expected)).orElse(false);
    }
    private static long now(LivingEntity entity) { return entity.level().getGameTime(); }
    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("arcanum", path); }
    private static CombatClashStatePayload payload(Session s, int phase) {
        return new CombatClashStatePayload(s.id, s.first.getId(), s.first.getUUID(), s.second.getId(), s.second.getUUID(),
            s.level.dimension().location(), s.model.advantage(), phase == 1 ? s.model.ticksRemaining() : CombatClashConfig.STAGGER_TICKS.get(), phase);
    }
    private record Swing(long impact, long nextStart, double range, ItemStack weapon, boolean used) {
        Swing consumed() { return new Swing(impact, nextStart, range, weapon, true); }
    }
    private record Stagger(LivingEntity entity, long until) {}
    private record Anchors(Vec3 first, Vec3 second) {}
    private static final class Session {
        final int id;
        final LivingEntity first, second;
        final ServerLevel level;
        final Vec3 firstOrigin, secondOrigin, pressureAxis;
        Vec3 firstAnchor, secondAnchor;
        double pressureOffset;
        final ItemStack firstWeapon, secondWeapon;
        final long started;
        CombatClashModel.State model = CombatClashModel.start(CombatClashConfig.DURATION_TICKS.get());
        Session(int id, LivingEntity first, LivingEntity second, Anchors anchors) {
            this.id = id; this.first = first; this.second = second; level = (ServerLevel) first.level();
            firstAnchor = anchors.first; secondAnchor = anchors.second;
            firstOrigin = firstAnchor; secondOrigin = secondAnchor;
            pressureAxis = secondOrigin.subtract(firstOrigin).multiply(1, 0, 1).normalize();
            firstWeapon = first.getMainHandItem().copy(); secondWeapon = second.getMainHandItem().copy(); started = now(first);
        }
    }
    private CombatClashModule() {}
}
