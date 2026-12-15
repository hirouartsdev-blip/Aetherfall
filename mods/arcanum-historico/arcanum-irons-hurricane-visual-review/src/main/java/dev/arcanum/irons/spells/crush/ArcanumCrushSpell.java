package dev.arcanum.irons.spells.crush;

import dev.arcanum.irons.spells.ArcanumEntities;
import dev.arcanum.irons.tuning.IronManaCostContext;
import dev.arcanum.irons.tuning.TuningCastSnapshot;
import dev.arcanum.irons.tuning.TuningService;
import io.redspace.ironsspellbooks.api.config.DefaultConfig;
import io.redspace.ironsspellbooks.api.config.SpellConfigParameter;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.SchoolRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.api.spells.SpellRarity;
import io.redspace.ironsspellbooks.api.util.Utils;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.Optional;

/** Targeted preparation, then one falling hammer. Never invokes native mining or projectile logic. */
public final class ArcanumCrushSpell extends AbstractSpell {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("arcanum", "crush");
    private final DefaultConfig config = new DefaultConfig().setSchoolResource(SchoolRegistry.EVOCATION_RESOURCE)
            .setMinRarity(SpellRarity.UNCOMMON).setMaxLevel(1).setCooldownSeconds(2).build();

    public ArcanumCrushSpell() {
        baseManaCost = 40; manaCostPerLevel = 0; baseSpellPower = 1; spellPowerPerLevel = 0; castTime = 12;
    }
    @Override public ResourceLocation getSpellResource() { return ID; }
    @Override public DefaultConfig getDefaultConfig() { return config; }
    @Override public CastType getCastType() { return CastType.LONG; }
    @Override public int getCastTime(int level) { return CrushSpellConfig.value(this, CrushSpellConfig.PREPARATION_TICKS); }
    @Override public Optional<SoundEvent> getCastStartSound() { return Optional.empty(); }
    @Override public Optional<SoundEvent> getCastFinishSound() { return Optional.empty(); }
    private int nativeManaCost(int level) {
        return (int) (CrushSpellConfig.value(this, CrushSpellConfig.BASE_MANA)
                * CrushSpellConfig.value(this, SpellConfigParameter.MANA_MULTIPLIER));
    }
    @Override public int getManaCost(int level) {
        return IronManaCostContext.currentCost(getSpellId(), level, () -> nativeManaCost(level));
    }

    @Override public boolean attemptInitiateCast(ItemStack stack, int spellLevel, Level world, Player player,
                                                 CastSource source, boolean cooldown, String slot) {
        if (!(player instanceof ServerPlayer serverPlayer) || world.isClientSide) return false;
        if (MagicData.getPlayerMagicData(serverPlayer).isCasting())
            return super.attemptInitiateCast(stack, spellLevel, world, player, source, cooldown, slot);
        if (!isEnabled()) return false;
        TuningCastSnapshot snapshot = null;
        if (source == CastSource.SPELLBOOK) {
            try { snapshot = TuningService.prepareCast(serverPlayer, ID, spellLevel, nativeManaCost(spellLevel)); }
            catch (IllegalArgumentException | IllegalStateException invalidBook) {
                serverPlayer.displayClientMessage(Component.literal("Não foi possível conjurar usando o grimório equipado."), true);
                return false;
            }
        }
        CrushCastController.begin(player, snapshot);
        boolean started = false;
        try (var ignored = snapshot == null ? null : snapshot.openCostContext()) {
            started = super.attemptInitiateCast(stack, spellLevel, world, player, source, cooldown, slot);
            var state = CrushCastController.state(player);
            if (started && (state == null || state.marker == null || state.marker.isRemoved()
                    || CrushCastController.wasRejected(player))) {
                Utils.serverSideCancelCast(serverPlayer);
                started = false;
            }
            return started;
        } finally {
            if (!started) {
                if (snapshot != null) TuningService.clearCast(serverPlayer, snapshot);
                CrushCastController.end(player);
            }
        }
    }

    @Override public boolean checkPreCastConditions(Level world, int level, LivingEntity caster, MagicData magic) {
        if (!(world instanceof ServerLevel server)) return false;
        var state = CrushCastController.state(caster);
        if (state == null) { CrushCastController.begin(caster, null); state = CrushCastController.state(caster); }
        double range = CrushSpellConfig.value(this, CrushSpellConfig.ACQUISITION_RANGE) * state.tuning.range();
        LivingEntity target = CrushTargeting.acquire(server, caster, range);
        float size = (float) state.tuning.size();
        if (target == null || !CrushTargeting.clearFallPath(server, target, size)) {
            if (caster instanceof Player player) player.displayClientMessage(Component.literal("Mire em um alvo com espaço livre acima."), true);
            return false;
        }
        float radius = (float) Math.min(CrushSpellConfig.value(this, CrushSpellConfig.MAXIMUM_RADIUS),
                CrushSpellConfig.value(this, CrushSpellConfig.MARK_RADIUS) * size);
        CrushCastController.select(caster, target, radius, range);
        return true;
    }

