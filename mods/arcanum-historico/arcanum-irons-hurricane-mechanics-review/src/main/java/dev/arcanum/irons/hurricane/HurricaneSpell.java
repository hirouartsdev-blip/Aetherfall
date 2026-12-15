package dev.arcanum.irons.hurricane;

import dev.arcanum.irons.hurricane.field.HurricaneFieldEntity;
import dev.arcanum.irons.tuning.IronManaCostContext;
import dev.arcanum.irons.tuning.TuningCastSnapshot;
import dev.arcanum.irons.tuning.TuningService;
import io.redspace.ironsspellbooks.api.config.DefaultConfig;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.SchoolRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.api.spells.SpellRarity;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.List;

/** Own wind and fire identities; Iron owns their mana, school, cooldown and cast lifecycle. */
public final class HurricaneSpell extends AbstractSpell {
    public static final ResourceLocation HURRICANE_ID = ResourceLocation.fromNamespaceAndPath("arcanum", "hurricane");
    public static final ResourceLocation FIRE_HURRICANE_ID = ResourceLocation.fromNamespaceAndPath("arcanum", "fire_hurricane");
    private final boolean fire;
    private final DefaultConfig defaultConfig;

    public HurricaneSpell(boolean fire) {
        this.fire = fire;
        // These are new Iron balance defaults, not a conversion of Ars mana or cooldown values.
        this.baseManaCost = fire ? 60 : 40;
        this.manaCostPerLevel = 0;
        this.baseSpellPower = 1;
        this.spellPowerPerLevel = 0;
        this.castTime = 0;
        this.defaultConfig = new DefaultConfig()
                .setMinRarity(SpellRarity.RARE)
                .setSchoolResource(fire ? SchoolRegistry.FIRE_RESOURCE : SchoolRegistry.EVOCATION_RESOURCE)
                .setMaxLevel(1)
                .setCooldownSeconds(fire ? 25 : 15)
                .build();
    }

    @Override public ResourceLocation getSpellResource() { return fire ? FIRE_HURRICANE_ID : HURRICANE_ID; }
    @Override public DefaultConfig getDefaultConfig() { return defaultConfig; }
    @Override public CastType getCastType() { return CastType.INSTANT; }

    @Override public int getEffectiveCastTime(int spellLevel, LivingEntity caster) {
        // Scrolls keep their former immediate native finish; only a prepared book session holds.
        if (!(caster instanceof ServerPlayer player) || HurricaneCastController.snapshot(player) == null) return 0;
        return Math.max(1, HurricaneChargeConfig.REQUIRED_TICKS.get());
    }

    @Override public int getManaCost(int level) {
        return IronManaCostContext.currentCost(getSpellId(), level, () -> super.getManaCost(level));
    }

    @Override public List<MutableComponent> getUniqueInfo(int spellLevel, LivingEntity caster) {
        MutableComponent action = Component.translatable(fire
                ? "spell.arcanum.fire_hurricane.action" : "spell.arcanum.hurricane.action");
        return fire ? List.of(action) : List.of(action,
                Component.translatable("spell.arcanum.hurricane.absorption"));
    }

    @Override public boolean checkPreCastConditions(Level world, int spellLevel, LivingEntity caster, MagicData magic) {
        return world instanceof ServerLevel serverLevel && HurricaneFieldEntity.canLaunch(serverLevel, caster);
    }

    @Override public boolean attemptInitiateCast(ItemStack stack, int spellLevel, Level world, Player player,
                                                CastSource source, boolean triggerCooldown, String slot) {
        if (world.isClientSide || !(player instanceof ServerPlayer serverPlayer)) return false;
        // Iron handles repeated input as cancellation before another snapshot can be opened.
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
        HurricaneCastController.begin(serverPlayer, snapshot, slot);
        boolean started = false;
        try (var ignored = snapshot.openCostContext()) {
            started = super.attemptInitiateCast(stack, spellLevel, world, player, source, triggerCooldown, slot);
            if (started) HurricaneCastController.started(serverPlayer);
            return started;
        } finally {
            if (!started) {
                TuningService.clearCast(serverPlayer, snapshot);
                HurricaneCastController.end(serverPlayer);
            }
        }
    }

