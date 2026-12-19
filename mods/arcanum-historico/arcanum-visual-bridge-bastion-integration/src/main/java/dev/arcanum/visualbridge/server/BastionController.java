package dev.arcanum.visualbridge.server;

import com.hollingsworth.arsnouveau.api.event.SpellCastEvent;
import com.hollingsworth.arsnouveau.api.spell.*;
import com.hollingsworth.arsnouveau.api.util.BlockUtil;
import com.hollingsworth.arsnouveau.common.util.PortUtil;
import dev.arcanum.visualbridge.common.BridgeEntities;
import dev.arcanum.visualbridge.common.entity.BastionPlateEntity;
import dev.arcanum.visualbridge.common.spell.EffectGeomancy;
import dev.arcanum.visualbridge.common.spell.GeomancyRecipe;
import dev.arcanum.visualbridge.sustained.WardProjectileThreat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

/** One paid Ars cast, one temporary crescent, no terrain mutations and no replayed spell tail. */
public final class BastionController {
    private static final Map<Long, Action> ACTIVE = new LinkedHashMap<>();
    // Values contain only immutable geometry/numbers; the weak key cannot retain a caster or world.
    private static final Map<SpellContext, Preview> PREPARED = new WeakHashMap<>();
    private static final AtomicLong NEXT = new AtomicLong();
    private static final float PLATE_WIDTH = 1.1F;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void validate(SpellCastEvent event) {
        if (event.isCanceled() || !(event.getWorld() instanceof ServerLevel level)) return;
        var plan = GeomancyRecipe.compile(event.spell).orElse(null);
        if (plan == null || plan.action() != EffectGeomancy.BASTION) return;
        if (!enabled()) { deny(event, "message.arcanum_visual_bridge.bastion_disabled"); return; }
        LivingEntity caster = event.getEntity();
        if (!usable(caster) || caster.isPassenger() || ACTIVE.size() >= 64
                || count(caster) >= BastionConfig.MAX_ACTIVE.get()) {
            deny(event, "message.arcanum_visual_bridge.bastion_busy"); return;
        }
        Preview preview = preview(level, caster, event.context, plan);
        if (preview == null || !clear(level, caster, preview, true)) {
            deny(event, "message.arcanum_visual_bridge.bastion_ground"); return;
        }
        PREPARED.put(event.context, preview);
    }

    private static void deny(SpellCastEvent event, String key) {
        event.setCanceled(true);
        if (event.getEntity() instanceof ServerPlayer player) PortUtil.sendMessageNoSpam(player, Component.translatable(key));
    }
    private static long count(LivingEntity caster) {
        return ACTIVE.values().stream().filter(action -> action.caster.getUUID().equals(caster.getUUID())).count();
    }
    private static boolean usable(LivingEntity caster) { return caster.isAlive() && !caster.isRemoved() && !caster.isSpectator(); }
    private static boolean enabled() {
        return EffectGeomancy.GROUNDING.isEnabled() && EffectGeomancy.UPLIFT.isEnabled() && EffectGeomancy.BASTION.isEnabled();
    }

    public static void start(ServerLevel level, LivingEntity caster, HitResult hit, SpellResolver resolver, GeomancyRecipe.Plan plan) {
        if (plan.action() != EffectGeomancy.BASTION || !enabled() || !usable(caster) || caster.isPassenger()
                || ACTIVE.size() >= 64 || count(caster) >= BastionConfig.MAX_ACTIVE.get()) return;
        Preview preview = PREPARED.remove(resolver.spellContext);
        // A foreign direct resolve still has to satisfy every placement check, without inventing another cast/payment.
        if (preview == null) preview = preview(level, caster, resolver.spellContext, plan);
        if (preview == null || !clear(level, caster, preview, true)) return;
        long id = NEXT.incrementAndGet(), born = level.getGameTime();
        List<BastionPlateEntity> plates = new ArrayList<>(preview.points.size());
        int warning = BastionConfig.WARNING.get(), rise = BastionConfig.RISE.get(), crumble = BastionConfig.CRUMBLE.get();
        long lifetime = warning + rise + preview.duration + crumble;
        for (Vec3 point : preview.points) {
            BastionPlateEntity plate = BridgeEntities.BASTION_PLATE.get().create(level);
            if (plate == null) { plates.forEach(Entity::discard); return; }
            plate.configure(id, PLATE_WIDTH, preview.height, preview.health, born + lifetime, crumble);
            plate.setPos(point);
            if (!level.addFreshEntity(plate)) { plate.discard(); plates.forEach(Entity::discard); return; }
            plates.add(plate);
        }
        ACTIVE.put(id, new Action(level, caster, preview, born, plates, warning, rise, crumble));
    }

