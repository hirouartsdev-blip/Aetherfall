package dev.arcanum.visualbridge.server;

import com.hollingsworth.arsnouveau.api.event.EffectResolveEvent;
import com.hollingsworth.arsnouveau.api.event.SpellCastEvent;
import com.hollingsworth.arsnouveau.api.spell.*;
import com.hollingsworth.arsnouveau.common.util.PortUtil;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import dev.arcanum.visualbridge.common.spell.EffectGeomancy;
import dev.arcanum.visualbridge.common.spell.GeomancyRecipe;
import dev.arcanum.visualbridge.network.GeomancyStatePayload;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

/** Bounded server-only ground actions. Geometry is cosmetic; no world blocks are removed or placed. */
public final class GeomancyController {
    private static final Map<Long, Action> ACTIVE = new LinkedHashMap<>();
    private static final AtomicLong NEXT = new AtomicLong();
    @SubscribeEvent public static void validate(SpellCastEvent event) {
        if (event.isCanceled() || event.getWorld().isClientSide || !GeomancyRecipe.containsGeomancy(event.spell)) return;
        String error = null;
        if (GeomancyRecipe.compile(event.spell).isEmpty()) error = "message.arcanum_visual_bridge.geomancy_recipe";
        else if (ACTIVE.size() >= 256 || count(event.getEntity()) >= GeomancyConfig.MAX_ACTIVE_PER_CASTER.get())
            error = "message.arcanum_visual_bridge.geomancy_busy";
        if (error == null) return;
        event.setCanceled(true);
        if (event.getEntity() instanceof ServerPlayer player) PortUtil.sendMessageNoSpam(player, Component.translatable(error));
    }
    private static long count(LivingEntity caster) {
        return ACTIVE.values().stream().filter(a -> a.caster.getUUID().equals(caster.getUUID())).count();
    }
    public static void start(ServerLevel level, LivingEntity caster, HitResult hit, SpellResolver resolver, GeomancyRecipe.Plan plan) {
        if (hit == null || !caster.isAlive() || ACTIVE.size() >= 256
                || count(caster) >= GeomancyConfig.MAX_ACTIVE_PER_CASTER.get()) return;
        Vec3 targeted = hit instanceof EntityHitResult entityHit ? entityHit.getEntity().position() : hit.getLocation();
        Vec3 anchor = surface(level, targeted, 3, .45);
        if (anchor == null) { noGround(caster); return; }
        SpellStats shape = stats(resolver, plan.shapeIndex(), plan.shape(), caster, hit, level);
        SpellStats effect = stats(resolver, plan.actionIndex(), plan.action(), caster, hit, level);
        double shapeAoe = finitePositive(shape.getAoeMultiplier()), actionAoe = finitePositive(effect.getAoeMultiplier());
        boolean fracture = plan.action() == EffectGeomancy.FRACTURE;
        float radius = (float) Math.min(GeomancyConfig.MAX_RADIUS.get(), fracture ? .65 + shapeAoe * .25 : .62);
        float terminalRadius = (float) Math.min(GeomancyConfig.MAX_RADIUS.get(), fracture ? 1.15 + actionAoe * .35 : radius);
        float height = (float) Math.min(GeomancyConfig.MAX_HEIGHT.get(), fracture ? .45 : 1.4 + shapeAoe * .35);
        List<Vec3> points = fracture ? path(level, caster.position(), anchor) : spires(level, caster, anchor, actionAoe, height);
        if (points.isEmpty()) { noGround(caster); return; }
        int interval = fracture ? Mth.clamp((int)Math.round(GeomancyConfig.STEP_TICKS.get()
                / Math.max(.5, 1 + shape.getAccMultiplier() * .25)), 3, 20) : GeomancyConfig.STEP_TICKS.get();
        double base = GeomancyConfig.DAMAGE.get() + GeomancyConfig.AMP_DAMAGE.get() * effect.getAmpMultiplier();
        float damage = (float) Math.clamp(Double.isFinite(base) ? base : 0, 0, GeomancyConfig.MAX_DAMAGE.get());
        SpellResolver saved = resolver.clone();
        // Freeze the action's original index for native damage callbacks, without resuming the recipe.
        saved.spellContext.setCurrentIndex(plan.actionIndex() + 1);
        long id = NEXT.incrementAndGet();
        var packet = new GeomancyStatePayload(level.dimension().location(), id,
                fracture ? GeomancyStatePayload.FRACTURE : GeomancyStatePayload.SPIRES,
                level.getGameTime(), GeomancyConfig.WARNING_TICKS.get(), interval,
                radius, terminalRadius, height, points, true);
        Action action = new Action(level, caster, plan.action(), effect, saved, packet, damage);
        ACTIVE.put(id, action);
        send(action, true);
    }
    private static SpellStats stats(SpellResolver resolver, int index, AbstractSpellPart part, LivingEntity caster,
                                    HitResult hit, ServerLevel level) {
        SpellContext atPart = resolver.spellContext.clone();
        // Equipment and SpellModifierEvent must see the same index as the native resolver for this owner.
        atPart.setCurrentIndex(index + 1);
        return new SpellStats.Builder().setAugments(resolver.spell.getAugments(index, caster))
                .addItemsFromEntity(caster).build(part, hit, level, caster, atPart);
    }
    private static double finitePositive(double value) { return Double.isFinite(value) ? Math.clamp(value, 0, 8) : 0; }
    private static void noGround(LivingEntity caster) {
        if (caster instanceof ServerPlayer player)
            PortUtil.sendMessageNoSpam(player, Component.translatable("message.arcanum_visual_bridge.geomancy_ground"));
    }
    /** Ordinary world terrain only. Moving Sable surfaces need a separate coordinate/surface adapter. */
    private static Vec3 surface(ServerLevel level, Vec3 near, int downward, double clearHeight) {
        if (!Double.isFinite(near.lengthSqr())) return null;
        BlockPos start = BlockPos.containing(near.x, near.y + .3, near.z);
        for (int n = 0; n <= downward; n++) {
            BlockPos floor = start.below(n);
            if (!level.hasChunkAt(floor)) return null;
            var state = level.getBlockState(floor);
            if (!state.getFluidState().isEmpty() || !state.isFaceSturdy(level, floor, Direction.UP)) continue;
            var collision = state.getCollisionShape(level, floor);
            if (collision.isEmpty()) continue;
            double y = floor.getY() + collision.max(Direction.Axis.Y);
            Vec3 point = new Vec3(near.x, y, near.z);
            AABB free = new AABB(point.x - .3, y + .025, point.z - .3,
                    point.x + .3, y + clearHeight, point.z + .3);
            if (level.noCollision(free)) return point;
        }
        return null;
    }
    private static List<Vec3> path(ServerLevel level, Vec3 origin, Vec3 anchor) {
        Vec3 flat = new Vec3(anchor.x - origin.x, 0, anchor.z - origin.z);
        double distance = Math.min(GeomancyConfig.MAX_PATH.get(), flat.length());
        Vec3 direction = flat.lengthSqr() < .01 ? new Vec3(0, 0, 1) : flat.normalize();
        Vec3 first = surface(level, origin, 3, .45);
        if (first == null) return List.of();
        List<Vec3> points = new ArrayList<>();
        Vec3 previous = first;
        int steps = Math.max(1, (int)Math.ceil(distance));
        for (int i = 1; i <= steps; i++) {
            double length = Math.min(distance, i);
            Vec3 candidate = new Vec3(origin.x + direction.x * length, previous.y + .75,
                    origin.z + direction.z * length);
            Vec3 next = surface(level, candidate, 3, .45);
            if (next == null || Math.abs(next.y - previous.y) > 1.05) break;
            // Sample half a step too, so a narrow gap or wall cannot be skipped by the path.
            Vec3 midpoint = surface(level, previous.lerp(next, .5).add(0, .75, 0), 3, .45);
            if (midpoint == null || Math.abs(midpoint.y - previous.y) > 1.05) break;
            points.add(next); previous = next;
        }
        return List.copyOf(points);
    }
    private static List<Vec3> spires(ServerLevel level, LivingEntity caster, Vec3 anchor, double aoe, float height) {
        Vec3 toward = new Vec3(anchor.x - caster.getX(), 0, anchor.z - caster.getZ());
        if (toward.lengthSqr() < .01) toward = new Vec3(caster.getLookAngle().x, 0, caster.getLookAngle().z);
        if (toward.lengthSqr() < .01) toward = new Vec3(0, 0, 1);
        Vec3 side = new Vec3(-toward.z, 0, toward.x).normalize();
        double spacing = Math.min(2.2, 1.15 + aoe * .25);
        List<Vec3> points = new ArrayList<>(3);
        for (int n = -1; n <= 1; n++) {
            Vec3 p = surface(level, anchor.add(side.scale(n * spacing)).add(0, .35, 0), 2, height);
            if (p == null || Math.abs(p.y - anchor.y) > 1.05) return List.of();
            points.add(p);
        }
        return List.copyOf(points);
    }
    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        for (Action action : new ArrayList<>(ACTIVE.values())) {
            if (action.level.getServer() != event.getServer()) continue;
            var packet = action.packet;
            long age = action.level.getGameTime() - packet.born();
            if (!action.caster.isAlive() || action.caster.isRemoved() || action.caster.level() != action.level
                    || age > packet.warning() + (packet.points().size() - 1) * packet.interval() + 16) {
                end(action); continue;
            }
            while (action.next < packet.points().size()
                    && age >= packet.warning() + action.next * packet.interval() + 3) {
                int node = action.next++;
                Vec3 p = packet.points().get(node);
                if (!action.level.hasChunkAt(BlockPos.containing(p))
                        || surface(action.level, p, 1, packet.height()) == null) { end(action); break; }
                float radius = node == packet.points().size() - 1 ? packet.terminalRadius() : packet.radius();
                AABB box = new AABB(p.x - radius, p.y, p.z - radius, p.x + radius,
                        p.y + packet.height(), p.z + radius);
                for (LivingEntity target : action.level.getEntitiesOfClass(LivingEntity.class, box)) {
                    if (target == action.caster || !target.isAlive() || target.isAlliedTo(action.caster)
                            || target.getCapability(CapabilityRegistry.ENTITY_SPELL_RESOLVE_CAP) != null
                            || (packet.kind() == GeomancyStatePayload.FRACTURE && !circleTouches(p, radius, target.getBoundingBox()))
                            || !lineOfSight(action.level, p, target, action.caster)
                            || !action.hit.add(target.getUUID())) continue;
                    EntityHitResult impact = new EntityHitResult(target);
                    action.resolver.hitResult = impact;
                    var pre = new EffectResolveEvent.Pre(action.level, action.caster, impact, action.resolver.spell,
                            action.resolver.spellContext, action.effect, action.stats, action.resolver);
                    NeoForge.EVENT_BUS.post(pre);
                    if (pre.isCanceled()) continue;
                    action.effect.attemptDamage(action.level, action.caster, action.stats, action.resolver.spellContext,
                            action.resolver, target, action.effect.buildDamageSource(action.level, action.caster), action.damage);
                    NeoForge.EVENT_BUS.post(new EffectResolveEvent.Post(action.level, action.caster, impact, action.resolver.spell,
                            action.resolver.spellContext, action.effect, action.stats, action.resolver));
                }
                action.level.playSound(null, p.x, p.y, p.z, SoundEvents.STONE_BREAK, SoundSource.PLAYERS, .7f, .72f);
            }
        }
    }
    private static boolean circleTouches(Vec3 center, double radius, AABB box) {
        double nearestX = Math.clamp(center.x, box.minX, box.maxX);
        double nearestZ = Math.clamp(center.z, box.minZ, box.maxZ);
        double dx = nearestX - center.x, dz = nearestZ - center.z;
        return dx * dx + dz * dz <= radius * radius;
    }
    private static boolean lineOfSight(ServerLevel level, Vec3 floor, LivingEntity target, LivingEntity caster) {
        // Start above the supporting block, never inside it. Solid walls occlude the mineral impulse.
        Vec3 start = floor.add(0, .25, 0);
        Vec3 end = target.getBoundingBox().getCenter();
        return level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, caster)).getType() == HitResult.Type.MISS;
    }
    private static void end(Action action) {
        if (ACTIVE.remove(action.packet.actionId(), action)) send(action, false);
    }
    private static void send(Action action, boolean active) {
        var p = action.packet;
        var packet = new GeomancyStatePayload(p.dimension(), p.actionId(), p.kind(), p.born(), p.warning(), p.interval(),
                p.radius(), p.terminalRadius(), p.height(), p.points(), active);
        Vec3 center = p.points().get(p.points().size() / 2);
        PacketDistributor.sendToPlayersNear(action.level, null, center.x, center.y, center.z, 96, packet);
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) {
        ACTIVE.values().removeIf(a -> a.level.getServer() == event.getServer());
    }
    private static final class Action {
        final ServerLevel level;
        final LivingEntity caster;
        final EffectGeomancy effect;
        final SpellStats stats;
        final SpellResolver resolver;
        final GeomancyStatePayload packet;
        final float damage;
        final Set<UUID> hit = new HashSet<>();
        int next;
        Action(ServerLevel level, LivingEntity caster, EffectGeomancy effect, SpellStats stats,
               SpellResolver resolver, GeomancyStatePayload packet, float damage) {
            this.level = level; this.caster = caster; this.effect = effect; this.stats = stats;
            this.resolver = resolver; this.packet = packet; this.damage = damage;
        }
    }
    private GeomancyController() { }
}
