package dev.minezinho.ward.spell;

import dev.minezinho.ward.WardNetwork;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.magic.SpellSelectionManager;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import io.redspace.ironsspellbooks.api.util.Utils;
import io.redspace.ironsspellbooks.item.Scroll;
import io.redspace.ironsspellbooks.item.SpellBook;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** A short renewable input lease; only a held, physically available native spell can debit mana. */
public final class ManaTransferHold {
    public static final int LEASE_TICKS = 30;
    public static final int PULSE_TICKS = 10;
    private static final Map<UUID, State> HELD = new HashMap<>();
    private static final Map<UUID, Long> LAST_PULSE = new HashMap<>();

    public static void register() {
        NeoForge.EVENT_BUS.addListener(ManaTransferHold::tick);
        NeoForge.EVENT_BUS.addListener(ManaTransferHold::rightClickBlock);
        NeoForge.EVENT_BUS.addListener(ManaTransferHold::rightClickItem);
        NeoForge.EVENT_BUS.addListener(ManaTransferHold::logout);
        NeoForge.EVENT_BUS.addListener(ManaTransferHold::stopped);
    }

    /** Main-hand item, off-hand item, then the selected native equipped spellbook spell. */
    public static InteractionHand holdingHand(Player player) {
        if (player == null || hasPlacementItem(player) || !player.isAlive() || player.isSpectator() || player.isShiftKeyDown()
                || studyHand(player) != null) return null;
        if (itemCandidate(player, InteractionHand.MAIN_HAND) != null) return InteractionHand.MAIN_HAND;
        if (itemCandidate(player, InteractionHand.OFF_HAND) != null) return InteractionHand.OFF_HAND;
        return selectedCandidate(player, InteractionHand.MAIN_HAND) == null ? null : InteractionHand.MAIN_HAND;
    }

    public static boolean available(Player player, InteractionHand hand) {
        return player != null && hand != null && player.isAlive() && !player.isSpectator()
                && !player.isShiftKeyDown() && studyHand(player) == null && candidate(player, hand) != null;
    }

    /** Studying and rarity upgrades use their native item action, even with this spell selected. */
    public static InteractionHand studyHand(Player player) {
        if (player == null) return null;
        if (isStudyItem(player.getMainHandItem())) return InteractionHand.MAIN_HAND;
        return isStudyItem(player.getOffhandItem()) ? InteractionHand.OFF_HAND : null;
    }

