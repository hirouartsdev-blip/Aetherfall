package dev.minezinho.ward.defense;

import io.redspace.ironsspellbooks.entity.mobs.IMagicSummon;
import io.redspace.ironsspellbooks.entity.spells.AbstractMagicProjectile;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Owner lookup for spell entities which do not extend vanilla Projectile.
 * Only named owner accessors/fields are considered and their lookup is cached. */
final class SpellEntityCompat {
    private SpellEntityCompat() {}

    private static final Method CAN_HIT=nativeMethod(Projectile.class,"canHitEntity",Entity.class);
    private static final Method IRON_HITS=nativeMethod(AbstractMagicProjectile.class,"raycastForEntitiesAlongPath",Vec3.class,Vec3.class);

    @Nullable private static Method nativeMethod(Class<?> type,String name,Class<?>... arguments) {
        try {
            Method method=type.getDeclaredMethod(name,arguments);
            return method.trySetAccessible() ? method : null;
        } catch (ReflectiveOperationException | RuntimeException ignored) { return null; }
    }

    /** Native hit prediction is only requested when a ward is actually in the
     * movement path. A hit before the shell must run normally before ward logic.
     * Null means the native query could not be reproduced; callers then defer to
     * the actual impact event and movement hooks rather than guessing. */
    @Nullable static HitResult firstNativeHit(Projectile projectile,Vec3 movement) {
        Vec3 start=projectile.position(), end=start.add(movement);
        try {
            HitResult block=projectile.level().clip(new ClipContext(start,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,projectile));
            if (projectile instanceof AbstractMagicProjectile magic) {
                if (IRON_HITS==null) return null;
                Vec3 entityEnd=magic.collidesWithBlocks() && block.getType()!=HitResult.Type.MISS ? block.getLocation() : end;
                Object value=IRON_HITS.invoke(magic,entityEnd,start);
                if (!(value instanceof List<?> hits)) return null;
                // Iron's returns its valid hits ordered by distance and invokes
                // them before its block hit, including piercing projectiles.
                for (Object hit:hits) if (hit instanceof HitResult result && result.getType()!=HitResult.Type.MISS) return result;
                return block;
            }
            if (CAN_HIT==null) return null;
            Vec3 entityEnd=block.getType()!=HitResult.Type.MISS ? block.getLocation() : end;
            EntityHitResult hit=ProjectileUtil.getEntityHitResult(projectile.level(),projectile,start,entityEnd,
                    projectile.getBoundingBox().expandTowards(movement).inflate(1),target -> {
                        try { return Boolean.TRUE.equals(CAN_HIT.invoke(projectile,target)); }
                        catch (ReflectiveOperationException | RuntimeException failure) { throw new NativePredictionFailure(); }
                    });
            if (hit==null) return block;
            // Vanilla's helper returns the target's center, not its ray entry.
            // Use the same inflated hitbox to compare actual distances.
            AABB box=hit.getEntity().getBoundingBox().inflate(.3);
            Vec3 point=box.contains(start) ? start : box.clip(start,entityEnd).orElse(hit.getLocation());
            return new EntityHitResult(hit.getEntity(),point);
        } catch (ReflectiveOperationException | RuntimeException ignored) { return null; }
    }

    private static final class NativePredictionFailure extends RuntimeException {
        private NativePredictionFailure() { super(null,null,false,false); }
    }

    private static final ClassValue<List<Method>> OWNERS = new ClassValue<>() {
        @Override protected List<Method> computeValue(Class<?> type) {
            List<Method> result = new ArrayList<>();
            for (String name : List.of("getOwner", "getSummoner", "getCaster", "getShooter", "getCause", "getOwnerUUID", "getCasterUUID")) {
                try {
                    Method method = type.getMethod(name);
                    if (Entity.class.isAssignableFrom(method.getReturnType()) || method.getReturnType() == UUID.class)
                        result.add(method);
                } catch (ReflectiveOperationException ignored) { }
            }
            return List.copyOf(result);
        }
    };
    private static final ClassValue<List<Field>> OWNER_FIELDS = new ClassValue<>() {
        @Override protected List<Field> computeValue(Class<?> type) {
            List<Field> result = new ArrayList<>();
            int depth=0;
            for (Class<?> current=type;current!=null && current!=Entity.class && depth++<8;current=current.getSuperclass()) {
                for (String name : List.of("owner", "caster", "summoner", "shooter", "ownerUUID", "casterUUID")) {
                    try {
                        Field field=current.getDeclaredField(name);
                        if (!Modifier.isStatic(field.getModifiers()) && (Entity.class.isAssignableFrom(field.getType())
                                || field.getType()==UUID.class) && field.trySetAccessible()) result.add(field);
                    } catch (ReflectiveOperationException | RuntimeException ignored) { }
                }
            }
            return List.copyOf(result);
        }
    };
    private static final ClassValue<Boolean> SPELL_TYPES = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> type) {
            String name = type.getName().toLowerCase(Locale.ROOT);
            return name.contains(".spells.") || name.contains("projectile") || name.contains("missile")
                    || name.contains("bullet") || name.contains("fireball") || name.contains("breath")
                    || name.contains("laser") || name.contains("beam") || name.contains("grenade")
                    || name.contains("tornado") || name.contains("vortex") || name.contains("lightning");
        }
    };

    static boolean isSpellEntity(Entity entity) {
        return !(entity instanceof LivingEntity) && (entity instanceof Projectile || entity instanceof AreaEffectCloud
                || entity instanceof EvokerFangs || entity instanceof IMagicSummon
                || entity.getType().is(EntityTypeTags.IMPACT_PROJECTILES) || SPELL_TYPES.get(entity.getClass()));
    }

    @Nullable static Entity owner(Entity entity) {
        if (entity instanceof Projectile projectile && projectile.getOwner() != null) return projectile.getOwner();
        if (entity instanceof OwnableEntity ownable && ownable.getOwner() != null) return ownable.getOwner();
        if (entity instanceof AreaEffectCloud cloud && cloud.getOwner() != null) return cloud.getOwner();
        if (entity instanceof IMagicSummon summon && summon.getSummoner() != null) return summon.getSummoner();
        for (Method method : OWNERS.get(entity.getClass())) {
            try {
                Object value = method.invoke(entity);
                if (value instanceof Entity owner && owner != entity) return owner;
                if (value instanceof UUID uuid && entity.level() instanceof ServerLevel level) {
                    Entity owner = level.getEntity(uuid);
                    if (owner != null && owner != entity) return owner;
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) { }
        }
        for (Field field : OWNER_FIELDS.get(entity.getClass())) {
            try {
                Object value=field.get(entity);
                if (value instanceof Entity owner && owner!=entity) return owner;
                if (value instanceof UUID uuid && entity.level() instanceof ServerLevel level) {
                    Entity owner=level.getEntity(uuid);
                    if (owner!=null && owner!=entity) return owner;
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) { }
        }
        return null;
    }
}
