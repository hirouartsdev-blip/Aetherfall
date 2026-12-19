package dev.aetherfall.mana.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.datafixers.util.Either;
import dev.aetherfall.mana.DayRestSystem;
import net.minecraft.advancements.critereon.PlayerTrigger;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

/** Comforts validates beds itself and calls startSleeping directly instead of startSleepInBed. */
@Pseudo
@Mixin(targets = "com.illusivesoulworks.comforts.common.block.BaseComfortsBlock", remap = false)
public abstract class ComfortsDayRestMixin {
    @WrapMethod(method = "trySleep", remap = false)
    private static Either<Player.BedSleepingProblem, Unit> aetherfall$comfortsAttempt(ServerPlayer player,
            BlockPos bed, boolean validateOnly, Operation<Either<Player.BedSleepingProblem, Unit>> original) {
        try (var attempt = DayRestSystem.beginAttempt(player, bed)) {
            var result = original.call(player, bed, validateOnly);
            attempt.finished(!validateOnly && result.right().isPresent());
            return result;
        }
    }

    @WrapOperation(method = "trySleep", at = @At(value = "INVOKE",
            target = "Lcom/illusivesoulworks/comforts/platform/services/ISleepEvents;isAwakeTime(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;)Z"), remap = false)
    private static boolean aetherfall$onlyBypassDaytimeRestriction(@Coerce Object events, Player player,
            BlockPos bed, Operation<Boolean> original) {
        // The original native/modded safety checks and final CanPlayerSleepEvent still run.
        return !(player instanceof ServerPlayer serverPlayer && DayRestSystem.daytimeAttempt(serverPlayer))
                && original.call(events, player, bed);
    }

    @WrapOperation(method = "trySleep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;awardStat(Lnet/minecraft/resources/ResourceLocation;)V"), remap = false)
    private static void aetherfall$dayRestDoesNotAwardSleepStat(ServerPlayer player,
            ResourceLocation stat, Operation<Void> original) {
        if (!DayRestSystem.daytimeAttempt(player)) original.call(player, stat);
    }

    @WrapOperation(method = "trySleep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/advancements/critereon/PlayerTrigger;trigger(Lnet/minecraft/server/level/ServerPlayer;)V"), remap = false)
    private static void aetherfall$dayRestDoesNotAwardSleepCriterion(PlayerTrigger trigger,
            ServerPlayer player, Operation<Void> original) {
        if (!DayRestSystem.daytimeAttempt(player)) original.call(trigger, player);
    }
}
