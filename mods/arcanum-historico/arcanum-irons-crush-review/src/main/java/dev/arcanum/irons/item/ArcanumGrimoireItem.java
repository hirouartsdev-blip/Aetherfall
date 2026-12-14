package dev.arcanum.irons.item;

import io.redspace.ironsspellbooks.item.SpellBook;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import java.util.List;

/** Uses native Curios equipment and the native Iron spell wheel/cast key. */
public final class ArcanumGrimoireItem extends SpellBook {
    // Installed only by the client bootstrap; dedicated servers load no screen classes.
    public static Runnable OPEN_EDITOR = () -> { };

    public ArcanumGrimoireItem(Properties properties) { super(8, properties); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack book = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            if (level.isClientSide) OPEN_EDITOR.run();
            return InteractionResultHolder.sidedSuccess(book, level.isClientSide);
        }
        return super.use(level, player, hand);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        tooltip.add(Component.translatable("item.arcanum.grimoire.edit"));
    }
}
