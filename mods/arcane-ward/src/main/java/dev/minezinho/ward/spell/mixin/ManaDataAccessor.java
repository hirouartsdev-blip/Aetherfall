package dev.minezinho.ward.spell.mixin;

import io.redspace.ironsspellbooks.api.magic.MagicData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The sole raw write is used after cancellable native events approve an atomic transfer. */
@Mixin(value = MagicData.class, remap = false)
public interface ManaDataAccessor {
    @Accessor("mana") void arcaneWard$setMana(float value);
    /** Renew a live held channel without ending the native spell or charging it a second time. */
    @Accessor("castDurationRemaining") void arcaneWard$setCastDurationRemaining(int value);
}
