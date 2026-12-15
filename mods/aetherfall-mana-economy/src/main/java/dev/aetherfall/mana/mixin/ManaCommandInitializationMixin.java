package dev.aetherfall.mana.mixin;
import dev.aetherfall.mana.ManaEconomy;
import io.redspace.ironsspellbooks.command.ManaCommand;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import java.util.Collection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
/** Reject, rather than silently misapply, commands during the brief equipment restoration window. */
@Mixin(value=ManaCommand.class,remap=false)
public abstract class ManaCommandInitializationMixin {
    @Inject(method="changeMana",at=@At("HEAD"),cancellable=true,remap=false)
    private static void aetherfall$waitForTargets(CommandSourceStack source,Collection<ServerPlayer> targets,
                                                 int amount,boolean set,CallbackInfoReturnable<Integer> ci){
        if(targets.stream().anyMatch(ManaEconomy::loginPending)){
            source.sendFailure(Component.literal("A mana de um alvo ainda está carregando. Repita o comando após a entrada terminar."));
            ci.setReturnValue(0);
        }
    }
    @Inject(method="getMana",at=@At("HEAD"),cancellable=true,remap=false)
    private static void aetherfall$waitForRead(CommandSourceStack source,ServerPlayer target,CallbackInfoReturnable<Integer> ci){
        if(ManaEconomy.loginPending(target)){
            source.sendFailure(Component.literal("A mana deste jogador ainda está carregando. Repita o comando em instantes."));
            ci.setReturnValue(0);
        }
    }
}
