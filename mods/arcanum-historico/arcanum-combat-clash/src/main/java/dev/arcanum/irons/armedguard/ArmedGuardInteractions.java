package dev.arcanum.irons.armedguard;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Tests for existing use actions without invoking them or changing the world. */
final class ArmedGuardInteractions {
    private static final ClassValue<Boolean> BLOCK_HAS_USE = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> type) {
            return overrides(type, BlockBehaviour.class, "useWithoutItem", BlockState.class,
                    Level.class, BlockPos.class, Player.class, BlockHitResult.class)
                || overrides(type, BlockBehaviour.class, "useItemOn", ItemStack.class,
                    BlockState.class, Level.class, BlockPos.class, Player.class,
                    InteractionHand.class, BlockHitResult.class);
        }
    };
    private static final ClassValue<Boolean> ITEM_HAS_USE_ON = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> type) {
            return overrides(type, Item.class, "useOn", UseOnContext.class);
        }
    };

    static boolean canGuardAtBlock(Player player, BlockPos pos) {
        if (player == null || pos == null || !player.level().hasChunkAt(pos)) return false;
        // A wall or floor should not prevent raising a sword. Containers, doors,
        // crafting stations and other blocks with a use action retain RMB priority.
        return !ITEM_HAS_USE_ON.get(player.getMainHandItem().getItem().getClass())
            && !BLOCK_HAS_USE.get(player.level().getBlockState(pos).getBlock().getClass());
    }

    private static boolean overrides(Class<?> type, Class<?> defaultOwner, String method, Class<?>... parameters) {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try {
                current.getDeclaredMethod(method, parameters);
                return current != defaultOwner;
            } catch (NoSuchMethodException ignored) {
                // Look through modded base classes as well as vanilla subclasses.
            } catch (LinkageError | SecurityException ignored) {
                return true;
            }
        }
        return true;
    }

    private ArmedGuardInteractions() {}
}
