package dev.arcanum.irons.mixin;

import dev.arcanum.irons.tuning.LegacyFireballMigration;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Iron's 3.16.3 saved SpellData and SpellContainer codecs resolve plain IDs through getSpell.
 * Resolve the old ID before the native lookup can turn it into NoneSpell; encoding then writes
 * the native ID automatically. No alias entry is added to the registry or spell catalogue.
 */
@Mixin(value = SpellRegistry.class, remap = false)
public abstract class LegacyFireballRegistryMixin {
    @ModifyVariable(method = "getSpell(Lnet/minecraft/resources/ResourceLocation;)Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;",
            at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private static ResourceLocation arcanum$decodeLegacyId(ResourceLocation id) {
        return LegacyFireballMigration.canonicalId(id);
    }

    @ModifyVariable(method = "getSpell(Ljava/lang/String;)Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;",
            at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private static String arcanum$decodeLegacyStringId(String id) {
        return LegacyFireballMigration.canonicalId(id);
    }
}
