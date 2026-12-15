package dev.arcanum.irons.client.armedguard;

import dev.arcanum.irons.armedguard.ArmedGuardModule;
import dev.arcanum.irons.armedguard.ArmedGuardSpellEngineCompat;
import dev.arcanum.irons.armedguard.ArmedGuardWeapons;
import dev.arcanum.irons.mixin.client.armedguard.MinecraftArmedGuardAttackInvoker;
import io.redspace.ironsspellbooks.player.ClientMagicData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.Connection;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/** LMB tap/hold arbitration happens before KeyMapping, so Better Combat cannot auto-attack during charging. */
public final class ArmedGuardAttackClient {
    private static Capture capture;
    private static boolean swallowRelease;
    private static boolean registered;

    static void register() {
        if (registered) return;
        registered = true;
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, true, InputEvent.MouseButton.Pre.class,
                ArmedGuardAttackClient::onMouse);
        NeoForge.EVENT_BUS.addListener(ArmedGuardAttackClient::onTick);
    }

    public static boolean isBusy() { return capture != null; }

    /** Only this physical gesture can retain its own cast against the hotbar's automatic key-up polling. */
    public static boolean ownsSpecial(Object option) {
        Capture active = capture;
        return active != null && active.specialStarted
                && active.state.phase() == ArmedGuardAttackModel.Phase.SPECIAL_ATTEMPTED
                && valid(active, Minecraft.getInstance(), false)
                && ArmedGuardSpecialAttackCompat.sameOption(option, active.request);
    }

    private static void onMouse(InputEvent.MouseButton.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (event.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT && event.getAction() == GLFW.GLFW_PRESS
                && capture != null && minecraft.screen == null) {
            // A deliberate defensive input cancels the unfinished gesture; RMB itself remains untouched.
            cancel();
            return;
        }
        if (event.getButton() != GLFW.GLFW_MOUSE_BUTTON_LEFT) return;
        if (event.getAction() == GLFW.GLFW_RELEASE) {
            if (capture != null) {
                event.setCanceled(true);
                Capture finished = capture;
                capture = null;
                swallowRelease = false;
                neutralizeAttackKey(minecraft);
                boolean valid = valid(finished, minecraft,
                        finished.state.phase() == ArmedGuardAttackModel.Phase.PENDING);
                ArmedGuardAttackModel.Action action = ArmedGuardAttackModel.release(finished.state).action();
                releaseSpecial(finished, minecraft);
                if (valid && action == ArmedGuardAttackModel.Action.BASIC) {
                    ArmedGuardClient.releaseForAttack();
                    ((MinecraftArmedGuardAttackInvoker) minecraft).arcanum$startOrdinaryAttack();
                }
            } else if (swallowRelease) {
                event.setCanceled(true);
                swallowRelease = false;
                neutralizeAttackKey(minecraft);
            }
            return;
        }
        if (event.getAction() != GLFW.GLFW_PRESS) return;
        if (capture != null) { event.setCanceled(true); return; }
        swallowRelease = false;
        if (event.isCanceled() || !eligible(minecraft)
                || !minecraft.options.keyAttack.matchesMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT)
                || minecraft.hitResult != null && minecraft.hitResult.getType() == HitResult.Type.BLOCK) return;
        var request = ArmedGuardSpecialAttackCompat.find(minecraft.player);
        if (request == null) return;
        capture = new Capture(minecraft, request);
        event.setCanceled(true);
        neutralizeAttackKey(minecraft);
        ArmedGuardClient.releaseForAttack();
    }

    private static void onTick(ClientTickEvent.Pre ignored) {
        Capture active = capture;
        if (active == null) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (!valid(active, minecraft, active.state.phase() == ArmedGuardAttackModel.Phase.PENDING)) {
            cancel();
            return;
        }
        neutralizeAttackKey(minecraft);
        var next = ArmedGuardAttackModel.tick(active.state);
        active.state = next.state();
        if (next.action() == ArmedGuardAttackModel.Action.SPECIAL) {
            ArmedGuardClient.releaseForAttack();
            // An unsuccessful/cooldown attempt is still consumed; holding cannot repeatedly cast or turn into a tap.
            active.specialStarted = ArmedGuardSpecialAttackCompat.trigger(minecraft.player, active.request);
        } else if (active.specialStarted) {
            ArmedGuardSpecialAttackCompat.sustain(active.player, active.request);
        }
    }

    private static boolean eligible(Minecraft minecraft) {
        if (dev.arcanum.irons.client.combatclash.CombatClashClient.blocksActions(minecraft.player)) return false;
        var player = minecraft.player;
        return player != null && minecraft.level != null && minecraft.getConnection() != null && minecraft.gameMode != null
                && minecraft.screen == null && minecraft.getOverlay() == null && !minecraft.isPaused()
                && minecraft.isWindowActive() && minecraft.mouseHandler.isMouseGrabbed() && player.isAlive()
                && !player.isSpectator() && !player.isUsingItem() && !ClientMagicData.isCasting()
                && !ArmedGuardSpellEngineCompat.isBusy(player) && !ArmedGuardCombatCompat.isWeaponSwingInProgress(player)
                && ArmedGuardModule.isEligibleWeapon(player.getMainHandItem());
    }

    private static boolean valid(Capture active, Minecraft minecraft, boolean rejectOtherActions) {
        if (dev.arcanum.irons.client.combatclash.CombatClashClient.blocksActions(minecraft.player)) return false;
        if (minecraft.player != active.player || minecraft.level != active.world || minecraft.getConnection() == null
                || minecraft.getConnection().getConnection() != active.connection || minecraft.gameMode == null
                || minecraft.screen != null || minecraft.getOverlay() != null || minecraft.isPaused()
                || !minecraft.isWindowActive() || !minecraft.mouseHandler.isMouseGrabbed() || !active.player.isAlive()
                || active.player.isSpectator() || active.player.getInventory().selected != active.slot
                || !minecraft.level.dimension().location().equals(active.dimension)
                || !(active.state.phase() == ArmedGuardAttackModel.Phase.SPECIAL_ATTEMPTED
                    ? ArmedGuardWeapons.sameWeaponIgnoringWear(active.main, active.player.getMainHandItem())
                    : ItemStack.isSameItemSameComponents(active.main, active.player.getMainHandItem()))
                || !ItemStack.isSameItemSameComponents(active.off, active.player.getOffhandItem())) return false;
        return !rejectOtherActions || !active.player.isUsingItem() && !ClientMagicData.isCasting()
                && !ArmedGuardSpellEngineCompat.isBusy(active.player)
                && !ArmedGuardCombatCompat.isWeaponSwingInProgress(active.player);
    }

    private static void releaseSpecial(Capture active, Minecraft minecraft) {
        if (active.specialStarted && minecraft.player == active.player && minecraft.level == active.world
                && minecraft.getConnection() != null && minecraft.getConnection().getConnection() == active.connection) {
            ArmedGuardSpecialAttackCompat.release(active.player, active.request);
        }
    }

    private static void neutralizeAttackKey(Minecraft minecraft) {
        minecraft.options.keyAttack.setDown(false);
        while (minecraft.options.keyAttack.consumeClick()) { }
    }

    private static void cancel() {
        Capture active = capture;
        capture = null;
        if (active == null) return;
        swallowRelease = true;
        Minecraft minecraft = Minecraft.getInstance();
        neutralizeAttackKey(minecraft);
        releaseSpecial(active, minecraft);
    }

    static void reset() { cancel(); }
    public static void resetForClash() { cancel(); }

    private static final class Capture {
        final LocalPlayer player;
        final ClientLevel world;
        final Connection connection;
        final ResourceLocation dimension;
        final ItemStack main;
        final ItemStack off;
        final int slot;
        final ArmedGuardSpecialAttackCompat.Request request;
        ArmedGuardAttackModel.State state = ArmedGuardAttackModel.press();
        boolean specialStarted;

        Capture(Minecraft minecraft, ArmedGuardSpecialAttackCompat.Request request) {
            this.player = minecraft.player;
            this.world = minecraft.level;
            this.connection = minecraft.getConnection().getConnection();
            this.dimension = minecraft.level.dimension().location();
            this.main = player.getMainHandItem().copy();
            this.off = player.getOffhandItem().copy();
            this.slot = player.getInventory().selected;
            this.request = request;
        }
    }

    private ArmedGuardAttackClient() {}
}