    private static SpellStats stats(SpellContext context, int index, AbstractEffect effect, ServerLevel level, LivingEntity caster) {
        SpellContext saved = context.clone();
        saved.setCurrentIndex(index + 1);
        return new SpellStats.Builder().setAugments(context.getSpell().getAugments(index, caster))
                .addItemsFromEntity(caster).build(effect, null, level, caster, saved);
    }
    private static double aoe(SpellStats stats) {
        return Double.isFinite(stats.getAoeMultiplier()) ? Math.clamp(stats.getAoeMultiplier(), 0, 8) : 0;
    }
    private static Preview preview(ServerLevel level, LivingEntity caster, SpellContext context, GeomancyRecipe.Plan plan) {
        if (context == null) return null;
        SpellStats shape = stats(context, plan.shapeIndex(), EffectGeomancy.UPLIFT, level, caster);
        SpellStats action = stats(context, plan.actionIndex(), EffectGeomancy.BASTION, level, caster);
        float height = (float)Math.min(3.5, 2.2 + .3 * aoe(shape));
        double radius = Math.min(3.5, 2.25 + .25 * aoe(action));
        // Additional columns preserve overlap at every width: there are no invisible gaps between plates.
        int panels = Math.min(11, 7 + 2 * (int)Math.ceil(aoe(action)));
        double durationValue = BastionConfig.BASE_DURATION.get()
                + BastionConfig.EXTEND_DURATION.get() * action.getDurationMultiplier();
        int duration = (int)Math.clamp(Double.isFinite(durationValue) ? durationValue : BastionConfig.BASE_DURATION.get(),
                20, BastionConfig.MAX_DURATION.get());
        double healthValue = BastionConfig.BASE_HEALTH.get() + BastionConfig.AMP_HEALTH.get() * action.getAmpMultiplier();
        float health = (float)Math.clamp(Double.isFinite(healthValue) ? healthValue : BastionConfig.BASE_HEALTH.get(),
                1, BastionConfig.MAX_HEALTH.get());
        Vec3 forward = new Vec3(caster.getLookAngle().x, 0, caster.getLookAngle().z);
        if (!Double.isFinite(forward.lengthSqr()) || forward.lengthSqr() < 1.0e-6) {
            double yaw = Math.toRadians(caster.getYRot());
            forward = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        }
        forward = forward.normalize();
        Vec3 side = new Vec3(-forward.z, 0, forward.x);
        List<Vec3> points = new ArrayList<>(panels);
        for (int i = 0; i < panels; i++) {
            double angle = Math.toRadians(-70 + 140.0 * i / (panels - 1));
            Vec3 horizontal = caster.position().add(forward.scale(Math.cos(angle) * radius))
                    .add(side.scale(Math.sin(angle) * radius));
            Vec3 surface = surface(level, horizontal, height);
            if (surface == null || Math.abs(surface.y - caster.getY()) > 1.05) return null;
            points.add(surface);
        }
        return new Preview(List.copyOf(points), height, health, duration);
    }