    @Override public void castSpell(Level world, int spellLevel, ServerPlayer player, CastSource source,
                                    boolean triggerCooldown) {
        if (source != CastSource.SPELLBOOK) {
            if (HurricaneCastController.snapshot(player) != null) return;
            if (isEnabled()) super.castSpell(world, spellLevel, player, source, triggerCooldown);
            return;
        }
        TuningCastSnapshot snapshot = HurricaneCastController.snapshot(player);
        TuningCastSnapshot active = TuningService.currentCast(player);
        if (!isEnabled() || snapshot == null || !getSpellResource().equals(snapshot.spellId())
                || !snapshot.equals(active) || snapshot.level() != spellLevel) return;
        // Automatic/direct callbacks and nested replays must leave a legitimate held cast intact.
        if (!HurricaneCastController.beginCommit(player, getSpellResource())) return;
        boolean accepted = TuningService.executeReleasedCast(this, world, player, snapshot, source, triggerCooldown,
                () -> isEnabled() && HurricaneCastController.releaseStillValid(player, snapshot));
        HurricaneCastController.committed(player, accepted);
        if (!accepted)
            HurricaneCastController.reject(player);
    }

    @Override public void onServerCastTick(Level world, int spellLevel, LivingEntity caster, MagicData magic) {
        if (caster instanceof ServerPlayer player) HurricaneCastController.tick(player);
    }

    @Override public void onCast(Level world, int spellLevel, LivingEntity caster, CastSource source, MagicData magic) {
        if (!(world instanceof ServerLevel serverLevel)) return;
        float size = 1, speed = 1, range = 1;
        ServerPlayer player = caster instanceof ServerPlayer serverPlayer ? serverPlayer : null;
        TuningCastSnapshot active = player == null ? null : TuningService.currentCast(player);
        TuningCastSnapshot controller = player == null ? null : HurricaneCastController.snapshot(player);
        // Callback arguments cannot turn an existing book cast into an unguarded scroll cast.
        if (source == CastSource.SPELLBOOK || controller != null || active != null) {
            if (player == null) return;
            // A listener may call onCast during the pre-payment spell event.
            // Only the backend's paid effect phase may consume this cast.
            if (active == null || !getSpellResource().equals(active.spellId())
                    || !TuningService.mayApplyEffect(player, active)) return;
            TuningCastSnapshot snapshot = HurricaneCastController.consumeEffect(player, getSpellResource());
            // A nested replay inside the paid phase is already consumed, not a cast failure.
            if (snapshot == null) return;
            if (!snapshot.equals(active)) {
                HurricaneCastController.reject(player);
                TuningService.rejectEffect(player, active);
                return;
            }
            spellLevel = snapshot.level();
            var tuning = snapshot.hurricane();
            size = (float) tuning.size();
            speed = (float) tuning.speed();
            range = (float) tuning.range();
        }
        HurricaneFieldEntity spawned = HurricaneFieldEntity.trySpawnEntity(serverLevel, caster, getSpellPower(spellLevel, caster),
                size, speed, range, fire);
        if (spawned != null) {
            if (player != null && controller != null) HurricaneCastController.spawned(player, spawned);
            playSound(getCastFinishSound(), caster);
        }
        else if (player != null && controller != null) {
            HurricaneCastController.reject(player);
            TuningService.rejectEffect(player, TuningService.currentCast(player));
        }
    }

    @Override public void onServerCastComplete(Level world, int spellLevel, LivingEntity caster, MagicData magic,
                                               boolean cancelled) {
        boolean rejected = false;
        if (caster instanceof ServerPlayer player) {
            TuningCastSnapshot snapshot = HurricaneCastController.snapshot(player);
            rejected = HurricaneCastController.wasRejected(player) | TuningService.consumeRejectedFinish(player);
            if (snapshot != null) TuningService.clearCast(player, snapshot);
            HurricaneCastController.end(player);
        }
        super.onServerCastComplete(world, spellLevel, caster, magic, cancelled || rejected);
    }
}
