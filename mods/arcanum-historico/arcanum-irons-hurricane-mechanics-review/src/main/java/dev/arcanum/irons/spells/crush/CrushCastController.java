package dev.arcanum.irons.spells.crush;

import dev.arcanum.irons.tuning.CrushTuning;
import dev.arcanum.irons.tuning.TuningCastSnapshot;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Preparation ends with Iron; an already launched, paid falling mass owns its own lifetime. */
public final class CrushCastController {
    private static final Map<UUID, State> CASTS = new HashMap<>();
    private static final Set<UUID> REJECTED = new HashSet<>();

    public static void begin(LivingEntity caster, TuningCastSnapshot snapshot) {
        if (snapshot != null && (!snapshot.playerId().equals(caster.getUUID())
                || !snapshot.spellId().equals(ArcanumCrushSpell.ID))) throw new IllegalArgumentException("Invalid Crush snapshot");
        end(caster);
        CASTS.put(caster.getUUID(), new State(snapshot));
    }
    static State state(LivingEntity caster) { return CASTS.get(caster.getUUID()); }
    static void select(LivingEntity caster, LivingEntity target, float radius, double range) {
        State state = state(caster);
        if (state == null) { begin(caster, null); state = state(caster); }
        state.target = target;
        state.mark = new Vec3(target.getX(), target.getBoundingBox().minY, target.getZ());
        state.radius = radius;
        state.range = range;
    }
    static boolean beginCommit(LivingEntity caster) {
        State state = state(caster);
        if (state == null || state.committing || state.consumed) return false;
        state.committing = true;
        return true;
    }
    static State consumeEffect(LivingEntity caster) {
        State state = state(caster);
        if (state == null || !state.committing || state.consumed) return null;
        state.consumed = true;
        return state;
    }
    static void reject(LivingEntity caster) { REJECTED.add(caster.getUUID()); }
    static boolean wasRejected(LivingEntity caster) { return REJECTED.contains(caster.getUUID()); }
    public static void end(LivingEntity caster) {
        State state = CASTS.remove(caster.getUUID());
        if (state != null && state.marker != null && !state.marker.wasLaunched()) state.marker.cancelPreparation();
        REJECTED.remove(caster.getUUID());
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) { end(event.getEntity()); }
    @SubscribeEvent public static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) { end(event.getEntity()); }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) {
        CASTS.values().forEach(state -> { if (state.marker != null && !state.marker.wasLaunched()) state.marker.cancelPreparation(); });
        CASTS.clear(); REJECTED.clear();
    }
    static final class State {
        final TuningCastSnapshot snapshot;
        final CrushTuning tuning;
        LivingEntity target;
        Vec3 mark;
        float radius;
        double range;
        ArcanumCrushEntity marker;
        boolean committing, consumed;
        State(TuningCastSnapshot snapshot) {
            this.snapshot = snapshot;
            this.tuning = snapshot == null ? CrushTuning.DEFAULT : snapshot.crush();
        }
    }
    private CrushCastController() { }
}
