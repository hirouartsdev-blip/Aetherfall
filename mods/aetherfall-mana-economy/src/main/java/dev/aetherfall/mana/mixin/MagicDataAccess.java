package dev.aetherfall.mana.mixin;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
@Mixin(value=MagicData.class,remap=false)
public interface MagicDataAccess {@Accessor("mana") float aetherfallMana$raw();}
