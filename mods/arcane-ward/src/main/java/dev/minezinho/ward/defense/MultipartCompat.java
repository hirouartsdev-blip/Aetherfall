package dev.minezinho.ward.defense;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.entity.PartEntity;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** Optional Ice and Fire CE support without making the ward depend on that mod.
 * The supplied CE source uses separately spawned DragonPartEntity fields rather
 * than NeoForge PartEntity. Reflection is resolved once per class, not per tick. */
final class MultipartCompat {
    private MultipartCompat() {}
    private static final String ICE_PACKAGE = "com.iafenvoy.iceandfire.entity.";
    private static final ClassValue<List<Field>> ICE_PARTS = new ClassValue<>() {
        @Override protected List<Field> computeValue(Class<?> type) {
            if (!type.getName().startsWith(ICE_PACKAGE)) return List.of();
            List<Field> fields = new ArrayList<>();
            for (Class<?> c=type;c!=null && c!=Entity.class;c=c.getSuperclass()) {
                for (Field f:c.getDeclaredFields()) {
                    if (Entity.class.isAssignableFrom(f.getType()) && f.getName().endsWith("Part") && f.trySetAccessible()) fields.add(f);
                }
            }
            return List.copyOf(fields);
        }
    };
    private static final ClassValue<Method> ICE_PARENT = new ClassValue<>() {
        @Override protected Method computeValue(Class<?> type) {
            if (!type.getName().startsWith(ICE_PACKAGE)) return null;
            try {
                Method m = type.getMethod("getParent");
                return Entity.class.isAssignableFrom(m.getReturnType()) ? m : null;
            } catch (ReflectiveOperationException ignored) { return null; }
        }
    };

    static Entity root(Entity entity) {
        if (entity instanceof PartEntity<?> part) return part.getParent();
        Method method = ICE_PARENT.get(entity.getClass());
        if (method != null) {
            try { if (method.invoke(entity) instanceof Entity parent) return parent; }
            catch (ReflectiveOperationException ignored) { }
        }
        return entity;
    }

    static List<AABB> boxes(Entity entity) {
        List<AABB> result = new ArrayList<>();
        result.add(entity.getBoundingBox());
        if (entity.isMultipartEntity() && entity.getParts() != null) {
            for (PartEntity<?> part:entity.getParts()) if (part!=null && !part.isRemoved()) result.add(part.getBoundingBox());
        }
        for (Field field:ICE_PARTS.get(entity.getClass())) {
            try { if (field.get(entity) instanceof Entity part && !part.isRemoved()) result.add(part.getBoundingBox()); }
            catch (IllegalAccessException ignored) { }
        }
        return result;
    }

    static boolean hasParts(Entity entity) {
        return entity.isMultipartEntity() || !ICE_PARTS.get(entity.getClass()).isEmpty();
    }
}
