package dev.arcanum.irons.client.armedguard;

import dev.arcanum.irons.armedguard.ArmedGuardStatePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Movement follows a confirmed active guard, independently of the rendering and its recoil/fade. */
public final class ArmedGuardMovement {
    private static boolean registered;
    private static ItemStack main = ItemStack.EMPTY;
    private static ItemStack off = ItemStack.EMPTY;
    private static int slot = -1;

    static void register() {
        if (registered) return;
        registered = true;
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ArmedGuardMovement::input);
    }

    static void received(Player owner, ArmedGuardStatePayload state) {
        if (owner != Minecraft.getInstance().player) return;
        if (!state.guarding() || !state.unlocked() || state.brokenTicks() > 0) reset();
        else if (slot < 0) {
            main = owner.getMainHandItem().copy();
            off = owner.getOffhandItem().copy();
            slot = owner.getInventory().selected;
        }
    }

    static void reset() { main = ItemStack.EMPTY; off = ItemStack.EMPTY; slot = -1; }

    public static boolean isSlowed(LocalPlayer player) { return eligibility(player).active(); }

    private static ArmedGuardMovementModel.Eligibility eligibility(LocalPlayer player) {
        Minecraft minecraft = Minecraft.getInstance();
        boolean local = player != null && player == minecraft.player && minecraft.level != null
                && minecraft.getConnection() != null && minecraft.screen == null && !minecraft.isPaused();
        var state = local ? ArmedGuardClient.snapshot(player.getUUID()) : null;
        var payload = state == null ? null : state.payload();
        boolean same = local && slot >= 0 && player.getInventory().selected == slot
                && ItemStack.isSameItemSameComponents(main, player.getMainHandItem())
                && ItemStack.isSameItemSameComponents(off, player.getOffhandItem());
        return new ArmedGuardMovementModel.Eligibility(local, payload != null && payload.guarding(),
                payload != null && payload.unlocked(), payload == null ? 0 : payload.brokenTicks(),
                local && ArmedGuardClient.wantsGuard(minecraft), same,
                local && player.isUsingItem(), local && player.isPassenger());
    }

    private static void input(MovementInputUpdateEvent event) {
        if (!(event.getEntity() instanceof LocalPlayer player)) return;
        var state = eligibility(player);
        if (!state.active()) return;
        var input = event.getInput();
        var axes = ArmedGuardMovementModel.apply(input.leftImpulse, input.forwardImpulse, state);
        input.leftImpulse = axes.strafe();
        input.forwardImpulse = axes.forward();
        player.setSprinting(false);
    }

    private ArmedGuardMovement() {}
}
