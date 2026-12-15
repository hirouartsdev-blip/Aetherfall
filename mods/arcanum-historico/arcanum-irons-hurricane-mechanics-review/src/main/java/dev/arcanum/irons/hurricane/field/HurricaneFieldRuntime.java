package dev.arcanum.irons.hurricane.field;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Bounded server bookkeeping for transient field entities, with no separate mana state. */
public final class HurricaneFieldRuntime {
    private static final Set<HurricaneFieldEntity> FIELDS = new HashSet<>();
    private static boolean registered;

    public static void register() {
        if (!registered) {
            NeoForge.EVENT_BUS.register(HurricaneFieldRuntime.class);
            registered = true;
        }
    }
    static boolean canSpawn(ServerLevel level, LivingEntity owner) {
        prune();
        long active = FIELDS.stream().filter(f -> f.level().getServer() == level.getServer()).count();
        long owned = FIELDS.stream().filter(f -> f.level().getServer() == level.getServer()
                && owner.getUUID().equals(f.casterId())).count();
        return active < HurricaneFieldConfig.MAX_ACTIVE.get() && owned < HurricaneFieldConfig.MAX_PER_CASTER.get();
    }
    static void added(HurricaneFieldEntity field) { FIELDS.add(field); }
    static void removed(HurricaneFieldEntity field) { FIELDS.remove(field); }
    static List<HurricaneFieldEntity> fields(ServerLevel level) {
        prune();
        return FIELDS.stream().filter(f -> f.level() == level && f.ownerValid())
                .sorted(java.util.Comparator.comparingInt(HurricaneFieldEntity::getId)).toList();
    }
    private static void prune() { FIELDS.removeIf(HurricaneFieldEntity::isRemoved); }

    @SubscribeEvent public static void absorbFire(EntityTickEvent.Pre event) { HurricaneFireAbsorption.absorb(event); }
    @SubscribeEvent public static void tracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof HurricaneFieldEntity field && event.getEntity() instanceof ServerPlayer viewer)
            field.syncCaptures(viewer);
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) { stop(event.getEntity().getUUID()); }
    @SubscribeEvent public static void dimensionChanged(PlayerEvent.PlayerChangedDimensionEvent event) { stop(event.getEntity().getUUID()); }
    private static void stop(UUID owner) {
        for (HurricaneFieldEntity field : List.copyOf(FIELDS))
            if (owner.equals(field.casterId())) field.discard();
        prune();
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) {
        FIELDS.removeIf(f -> f.level().getServer() == event.getServer());
    }
    private HurricaneFieldRuntime() { }
}
