package dev.arcanum.irons.nomanaskill.mixin;

import daripher.skilltree.network.message.GainSkillPointMessage;
import dev.arcanum.irons.nomanaskill.NoManaSkillServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GainSkillPointMessage.class, remap = false)
public abstract class NoManaGainSkillPointMixin {
    @Inject(method = "receive", at = @At("HEAD"), cancellable = true)
    private static void arcanum$fasterPhysicalProgression(GainSkillPointMessage message, IPayloadContext context,
                                                          CallbackInfo callback) {
        if (context.player() instanceof ServerPlayer player && NoManaSkillServer.isWithoutMana(player)) {
            NoManaSkillServer.buyPoint(player);
            callback.cancel();
        }
    }
}
