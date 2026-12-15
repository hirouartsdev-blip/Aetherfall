package dev.minezinho.ward.compat.restrictions;

import com.relimer.ironsrestrictions.registries.ComponentRegistry;
import com.relimer.ironsrestrictions.registries.DataAttachmentRegistry;
import com.relimer.ironsrestrictions.util.ConfigurableRarity;
import dev.minezinho.ward.spell.ManaTransferHold;
import dev.minezinho.ward.spell.WardSpells;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.registries.SoundRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** Only loaded with Restrictions; preserves its manuscript and Iron's native learned-spell storage. */
public final class WardRestrictions {
    public static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, WardRestrictions::study);
    }

    private static void study(PlayerInteractEvent.RightClickItem event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer player)) return;
        var manuscript = player.getItemInHand(event.getHand());
        if (!manuscript.is(com.relimer.ironsrestrictions.registries.ItemRegistry.MANUSCRIPT.get())) return;
        var otherHand = event.getHand() == InteractionHand.MAIN_HAND
                ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        var scroll = player.getItemInHand(otherHand);
        if (!ManaTransferHold.isTransferScroll(scroll)) return;
        var spell = WardSpells.MANA_TRANSFER.get();
        var school = manuscript.get(ComponentRegistry.SCHOOL_COMPONENT.get());
        if (school == null || !school.getSchoolType().equals(spell.getSchoolType())) return;
        // Existing knowledge keeps the normal manuscript screen available for other spells.
        if (spell.isLearned(player)) return;

        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.CONSUME);
        ManaTransferHold.stop(player);
        if (!player.isAlive() || player.isSpectator() || manuscript.isEmpty()
                || player.containerMenu != player.inventoryMenu) return;
        if (!spell.isEnabled()) {
            player.displayClientMessage(Component.translatable("ui.arcane_ward.study_disabled"), true);
            return;
        }
        var slot = ISpellContainer.get(scroll).getSpellAtIndex(0);
        if (slot.getLevel() < spell.getMinLevel() || slot.getLevel() > spell.getMaxLevel()) return;
        // Read this player, rather than Restrictions 5.2.0's global client-rarity cache.
        // Only this spell/scroll/manuscript combination is handled; no global mixin is replaced.
        var rarity = player.getData(DataAttachmentRegistry.RARITY_DATA).getConfigurableRarity();
        if (rarity == null || rarity == ConfigurableRarity.NONE
                || spell.getMinLevelForRarity(rarity.getSpellRarity())
                < spell.getMinLevelForRarity(spell.getRarity(slot.getLevel()))) {
            player.displayClientMessage(Component.translatable("ui.arcane_ward.study_requires_rarity"), true);
            return;
        }
        MagicData.getPlayerMagicData(player).getSyncedData().learnSpell(spell);
        var manuscriptItem = manuscript.getItem();
        if (!player.gameMode.isCreative()) manuscript.shrink(1);
        player.getCooldowns().addCooldown(manuscriptItem, 20);
        player.displayClientMessage(Component.translatable("ui.arcane_ward.study_learned")
                .withStyle(ChatFormatting.GOLD), true);
        player.playNotifySound(SoundRegistry.LEARN_ELDRITCH_SPELL.get(), SoundSource.MASTER, 1, 1);
    }

    private WardRestrictions() {}
}
