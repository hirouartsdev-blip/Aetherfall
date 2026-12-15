package dev.minezinho.ward.defense;

import dev.minezinho.ward.WardNetwork;
import dev.minezinho.ward.WardRecord;
import dev.minezinho.ward.WardService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Server-authoritative perimeter defense. Work is driven by movement/events and
 * the SavedData spatial index; wards never scan the world's living entities. */
public final class WardDefense {
    private static final double CONTACT_MARGIN = .025;
    private static final ThreadLocal<Deque<Entity>> TICK_SOURCES = ThreadLocal.withInitial(ArrayDeque::new);
    private static final ThreadLocal<Deque<Vec3>> BLOCK_SOURCES = ThreadLocal.withInitial(ArrayDeque::new);
    private static final Map<ServerLevel, Map<WardRecord,Long>> LAST_IMPACT = new IdentityHashMap<>();
    private WardDefense() {}

    public static void register() { NeoForge.EVENT_BUS.register(WardDefense.class); }

    public static void pushBlockSource(BlockPos pos) { BLOCK_SOURCES.get().push(Vec3.atCenterOf(pos)); }
    public static void popBlockSource() { if (!BLOCK_SOURCES.get().isEmpty()) BLOCK_SOURCES.get().pop(); }
    @Nullable public static Entity currentSource() { return TICK_SOURCES.get().peek(); }

    private static boolean mover(Entity entity) {
        if (entity instanceof LivingEntity || entity instanceof Projectile || entity instanceof AreaEffectCloud
                || entity instanceof PrimedTnt || entity instanceof FallingBlockEntity
                || entity instanceof Boat || entity instanceof AbstractMinecart) return true;
        Entity root = MultipartCompat.root(entity);
        return root!=entity && (root instanceof LivingEntity || root instanceof Projectile);
    }
    private static boolean allowed(WardRecord ward, Entity entity) {
        Entity root = MultipartCompat.root(entity);
        if (root instanceof Player) return ward.allows(root.getUUID());
        // A mount must not transport an unlisted player through the perimeter.
        if (entity instanceof Boat || entity instanceof AbstractMinecart) {
            boolean occupied=false;
            for (Entity passenger:entity.getIndirectPassengers()) {
                occupied=true;
                if (!(passenger instanceof Player) || !ward.allows(passenger.getUUID())) return false;
            }
            return occupied;
        }
        return false;
    }

    /** Returns the permitted movement, trimming at the earliest swept-box contact. */
    public static Vec3 clipMovement(Entity entity, Vec3 movement) {
        if (!(entity.level() instanceof ServerLevel level) || !entity.isAddedToLevel()
                || entity.isRemoved() || !mover(entity) || movement.lengthSqr() < 1e-12) return movement;
        var data=WardService.get(level);
        if (data.all().isEmpty()) return movement;
        List<AABB> boxes=MultipartCompat.hasParts(entity) ? MultipartCompat.boxes(entity) : null;
        AABB sweep=entity.getBoundingBox();
        if (boxes!=null) for (AABB box:boxes) sweep=sweep.minmax(box);
        sweep=sweep.expandTowards(movement);
        var candidates=data.within(sweep);
        if (candidates.isEmpty()) return movement;
        if (boxes==null) boxes=List.of(entity.getBoundingBox());
        Entity root=MultipartCompat.root(entity);
        double earliest=Double.NaN;
        WardRecord collided=null;
        for (WardRecord ward:candidates) {
            if (!ward.active() || allowed(ward,entity)) continue;
            Vec3 center=ward.center();
            // Anything already present stays. A crossing is blocked only from outside.
            if (contains(ward,root.position())) continue;
            boolean inside=false;
            for (AABB box:boxes) if (BoundaryMath.distanceSquared(point(center),box(box))<ward.radius()*ward.radius()-1e-7) { inside=true; break; }
            if (inside) continue;
            for (AABB box:boxes) {
                double t=BoundaryMath.firstEntry(box(box),point(movement),point(center),ward.radius());
                if (!Double.isNaN(t) && (Double.isNaN(earliest) || t<earliest)) { earliest=t; collided=ward; }
            }
        }
        if (collided==null) return movement;
        double safe=Math.max(0,earliest-CONTACT_MARGIN/movement.length());
        Vec3 contact=entity.getBoundingBox().getCenter().add(movement.scale(earliest));
        emitImpact(level,collided,surface(collided,contact),entity instanceof Projectile ? .9f : .5f);
        if (entity instanceof Projectile || entity instanceof PrimedTnt || entity instanceof FallingBlockEntity) {
            entity.discard();
            return Vec3.ZERO;
        }
        if (root instanceof Mob mob && mob.getTarget()!=null && contains(collided,mob.getTarget().position())) {
            mob.setTarget(null);
            mob.getNavigation().stop();
        }
        Vec3 normal=surface(collided,contact).subtract(collided.center()).normalize();
        Vec3 velocity=entity.getDeltaMovement();
        double inward=velocity.dot(normal);
        if (inward<0) entity.setDeltaMovement(velocity.subtract(normal.scale(inward)));
        return movement.scale(safe);
    }

