package dev.minezinho.ward.defense;

import dev.minezinho.ward.WardNetwork;
import dev.minezinho.ward.WardRecord;
import dev.minezinho.ward.WardService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import io.redspace.ironsspellbooks.api.events.SpellSummonEvent;
import io.redspace.ironsspellbooks.entity.spells.AbstractMagicProjectile;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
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
import java.util.WeakHashMap;
import java.lang.ref.WeakReference;

/** Server-authoritative perimeter defense. Work is driven by movement/events and
 * the SavedData spatial index; wards never scan the world's living entities. */
public final class WardDefense {
    private static final double CONTACT_MARGIN = .025;
    private static final ThreadLocal<Deque<Entity>> TICK_SOURCES = ThreadLocal.withInitial(ArrayDeque::new);
    private static final ThreadLocal<Deque<Vec3>> BLOCK_SOURCES = ThreadLocal.withInitial(ArrayDeque::new);
    private static final Map<ServerLevel, Map<WardRecord,Long>> LAST_IMPACT = new IdentityHashMap<>();
    // Some spells assign their persistent owner only after addFreshEntity. Keep
    // the native summon event's owner available during that join, without NBT.
    private static final Map<Entity,WeakReference<Entity>> SPELL_SOURCES = new WeakHashMap<>();
    // A known local birth remains local when its caster later walks away. Both
    // entity and ward keys are weak; origin is captured once, never inferred
    // later from the caster's new position.
    private static final Map<Entity,Map<WardRecord,Boolean>> HAZARD_ORIGINS = new WeakHashMap<>();
    private WardDefense() {}

    public static void register() { NeoForge.EVENT_BUS.register(WardDefense.class); }

    public static void pushBlockSource(BlockPos pos) { BLOCK_SOURCES.get().push(Vec3.atCenterOf(pos)); }
    public static void popBlockSource() { if (!BLOCK_SOURCES.get().isEmpty()) BLOCK_SOURCES.get().pop(); }
    @Nullable public static Entity currentSource() { return TICK_SOURCES.get().peek(); }

    private static boolean mover(Entity entity) {
        if (entity instanceof LivingEntity || SpellEntityCompat.isSpellEntity(entity)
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
        Contact contact=findContact(entity,movement);
        return contact==null ? movement : applyContact(entity,movement,contact);
    }

    private record Contact(ServerLevel level,WardRecord ward,double time,Vec3 point) {}

    @Nullable private static Contact findContact(Entity entity,Vec3 movement) {
        if (!(entity.level() instanceof ServerLevel level) || !entity.isAddedToLevel()
                || entity.isRemoved() || !mover(entity) || movement.lengthSqr() < 1e-12) return null;
        var data=WardService.get(level);
        if (data.all().isEmpty()) return null;
        List<AABB> boxes=MultipartCompat.hasParts(entity) ? MultipartCompat.boxes(entity) : null;
        AABB sweep=entity.getBoundingBox();
        if (boxes!=null) for (AABB box:boxes) sweep=sweep.minmax(box);
        sweep=sweep.expandTowards(movement);
        var candidates=data.within(sweep);
        if (candidates.isEmpty()) return null;
        if (boxes==null) boxes=List.of(entity.getBoundingBox());
        Entity root=MultipartCompat.root(entity);
        double earliest=Double.NaN;
        WardRecord collided=null;
        for (WardRecord ward:candidates) {
            if (!ward.active() || allowed(ward,entity)) continue;
            Vec3 center=ward.center();
            // Anything already present stays. A crossing is blocked only from outside.
            if (contains(ward,root.position())) continue;
            for (AABB box:boxes) {
                // An overlapping entity can leave, but overlap is never a pass
                // to advance farther inward on the next tick.
                if (ward.shape().intersects(box,center)
                        && movement.dot(ward.shape().normal(center,surface(ward,box.getCenter())))>=0) continue;
                double t=ward.shape().firstEntry(box,movement,center);
                if (!Double.isNaN(t) && (Double.isNaN(earliest) || t<earliest)) { earliest=t; collided=ward; }
            }
        }
        return collided==null ? null : new Contact(level,collided,earliest,
                surface(collided,entity.getBoundingBox().getCenter().add(movement.scale(earliest))));
    }

    private static Vec3 applyContact(Entity entity,Vec3 movement,Contact contact) {
        ServerLevel level=contact.level();
        WardRecord collided=contact.ward();
        Entity root=MultipartCompat.root(entity);
        double safe=Math.max(0,contact.time()-CONTACT_MARGIN/movement.length());
        emitImpact(level,collided,contact.point(),SpellEntityCompat.isSpellEntity(entity) ? .9f : .5f);
        if (SpellEntityCompat.isSpellEntity(entity) || entity instanceof PrimedTnt || entity instanceof FallingBlockEntity) {
            entity.discard();
            return Vec3.ZERO;
        }
        if (root instanceof Mob mob && mob.getTarget()!=null && contains(collided,mob.getTarget().position())) {
            mob.setTarget(null);
            mob.getNavigation().stop();
        }
        Vec3 normal=collided.shape().normal(collided.center(),contact.point());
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
            if (ward.shape().intersects(targetBox,ward.center())) {
                emitImpact(destination,ward,surface(ward,target),.7f);
                return true;
            }
        }
        return false;
    }

