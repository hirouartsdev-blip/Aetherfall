package dev.aetherfall.mana.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.datafixers.util.Either;
import dev.aetherfall.mana.DayRestSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Native server checks and mod vetoes run unchanged; only the daylight rejection is bypassed. */
@Mixin(ServerPlayer.class)
public abstract class DayRestStartMixin {
    @WrapMethod(method = "startSleepInBed")
    private Either<Player.BedSleepingProblem, Unit> aetherfall$attempt(BlockPos bed,
            Operation<Either<Player.BedSleepingProblem, Unit>> original) {
        var player = (ServerPlayer) (Object) this;
        try (var attempt = DayRestSystem.beginAttempt(player, bed)) {
            var result = original.call(bed);
            attempt.finished(result.right().isPresent());
            return result;
        }
    }

    // This synthetic method is the vanilla validation supplier in NeoForge 21.1.259.
    @WrapOperation(method = "lambda$startSleepInBed$13", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;isDay()Z"), remap = false)
    private boolean aetherfall$allowNativeDayRest(Level level, Operation<Boolean> original) {
        return !DayRestSystem.daytimeAttempt((ServerPlayer) (Object) this) && original.call(level);
    }

    @Inject(method = "lambda$startSleepInBed$14", at = @At("HEAD"), cancellable = true, remap = false)
    private void aetherfall$dayRestDoesNotAwardNightSleep(Unit unit, CallbackInfo info) {
        if (DayRestSystem.isDayRest((ServerPlayer) (Object) this)) info.cancel();
    }

    @WrapOperation(method = "startSleeping", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;resetStat(Lnet/minecraft/stats/Stat;)V"))
    private void aetherfall$dayRestDoesNotResetRestStat(ServerPlayer player, Stat<?> stat,
                                                      Operation<Void> original) {
        if (!DayRestSystem.daytimeAttempt(player)) original.call(player, stat);
    }
}