    /** Tests a destination without sweeping intervening space: teleports may jump
     * across a ward to a point outside, but may never land inside from outside. */
    public static boolean denyTeleport(Entity entity, ServerLevel destination, Vec3 target) {
        if (!mover(entity)) return false;
        AABB targetBox=entity.getBoundingBox().move(target.subtract(entity.position()));
        for (WardRecord ward:WardService.get(destination).within(targetBox)) {
            if (!ward.active() || allowed(ward,entity)) continue;
            if (entity.level()==destination && contains(ward,MultipartCompat.root(entity).position())) continue;
            if (BoundaryMath.distanceSquared(point(ward.center()),box(targetBox))<=ward.radius()*ward.radius()) {
                emitImpact(destination,ward,surface(ward,target),.7f);
                return true;
            }
        }
        return false;
    }

    public static boolean contains(WardRecord ward, Vec3 point) { return point.distanceToSqr(ward.center())<ward.radius()*ward.radius(); }

    /** Generic entity-driven block writes (dragon breath, spell AoE and similar).
     * Natural growth/redstone has no entity source and proceeds normally. */
    public static boolean denyContextBlockChange(ServerLevel level, BlockPos pos) {
        Entity source=currentSource();
        if (source!=null && source.level()==level && denyBlockChange(level,pos,source)) return true;
        Vec3 blockSource=BLOCK_SOURCES.get().peek();
        return blockSource!=null && crossesInward(level,blockSource,Vec3.atCenterOf(pos));
    }

    public static boolean denyBlockChange(ServerLevel level, BlockPos pos, @Nullable Entity source) {
        WardRecord totem=WardService.get(level).at(pos);
        if (totem!=null && (source==null || !totem.canManage(MultipartCompat.root(source).getUUID()))) return true;
        Vec3 target=Vec3.atCenterOf(pos);
        for (WardRecord ward:WardService.get(level).near(target)) {
            if (!ward.active() || !contains(ward,target)) continue;
            if (source==null) continue;
            Entity root=MultipartCompat.root(source);
            if ((root instanceof Player && !ward.allows(root.getUUID())) || !contains(ward,root.position())) {
                emitImpact(level,ward,surface(ward,root.position()),.65f);
                return true;
            }
            if (source instanceof Projectile projectile && projectile.getOwner()!=null
                    && !contains(ward,projectile.getOwner().position())) return true;
        }
        return false;
    }

    /** Used for damage and status/fire application, including independent AoE entities. */
    public static boolean deniesEffect(Entity target, @Nullable Entity source, @Nullable Vec3 explicitOrigin) {
        if (!(target.level() instanceof ServerLevel level)) return false;
        if (source==null) source=currentSource();
        Vec3 origin=explicitOrigin;
        if (source!=null) origin=MultipartCompat.root(source).position();
        if (origin==null) return false;
        for (WardRecord ward:WardService.get(level).near(target.position())) {
            if (!ward.active() || !contains(ward,target.position())) continue;
            Entity root=source==null ? null : MultipartCompat.root(source);
            if (!contains(ward,origin) || (root instanceof Player && !ward.allows(root.getUUID()))) {
                emitImpact(level,ward,surface(ward,origin),.7f);
                return true;
            }
            if (source instanceof Projectile projectile && projectile.getOwner()!=null
                    && !contains(ward,projectile.getOwner().position())) return true;
        }
        return false;
    }

