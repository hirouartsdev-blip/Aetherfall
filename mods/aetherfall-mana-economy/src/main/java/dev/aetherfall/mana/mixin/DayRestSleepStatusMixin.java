package dev.aetherfall.mana.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.aetherfall.mana.DayRestSystem;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.SleepStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.List;

@Mixin(SleepStatus.class)
public abstract class DayRestSleepStatusMixin {
    @WrapOperation(method = "update", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;isSleeping()Z"))
    private boolean aetherfall$dayRestIsNotNightSleep(ServerPlayer player, Operation<Boolean> original) {
        return original.call(player) && !DayRestSystem.isDayRest(player);
    }

    @ModifyVariable(method = "areEnoughDeepSleeping", at = @At("HEAD"), argsOnly = true)
    private List<ServerPlayer> aetherfall$excludeDayRestOnlyFromDeepSleep(List<ServerPlayer> players) {
        // Do not filter SleepStatus.update's list: every resting player remains in activePlayers.
        return players.stream().filter(player -> !DayRestSystem.isDayRest(player)).toList();
    }
}
