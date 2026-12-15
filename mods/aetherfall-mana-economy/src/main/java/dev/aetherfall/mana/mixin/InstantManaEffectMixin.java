package dev.aetherfall.mana.mixin;

import dev.aetherfall.mana.ManaEconomy;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.effect.InstantManaEffect;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Replace this effect's recovery only; commands, refunds and other gains keep their own rules. */
@Mixin(value = InstantManaEffect.class, remap = false)
public abstract class InstantManaEffectMixin {
    @WrapOperation(method = "applyInstantenousEffect", at = @At(value = "INVOKE",
            target = "Lio/redspace/ironsspellbooks/api/magic/MagicData;setMana(F)V"))
    private void aetherfallMana$restoreSmallAmount(MagicData magic, float nativeAmount,
                                                  Operation<Void> original,
                                                  @Local(argsOnly = true, ordinal = 0) Entity source,
                                                  @Local(argsOnly = true) LivingEntity entity,
                                                  @Local(argsOnly = true) int amplifier,
                                                  @Local(argsOnly = true) double intensity) {
        if (entity instanceof ServerPlayer player) {
            if (source instanceof AreaEffectCloud cloud) {
                var persisted = cloud.getPersistentData();
                var recipients = persisted.getCompound("aetherfall_mana_recipients");
                String id = player.getUUID().toString();
                if (recipients.getBoolean(id)) return;
                // A full reserve still consumes this exposure, as an ordinary potion would.
                recipients.putBoolean(id, true);
                persisted.put("aetherfall_mana_recipients", recipients);
            }
            ManaEconomy.restore(player, ManaEconomy.potionAmount(amplifier, intensity), "instant_mana");
        } else {
            original.call(magic, nativeAmount);
        }
    }
}
