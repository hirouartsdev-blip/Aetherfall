package dev.aetherfall.mana.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.aetherfall.mana.DayRestSystem;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.event.EventHooks;
import org.spongepowered.asm.mixin.Mixin;

/** Normalize only the daytime default before the event, so all other mods retain their veto. */
@Mixin(value = EventHooks.class, remap = false)
public abstract class DayRestContinueMixin {
    @WrapMethod(method = "canEntityContinueSleeping")
    private static boolean aetherfall$nativeContinue(LivingEntity sleeper, Player.BedSleepingProblem problem,
                                                     Operation<Boolean> original) {
        if (sleeper instanceof ServerPlayer player && DayRestSystem.isDayRest(player)
                && DayRestSystem.isDaytime(player.level()) && problem == Player.BedSleepingProblem.NOT_POSSIBLE_NOW) {
            return original.call(sleeper, null);
        }
        return original.call(sleeper, problem);
    }
}
