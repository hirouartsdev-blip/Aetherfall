package dev.arcanum.visualbridge.server;

import com.hollingsworth.arsnouveau.api.event.EffectResolveEvent;
import com.hollingsworth.arsnouveau.api.spell.SpellResolver;
import com.hollingsworth.arsnouveau.api.util.BlockUtil;
import com.hollingsworth.arsnouveau.common.entity.EntityProjectileSpell;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectIgnite;
import dev.arcanum.visualbridge.common.spell.HurricaneFireRules;
import dev.arcanum.visualbridge.network.TornadoStatePayload;
import dev.arcanum.visualbridge.physics.SableVortexAdapter;
import dev.arcanum.visualbridge.visual.ElementalStyle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.GameRules;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Server-owned general wind field. Ars owns its casting, modifiers and mana cost. */
public final class TornadoController {
    private static final double TRACK_DISTANCE_SQUARED = 128 * 128;
    private static final Map<Integer, Tornado> ACTIVE = new ConcurrentHashMap<>();
    private static final AtomicInteger NEXT_ID = new AtomicInteger();
    private static boolean registered;
    private static volatile long spawnedCount, livingImpulses, looseImpulses, releasedEntities, absorbedFireProjectiles;
    private static volatile double lastSpawnRadius;
    private static volatile int lastSpawnDurationTicks;

    private TornadoController() {}

    public static void register() {
        if (registered) return;
        NeoForge.EVENT_BUS.register(TornadoController.class);
        registered = true;
    }

    /** Centre is the requested base, not the centre of the column. Call on the server thread. */
    public static boolean spawn(ServerLevel level, LivingEntity caster, Vec3 center,
                                double power, double radius, int durationTicks) {
        return spawn(level, caster, center, power, radius, 8 + radius, durationTicks);
    }

    public static boolean spawn(ServerLevel level, LivingEntity caster, Vec3 center,
                                double power, double radius, double height, int durationTicks) {
        return spawnPath(level, caster, center, center, 0, 0, power, radius, height, durationTicks, 0, -1, null);
    }

    public static boolean spawn(ServerLevel level, LivingEntity caster, Vec3 center, int elements,
                                int fireDurationTicks, SpellResolver sourceResolver,
                                double power, double radius, double height, int durationTicks) {
        return spawnPath(level, caster, center, center, 0, elements, power, radius, height, durationTicks,
                fireDurationTicks, -1, sourceResolver);
    }

    /** Launches one growing field from its caster toward a resolved point. */
    public static boolean spawnTraveling(ServerLevel level, LivingEntity caster, Vec3 origin, Vec3 destination,
                                         int travelTicks, int elements, double power, double radius,
                                         double height, int durationTicks) {
        return spawnPath(level, caster, origin, destination, travelTicks, elements,
                power, radius, height, durationTicks, 0, -1, null);
    }

    public static boolean spawnTraveling(ServerLevel level, LivingEntity caster, Vec3 origin, Vec3 destination,
                                         int travelTicks, int elements, int fireDurationTicks,
                                         SpellResolver sourceResolver, double power, double radius,
                                         double height, int durationTicks) {
        return spawnPath(level, caster, origin, destination, travelTicks, elements,
                power, radius, height, durationTicks, fireDurationTicks, -1, sourceResolver);
    }

    /** Starts a projectile hurricane before it reaches a target. */
    public static boolean launchForward(ServerLevel level, LivingEntity caster, Vec3 origin, Vec3 direction,
                                        double distance, int travelTicks, int elements, double power,
                                        double radius, double height, int durationTicks) {
        if (!finite(direction) || direction.lengthSqr() < 1.0e-8 || !Double.isFinite(distance) || distance <= 0) return false;
        return spawnTraveling(level, caster, origin, origin.add(direction.normalize().scale(distance)),
                travelTicks, elements, power, radius, height, durationTicks);
    }

    public static boolean launchForward(ServerLevel level, LivingEntity caster, Vec3 origin, Vec3 direction,
                                        double distance, int travelTicks, int elements, int fireDurationTicks,
                                        int launchProjectileId, SpellResolver sourceResolver, double power,
                                        double radius, double height, int durationTicks) {
        if (!finite(direction) || direction.lengthSqr() < 1.0e-8 || !Double.isFinite(distance) || distance <= 0) return false;
        return spawnPath(level, caster, origin, origin.add(direction.normalize().scale(distance)), travelTicks,
                elements, power, radius, height, durationTicks, fireDurationTicks, launchProjectileId, sourceResolver);
    }

