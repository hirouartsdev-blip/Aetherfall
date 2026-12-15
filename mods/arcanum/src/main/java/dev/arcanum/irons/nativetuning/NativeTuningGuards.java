package dev.arcanum.irons.nativetuning;

import dev.arcanum.irons.tuning.TuningService;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/** Concrete overrides must reject callbacks entered by pre-payment or recursive event listeners. */
public final class NativeTuningGuards {
    public static void runEffect(String id, Level world, int level, LivingEntity caster, CastSource source,
                                 MagicData magic, Runnable original) {
        if (caster instanceof ServerPlayer player) {
            var active = TuningService.currentCast(player);
            if (active != null && active.spellId().toString().equals(id)) {
                var payment = NativeTuningPayment.current(player);
                if (world != player.level() || payment == null || !payment.claimEffect(level, source)) return;
            }
        }
        try (var isolated = NativeTuningContext.isolate(id, caster, source == CastSource.SPELLBOOK)) { original.run(); }
    }
    public static void runTick(String id, Level world, int level, LivingEntity caster, MagicData magic, Runnable original) {
        if (caster instanceof ServerPlayer player) {
            var active = TuningService.currentCast(player);
            if (active != null && active.spellId().toString().equals(id)) {
                if (world != player.level() || active.level() != level || NativeTuningContext.current() != active
                        || !NativeTuningContext.claimCallback(NativeTuningContext.Phase.CHANNEL)) return;
            }
        }
        try (var isolated = NativeTuningContext.isolate(id, caster, magic.getCastSource() == CastSource.SPELLBOOK)) { original.run(); }
    }
    private NativeTuningGuards() { }
}
