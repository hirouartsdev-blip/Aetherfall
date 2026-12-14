package dev.arcanum.irons.spells;

import dev.arcanum.irons.manacolor.spell.SpellCastColors;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import dev.arcanum.irons.tuning.FireballTuning;
import dev.arcanum.irons.tuning.IronManaCostContext;
import dev.arcanum.irons.tuning.TuningCastSnapshot;
import dev.arcanum.irons.tuning.TuningService;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.spells.fire.FireballSpell;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Own spell identity and projectile, retaining Iron's configurable fire spell defaults. */
public final class ArcanumFireballSpell extends FireballSpell {
    @Override public ResourceLocation getSpellResource() { return ArcanumSpellRegistry.FIREBALL_ID; }

    @Override public int getManaCost(int level) {
        return IronManaCostContext.currentCost(getSpellId(), level, () -> super.getManaCost(level));
    }

    @Override public boolean attemptInitiateCast(ItemStack stack, int spellLevel, Level world, Player player,
                                                 CastSource source, boolean triggerCooldown, String slot) {
        if (world.isClientSide || !(player instanceof ServerPlayer serverPlayer)) return false;
        // Native repeated input cancels the existing cast before any new book snapshot is created.
        if (MagicData.getPlayerMagicData(serverPlayer).isCasting())
            return super.attemptInitiateCast(stack, spellLevel, world, player, source, triggerCooldown, slot);
        if (!isEnabled()) return false;
        if (source != CastSource.SPELLBOOK)
            return super.attemptInitiateCast(stack, spellLevel, world, player, source, triggerCooldown, slot);

        TuningCastSnapshot snapshot;
        try {
            snapshot = TuningService.prepareCast(serverPlayer, getSpellResource(), spellLevel, super.getManaCost(spellLevel));
        } catch (IllegalArgumentException | IllegalStateException unavailableBook) {
            serverPlayer.displayClientMessage(Component.literal("Não foi possível conjurar usando o grimório equipado."), true);
            return false;
        }
        FireballCastController.begin(serverPlayer, snapshot);
        boolean started = false;
        try (var ignored = snapshot.openCostContext()) {
            started = super.attemptInitiateCast(stack, spellLevel, world, player, source, triggerCooldown, slot);
            return started;
        } finally {
            if (!started) {
                TuningService.clearCast(serverPlayer, snapshot);
                FireballCastController.end(serverPlayer);
            }
        }
    }

    @Override public void castSpell(Level world, int spellLevel, ServerPlayer player, CastSource source,
                                    boolean triggerCooldown) {
        if (source != CastSource.SPELLBOOK) {
            if (isEnabled()) super.castSpell(world, spellLevel, player, source, triggerCooldown);
            return;
        }
        TuningCastSnapshot snapshot = FireballCastController.snapshot(player);
        TuningCastSnapshot active = TuningService.currentCast(player);
        if (!isEnabled() || snapshot == null || !snapshot.equals(active) || snapshot.level() != spellLevel
                || MagicData.getPlayerMagicData(player).getCastDurationRemaining() > 0) {
            FireballCastController.reject(player);
            if (snapshot != null) TuningService.clearCast(player, snapshot);
            return;
        }
        // A duplicate/reentrant callback cannot debit mana or spawn a second effect.
        if (!FireballCastController.beginCommit(player)) return;
        if (!TuningService.executeNativeCast(this, world, player, snapshot, source, triggerCooldown))
            FireballCastController.reject(player);
    }

    @Override public void onServerCastTick(Level world, int spellLevel, LivingEntity caster, MagicData magic) {
        if (!(world instanceof ServerLevel serverLevel)) return;
        TuningCastSnapshot snapshot = caster instanceof ServerPlayer player ? FireballCastController.snapshot(player) : null;
        double size = snapshot == null ? FireballTuning.DEFAULT.size() : snapshot.fireball().size();
        var color = caster instanceof ServerPlayer player ? SpellCastColors.forServerCast(player, getSpellResource())
                : java.util.Optional.<dev.arcanum.irons.manacolor.ManaCastColor>empty();
        if (color.isPresent()) {
            try (var ignored = SpellManaColorContext.push(color.get())) {
                FireballPreparation.tick(serverLevel, caster, magic, size);
            }
        } else FireballPreparation.tick(serverLevel, caster, magic, size);
    }

    @Override public void onCast(Level world, int spellLevel, LivingEntity caster, CastSource source, MagicData magic) {
        if (!(world instanceof ServerLevel)) return;
        FireballTuning tuning = FireballTuning.DEFAULT;
        if (caster instanceof ServerPlayer player && (source == CastSource.SPELLBOOK
                || FireballCastController.snapshot(player) != null)) {
            var active = TuningService.currentCast(player);
            if (source != CastSource.SPELLBOOK || active == null || !getSpellResource().equals(active.spellId())
                    || !TuningService.mayApplyEffect(player, active)) return;
            if (FireballCastController.snapshot(player) == null) {
                FireballCastController.reject(player);
                TuningService.rejectEffect(player, active);
                return;
            }
        }
        if (caster instanceof ServerPlayer player && source == CastSource.SPELLBOOK) {
            TuningCastSnapshot active = TuningService.currentCast(player);
            TuningCastSnapshot snapshot = FireballCastController.consumeEffect(player);
            if (snapshot == null) return; // A nested paid callback must not reject the outer effect.
            if (!snapshot.equals(active)) {
                FireballCastController.reject(player);
                TuningService.rejectEffect(player, active);
                return;
            }
            spellLevel = snapshot.level();
            tuning = snapshot.fireball();
        }
        ArcanumFireballEntity projectile = new ArcanumFireballEntity(ArcanumEntities.FIREBALL.get(), world);
        projectile.configure(caster, (float) tuning.size(), (float) tuning.speed(), (float) tuning.range(),
                getDamage(spellLevel, caster), (float) (getRadius(spellLevel, caster) * tuning.size()));
        Vec3 direction = caster.getLookAngle().normalize();
        projectile.setPos(FireballPreparation.origin(caster).subtract(0, projectile.getBbHeight() * .5, 0));
        projectile.shoot(direction);
        if (world.addFreshEntity(projectile)) playSound(getCastFinishSound(), caster);
        else if (caster instanceof ServerPlayer player && source == CastSource.SPELLBOOK) {
            FireballCastController.reject(player);
            TuningService.rejectEffect(player, TuningService.currentCast(player));
        }
        // FireballSpell.onCast would also spawn its native projectile; only its sound is reused.
    }

    @Override public void onServerCastComplete(Level world, int spellLevel, LivingEntity caster, MagicData magic,
                                               boolean cancelled) {
        boolean rejected = false;
        if (caster instanceof ServerPlayer player) {
            TuningCastSnapshot snapshot = FireballCastController.snapshot(player);
            rejected = FireballCastController.wasRejected(player) | TuningService.consumeRejectedFinish(player);
            if (snapshot != null) TuningService.clearCast(player, snapshot);
            FireballCastController.end(player);
        }
        super.onServerCastComplete(world, spellLevel, caster, magic, cancelled || rejected);
    }
}
