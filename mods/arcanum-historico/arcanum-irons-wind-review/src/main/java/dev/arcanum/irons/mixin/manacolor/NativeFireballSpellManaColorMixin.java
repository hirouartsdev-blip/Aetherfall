package dev.arcanum.irons.mixin.manacolor;

import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.ManaCastColorCarrier;
import dev.arcanum.irons.manacolor.ManaColorProfileStore;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.entity.spells.fireball.MagicFireball;
import io.redspace.ironsspellbooks.spells.fire.FireballSpell;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Captures the server-owned caster color at the native spawn point for book, scroll, or other cast sources. */
@Mixin(value = FireballSpell.class, remap = false)
public abstract class NativeFireballSpellManaColorMixin {
    @Redirect(
            method = "onCast(Lnet/minecraft/world/level/Level;ILnet/minecraft/world/entity/LivingEntity;Lio/redspace/ironsspellbooks/api/spells/CastSource;Lio/redspace/ironsspellbooks/api/magic/MagicData;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z")
    )
    private boolean arcanum$captureManaColorBeforeSpawn(
            Level spawnLevel,
            Entity entity,
            Level castLevel,
            int spellLevel,
            LivingEntity caster,
            CastSource castSource,
            MagicData magicData
    ) {
        if (caster instanceof ServerPlayer player
                && entity instanceof MagicFireball fireball
                && fireball.getOwner() == caster
                && fireball.getType() == io.redspace.ironsspellbooks.registries.EntityRegistry.MAGIC_FIREBALL.get()
                && castLevel == spawnLevel
                && castLevel instanceof ServerLevel serverLevel
                && entity instanceof ManaCastColorCarrier carrier) {
            ManaColorProfileStore store = ManaColorProfileStore.get(serverLevel.getServer());
            store.ensureColor(player.getUUID()).ifPresent(rgb -> carrier.arcanum$setManaCastColor(
                    new ManaCastColor(player.getUUID(), rgb)));
        }
        return spawnLevel.addFreshEntity(entity);
    }
}
