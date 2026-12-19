package dev.minezinho.ward.spell;

import dev.minezinho.ward.WardBlocks;
import dev.minezinho.ward.WardMod;
import dev.minezinho.ward.spell.mixin.ManaDataAccessor;
import io.redspace.ironsspellbooks.api.config.DefaultConfig;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.magic.MagicHelper;
import io.redspace.ironsspellbooks.api.registry.SchoolRegistry;
import io.redspace.ironsspellbooks.api.spells.*;
import io.redspace.ironsspellbooks.api.util.RaycastBuilder;
import io.redspace.ironsspellbooks.network.casting.OnClientCastPacket;
import io.redspace.ironsspellbooks.network.casting.UpdateCastingStatePacket;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Optional;

/** Native Iron's channel spell; only the exact real balance is transferable, including creative and scroll casts. */
public final class ManaTransferSpell extends AbstractSpell {
    public static final float RANGE = 12, MANA_PER_PULSE = 20;
    public static final int CHANNEL_WINDOW = 1200;
    private static final ThreadLocal<Boolean> CAST_BUSY = ThreadLocal.withInitial(() -> false);
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(WardMod.MOD_ID, "mana_transfer");
    private final DefaultConfig config = new DefaultConfig().setMinRarity(SpellRarity.COMMON)
            .setSchoolResource(SchoolRegistry.ENDER_RESOURCE).setMaxLevel(1).setCooldownSeconds(1).build();

    public ManaTransferSpell() { baseManaCost = 0; manaCostPerLevel = 0; castTime = CHANNEL_WINDOW; }
    @Override public CastType getCastType() { return CastType.CONTINUOUS; }
    @Override public DefaultConfig getDefaultConfig() { return config; }
    @Override public ResourceLocation getSpellResource() { return ID; }
    @Override public int getManaCost(int level) { return 0; }
    @Override public int getEffectiveCastTime(int spellLevel, LivingEntity caster) { return CHANNEL_WINDOW; }
    @Override public Optional<SoundEvent> getCastStartSound() { return Optional.empty(); }
    @Override public Optional<SoundEvent> getCastFinishSound() { return Optional.empty(); }
    @Override public List<MutableComponent> getUniqueInfo(int spellLevel, LivingEntity caster) {
        return List.of(Component.translatable("ui.arcane_ward.transfer_rate", 40),
                Component.translatable("ui.irons_spellbooks.distance", "12"),
                Component.translatable("ui.arcane_ward.transfer_hold"));
    }

    @Override public boolean attemptInitiateCast(ItemStack stack, int spellLevel, Level level, Player caster,
                                                CastSource source, boolean cooldown, String slot) {
        // A cast packet alone cannot start a donation without the renewable held-key lease.
        if (!(caster instanceof ServerPlayer player) || !ManaTransferHold.authorizedStart(player, source, slot)) return false;
        // Iron's emits its own cast packet on this same keypress. Either packet may arrive first;
        // a duplicate start must not trigger AbstractSpell's normal toggle-to-cancel behavior.
        if (MagicData.getPlayerMagicData(player).isCasting()) return ManaTransferHold.active(player);
        return super.attemptInitiateCast(stack, spellLevel, level, caster, source, cooldown, slot);
    }