    private static Vec3 surface(ServerLevel level, Vec3 point, float height) {
        BlockPos start = BlockPos.containing(point.add(0, .3, 0));
        for (int n = 0; n <= 3; n++) {
            BlockPos floor = start.below(n);
            if (!level.hasChunkAt(floor) || level.isOutsideBuildHeight(floor)) return null;
            var state = level.getBlockState(floor);
            if (!state.getFluidState().isEmpty() || state.hasBlockEntity() || !state.isFaceSturdy(level, floor, Direction.UP)) continue;
            var collision = state.getCollisionShape(level, floor);
            if (collision.isEmpty()) continue;
            Vec3 p = new Vec3(point.x, floor.getY() + collision.max(Direction.Axis.Y) + .01, point.z);
            AABB box = bounds(p, height);
            if (loaded(level, box) && level.noCollision(box)) return p;
        }
        return null;
    }
    private static AABB bounds(Vec3 point, float height) {
        double half = PLATE_WIDTH * .5;
        return new AABB(point.x - half, point.y, point.z - half, point.x + half, point.y + height, point.z + half);
    }
    private static boolean clear(ServerLevel level, LivingEntity caster, Preview preview, boolean checkClaims) {
        for (Vec3 p : preview.points)
            if (!clearVolume(level, caster, bounds(p, preview.height), null, checkClaims)) return false;
        return true;
    }

