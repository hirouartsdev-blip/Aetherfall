package dev.aetherfall.lwe.combat.loot;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.entity.CivilianBody;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Pedido do dono: "seria interessante ver um NPC andando de mochila com um monte de item, mas caso você tentar mexer na
 * mochila dele, ele te rouba". Jogador agachado, por trás do NPC de mochila, clica nele: o NPC percebe, se vira e pega
 * o que o jogador tinha na mão (vai para a tesouraria da vila dele). Configuração {@code combat.backpackTheft}.
 */
@EventBusSubscriber(modid = LivingWorld.MOD_ID)
public final class BackpackTheft {
    private BackpackTheft() {}

    @SubscribeEvent
    public static void interact(PlayerInteractEvent.EntityInteract ev) {
        if (!(ev.getTarget() instanceof CivilianBody b) || !(ev.getLevel() instanceof ServerLevel level)) return;
        Player p = ev.getEntity();
        if (!p.isShiftKeyDown() || b.backpack().isEmpty() || !dev.aetherfall.lwe.core.LweConfig.BACKPACK_THEFT.get()) return;
        if (!behind(b, p)) return;
        ev.setCanceled(true);
        ev.setCancellationResult(InteractionResult.SUCCESS);
        if (ev.getHand() != InteractionHand.MAIN_HAND) return;
        b.getLookControl().setLookAt(p);
        b.setYHeadRot(b.getYHeadRot() + 180);
        ItemStack hand = p.getMainHandItem();
        if (hand.isEmpty()) {
            p.displayClientMessage(Component.literal(b.getName().getString() + " te pegou mexendo na mochila dele!").withStyle(ChatFormatting.RED), true);
            return;
        }
        ItemStack taken = hand.copy();
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        b.swing(InteractionHand.MAIN_HAND);
        level.playSound(null, b.blockPosition(), SoundEvents.ITEM_PICKUP, b.getSoundSource(), 1f, 0.8f);
        var home = b.persona().flatMap(pp -> pp.home()).orElse(null);
        if (home != null) LootSavedData.get(level.getServer()).deposit(home, taken);
        p.displayClientMessage(Component.literal(b.getName().getString() + " te pegou mexendo na mochila e levou "
                + taken.getHoverName().getString() + "!").withStyle(ChatFormatting.RED), false);
        LivingWorld.LOG.info("Living World: {} roubou {} de {} (mexeu na mochila)", b.getName().getString(),
                taken.getHoverName().getString(), p.getName().getString());
    }

    /** O jogador está atrás do NPC (mais de 110 graus da frente dele). */
    static boolean behind(CivilianBody b, Player p) {
        Vec3 look = Vec3.directionFromRotation(0, b.getYRot());
        Vec3 to = p.position().subtract(b.position()).multiply(1, 0, 1);
        if (to.lengthSqr() < 1e-4) return true;
        return look.dot(to.normalize()) < Math.cos(Math.toRadians(110));
    }
}
