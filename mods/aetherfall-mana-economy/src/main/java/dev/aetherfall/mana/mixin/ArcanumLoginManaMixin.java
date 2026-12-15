package dev.aetherfall.mana.mixin;
import dev.aetherfall.mana.ManaEconomy;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Capture native NBT before Birth's same-priority login handler can clamp to a naked maximum. */
@Pseudo
@Mixin(targets="dev.arcanum.irons.manabirth.ManaBirthController",remap=false)
public abstract class ArcanumLoginManaMixin {
    @Inject(method="login",at=@At("HEAD"),remap=false)
    private static void aetherfall$beforeBirthLogin(PlayerEvent.PlayerLoggedInEvent event,CallbackInfo ci){
        if(event.getEntity() instanceof ServerPlayer player)ManaEconomy.stageLogin(player);
    }
}