    private static BlockPos minCell(AABB box) {
        return BlockPos.containing(box.minX, box.minY - .02, box.minZ);
    }
    private static BlockPos maxCell(AABB box) {
        return BlockPos.containing(Math.nextDown(box.maxX), Math.nextDown(box.maxY), Math.nextDown(box.maxZ));
    }
    /** Check the full footprint before any block/collision query; never request an unloaded neighbour. */
    private static boolean loaded(ServerLevel level, AABB box) {
        for (BlockPos pos : BlockPos.betweenClosed(minCell(box), maxCell(box)))
            if (level.isOutsideBuildHeight(pos) || !level.hasChunkAt(pos)) return false;
        return true;
    }
    private static boolean clearVolume(ServerLevel level, LivingEntity caster, AABB box,
                                       BastionPlateEntity plate, boolean checkClaims) {
        if (!loaded(level, box) || !level.getWorldBorder().isWithinBounds(box)) return false;
        for (BlockPos pos : BlockPos.betweenClosed(minCell(box), maxCell(box))) {
            if (level.getBlockState(pos).hasBlockEntity() || !level.getFluidState(pos).isEmpty()
                    || caster instanceof ServerPlayer player && !level.mayInteract(player, pos)
                    || checkClaims && (!BlockUtil.destroyRespectsClaim(caster, level, pos)
                    || !placementAllowed(level, caster, pos))) return false;
        }
        // The plate's collision predicate ignores only its own action's overlapping columns.
        return level.noCollision(plate, box) && level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive() && !e.isSpectator()).isEmpty();
    }

    /** Claim veto for the proposed mineral obstruction, without placing even a temporary world block. */
    private static boolean placementAllowed(ServerLevel level, LivingEntity caster, BlockPos pos) {
        var snapshot = BlockSnapshot.create(level.dimension(), level, pos);
        var event = new BlockEvent.EntityPlaceEvent(snapshot, level.getBlockState(pos.below()), caster) {
            @Override public BlockState getPlacedBlock() { return Blocks.BASALT.defaultBlockState(); }
            @Override public BlockState getState() { return Blocks.BASALT.defaultBlockState(); }
        };
        NeoForge.EVENT_BUS.post(event);
        return !event.isCanceled();
    }

    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        for (var entry : new ArrayList<>(ACTIVE.entrySet())) {
            Action action = entry.getValue();
            if (action.level.getServer() != event.getServer()) continue;
            if (!usable(action.caster) || action.caster.level() != action.level || action.plates.stream().allMatch(Entity::isRemoved)
                    || action.preview.points.stream().anyMatch(p -> !loaded(action.level, bounds(p, action.preview.height)))) {
                end(entry.getKey(), action); continue;
            }
            long age = action.level.getGameTime() - action.born;
            int warning = action.warning, rise = action.rise, crumble = action.crumble;
            long crumbleAt = warning + rise + action.preview.duration;
            if (age >= crumbleAt + crumble) { end(entry.getKey(), action); continue; }
            if (age < warning) continue;
            if (!action.raised) {
                // The warning gives creatures time to move. A creature entering the planned volume
                // cancels the whole rise instead of spawning stone inside its body.
                if (!clear(action.level, action.caster, action.preview, true)) { end(entry.getKey(), action); continue; }
                action.raised = true;
                action.level.playSound(null, action.caster.blockPosition(), SoundEvents.STONE_PLACE, SoundSource.BLOCKS, .65F, .65F);
            }
            for (BastionPlateEntity plate : action.plates) {
                if (plate.isRemoved()) continue;
                if (plate.phase() == BastionPlateEntity.CRUMBLE || age >= crumbleAt) {
                    plate.phase(BastionPlateEntity.CRUMBLE, plate.collisionHeight()); continue;
                }
                float height = (float)Math.max(.05, action.preview.height * Math.min(1, (age - warning + 1.0) / rise));
                if (height > plate.collisionHeight()
                        && !clearVolume(action.level, action.caster, bounds(plate.position(), height), plate, true)) {
                    plate.phase(BastionPlateEntity.CRUMBLE, plate.collisionHeight()); continue;
                }
                plate.phase(age < warning + rise ? BastionPlateEntity.GROWING : BastionPlateEntity.HOLD, height);
            }
        }
    }

    /** Actual native impact only: a wall/entity in front retains its ordinary first collision. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void projectileImpact(ProjectileImpactEvent event) {
        if (event.isCanceled() || event.getProjectile().level().isClientSide
                || !(event.getRayTraceResult() instanceof EntityHitResult hit)
                || !(hit.getEntity() instanceof BastionPlateEntity plate) || !plate.solid()) return;
        Projectile projectile = event.getProjectile();
        double damage = WardProjectileThreat.damage(projectile);
        if (!Double.isFinite(damage)) damage = BastionConfig.MIN_IMPACT.get();
        plate.damagePlate((float)Math.max(BastionConfig.MIN_IMPACT.get(), damage));
        event.setCanceled(true);
        projectile.discard(); // Explicit discard also stops Ars Pierce without resolving its recipe through stone.
    }
    private static void end(long id, Action action) {
        ACTIVE.remove(id);
        action.plates.forEach(Entity::discard);
    }
    private static void endFor(LivingEntity caster) {
        for (var entry : new ArrayList<>(ACTIVE.entrySet()))
            if (entry.getValue().caster.getUUID().equals(caster.getUUID())) end(entry.getKey(), entry.getValue());
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) { endFor(event.getEntity()); }
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) { endFor(event.getEntity()); }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) {
        ACTIVE.entrySet().removeIf(entry -> {
            if (entry.getValue().level.getServer() != event.getServer()) return false;
            entry.getValue().plates.forEach(Entity::discard); return true;
        });
        PREPARED.clear();
    }
    private record Preview(List<Vec3> points, float height, float health, int duration) { }
    private static final class Action {
        final ServerLevel level;
        final LivingEntity caster;
        final Preview preview;
        final long born;
        final List<BastionPlateEntity> plates;
        final int warning, rise, crumble;
        boolean raised;
        Action(ServerLevel level, LivingEntity caster, Preview preview, long born, List<BastionPlateEntity> plates,
               int warning, int rise, int crumble) {
            this.level = level; this.caster = caster; this.preview = preview; this.born = born; this.plates = List.copyOf(plates);
            this.warning = warning; this.rise = rise; this.crumble = crumble;
        }
    }
    private BastionController() { }
}
