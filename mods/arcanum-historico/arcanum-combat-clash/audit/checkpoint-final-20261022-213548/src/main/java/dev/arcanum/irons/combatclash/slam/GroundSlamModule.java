package dev.arcanum.irons.combatclash.slam;

import dev.arcanum.irons.armedguard.ArmedGuardModule;
import dev.arcanum.irons.armedguard.ArmedGuardSpellEngineCompat;
import dev.arcanum.irons.armedguard.ArmedGuardWeapons;
import dev.arcanum.irons.combatclash.CombatClashModule;
import io.redspace.ironsspellbooks.api.events.SpellPreCastEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Charged directional launch; only an explicit timely airborne attack looking down arms landing damage. */
public final class GroundSlamModule {
    private static final Map<UUID, Session> ACTIVE = new HashMap<>();
    private static final String READY = "arcanumGroundSlamReady";
    private static final String FEEDBACK = "arcanumGroundSlamFeedback";
    private static String lastPlungeDiagnostic = "never-received";

    public static void register(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, GroundSlamConfig.SPEC, "arcanum-ground-slam-server.toml");
        modBus.addListener(GroundSlamNetwork::register);
        NeoForge.EVENT_BUS.addListener(GroundSlamModule::tick);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, GroundSlamModule::fall);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (AttackEntityEvent e) -> {
            if (isActive(e.getEntity())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (SpellPreCastEvent e) -> {
            if (isActive(e.getEntity())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.RightClickItem e) -> {
            if (isActive(e.getEntity())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, (PlayerInteractEvent.RightClickBlock e) -> {
            if (isActive(e.getEntity())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> clear(e.getEntity()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> clear(e.getEntity()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> clear(e.getEntity()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e) -> clear(e.getEntity()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> ACTIVE.clear());
        NeoForge.EVENT_BUS.addListener((PlayerEvent.StartTracking e) -> {
            if (e.getEntity() instanceof ServerPlayer recipient && e.getTarget() instanceof ServerPlayer owner) {
                Session s = ACTIVE.get(owner.getUUID());
                if (s != null) GroundSlamNetwork.send(recipient, payload(owner, s));
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.Clone e) -> {
            // A death does not grant a second activation while the original cooldown is running.
            if (e.getOriginal().getPersistentData().contains(READY))
                e.getEntity().getPersistentData().putLong(READY, e.getOriginal().getPersistentData().getLong(READY));
        });
    }

    /** Common-side API. Client poses use GroundSlamClient instead of reading this map. */
    public static boolean isActive(LivingEntity entity) {
        return entity != null && !entity.level().isClientSide() && ACTIVE.containsKey(entity.getUUID());
    }

    public static int phase(LivingEntity entity) {
        Session s = entity == null || entity.level().isClientSide() ? null : ACTIVE.get(entity.getUUID());
        return s == null ? GroundSlamModel.IDLE : s.model.phase();
    }
    public static GroundSlamImpactKind impactKind(LivingEntity entity) {
        Session s = entity == null || entity.level().isClientSide() ? null : ACTIVE.get(entity.getUUID());
        return s == null ? null : s.impactKind;
    }

    static void charge(ServerPlayer player, GroundSlamChargePayload input) {
        if (input.action() < 0 || input.action() > 2 || Math.abs(input.forward()) > 1 || Math.abs(input.strafe()) > 1) return;
        Session current = ACTIVE.get(player.getUUID());
        if (input.action() == 0) {
            if (current != null && current.model.phase() == GroundSlamModel.CHARGING) clear(player);
            return;
        }
        if (input.action() == 2) {
            if (current != null && current.model.phase() == GroundSlamModel.CHARGING) release(player, current, input);
            return;
        }
        if (current != null) {
            if (current.model.phase() == GroundSlamModel.CHARGING) current.leaseUntil = player.serverLevel().getGameTime() + 15;
            return;
        }
        if (!GroundSlamConfig.ENABLED.get() || !eligible(player) || !grounded(player)) return;
        long now = player.server.overworld().getGameTime();
        long ready = player.getPersistentData().getLong(READY);
        if (now < ready) {
            // One message per second even if an altered client floods activation requests.
            if (now >= player.getPersistentData().getLong(FEEDBACK)) {
                player.displayClientMessage(Component.translatable("arcanum.ground_slam.cooldown", (ready - now + 19) / 20), true);
                player.getPersistentData().putLong(FEEDBACK, now + 20);
            }
            return;
        }
        Session session = new Session(player);
        ACTIVE.put(player.getUUID(), session);
        GroundSlamNetwork.broadcast(player, payload(player, session));
    }

    private static void release(ServerPlayer player, Session s, GroundSlamChargePayload input) {
        long now = player.serverLevel().getGameTime();
        int held = (int) Math.min(240, now - s.chargeStarted);
        if (!GroundSlamConfig.ENABLED.get() || !eligible(player) || !grounded(player) || now > s.leaseUntil
                || held < GroundSlamConfig.CHARGE_MIN_TICKS.get() || held > GroundSlamConfig.CHARGE_MAX_HOLD_TICKS.get() || !sameEquipment(player, s)
                || !player.level().noCollision(player, player.getBoundingBox().move(0, .8, 0))) { clear(player); return; }
        GroundSlamModel.Launch launch = GroundSlamModel.launch(held, GroundSlamConfig.CHARGE_MIN_TICKS.get(),
                Math.max(GroundSlamConfig.CHARGE_FULL_TICKS.get(), GroundSlamConfig.CHARGE_MIN_TICKS.get() + 1),
                player.getYRot(), player.getXRot(), input.forward(), input.strafe());
        s.model = GroundSlamModel.State.begin(); s.start = player.position(); s.lastPosition = s.start;
        s.launchedAt = now;
        player.getPersistentData().putLong(READY, player.server.overworld().getGameTime() + GroundSlamConfig.COOLDOWN.get());
        player.resetAttackStrengthTicker();
        player.setSprinting(false);
        player.setDeltaMovement(launch.x(), launch.y(), launch.z());
        player.hurtMarked = true;
        player.fallDistance = 0;
        GroundSlamNetwork.broadcast(player, payload(player, s));
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, .55f, .7f);
    }

    /** Plunge intent must be new, airborne, in the server's launch window, and genuinely looking down. */
    static void request(ServerPlayer player) {
        Session s = ACTIVE.get(player.getUUID());
        String rejected = s == null ? "no-session" : !eligible(player) ? "ineligible" : !sameEquipment(player, s) ? "equipment"
                : grounded(player) ? "grounded" : player.serverLevel().getGameTime() - s.launchedAt > GroundSlamConfig.PLUNGE_WINDOW_TICKS.get()
                ? "launch-window" : !GroundSlamModel.canPlunge(s.model, GroundSlamConfig.PLUNGE_WINDOW_TICKS.get(),
                    player.getXRot(), GroundSlamConfig.PLUNGE_MIN_PITCH.get()) ? "phase-age-airborne-pitch" : null;
        diagnosticPlunge(player, s, rejected == null ? "accepted" : rejected);
        if (rejected != null) return;
        s.model = GroundSlamModel.plunge(s.model);
        s.attackYaw = player.getYRot();
        Vec3 motion = player.getDeltaMovement();
        player.setDeltaMovement(motion.x * .30, -1.08, motion.z * .30); player.hurtMarked = true;
        GroundSlamNetwork.broadcast(player, payload(player, s));
    }
    /** Read-only request receipt; logging and state are populated only with the isolated probe property. */
    public static String diagnosticLastPlunge() { return lastPlungeDiagnostic; }
    private static void diagnosticPlunge(ServerPlayer p, Session s, String result) {
        if (!Boolean.getBoolean("arcanum.clashVisualProbe")) return;
        lastPlungeDiagnostic = "tick=" + p.serverLevel().getGameTime() + " result=" + result + " phase=" + (s == null ? -1 : s.model.phase())
                + " age=" + (s == null ? -1 : s.model.age()) + " airborne=" + (s != null && s.model.airborne())
                + " launchAge=" + (s == null ? -1 : p.serverLevel().getGameTime() - s.launchedAt)
                + " window=" + GroundSlamConfig.PLUNGE_WINDOW_TICKS.get() + " pitch=" + p.getXRot()
                + " grounded=" + grounded(p) + " eligible=" + eligible(p)
                + " impactKind=" + (s == null ? "none" : s.impactKind);
        com.mojang.logging.LogUtils.getLogger().info("ARCANUM_SLAM_SERVER_INTENT {}", lastPlungeDiagnostic);
    }

    private static boolean eligible(ServerPlayer p) {
        return !(p instanceof FakePlayer) && p.isAlive() && !p.isSpectator() && !p.isSleeping()
                && !p.isPassenger() && !p.isFallFlying() && !p.getAbilities().flying && !p.onClimbable()
                && !p.isInWaterOrBubble() && !p.isInLava() && !p.hasEffect(MobEffects.LEVITATION)
                && !p.hasEffect(MobEffects.SLOW_FALLING) && !p.isUsingItem()
                && p.containerMenu == p.inventoryMenu && !MagicData.getPlayerMagicData(p).isCasting()
                && !ArmedGuardSpellEngineCompat.isBusy(p)
                && !CombatClashModule.isLocked(p) && !CombatClashModule.isStaggered(p)
                && Float.isFinite(p.getYRot()) && Float.isFinite(p.getXRot())
                && GroundSlamWeapons.eligible(p);
    }

    private static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Session s = ACTIVE.get(player.getUUID());
        if (s == null) return;
        if (!GroundSlamConfig.ENABLED.get() || !eligible(player) || !s.dimension.equals(player.level().dimension().location())
                || !sameEquipment(player, s)
                || !withinFlight(player, s)) {
            clear(player);
            return;
        }
        if (s.model.phase() == GroundSlamModel.CHARGING && (!grounded(player)
                || player.serverLevel().getGameTime() > s.leaseUntil
                || player.serverLevel().getGameTime() - s.chargeStarted > GroundSlamConfig.CHARGE_MAX_HOLD_TICKS.get())) {
            clear(player); return;
        }
        int oldPhase = s.model.phase();
        GroundSlamModel.Step step = GroundSlamModel.tick(s.model, grounded(player), player.getDeltaMovement().y,
                s.impactKind.recoveryTicks());
        s.model = step.state();
        if (s.model.phase() == GroundSlamModel.IDLE) { clear(player); return; }
        if (step.impact()) {
            player.fallDistance = 0;
            impact(player, s);
            player.resetAttackStrengthTicker();
        }
        if (oldPhase != s.model.phase() || s.model.age() % 5 == 0)
            GroundSlamNetwork.broadcast(player, payload(player, s));
    }

    private static boolean withinFlight(ServerPlayer p, Session s) {
        Vec3 d = p.position().subtract(s.start);
        // Stepping over a cliff cancels the skill. This is not a long-fall immunity ability.
        return d.horizontalDistanceSqr() <= (s.model.phase() == GroundSlamModel.CHARGING ? 9 : 256)
                && d.y >= -5.5 && d.y <= 8 && p.position().distanceToSqr(s.lastPosition) <= 64
                && updateLastPosition(p, s);
    }
    private static boolean sameEquipment(ServerPlayer p, Session s) {
        return ArmedGuardWeapons.sameWeaponIgnoringWear(s.mainHand, p.getMainHandItem())
                && ItemStack.isSameItemSameComponents(s.offHand, p.getOffhandItem())
                && GroundSlamWeapons.kind(p.getMainHandItem()) == s.impactKind;
    }
    private static boolean updateLastPosition(ServerPlayer p, Session s) { s.lastPosition = p.position(); return true; }
    private static boolean grounded(ServerPlayer p) {
        // onGround arrives in vanilla movement packets; verify block support before trusting an impact.
        return p.onGround() && p.serverLevel().getBlockCollisions(p, p.getBoundingBox().move(0, -.08, 0)).iterator().hasNext();
    }

    private static void fall(LivingFallEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Session s = ACTIVE.get(p.getUUID());
        if (s != null && (s.model.phase() == GroundSlamModel.RISING || s.model.phase() == GroundSlamModel.PLUNGE)
                && s.model.age() <= GroundSlamModel.MAX_AIR_TICKS
                && s.model.airborne() && Math.abs(p.getY() - s.start.y) <= 5.5
                && p.position().subtract(s.start).horizontalDistanceSqr() <= 256)
            event.setCanceled(true);
    }

    private static boolean validTarget(ServerPlayer owner, LivingEntity target) {
        if (target == owner || !target.isAlive() || target.isInvulnerable() || target.isAlliedTo(owner) || owner.isAlliedTo(target)) return false;
        if (target instanceof OwnableEntity owned) {
            LivingEntity master = owned.getOwner();
            if (owner.getUUID().equals(owned.getOwnerUUID()) || master != null
                    && (master.isAlliedTo(owner) || owner.isAlliedTo(master))) return false;
        }
        if (target instanceof Player player)
            return GroundSlamConfig.PVP.get() && owner.server.isPvpAllowed() && !player.isSpectator()
                    && !player.isCreative() && owner.canHarmPlayer(player);
        // Do not damage peaceful animals or neutral villagers caught in the visual ring.
        return target instanceof Monster || target instanceof Mob mob && mob.getTarget() == owner;
    }

    private static void impact(ServerPlayer player, Session s) {
        double radius = s.impactKind == GroundSlamImpactKind.DESCENDING_CUT
                ? Math.min(s.radius, GroundSlamWeapons.cutRange(player, GroundSlamConfig.CUT_RANGE.get())) : s.radius;
        var level = player.serverLevel();
        double damage = Math.min(GroundSlamConfig.DAMAGE_CAP.get(), Math.max(1, s.attackDamage * GroundSlamConfig.DAMAGE_MULTIPLIER.get()));
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(radius, 1.5, radius))) {
            Vec3 offset = target.position().subtract(player.position());
            double distance = offset.horizontalDistance();
            if (!validTarget(player, target) || Math.abs(offset.y) > 1.75 || !player.hasLineOfSight(target)) continue;
            if (s.impactKind == GroundSlamImpactKind.DESCENDING_CUT
                    && !GroundSlamModel.withinCutArc(offset.x, offset.z, s.attackYaw, GroundSlamConfig.CUT_ARC.get())) continue;
            double strength = GroundSlamModel.falloff(distance, radius);
            if (strength <= 0) continue;
            // hurt() retains normal armor, resistance, death handling and protection-event cancellation.
            if (target.hurt(player.damageSources().playerAttack(player), (float) (damage * strength))) {
                double dx = offset.x, dz = offset.z;
                if (dx * dx + dz * dz < .001) { dx = player.getLookAngle().x; dz = player.getLookAngle().z; }
                double force = s.impactKind == GroundSlamImpactKind.DESCENDING_CUT ? .35
                        : s.impactKind == GroundSlamImpactKind.GROUND_PUNCH ? .60 : .85;
                target.knockback(force * strength, -dx, -dz);
                target.hurtMarked = true;
            }
        }
        if (s.impactKind == GroundSlamImpactKind.DESCENDING_CUT)
            level.playSound(null, player.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, .8f, .9f);
        else if (s.impactKind == GroundSlamImpactKind.GROUND_PUNCH)
            level.playSound(null, player.blockPosition(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, .9f, .65f);
        else level.playSound(null, player.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, .8f, 1.35f);
        GroundSlamNetwork.broadcast(player, new GroundSlamImpactPayload(level.dimension().location(), player.getX(), player.getY(),
                player.getZ(), (float) radius, level.random.nextLong(), s.impactKind, s.attackYaw));
    }

    private static GroundSlamStatePayload payload(ServerPlayer owner, Session state) {
        return new GroundSlamStatePayload(owner.getUUID(), owner.level().dimension().location(), state.model.phase(), state.model.phaseAge(), state.impactKind);
    }
    private static void clear(LivingEntity entity) {
        Session removed = ACTIVE.remove(entity.getUUID());
        if (removed != null && entity instanceof ServerPlayer player)
            GroundSlamNetwork.broadcast(player, new GroundSlamStatePayload(player.getUUID(), player.level().dimension().location(), 0, 0, removed.impactKind));
    }
    private static final class Session {
        GroundSlamModel.State model = GroundSlamModel.State.charge();
        final ResourceLocation dimension;
        Vec3 start;
        Vec3 lastPosition;
        final long chargeStarted;
        long leaseUntil, launchedAt = -1;
        final ItemStack mainHand, offHand;
        final double attackDamage;
        final GroundSlamImpactKind impactKind;
        final double radius;
        float attackYaw;
        Session(ServerPlayer p) {
            dimension = p.level().dimension().location(); start = p.position(); lastPosition = start;
            chargeStarted = p.serverLevel().getGameTime(); leaseUntil = chargeStarted + 15;
            mainHand = p.getMainHandItem().copy(); offHand = p.getOffhandItem().copy();
            impactKind = GroundSlamWeapons.kind(mainHand);
            radius = switch (impactKind) {
                case DESCENDING_CUT -> GroundSlamWeapons.cutRange(p, GroundSlamConfig.CUT_RANGE.get());
                case GROUND_PUNCH -> GroundSlamConfig.PUNCH_RADIUS.get();
                case GROUND_SLAM -> GroundSlamConfig.RADIUS.get();
            };
            attackYaw = p.getYRot();
            double raw = p.getAttributeValue(Attributes.ATTACK_DAMAGE);
            attackDamage = Double.isFinite(raw) ? Math.clamp(raw, 0, 1000) : 0;
        }
    }
    private GroundSlamModule() {}
}
