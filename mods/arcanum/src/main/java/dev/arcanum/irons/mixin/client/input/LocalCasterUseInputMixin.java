package dev.arcanum.irons.mixin.client.input;

import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.player.ClientSpellCastHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** A nearby caster's start packet must not suppress the local player's block-placement input. */
@Mixin(value = AbstractSpell.class, remap = false)
public abstract class LocalCasterUseInputMixin {
    @Redirect(method = "onClientPreCast(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/InteractionHand;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V",
            at = @At(value = "INVOKE",
                    target = "Lio/redspace/ironsspellbooks/player/ClientSpellCastHelper;setSuppressRightClicks(Z)V",
                    remap = false), require = 1, expect = 1, remap = false)
    private void arcanum$suppressOnlyLocalCaster(boolean suppress, Level level, int spellLevel,
                                                 LivingEntity caster, InteractionHand hand,
                                                 MagicData magicData) {
        var localPlayer = Minecraft.getInstance().player;
        if (localPlayer != null && caster == localPlayer) {
            ClientSpellCastHelper.setSuppressRightClicks(suppress);
        }
    }
}