    /** Registry identities keep Restrictions optional; no external classes load without that mod. */
    public static boolean isStudyItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (id.getNamespace().equals("irons_spellbooks")) return id.getPath().equals("eldritch_manuscript");
        if (!id.getNamespace().equals("irons_restrictions")) return false;
        return switch (id.getPath()) {
            case "manuscript", "unfinished_manuscript", "common_upgrade", "uncommon_upgrade",
                    "rare_upgrade", "epic_upgrade", "legendary_upgrade" -> true;
            default -> false;
        };
    }

    public static boolean isTransferScroll(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getItem() instanceof Scroll
                && ISpellContainer.isSpellContainer(stack)
                && isTransfer(ISpellContainer.get(stack).getSpellAtIndex(0));
    }

    /** The server rechecks possession, native conditions and aim; the packet contains no mana or target. */
    public static void handle(ServerPlayer player, boolean held, InteractionHand hand) {
        if (!held) {
            stop(player);
            HELD.remove(player.getUUID());
            return;
        }
        State previous = HELD.get(player.getUUID());
        if (previous != null) {
            // Once full, empty, interrupted or rejected, this press cannot restart from a heartbeat.
            if (!previous.running) return;
            if (previous.hand != hand || !valid(player, previous, true)) { stop(player); return; }
            previous.refreshed = now(player);
            return;
        }
        Candidate choice = candidate(player, hand);
        State state = new State(player, hand, choice);
        HELD.put(player.getUUID(), state); // Latch failures as well, until a real release packet.
        if (!available(player, hand) || choice == null || player.containerMenu != player.inventoryMenu) return;
        MagicData data = MagicData.getPlayerMagicData(player);
        data.setServerPlayer(player);
        if (data.isCasting()) return;
        state.running = true;
        boolean started = WardSpells.MANA_TRANSFER.get().attemptInitiateCast(choice.stack,
                WardSpells.MANA_TRANSFER.get().getLevelFor(choice.level, player), player.level(), player,
                choice.source, false, choice.slot);
        if (!started) state.running = false;
    }

    /** Used before native initialization, which happens before MagicData's isCasting flag is set. */
    static boolean authorizedStart(ServerPlayer player, CastSource source, String slot) {
        State state = HELD.get(player.getUUID());
        return state != null && state.running && state.choice != null && valid(player, state, true)
                && state.choice.source == source && state.choice.slot.equals(slot);
    }

    public static boolean active(ServerPlayer player) {
        State state = HELD.get(player.getUUID());
        MagicData data = MagicData.getPlayerMagicData(player);
        return state != null && state.running && valid(player, state, false) && data.isCasting()
                && data.getCastingSpellId().equals(WardSpells.MANA_TRANSFER.get().getSpellId())
                && data.getCastSource() == state.choice.source;
    }

    /** Claims one pulse per native ten-tick interval; duplicate dispatches cannot accelerate deposits. */
    static boolean claimPulse(ServerPlayer player) {
        if (!active(player)) { stop(player); return false; }
        State state = HELD.get(player.getUUID());
        if (!valid(player, state, true)) { stop(player); return false; }
        long tick = now(player);
        Long previous = LAST_PULSE.get(player.getUUID());
        if (previous != null && tick - previous < PULSE_TICKS) return false;
        // Learning and rarity can be revoked during a long channel. Reuse native authorization
        // immediately before each transaction, preserving Restrictions and other cast checks.
        MagicData data = MagicData.getPlayerMagicData(player);
        var permission = WardSpells.MANA_TRANSFER.get().canBeCastedBy(data.getCastingSpellLevel(),
                data.getCastSource(), data, player);
        if (!permission.isSuccess()) {
            if (permission.message != null) player.displayClientMessage(permission.message, true);
            stop(player);
            return false;
        }
        LAST_PULSE.put(player.getUUID(), tick);
        return true;
    }

    public static void stop(ServerPlayer player) {
        State state = HELD.get(player.getUUID());
        if (state != null) state.running = false;
        MagicData data = MagicData.getPlayerMagicData(player);
        if (data.isCasting() && data.getCastingSpellId().equals(WardSpells.MANA_TRANSFER.get().getSpellId())) {
            // Native cancel preserves scroll consumption, animation reset, events and other mods' cleanup.
            Utils.serverSideCancelCast(player, false);
        } else if (state != null) WardNetwork.stopTransfer(player.serverLevel(), player);
    }

    static void completed(ServerPlayer player) {
        State state = HELD.get(player.getUUID());
        if (state != null) state.running = false;
        WardNetwork.stopTransfer(player.serverLevel(), player);
    }

    private static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        State state = HELD.get(player.getUUID());
        if (state == null || !state.running) return;
        if (!active(player)) stop(player);
    }

    private static boolean valid(ServerPlayer player, State state, boolean inspectSelection) {
        if (state.choice == null || hasPlacementItem(player) || !player.isAlive() || player.isSpectator() || player.isShiftKeyDown()
                || studyHand(player) != null || player.containerMenu != player.inventoryMenu
                || player.level().dimension() != state.dimension
                || now(player) - state.refreshed > LEASE_TICKS
                || !ItemStack.isSameItemSameComponents(player.getItemInHand(state.hand), state.handItem)) return false;
        if (!inspectSelection) return true;
        Candidate current = candidate(player, state.hand);
        return current != null && current.level == state.choice.level && current.source == state.choice.source
                && current.slot.equals(state.choice.slot)
                && ItemStack.isSameItemSameComponents(current.stack, state.choice.fingerprint);
    }

    private static Candidate candidate(Player player, InteractionHand hand) {
        if (player == null || hand == null || hasPlacementItem(player)) return null;
        Candidate item = itemCandidate(player, hand);
        return item != null ? item : selectedCandidate(player, hand);
    }

    /** Preserve vanilla block placement before a selected spell can consume use input. */
    private static boolean hasPlacementItem(Player player) {
        return player.getMainHandItem().getItem() instanceof BlockItem
                || player.getOffhandItem().getItem() instanceof BlockItem;
    }

    private static Candidate itemCandidate(Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!ISpellContainer.isSpellContainer(stack)) return null;
        ISpellContainer container = ISpellContainer.get(stack);
        if (stack.getItem() instanceof Scroll) {
            SpellData spell = container.getSpellAtIndex(0);
            return isTransfer(spell) ? new Candidate(stack, spell.getLevel(), CastSource.SCROLL, handSlot(hand)) : null;
        }
        // Native/Arcanum books ordinarily equip in Curios. A one-spell book can also channel in the hand.
        if (stack.getItem() instanceof SpellBook) {
            var active = container.getActiveSpells();
            if (active.size() == 1 && isTransfer(active.get(0).spellData()))
                return new Candidate(stack, active.get(0).spellData().getLevel(), CastSource.SPELLBOOK, handSlot(hand));
            return null;
        }
        if (container.mustEquip()) return null;
        var selection = new SpellSelectionManager(player).getSelection();
        return selection != null && selection.slot.equals(handSlot(hand)) && isTransfer(selection.spellData)
                ? new Candidate(stack, selection.spellData.getLevel(), CastSource.SWORD, selection.slot) : null;
    }

    private static Candidate selectedCandidate(Player player, InteractionHand hand) {
        var selection = new SpellSelectionManager(player).getSelection();
        if (selection == null || !isTransfer(selection.spellData)) return null;
        if (selection.getCastSource() == CastSource.SPELLBOOK) {
            ItemStack book = Utils.getPlayerSpellbookStack(player);
            if (book == null || book.isEmpty() || !ISpellContainer.isSpellContainer(book)) return null;
            return new Candidate(book, selection.spellData.getLevel(), CastSource.SPELLBOOK, selection.slot);
        }
        // Non-book equipment is already validated by Iron's native selection manager.
        return new Candidate(ItemStack.EMPTY, selection.spellData.getLevel(), selection.getCastSource(), selection.slot);
    }

    private static boolean isTransfer(SpellData spell) {
        return spell != null && spell != SpellData.EMPTY && spell.getSpell() == WardSpells.MANA_TRANSFER.get();
    }
    private static String handSlot(InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND ? SpellSelectionManager.MAINHAND : SpellSelectionManager.OFFHAND;
    }
    private static long now(ServerPlayer player) { return player.serverLevel().getGameTime(); }

    private static void rightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (available(event.getEntity(), event.getHand())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.CONSUME);
        }
    }
    private static void rightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (available(event.getEntity(), event.getHand())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.CONSUME);
        }
    }
    private static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) stop(player);
        HELD.remove(event.getEntity().getUUID());
        LAST_PULSE.remove(event.getEntity().getUUID());
    }
    private static void stopped(ServerStoppedEvent event) { HELD.clear(); LAST_PULSE.clear(); }

    private record Candidate(ItemStack stack, ItemStack fingerprint, int level, CastSource source, String slot) {
        Candidate(ItemStack stack, int level, CastSource source, String slot) {
            this(stack, stack.copy(), level, source, slot);
        }
    }
    private static final class State {
        final InteractionHand hand;
        final Candidate choice;
        final ItemStack handItem;
        final ResourceKey<Level> dimension;
        long refreshed;
        boolean running;
        State(ServerPlayer player, InteractionHand hand, Candidate choice) {
            this.hand = hand;
            this.choice = choice;
            handItem = hand == null ? ItemStack.EMPTY : player.getItemInHand(hand).copy();
            dimension = player.level().dimension();
            refreshed = now(player);
        }
    }
    private ManaTransferHold() {}
}