    private static boolean spawnPath(ServerLevel level, LivingEntity caster, Vec3 origin, Vec3 destination,
                                     int travelTicks, int elements, double power, double radius,
                                     double height, int durationTicks, int fireDurationTicks,
                                     int launchProjectileId, SpellResolver sourceResolver) {
        if (level == null || caster == null || origin == null || destination == null || !caster.isAlive()
                || caster.isRemoved() || caster.isSpectator() || caster.level() != level
                || !finite(origin) || !finite(destination) || !Double.isFinite(power) || !Double.isFinite(radius)
                || !Double.isFinite(height) || height <= 0 || power <= 0 || radius <= 0 || durationTicks <= 0
                || ACTIVE.size() >= HurricaneConfig.MAX_ACTIVE.get()) return false;
        int owned = 0;
        for (Tornado tornado : ACTIVE.values()) if (tornado.caster.getUUID().equals(caster.getUUID())) owned++;
        if (owned >= HurricaneConfig.MAX_PER_CASTER.get()) return false;
        origin = worldPoint(level, origin);
        destination = worldPoint(level, destination);
        if (!validPoint(level, origin) || !validPoint(level, destination)) return false;
        Vec3 start = groundBase(level, caster, origin);
        Vec3 end = groundBase(level, caster, destination);
        double safeRadius = clamp(radius, 1, 24);
        int safeDuration = Math.clamp(durationTicks, 20, 2400);
        int safeTravelTicks = Math.clamp(travelTicks, 0, 80);
        Tornado tornado = new Tornado(NEXT_ID.incrementAndGet(), level, caster, start, end,
                clamp(power, 0.25, 4), safeRadius, clamp(height, 3, 48),
                level.getGameTime(), safeDuration, safeTravelTicks, elements,
                Math.max(0, fireDurationTicks), launchProjectileId, sourceResolver);
        ACTIVE.put(tornado.id, tornado);
        spawnedCount++;
        lastSpawnRadius = safeRadius;
        lastSpawnDurationTicks = safeDuration;
        sendState(tornado, true);
        return true;
    }

    private static boolean validPoint(ServerLevel level, Vec3 point) {
        return finite(point) && Math.abs(point.x) <= 29_999_984 && Math.abs(point.z) <= 29_999_984
                && point.y >= level.getMinBuildHeight() && point.y <= level.getMaxBuildHeight()
                && level.hasChunkAt(BlockPos.containing(point));
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        for (Tornado tornado : new ArrayList<>(ACTIVE.values())) {
            if (tornado.level.getServer() != event.getServer()) continue;
            long age = tornado.level.getGameTime() - tornado.born;
            if (!valid(tornado) || age >= tornado.duration || age < 0) {
                if (valid(tornado) && age >= tornado.duration) release(tornado);
                remove(tornado);
                continue;
            }
            Field field = snapshot(tornado);
            if (field.radius > 0) affectLiving(field);
            if ((field.elements & dev.arcanum.visualbridge.visual.ElementalStyle.FIRE) != 0) igniteWoodAlongPath(tornado, field);
            if (tornado.travelTicks > age && age % 2 == 0 || age % 10 == 0) sendState(tornado, true);
        }
    }

