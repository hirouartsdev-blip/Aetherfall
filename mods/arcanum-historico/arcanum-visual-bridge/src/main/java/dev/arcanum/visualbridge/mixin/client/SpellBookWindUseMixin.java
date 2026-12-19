package dev.arcanum.visualbridge.mixin.client;

import com.hollingsworth.arsnouveau.common.items.SpellBook;
import dev.arcanum.visualbridge.client.WindChannelInput;
import dev.arcanum.visualbridge.common.WindRecipe;
import dev.arcanum.visualbridge.server.WindChannelController;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Replaces only the client cast request for the single supported channel recipe. */
@Mixin(value = SpellBook.class, remap = false)
public abstract class SpellBookWindUseMixin {
    @Inject(method = "use", at = @At("HEAD"), cancellable = true, remap = false)
    private void arcanum$windUse(Level level, Player player, InteractionHand hand,
                                 CallbackInfoReturnable<InteractionResultHolder<ItemStack>> callback) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide && WindChannelController.ENABLED.get() && WindRecipe.isWindBook(stack)) {
            WindChannelInput.beginUse(hand);
            callback.setReturnValue(InteractionResultHolder.consume(stack));
        }
    }
}