    @Override public void onServerPreCast(Level world, int level, LivingEntity caster, MagicData magic) {
        var state = CrushCastController.state(caster);
        if (!(world instanceof ServerLevel server) || state == null || state.target == null
                || !CrushTargeting.validMarkedTarget(server, caster, state.target, state.mark, state.radius, state.range)) {
            CrushCastController.reject(caster); return;
        }
        var marker = new ArcanumCrushEntity(ArcanumEntities.CRUSH.get(), world);
        float damage = (float) (CrushSpellConfig.value(this, CrushSpellConfig.BASE_DAMAGE) * getSpellPower(level, caster));
        if (!Float.isFinite(damage) || damage < 0) { CrushCastController.reject(caster); return; }
        marker.configureMark(caster, state.target, (float) state.tuning.size(), state.radius, damage,
                magic.getCastDuration(), CrushSpellConfig.value(this, CrushSpellConfig.FALL_TICKS),
                CrushSpellConfig.value(this, CrushSpellConfig.RESULT_TICKS));
        state.marker = marker;
        state.mark = marker.markCenter();
        if (!world.addFreshEntity(marker)) { marker.discard(); CrushCastController.reject(caster); }
    }

    private boolean ready(ServerPlayer caster) {
        var state = CrushCastController.state(caster);
        return isEnabled() && state != null && state.marker != null && !state.marker.isRemoved()
                && state.marker.canBeginFall()
                && !CrushCastController.wasRejected(caster)
                && CrushTargeting.validMarkedTarget(caster.serverLevel(), caster, state.target, state.mark, state.radius, state.range);
    }
    @Override public void onServerCastTick(Level world, int level, LivingEntity caster, MagicData magic) {
        if (magic == null) return;
        var state = CrushCastController.state(caster);
        if (caster instanceof ServerPlayer player && !ready(player)) { Utils.serverSideCancelCast(player); return; }
        if (state != null && state.marker != null) state.marker.setPreparationProgress(magic.getCastCompletionPercent());
    }

    @Override public void castSpell(Level world, int level, ServerPlayer player, CastSource source, boolean cooldown) {
        var state = CrushCastController.state(player);
        if (!ready(player) || MagicData.getPlayerMagicData(player).getCastDurationRemaining() > 0) {
            CrushCastController.reject(player);
            if (state != null && state.snapshot != null) TuningService.clearCast(player, state.snapshot);
            return;
        }
        if (source == CastSource.SPELLBOOK && (state.snapshot == null
                || !state.snapshot.equals(TuningService.currentCast(player)) || state.snapshot.level() != level)) {
            CrushCastController.reject(player); return;
        }
        if (!CrushCastController.beginCommit(player)) return;
        if (source == CastSource.SPELLBOOK) {
            if (!TuningService.executeNativeCast(this, world, player, state.snapshot, source, cooldown)) CrushCastController.reject(player);
        } else super.castSpell(world, level, player, source, cooldown);
    }

    @Override public void onCast(Level world, int level, LivingEntity caster, CastSource source, MagicData magic) {
        if (!(world instanceof ServerLevel)) return;
        var pending = CrushCastController.state(caster);
        if (caster instanceof ServerPlayer player && (source == CastSource.SPELLBOOK
                || pending != null && pending.snapshot != null)) {
            var active = TuningService.currentCast(player);
            if (source != CastSource.SPELLBOOK || active == null || !ID.equals(active.spellId())
                    || !TuningService.mayApplyEffect(player, active)) return;
            if (pending == null) {
                CrushCastController.reject(caster);
                TuningService.rejectEffect(player, active);
                return;
            }
        }
        if (!(caster instanceof ServerPlayer)) CrushCastController.beginCommit(caster);
        var state = CrushCastController.consumeEffect(caster);
        if (state == null) return; // A nested paid callback cannot poison its legitimate outer cast.
        boolean validSnapshot = source != CastSource.SPELLBOOK || caster instanceof ServerPlayer player
                && state != null && state.snapshot != null && state.snapshot.equals(TuningService.currentCast(player));
        if (!validSnapshot || state.marker == null || !state.marker.beginFall()) {
            CrushCastController.reject(caster);
            if (caster instanceof ServerPlayer player && source == CastSource.SPELLBOOK)
                TuningService.rejectEffect(player, state == null ? TuningService.currentCast(player) : state.snapshot);
        }
    }

    @Override public void onServerCastComplete(Level world, int level, LivingEntity caster, MagicData magic, boolean cancelled) {
        var state = CrushCastController.state(caster);
        boolean rejected = CrushCastController.wasRejected(caster);
        if (caster instanceof ServerPlayer player) {
            rejected |= TuningService.consumeRejectedFinish(player);
            if (state != null && state.snapshot != null) TuningService.clearCast(player, state.snapshot);
        }
        CrushCastController.end(caster);
        super.onServerCastComplete(world, level, caster, magic, cancelled || rejected);
    }
}