    /** A recognized Ars Ignite projectile can charge one nearby wind field into fire, without creating another field. */
    @SubscribeEvent
    public static void absorbFireProjectile(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof EntityProjectileSpell projectile)
                || !(projectile.level() instanceof ServerLevel level) || projectile.resolver() == null
                || projectile.resolver().spell == null || projectile.isRemoved()) return;
        Vec3 from = projectile.position();
        Vec3 to = from.add(projectile.getDeltaMovement());
        Tornado candidate = null;
        for (Tornado tornado : ACTIVE.values()) {
            if (tornado.level != level || tornado.hasFire()
                    || !HurricaneFireRules.mayAbsorb(false, true, projectile.getId(), tornado.launchProjectileId)) continue;
            Field field = snapshot(tornado);
            if (HurricaneFireRules.segmentCrossesColumn(from.x, from.y, from.z, to.x, to.y, to.z,
                    field.center.x, field.center.y, field.center.z, field.radius, field.height)) {
                candidate = tornado;
                break;
            }
        }
        if (candidate == null) return;
        HurricaneSpellProfile profile = HurricaneSpellProfile.from(projectile.resolver().spell,
                projectile.resolver().spellContext.getUnwrappedCaster(), level, projectile.resolver().spellContext);
        if (!profile.hasIgnite() || !HurricaneFireRules.mayAbsorb(candidate.hasFire(), profile.hasIgnite(),
                projectile.getId(), candidate.launchProjectileId)) return;
        candidate.addFire(profile.fireDurationTicks());
        sendState(candidate, true);
        projectile.discard();
        absorbedFireProjectiles++;
    }

    /** Keep the same server-owned hurricane and reuse the source Ars resolver to bind its elements. */
    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public static void composeIgnite(EffectResolveEvent.Pre event) {
        if (event.isCanceled() || event.resolveEffect != EffectIgnite.INSTANCE || !(event.world instanceof ServerLevel)
                || event.resolver == null || event.spell == null || event.context == null) return;
        boolean hasHurricane = false;
        for (int index = 0; index < event.spell.size(); index++)
            if (event.spell.get(index) == dev.arcanum.visualbridge.common.spell.EffectHurricane.INSTANCE) {
                hasHurricane = true; break;
            }
        if (!hasHurricane) return;
        if (applyFireLayer(event.resolver, HurricaneSpellProfile.igniteDurationTicks(event.spellStats)))
            event.setCanceled(true);
    }

    private static boolean applyFireLayer(SpellResolver resolver, int fireDurationTicks) {
        for (Tornado tornado : ACTIVE.values()) {
            if (!sameCast(tornado.sourceResolver, resolver)) continue;
            tornado.addFire(fireDurationTicks);
            sendState(tornado, true);
            return true;
        }
        return false;
    }

    private static void igniteWoodAlongPath(Tornado tornado, Field field) {
        if (HurricaneConfig.MAX_FIRE_TRAIL_BLOCKS.get() <= tornado.fireTrailBlocks
                || !tornado.level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) return;
        long now = tornado.level.getGameTime();
        if (!HurricaneFireRules.fireTrailReady(now, tornado.lastFireTrailAttempt,
                HurricaneConfig.FIRE_TRAIL_INTERVAL.get())) return;
        tornado.lastFireTrailAttempt = now;
        int ring = Math.max(1, (int) Math.floor(field.radius * 0.65));
        int slot = tornado.fireTrailChecks++ % 8;
        int[][] offsets = {{ring, 0}, {ring, ring}, {0, ring}, {-ring, ring},
                {-ring, 0}, {-ring, -ring}, {0, -ring}, {ring, -ring}};
        BlockPos firePos = BlockPos.containing(field.center.x + offsets[slot][0], field.center.y + 0.02,
                field.center.z + offsets[slot][1]);
        if (!tornado.level.hasChunkAt(firePos)) return;
        BlockPos support = firePos.below();
        var supportState = tornado.level.getBlockState(support);
        if (!supportState.is(BlockTags.PLANKS) && !supportState.is(BlockTags.LOGS)) return;
        if (tornado.fireTrailPositions.contains(firePos) || !tornado.level.getBlockState(firePos).canBeReplaced()
                || !BaseFireBlock.canBePlacedAt(tornado.level, firePos, Direction.UP)
                || !BlockUtil.destroyRespectsClaim(tornado.caster, tornado.level, firePos)) return;
        var fire = BaseFireBlock.getState(tornado.level, firePos);
        if (tornado.level.setBlockAndUpdate(firePos, fire)) {
            tornado.level.updateNeighborsAt(firePos, fire.getBlock());
            tornado.fireTrailPositions.add(firePos.immutable());
            tornado.fireTrailBlocks++;
        }
    }

    private static void affectLiving(Field field) {
        AABB bounds = new AABB(field.center.x - field.radius, field.center.y,
                field.center.z - field.radius, field.center.x + field.radius,
                field.center.y + field.height, field.center.z + field.radius);
        int checked = 0;
        for (Entity target : field.level.getEntities((Entity) null, bounds,
                entity -> entity instanceof LivingEntity || entity instanceof ItemEntity || entity instanceof FallingBlockEntity)) {
            if (++checked > HurricaneConfig.MAX_ENTITIES.get()) break;
            if (target == field.caster || !target.isAlive() || target.isRemoved()
                    || target.isSpectator() || target.isPassenger()
                    || target instanceof ServerPlayer player && player.isCreative() && player.getAbilities().flying) continue;
            Vec3 point = target.getBoundingBox().getCenter();
            if (recentlyReleased(field, target.getUUID())) continue;
            Vec3 current = target.getDeltaMovement();
            if (!finite(current)) continue;
            boolean unobstructed = visible(field, point);
            if (unobstructed && target instanceof LivingEntity living) applyFirePulse(field, living, point);
            if (unobstructed && readyForTopRelease(field, target.getUUID(), point)) {
                throwOut(field, target, point);
                continue;
            }
            Vec3 change = nativeAcceleration(field, target, point, current);
            if (!finite(change) || change.lengthSqr() < 1.0e-10 || !unobstructed) continue;
            target.push(change.x, change.y, change.z);
            target.hasImpulse = true;
            target.hurtMarked = true;
            if (target instanceof LivingEntity) livingImpulses++; else looseImpulses++;
            if (target instanceof LivingEntity) observeWork(field, target.getUUID(), point);
        }
    }

    private static void applyFirePulse(Field field, LivingEntity target, Vec3 point) {
        Tornado tornado = ACTIVE.get(field.id);
        if (tornado == null || tornado.fireDurationTicks <= 0
                || !HurricaneFireRules.insideColumn(point.x, point.y, point.z, field.center.x, field.center.y,
                field.center.z, field.radius, field.height)) return;
        long now = field.level.getGameTime();
        Long last = tornado.firePulses.get(target.getUUID());
        if (last != null && !HurricaneFireRules.pulseReady(now, last, HurricaneConfig.FIRE_PULSE_INTERVAL.get())) return;
        tornado.firePulses.put(target.getUUID(), now);
        if (!target.fireImmune()) target.setRemainingFireTicks(Math.max(0, tornado.fireDurationTicks));
        if (tornado.firePulses.size() > 256) tornado.firePulses.entrySet().removeIf(entry -> now - entry.getValue() > 200);
    }

    /** Air drag toward an orbit, not an additive centrifuge. Only our bounded acceleration is applied. */
    private static Vec3 nativeAcceleration(Field field, Entity target, Vec3 point, Vec3 velocity) {
        double y = point.y - field.center.y;
        if (y < -0.15 || y > field.height || field.radius <= 0) return Vec3.ZERO;
        double fraction = clamp(y / field.height, 0, 1);
        double localRadius = field.radius * (0.45 + 0.55 * fraction);
        double x = point.x - field.center.x, z = point.z - field.center.z;
        double radial = Math.hypot(x, z), q = radial / localRadius;
        if (q >= 1) return Vec3.ZERO;
        // The outer fifth is permeable. Ordinary momentum/dashes/counter-wind are never clamped away.
        double edge = clamp((1 - q) / 0.22, 0, 1);
        double response = clamp(field.power * HurricaneConfig.NATIVE_CAPACITY.get() / effectiveWeight(target), 0.03, 1.4);
        double coupling = Math.min(0.42, (0.16 + field.power * 0.05) * response) * edge;
        double phase = field.level.getGameTime() * 0.045 + target.getId() * 0.73;
        double nx = radial > 0.2 ? x / radial : Math.cos(phase);
        double nz = radial > 0.2 ? z / radial : Math.sin(phase);
        double top = clamp((fraction - 0.70) / 0.25, 0, 1);
        double inward = (0.18 + 0.10 * field.power) * HurricaneConfig.ATTRACTION.get()
                * (q - 0.22) * (1 - 0.75 * top);
        double tangent = (0.22 + 0.08 * Math.sqrt(field.power)) * HurricaneConfig.ROTATION.get() * (0.35 + 0.65 * q);
        double up = clamp((field.height * 0.98 - y) * 0.10, -0.18,
                (0.11 + 0.055 * field.power) * HurricaneConfig.LIFT.get()) * Math.min(1, response);
        double gravity = target.isNoGravity() ? 0 : target instanceof LivingEntity living
                ? living.getAttributeValue(Attributes.GRAVITY) : 0.04;
        Vec3 acceleration = new Vec3(((-nx * inward - nz * tangent) - velocity.x) * coupling,
                (up - velocity.y) * coupling + gravity * Math.min(1, response) * edge,
                ((-nz * inward + nx * tangent) - velocity.z) * coupling);
        double cap = HurricaneConfig.MAX_ACCELERATION.get();
        return acceleration.lengthSqr() > cap * cap ? acceleration.normalize().scale(cap) : acceleration;
    }

    /** Minecraft mobs have no mass field. Volume/resistance is an explicit, bounded weight proxy. */
    public static double effectiveWeight(Entity target) {
        if (target instanceof ItemEntity item) {
            double unit = item.getItem().getItem() instanceof BlockItem block ? blockWeight(block.getBlock()) : 0.08;
            return Math.max(0.15, unit * item.getItem().getCount());
        }
        if (target instanceof FallingBlockEntity falling) return blockWeight(falling.getBlockState().getBlock());
        AABB box = target.getBoundingBox();
        double volume = box.getXsize() * box.getYsize() * box.getZsize() / 0.648;
        double resistance = target instanceof LivingEntity living ? living.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) : 0;
        return clamp(volume * (1 + 3 * resistance), 0.15, 10000);
    }

    private static double blockWeight(Block block) {
        if (block == Blocks.IRON_BLOCK || block == Blocks.GOLD_BLOCK || block == Blocks.NETHERITE_BLOCK || block == Blocks.ANVIL) return 4;
        if (block == Blocks.OBSIDIAN || block == Blocks.CRYING_OBSIDIAN) return 3;
        if (block.defaultBlockState().is(BlockTags.PLANKS) || block.defaultBlockState().is(BlockTags.LOGS)) return 0.4;
        return 1.2;
    }

    public static boolean recentlyReleased(Field field, UUID target) {
        Tornado tornado = ACTIVE.get(field.id);
        return tornado != null && tornado.releaseUntil.getOrDefault(target, 0L) > field.level.getGameTime();
    }

    /** Shared by native targets and actual Sable bodies; timing uses world ticks, not physics substeps. */
    public static boolean readyForTopRelease(Field field, UUID target, Vec3 point) {
        Tornado tornado = ACTIVE.get(field.id);
        if (tornado == null || recentlyReleased(field, target) || !finite(point)) return false;
        long now = field.level.getGameTime();
        double radial = Math.hypot(point.x - field.center.x, point.z - field.center.z);
        if (point.y < field.center.y + field.height * HurricaneConfig.TOP_RELEASE_HEIGHT.get()
                || point.y > field.center.y + field.height + 1 || radial > field.radius) {
            tornado.topEntered.remove(target); return false;
        }
        if (!tornado.topEntered.containsKey(target) && tornado.topEntered.size() >= 256) return false;
        long entered = tornado.topEntered.computeIfAbsent(target, ignored -> now);
        if (now - entered < HurricaneConfig.TOP_DWELL.get()) return false;
        tornado.topEntered.remove(target);
        tornado.releaseUntil.entrySet().removeIf(entry -> entry.getValue() <= now);
        if (tornado.releaseUntil.size() >= 256) return false;
        tornado.releaseUntil.put(target, now + 60);
        return true;
    }

    private static void throwOut(Field field, Entity target, Vec3 point) {
        double dx = point.x - field.center.x, dz = point.z - field.center.z, r = Math.hypot(dx, dz);
        double phase = target.getId() * 0.73;
        double nx = r > 0.2 ? dx / r : Math.cos(phase), nz = r > 0.2 ? dz / r : Math.sin(phase);
        double response = clamp(field.power * HurricaneConfig.NATIVE_CAPACITY.get() / effectiveWeight(target), 0, 1);
        double strength = Math.min(1.25, 0.7 * Math.sqrt(field.power)) * response;
        target.push((nx - nz * 0.45) * strength, 0.30 * response, (nz + nx * 0.45) * strength);
        target.hasImpulse = true; target.hurtMarked = true; releasedEntities++;
    }

    /** Natural expiry also releases remaining upper targets. Logout/death/unload never launches anything. */
    private static void release(Tornado tornado) {
        Field field = snapshot(tornado);
        AABB bounds = new AABB(field.center.x - field.radius, field.center.y + field.height * 0.65,
                field.center.z - field.radius, field.center.x + field.radius,
                field.center.y + field.height + 1, field.center.z + field.radius);
        int affected = 0;
        for (Entity target : field.level.getEntities((Entity) null, bounds,
                entity -> entity instanceof LivingEntity || entity instanceof ItemEntity || entity instanceof FallingBlockEntity)) {
            if (++affected > HurricaneConfig.MAX_ENTITIES.get()) break;
            if (target == field.caster || !target.isAlive() || target.isPassenger() || target.isSpectator()) continue;
            Vec3 point = target.getBoundingBox().getCenter();
            double x = point.x - field.center.x, z = point.z - field.center.z, r = Math.hypot(x, z);
            if (r > field.radius || recentlyReleased(field, target.getUUID()) || !visible(field, point)) continue;
            throwOut(field, target, point);
        }
        if (ModList.get().isLoaded("sable")) SableVortexAdapter.release(field);
    }

    /** Credit actual displacement after sustained influence, with per-cast and persistent victim limits. */
    public static void observeWork(Field field, UUID target, Vec3 position) {
        Tornado tornado = ACTIVE.get(field.id);
        if (tornado == null || !(tornado.caster instanceof ServerPlayer player) || !finite(position)
                || tornado.credits >= 8 || tornado.credited.contains(target)) return;
        if (!tornado.workStart.containsKey(target) && tornado.workStart.size() >= 256) return;
        Work start = tornado.workStart.computeIfAbsent(target, ignored -> new Work(position, tornado.level.getGameTime()));
        if (tornado.level.getGameTime() - start.tick < 40 || position.distanceToSqr(start.position) < 4) return;
        tornado.credited.add(target);
        if (HurricaneMastery.get(tornado.level.getServer()).credit(player, target,
                tornado.level.getServer().overworld().getGameTime())) tornado.credits++;
    }
    private record Work(Vec3 position, long tick) {}

    /** Dimensionless inward, counter-clockwise tangential and upward wind, shared with Sable. */
    public static Vec3 sample(Field field, Vec3 point) {
        if (!finite(point) || !(field.radius > 0) || !(field.height > 0)) return Vec3.ZERO;
        double y = point.y - field.center.y;
        // A small collision skin includes the hull directly under the chosen ground surface.
        if (y < -0.15 || y > field.height) return Vec3.ZERO;
        double fraction = Math.max(0, y / field.height);
        double localRadius = field.radius * (0.45 + 0.55 * fraction);
        double x = point.x - field.center.x, z = point.z - field.center.z;
        double radial = Math.sqrt(x * x + z * z);
        if (radial > localRadius) return Vec3.ZERO;
        double radialFraction = radial / localRadius;
        double strength = field.power * (1 - 0.7 * radialFraction) * (1 - 0.35 * fraction);
        double divisor = Math.max(0.35, radial);
        double nx = x / divisor, nz = z / divisor;
        double top = clamp((fraction - 0.70) / 0.25, 0, 1);
        double inward = HurricaneConfig.ATTRACTION.get() * (0.4 + 0.6 * radialFraction) * (1 - 0.75 * top);
        double tangential = 1.3 * HurricaneConfig.ROTATION.get() * (0.3 + 0.7 * radialFraction);
        double uplift = 1.2 * HurricaneConfig.LIFT.get() * clamp((0.96 - fraction) / 0.2, -0.2, 1);
        return new Vec3((-nx * inward - nz * tangential) * strength,
                uplift * strength, (-nz * inward + nx * tangential) * strength);
    }

    private static boolean visible(Field field, Vec3 point) {
        Vec3 axis = new Vec3(field.center.x, point.y, field.center.z);
        if (!loadedSegment(field.level, axis, point)) return false;
        return field.level.clip(new ClipContext(axis, point, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, field.caster)).getType() == HitResult.Type.MISS;
    }

    /** Checks chunk presence before any collision ray; this never requests a chunk ticket. */
    public static boolean loadedSegment(ServerLevel level, Vec3 start, Vec3 end) {
        if (!finite(start) || !finite(end)) return false;
        // Check the complete chunk rectangle, including tiny diagonal crossings at corners.
        int minX = BlockPos.containing(Math.min(start.x, end.x), 0, 0).getX() >> 4;
        int maxX = BlockPos.containing(Math.max(start.x, end.x), 0, 0).getX() >> 4;
        int minZ = BlockPos.containing(0, 0, Math.min(start.z, end.z)).getZ() >> 4;
        int maxZ = BlockPos.containing(0, 0, Math.max(start.z, end.z)).getZ() >> 4;
        for (int x = minX; x <= maxX; x++) for (int z = minZ; z <= maxZ; z++)
            if (!level.hasChunkAt(new BlockPos(x << 4, level.getMinBuildHeight(), z << 4))) return false;
        return true;
    }

    private static Vec3 groundBase(ServerLevel level, LivingEntity caster, Vec3 center) {
        Vec3 top = center.add(0, 2, 0), bottom = center.add(0, -12, 0);
        if (!loadedSegment(level, top, bottom)) return center;
        BlockHitResult hit = level.clip(new ClipContext(top, bottom, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, caster));
        if (hit.getType() != HitResult.Type.BLOCK) return center;
        Vec3 point = worldPoint(level, hit.getLocation());
        return finite(point) ? point.add(0, 0.05, 0) : center;
    }

    private static Vec3 worldPoint(ServerLevel level, Vec3 point) {
        return ModList.get().isLoaded("sable") ? SableVortexAdapter.worldPoint(level, point) : point;
    }

    /** Immutable snapshots let the optional physics callback see exactly the current server field. */
    public static List<Field> activeFields(ServerLevel level) {
        List<Field> fields = new ArrayList<>();
        for (Tornado tornado : ACTIVE.values()) {
            if (tornado.level != level || !valid(tornado)) continue;
            long age = level.getGameTime() - tornado.born;
            if (age < 0 || age >= tornado.duration) continue;
            Field field = snapshot(tornado);
            if (field.radius > 0 && field.power > 0) fields.add(field);
        }
        return fields;
    }

    private static Field snapshot(Tornado tornado) {
        long age = tornado.level.getGameTime() - tornado.born;
        int remaining = (int) Math.max(0, tornado.duration - age);
        double progress = tornado.travelTicks > 0 ? clamp(age / (double) tornado.travelTicks, 0, 1) : clamp(age / 20.0, 0, 1);
        double growth = 0.16 + 0.84 * progress;
        Vec3 center = tornado.startCenter.lerp(tornado.center, progress);
        return new Field(tornado.id, tornado.level, tornado.caster, center,
                tornado.power, tornado.radius * growth, tornado.height * growth, remaining, tornado.elements);
    }

    private static boolean valid(Tornado tornado) {
        return tornado.caster.isAlive() && !tornado.caster.isRemoved() && !tornado.caster.isSpectator()
                && tornado.caster.level() == tornado.level
                && tornado.level.hasChunkAt(BlockPos.containing(snapshot(tornado).center));
    }

    private static void sendState(Tornado tornado, boolean active) {
        int remaining = active ? (int) Math.max(0, tornado.duration - (tornado.level.getGameTime() - tornado.born)) : 0;
        Field field = snapshot(tornado);
        Vec3 center = field.center;
        TornadoStatePayload payload = new TornadoStatePayload(tornado.id, tornado.level.dimension().location(),
                center.x, center.y, center.z, (float) field.radius,
                (float) field.height, (float) tornado.power, tornado.elements, remaining, active);
        Set<UUID> visible = new HashSet<>();
        for (ServerPlayer player : tornado.level.players()) {
            if (player.position().distanceToSqr(center) > TRACK_DISTANCE_SQUARED) continue;
            PacketDistributor.sendToPlayer(player, payload);
            visible.add(player.getUUID());
        }
        TornadoStatePayload stopped = new TornadoStatePayload(tornado.id, tornado.level.dimension().location(),
                center.x, center.y, center.z, (float) field.radius,
                (float) field.height, (float) tornado.power, tornado.elements, 0, false);
        for (UUID watcher : tornado.watchers) if (!visible.contains(watcher)) {
            ServerPlayer player = tornado.level.getServer().getPlayerList().getPlayer(watcher);
            if (player != null) PacketDistributor.sendToPlayer(player, stopped);
        }
        tornado.watchers.clear();
        if (active) tornado.watchers.addAll(visible);
    }

    private static void remove(Tornado tornado) {
        if (ACTIVE.remove(tornado.id, tornado)) sendState(tornado, false);
    }

    public static void stop(LivingEntity caster) {
        for (Tornado tornado : new ArrayList<>(ACTIVE.values()))
            if (tornado.caster.getUUID().equals(caster.getUUID())) remove(tornado);
    }

    /** One field per Ars cast lineage; MethodProjectile Split projectiles share that cast. */
    public static boolean hasFieldForCast(SpellResolver resolver) {
        if (resolver == null) return false;
        SpellResolver castRoot = castRoot(resolver);
        return ACTIVE.values().stream().anyMatch(tornado -> tornado.sourceResolver != null
                && tornado.level == tornado.caster.level() && castRoot(tornado.sourceResolver) == castRoot);
    }

    private static boolean sameCast(SpellResolver first, SpellResolver second) {
        return first != null && second != null && castRoot(first) == castRoot(second);
    }

    /** Follow Ars getNewResolver descendants back to the resolver created for the paid cast. */
    private static SpellResolver castRoot(SpellResolver resolver) {
        SpellResolver root = resolver;
        Set<SpellResolver> visited = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        while (root != null && visited.add(root) && root.previousResolver != null) root = root.previousResolver;
        return root;
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) { stop(event.getEntity()); }
    @SubscribeEvent public static void dimensionChanged(PlayerEvent.PlayerChangedDimensionEvent event) { stop(event.getEntity()); }
    @SubscribeEvent public static void serverStopped(ServerStoppedEvent event) {
        ACTIVE.values().removeIf(tornado -> tornado.level.getServer() == event.getServer());
    }

    public static int activeCount() { return ACTIVE.size(); }
    public static long spawnedCount() { return spawnedCount; }
    public static long absorbedFireProjectiles() { return absorbedFireProjectiles; }
    public static long livingImpulses() { return livingImpulses; }
    public static long looseImpulses() { return looseImpulses; }
    public static long releasedEntities() { return releasedEntities; }
    public static double lastSpawnRadius() { return lastSpawnRadius; }
    public static int lastSpawnDurationTicks() { return lastSpawnDurationTicks; }
    public static boolean finite(Vec3 value) { return value != null && Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z); }
    private static double clamp(double value, double min, double max) { return Math.max(min, Math.min(max, value)); }

    public record Field(int id, ServerLevel level, LivingEntity caster, Vec3 center,
                        double power, double radius, double height, int remainingTicks, int elements) {}

    private static final class Tornado {
        final int id, duration;
        final ServerLevel level;
        final LivingEntity caster;
        final Vec3 startCenter, center;
        final double power, radius, height;
        final int travelTicks, launchProjectileId;
        int elements, fireDurationTicks, fireTrailChecks, fireTrailBlocks;
        final long born;
        final SpellResolver sourceResolver;
        final Set<UUID> watchers = new HashSet<>();
        final Map<UUID, Work> workStart = new HashMap<>();
        final Map<UUID, Long> firePulses = new HashMap<>();
        final Set<BlockPos> fireTrailPositions = new HashSet<>();
        final Map<UUID, Long> topEntered = new ConcurrentHashMap<>(), releaseUntil = new ConcurrentHashMap<>();
        final Set<UUID> credited = new HashSet<>();
        int credits;
        long lastFireTrailAttempt = Long.MIN_VALUE;
        Tornado(int id, ServerLevel level, LivingEntity caster, Vec3 startCenter, Vec3 center, double power,
                double radius, double height, long born, int duration, int travelTicks, int elements,
                int fireDurationTicks, int launchProjectileId, SpellResolver sourceResolver) {
            this.id = id; this.level = level; this.caster = caster; this.startCenter = startCenter; this.center = center;
            this.power = power; this.radius = radius; this.height = height;
            this.born = born; this.duration = duration; this.travelTicks = travelTicks; this.elements = elements;
            this.fireDurationTicks = fireDurationTicks; this.launchProjectileId = launchProjectileId;
            this.sourceResolver = sourceResolver;
        }
        boolean hasFire() { return (elements & ElementalStyle.FIRE) != 0; }
        void addFire(int durationTicks) {
            elements |= ElementalStyle.FIRE;
            fireDurationTicks = Math.max(fireDurationTicks, Math.max(0, durationTicks));
        }
    }
}
