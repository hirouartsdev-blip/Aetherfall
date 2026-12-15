package dev.aetherfall.mana.mixin;

import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.player.ClientMagicData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = ClientMagicData.class, remap = false)
public interface ClientMagicDataAccess {
    @Accessor("playerMagicData")
    static MagicData aetherfall$getPlayerMagicData() { throw new AssertionError("Mixin accessor not applied"); }
}