    public static boolean contains(WardRecord ward, Vec3 point) { return ward.shape().contains(ward.center(),point); }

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
            Entity actual=source, context=currentSource();
            if (context!=null && context!=source && trustedOrigin(context,ward)
                    && contains(ward,context.position()) && creditedOwner(context,source)) actual=context;
            Entity root=MultipartCompat.root(actual);
            if ((root instanceof Player && !ward.allows(root.getUUID())) || !contains(ward,root.position())) {
                emitImpact(level,ward,surface(ward,root.position()),.65f);
                return true;
            }
            if (sourceOutside(level,ward,actual)) return true;
        }
        return false;
    }

    /** Used for damage and status/fire application, including independent AoE entities. */
    public static boolean deniesEffect(Entity target, @Nullable Entity source, @Nullable Vec3 explicitOrigin) {
        if (!(target.level() instanceof ServerLevel level)) return false;
        if (source==null) source=currentSource();
        Vec3 origin=explicitOrigin;
        if (origin==null && source!=null) origin=MultipartCompat.root(source).position();
        if (origin==null) return false;
        for (WardRecord ward:WardService.get(level).near(target.position())) {
            if (!ward.active() || !contains(ward,target.position())) continue;
            Entity actual=source;
            Vec3 actualOrigin=origin;
            Entity context=currentSource();
            // Native potion/status callbacks sometimes credit the caster rather
            // than the arrow currently applying the effect. Preserve a verified
            // local shot even after its caster has left.
            if (context!=null && context!=source && source!=null && trustedOrigin(context,ward)
                    && contains(ward,context.position()) && creditedOwner(context,source)) {
                actual=context;
                if (explicitOrigin==null) actualOrigin=context.position();
            }
            Entity root=actual==null ? null : MultipartCompat.root(actual);
            if (!contains(ward,actualOrigin) || (root instanceof Player && !ward.allows(root.getUUID()))) {
                emitImpact(level,ward,surface(ward,actualOrigin),.7f);
                return true;
            }
            if (actual!=null && sourceOutside(level,ward,actual)) return true;
        }
        return false;
    }

    public static boolean crossesInward(ServerLevel level, Vec3 source, Vec3 target) {
        for (WardRecord ward:WardService.get(level).near(target))
            if (ward.active() && contains(ward,target) && !contains(ward,source)) return true;
        return false;
    }

    @Nullable private static Entity sourceOf(Entity entity) {
        Entity owner=SpellEntityCompat.owner(entity);
        if (owner!=null && owner!=entity) return owner;
        WeakReference<Entity> reference=SPELL_SOURCES.get(entity);
        Entity remembered=reference==null ? null : reference.get();
        return remembered!=entity ? remembered : null;
    }

    private static boolean trustedOrigin(Entity entity,WardRecord ward) {
        Map<WardRecord,Boolean> origins=HAZARD_ORIGINS.get(entity);
        return origins!=null && Boolean.TRUE.equals(origins.get(ward));
    }

    private static boolean creditedOwner(Entity hazard,Entity candidate) {
        Entity previous=hazard;
        for (int i=0;i<4;i++) {
            Entity owner=sourceOf(previous);
            if (owner==candidate) return true;
            if (owner==null || owner==previous) return false;
            previous=owner;
        }
        return false;
    }

    private static boolean trustedDirectForTarget(Entity target,@Nullable Entity direct) {
        if (direct==null || !(target.level() instanceof ServerLevel level)) return false;
        boolean protectedTarget=false;
        for (WardRecord ward:WardService.get(level).near(target.position())) {
            if (!ward.active() || !contains(ward,target.position())) continue;
            if (!contains(ward,direct.position()) || !trustedOrigin(direct,ward)) return false;
            protectedTarget=true;
        }
        return protectedTarget;
    }

    private static void captureOrigin(ServerLevel level,Entity entity,@Nullable Entity source,boolean savedResident) {
        if (!SpellEntityCompat.isSpellEntity(entity)) return;
        for (WardRecord ward:WardService.get(level).near(entity.position())) {
            if (!contains(ward,entity.position())) continue;
            Map<WardRecord,Boolean> origins=HAZARD_ORIGINS.computeIfAbsent(entity,ignored -> new WeakHashMap<>());
            if (!origins.containsKey(ward))
                origins.put(ward,savedResident || (source!=null && !sourceOutside(level,ward,source)));
        }
    }

    private static boolean sourceOutside(ServerLevel level, WardRecord ward, Entity source) {
        Entity previous=null;
        for (int i=0;i<4 && source!=null && source!=previous;i++) {
            Entity root=MultipartCompat.root(source);
            if (root.level()!=level || !contains(ward,root.position()) || (root instanceof Player && !ward.allows(root.getUUID()))) return true;
            if (trustedOrigin(source,ward)) return false;
            previous=source;
            source=sourceOf(source);
        }
        return false;
    }

    private static Vec3 outsideOrigin(WardRecord ward, Entity source) {
        Vec3 fallback=source.position();
        Entity previous=null;
        for (int i=0;i<4 && source!=null && source!=previous;i++) {
            if (!contains(ward,source.position())) return source.position();
            previous=source;
            source=sourceOf(source);
        }
        return fallback;
    }

    /** Called again after Iron's homing update, immediately before hit detection. */
    public static boolean beforeProjectileCollision(Entity entity) {
        if (!(entity.level() instanceof ServerLevel level) || entity.isRemoved()) return entity.isRemoved();
        Entity source=sourceOf(entity);
        if (source!=null) {
            for (WardRecord ward:WardService.get(level).near(entity.position())) {
                if (ward.active() && contains(ward,entity.position()) && sourceOutside(level,ward,entity)) {
                    emitImpact(level,ward,surface(ward,source.position()),.9f);
                    entity.discard();
                    return true;
                }
            }
        }
        // Non-projectile hazards collide through their actual movement hooks;
        // predicting their tick here would ignore their own physics collisions.
        if (!(entity instanceof Projectile projectile)) return false;
        Vec3 movement=entity.getDeltaMovement();
        Contact contact=findContact(entity,movement);
        if (contact==null) return false;
        HitResult nativeHit=SpellEntityCompat.firstNativeHit(projectile,movement);
        if (nativeHit==null) return false;
        if (nativeHit.getType()!=HitResult.Type.MISS) {
            double hitTime=nativeHit.getLocation().subtract(entity.position()).dot(movement)/movement.lengthSqr();
            // Let the real external impact run. Piercing shots' later hits are
            // still checked separately by their actual native impact event.
            if (hitTime>=-1e-8 && hitTime<contact.time()-1e-8) return false;
        }
        applyContact(entity,movement,contact);
        return entity.isRemoved();
    }

    /** A hit may be computed before a projectile updates its own position. The
     * complete segment is checked, including paths whose two ends are outside. */
    public static boolean blockProjectileImpact(Entity projectile, HitResult hit) {
        if (!(projectile.level() instanceof ServerLevel level) || hit.getType()==HitResult.Type.MISS) return projectile.isRemoved();
        if (projectile.isRemoved()) return true;
        Vec3 start=projectile.position(), end=hit.getLocation();
        Entity source=sourceOf(projectile);
        WardRecord first=null;
        double earliest=Double.NaN;
        for (WardRecord ward:WardService.get(level).along(start,end)) {
            if (!ward.active()) continue;
            if (contains(ward,start)) {
                if (source!=null && sourceOutside(level,ward,projectile)) {
                    emitImpact(level,ward,surface(ward,source.position()),.95f);
                    projectile.discard();
                    return true;
                }
                continue;
            }
            Vec3 direction=end.subtract(start);
            if (ward.shape().normalizedSquared(start.subtract(ward.center()))<=1+1e-8
                    && direction.dot(ward.shape().normal(ward.center(),start))>=0) continue;
            double t=ward.shape().firstPointEntry(start,end,ward.center());
            if (!Double.isNaN(t) && (Double.isNaN(earliest) || t<earliest)) { earliest=t; first=ward; }
        }
        if (first==null) return false;
        emitImpact(level,first,start.add(end.subtract(start).scale(earliest)),.95f);
        projectile.discard();
        return true;
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void projectileImpact(ProjectileImpactEvent event) {
        if (blockProjectileImpact(event.getProjectile(),event.getRayTraceResult())) event.setCanceled(true);
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void beforeProjectile(EntityTickEvent.Pre event) {
        Entity entity=event.getEntity();
        if (!(SpellEntityCompat.isSpellEntity(entity) || entity instanceof PrimedTnt || entity instanceof FallingBlockEntity)
                || !(entity.level() instanceof ServerLevel)) return;
        // Its tick updates homing first. IronProjectileMixin guards the ensuing
        // collision call with the final velocity, not this tick's stale one.
        if (entity instanceof AbstractMagicProjectile) return;
        // Vanilla and Iron's check hits before setting their next position. Sweep
        // before the tick, so a fast shot cannot apply damage beyond the shell.
        if (beforeProjectileCollision(entity)) event.setCanceled(true);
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
        Entity source=sourceOf(event.getEntity());
        if (source!=null && !redirectExternalSpawn(event.getLevel().getLevel(),event.getEntity(),source)) {
            event.setResult(MobSpawnEvent.PositionCheck.Result.FAIL);
            return;
        }
        if (source==null && event.getSpawnType()!=MobSpawnType.MOB_SUMMONED && hostile(event.getEntity())
                && protectedPosition(event.getLevel().getLevel(),event.getEntity().position()))
            event.setResult(MobSpawnEvent.PositionCheck.Result.FAIL);
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void finalizeSpawn(FinalizeSpawnEvent event) {
        Entity source=sourceOf(event.getEntity());
        if (source!=null && !redirectExternalSpawn(event.getLevel().getLevel(),event.getEntity(),source)) {
            event.setSpawnCancelled(true);
            return;
        }
        // Native summoning can publish its caster after finalizeSpawn. The join
        // below still refuses unknown hostile creatures before they enter world.
        if (source==null && event.getSpawnType()!=MobSpawnType.MOB_SUMMONED && hostile(event.getEntity())
                && protectedPosition(event.getLevel().getLevel(),event.getEntity().position())) event.setSpawnCancelled(true);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void spellSummon(SpellSummonEvent<?> event) {
        LivingEntity creature=event.getCreature();
        if (creature==null || !(creature.level() instanceof ServerLevel level) || creature.isAddedToLevel()) return;
        SPELL_SOURCES.put(creature,new WeakReference<>(event.getCaster()));
        if (!redirectExternalSpawn(level,creature,event.getCaster())) {
            if (creature instanceof Mob mob) mob.setSpawnCancelled(true);
            creature.discard();
        }
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void joining(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Entity entity=event.getEntity();
        if (event.loadedFromDisk()) { captureOrigin(level,entity,null,true); return; }
        Entity source=sourceOf(entity);
        if (source==null && currentSource()!=entity) source=currentSource();
        captureOrigin(level,entity,source,false);
        if (source!=null && (entity instanceof LivingEntity || SpellEntityCompat.isSpellEntity(entity)
                || entity instanceof PrimedTnt || entity instanceof FallingBlockEntity)) {
            SPELL_SOURCES.put(entity,new WeakReference<>(source));
            if (!redirectExternalSpawn(level,entity,source)) { event.setCanceled(true); return; }
        }
        if (source==null && hostile(entity) && protectedPosition(level,entity.position())) event.setCanceled(true);
    }

    /** Redirect an external caster's requested spawn to the first shell hit.
     * Its entire hitbox is placed beyond the supporting tangent plane. This is
     * event-driven and never loads chunks to find a placement. */
    private static boolean redirectExternalSpawn(ServerLevel level, Entity entity, Entity source) {
        if (entity.isRemoved()) return false;
        for (int pass=0;pass<8;pass++) {
            WardRecord blocked=null;
            double earliest=Double.NaN;
            Vec3 shell=null, end=entity.position();
            for (WardRecord ward:WardService.get(level).within(entity.getBoundingBox())) {
                if (!ward.active() || !sourceOutside(level,ward,source)
                        || !ward.shape().intersects(entity.getBoundingBox(),ward.center())) continue;
                Vec3 start=outsideOrigin(ward,source);
                double t=contains(ward,start) ? Double.NaN : ward.shape().firstPointEntry(start,end,ward.center());
                if (blocked==null || (!Double.isNaN(t) && (Double.isNaN(earliest) || t<earliest))) {
                    earliest=t; blocked=ward;
                    shell=Double.isNaN(t) ? surface(ward,start) : start.add(end.subtract(start).scale(t));
                }
            }
            if (blocked==null) return true;
            Vec3 normal=blocked.shape().normal(blocked.center(),shell);
            AABB box=entity.getBoundingBox();
            Vec3 offset=box.getCenter().subtract(entity.position());
            double support=(box.getXsize()*Math.abs(normal.x)+box.getYsize()*Math.abs(normal.y)
                    +box.getZsize()*Math.abs(normal.z))*.5-offset.dot(normal)+.075;
            Vec3 destination=shell.add(normal.scale(Math.max(.075,support)));
            emitImpact(level,blocked,shell,.85f);
            BlockPos pos=BlockPos.containing(destination);
            if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)) return false;
            entity.setPos(destination);
        }
        return false;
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
        // Check the projectile/AoE as well as its credited caster. A resident
        // caster must not make an outside projectile's impact count as inside.
        Entity direct=damage.getDirectEntity(), caster=damage.getEntity();
        if (deniesEffect(event.getEntity(),direct,damage.getSourcePosition())
                || (caster!=null && caster!=direct && !trustedDirectForTarget(event.getEntity(),direct)
                && deniesEffect(event.getEntity(),caster,null))) event.setCanceled(true);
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
        if (event.getLevel() instanceof ServerLevel level) {
            LAST_IMPACT.remove(level);
            SPELL_SOURCES.entrySet().removeIf(entry -> entry.getKey().level()==level);
            HAZARD_ORIGINS.entrySet().removeIf(entry -> entry.getKey().level()==level);
        }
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
        return ward.shape().surface(ward.center(),toward);
    }
}