    public static boolean crossesInward(ServerLevel level, Vec3 source, Vec3 target) {
        for (WardRecord ward:WardService.get(level).near(target))
            if (ward.active() && contains(ward,target) && !contains(ward,source)) return true;
        return false;
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void beforeProjectile(EntityTickEvent.Pre event) {
        Entity entity=event.getEntity();
        if (!(entity instanceof Projectile || entity instanceof PrimedTnt || entity instanceof FallingBlockEntity)
                || !(entity.level() instanceof ServerLevel)) return;
        // Vanilla and Iron's check hits before setting their next position. Sweep
        // before the tick, so a fast shot cannot apply damage beyond the shell.
        clipMovement(entity,entity.getDeltaMovement());
        if (entity.isRemoved()) event.setCanceled(true);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void beginEntityTick(EntityTickEvent.Pre event) {
        if (event.getEntity().level() instanceof ServerLevel) TICK_SOURCES.get().push(event.getEntity());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void endEntityTick(EntityTickEvent.Post event) {
        if (event.getEntity().level() instanceof ServerLevel) {
            Deque<Entity> sources=TICK_SOURCES.get();
            if (!sources.isEmpty() && sources.peek()==event.getEntity()) sources.pop();
            else sources.remove(event.getEntity());
        }
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void teleport(EntityTeleportEvent event) {
        if (event.getEntity().level() instanceof ServerLevel level && denyTeleport(event.getEntity(),level,event.getTarget())) event.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void spawnCheck(MobSpawnEvent.PositionCheck event) {
        if (hostile(event.getEntity()) && protectedPosition(event.getLevel().getLevel(),event.getEntity().position())) event.setResult(MobSpawnEvent.PositionCheck.Result.FAIL);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void finalizeSpawn(FinalizeSpawnEvent event) {
        if (hostile(event.getEntity()) && protectedPosition(event.getLevel().getLevel(),event.getEntity().position())) event.setSpawnCancelled(true);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void joining(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.loadedFromDisk()) return;
        Entity entity=event.getEntity();
        if (hostile(entity) && protectedPosition(level,entity.position())) { event.setCanceled(true); return; }
        if (entity instanceof LivingEntity) {
            Entity summoner=entity instanceof OwnableEntity owned && owned.getOwner()!=null ? owned.getOwner() : currentSource();
            if (summoner!=null && summoner!=entity && deniesEffect(entity,summoner,null)) { event.setCanceled(true); return; }
        }
        // Remote conjuration must not bypass the perimeter by creating an AoE directly inside.
        if (entity instanceof Projectile projectile) {
            Entity source=projectile.getOwner()!=null ? projectile.getOwner() : currentSource();
            if (source!=null && deniesEffect(entity,source,null)) event.setCanceled(true);
        } else if (entity instanceof AreaEffectCloud cloud) {
            Entity source=cloud.getOwner()!=null ? cloud.getOwner() : currentSource();
            if (source!=null && deniesEffect(entity,source,null)) event.setCanceled(true);
        }
    }
    private static boolean hostile(Entity entity) {
        return entity instanceof Enemy || entity.getType().getCategory()==MobCategory.MONSTER
                || (entity instanceof LivingEntity && entity.getClass().getName().startsWith("com.iafenvoy.iceandfire.entity.")
                && entity.getClass().getSimpleName().endsWith("DragonEntity"));
    }
    private static boolean protectedPosition(ServerLevel level, Vec3 position) {
        for (WardRecord ward:WardService.get(level).near(position)) if (ward.active() && contains(ward,position)) return true;
        return false;
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void breakBlock(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level && denyBlockChange(level,event.getPos(),event.getPlayer())) event.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void placeBlock(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (denyBlockChange(level,event.getPos(),event.getEntity())) event.setCanceled(true);
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi)
            for (var snapshot:multi.getReplacedBlockSnapshots()) if (denyBlockChange(level,snapshot.getPos(),event.getEntity())) { event.setCanceled(true); break; }
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void rightClick(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        // The totem can be inspected by everybody; its own menu enforces management permissions.
        if (WardService.get(level).at(event.getPos())!=null) return;
        if (denyBlockChange(level,event.getPos(),event.getEntity())) event.setCanceled(true);
        if (event.getFace()!=null && denyBlockChange(level,event.getPos().relative(event.getFace()),event.getEntity())) event.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void leftClick(PlayerInteractEvent.LeftClickBlock event) {
        if (event.getLevel() instanceof ServerLevel level && denyBlockChange(level,event.getPos(),event.getEntity())) event.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void destroyBlock(LivingDestroyBlockEvent event) {
        if (event.getEntity().level() instanceof ServerLevel level && denyBlockChange(level,event.getPos(),event.getEntity())) event.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void toolChange(BlockEvent.BlockToolModificationEvent event) {
        if (event.getLevel() instanceof ServerLevel level && denyBlockChange(level,event.getPos(),event.getPlayer())) event.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void incomingDamage(LivingIncomingDamageEvent event) {
        var damage=event.getSource();
        Entity source=damage.getEntity()!=null ? damage.getEntity() : damage.getDirectEntity();
        if (deniesEffect(event.getEntity(),source,damage.getSourcePosition())) event.setCanceled(true);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void explode(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Vec3 origin=event.getExplosion().center();
        Entity source=event.getExplosion().getIndirectSourceEntity();
        event.getAffectedBlocks().removeIf(pos -> WardService.get(level).at(pos)!=null || crossesInward(level,origin,Vec3.atCenterOf(pos))
                || (source!=null && denyBlockChange(level,pos,source)));
        event.getAffectedEntities().removeIf(entity -> crossesInward(level,origin,entity.position()) || deniesEffect(entity,source,origin));
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void piston(PistonEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        PistonStructureResolver helper=event.getStructureHelper();
        if (helper==null || !helper.resolve()) return;
        Vec3 origin=Vec3.atCenterOf(event.getPos());
        for (BlockPos pos:helper.getToPush()) {
            BlockPos destination=pos.relative(helper.getPushDirection());
            if (WardService.get(level).at(pos)!=null || WardService.get(level).at(destination)!=null
                    || crossesInward(level,origin,Vec3.atCenterOf(pos)) || crossesInward(level,origin,Vec3.atCenterOf(destination))) { event.setCanceled(true); return; }
        }
        for (BlockPos pos:helper.getToDestroy())
            if (WardService.get(level).at(pos)!=null || crossesInward(level,origin,Vec3.atCenterOf(pos))) { event.setCanceled(true); return; }
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void fluidPlace(BlockEvent.FluidPlaceBlockEvent event) {
        if (event.getLevel() instanceof ServerLevel level && crossesInward(level,Vec3.atCenterOf(event.getLiquidPos()),Vec3.atCenterOf(event.getPos()))) event.setCanceled(true);
    }
    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) LAST_IMPACT.remove(level);
        TICK_SOURCES.remove(); BLOCK_SOURCES.remove();
    }

    private static void emitImpact(ServerLevel level, WardRecord ward, Vec3 point, float strength) {
        Map<WardRecord,Long> last=LAST_IMPACT.computeIfAbsent(level,l -> new java.util.WeakHashMap<>());
        long tick=level.getGameTime(), previous=last.getOrDefault(ward,Long.MIN_VALUE/2);
        if (tick-previous<4) return; // at most five small impact packets per second per ward
        last.put(ward,tick);
        WardNetwork.impact(level,ward,point,strength);
    }
    private static Vec3 surface(WardRecord ward, Vec3 toward) {
        Vec3 delta=toward.subtract(ward.center());
        return ward.center().add(delta.lengthSqr()<1e-9 ? new Vec3(ward.radius(),0,0) : delta.normalize().scale(ward.radius()));
    }
    private static BoundaryMath.Point point(Vec3 v) { return new BoundaryMath.Point(v.x,v.y,v.z); }
    private static BoundaryMath.Box box(AABB b) { return new BoundaryMath.Box(b.minX,b.minY,b.minZ,b.maxX,b.maxY,b.maxZ); }
}