    @Override public boolean checkPreCastConditions(Level level, int spellLevel, LivingEntity caster, MagicData data) {
        if (!(caster instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator()) return false;
        if (!Float.isFinite(data.getMana()) || data.getMana() <= 0) {
            player.displayClientMessage(Component.translatable("ui.arcane_ward.transfer_mana"), true);
            return false;
        }
        HitResult hit = target(level, player);
        boolean valid = hit instanceof EntityHitResult e && e.getEntity() instanceof ServerPlayer
                || hit instanceof BlockHitResult b && hit.getType() == HitResult.Type.BLOCK
                && level.getBlockState(b.getBlockPos()).is(WardBlocks.TOTEM.get());
        if (!valid) player.displayClientMessage(Component.translatable("ui.arcane_ward.transfer_target"), true);
        return valid;
    }

    /**
     * Iron invokes this every ten channel ticks. A native zero-cost event is still fired, but a cost
     * modifier cannot mint mana (negative costs) or double-charge this conservation transaction.
     */
    @Override public void castSpell(Level level, int spellLevel, ServerPlayer player, CastSource source, boolean cooldown) {
        if (level.isClientSide || !player.isAlive() || player.isSpectator() || CAST_BUSY.get()
                || !ManaTransferHold.claimPulse(player)) return;
        CAST_BUSY.set(true);
        try {
            MagicData data = MagicData.getPlayerMagicData(player);
            SpellOnCastEvent event = NeoForge.EVENT_BUS.post(new SpellOnCastEvent(player, getSpellId(), spellLevel, 0, getSchoolType(), source));
            if (event.getManaCost() == 0) onCast(level, event.getSpellLevel(), player, source, data);
            if (cooldown && data.isCasting()) MagicHelper.MAGIC_MANAGER.addCooldown(player, this, source);
            PacketDistributor.sendToPlayer(player, new OnClientCastPacket(getSpellId(), spellLevel, source, data.getAdditionalCastData()));
        } finally { CAST_BUSY.set(false); }
    }

    @Override public void onCast(Level level, int spellLevel, LivingEntity caster, CastSource source, MagicData data) {
        if (!(caster instanceof ServerPlayer player) || level.isClientSide || !CAST_BUSY.get()
                || !ManaTransferHold.active(player)) return;
        HitResult hit = target(level, player); // Recheck every pulse; aiming away never keeps funding a stale target.
        float accepted = 0;
        if (hit instanceof EntityHitResult e && e.getEntity() instanceof ServerPlayer recipient) {
            accepted = WardMana.transfer(player, recipient, MANA_PER_PULSE);
        } else if (hit instanceof BlockHitResult b && hit.getType() == HitResult.Type.BLOCK
                && level.getBlockState(b.getBlockPos()).is(WardBlocks.TOTEM.get())) {
            accepted = WardMana.deposit(player, b.getBlockPos(), MANA_PER_PULSE);
        }
        if (accepted <= 0 || data.getMana() <= 0) ManaTransferHold.stop(player);
    }

    @Override public void onServerCastTick(Level level, int spellLevel, LivingEntity caster, MagicData data) {
        if (!(caster instanceof ServerPlayer player)) return;
        if (!ManaTransferHold.active(player) || !Float.isFinite(data.getMana()) || data.getMana() <= 0) {
            ManaTransferHold.stop(player);
            return;
        }
        // Keep the native channel running as long as the button is held, including beyond its initial window.
        // The new remaining duration is divisible by ten, preserving Iron's normal 40-mana/second cadence.
        if (data.getCastDurationRemaining() <= 20) {
            ((ManaDataAccessor) data).arcaneWard$setCastDurationRemaining(CHANNEL_WINDOW);
            PacketDistributor.sendToPlayer(player, new UpdateCastingStatePacket(getSpellId(), spellLevel,
                    CHANNEL_WINDOW, data.getCastSource(), data.getCastingEquipmentSlot()));
        }
    }

    @Override public void onServerCastComplete(Level level, int spellLevel, LivingEntity caster, MagicData data, boolean cancelled) {
        if (caster instanceof ServerPlayer player) ManaTransferHold.completed(player);
        super.onServerCastComplete(level, spellLevel, caster, data, cancelled);
    }

    private static HitResult target(Level level, ServerPlayer player) {
        return RaycastBuilder.begin(level, player).range(RANGE).checkForBlocks(true).bbInflation(.15f)
                .filter(e -> e instanceof ServerPlayer recipient && recipient != player && recipient.isAlive() && !recipient.isSpectator())
                .build();
    }
}
