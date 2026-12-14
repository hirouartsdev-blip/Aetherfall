package dev.aetherfall.manuscriptsfix.mixin;

import com.relimer.ironsrestrictions.item.Manuscript;
import com.relimer.ironsrestrictions.registries.DataAttachmentRegistry;
import com.relimer.ironsrestrictions.util.ConfigurableRarity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Manuscript.class, remap = false)
public abstract class ManuscriptPlayerRarityMixin {
    /**
     * Restrictions 5.2.0 keeps the last login/upgrade rarity in a static cache.
     * Manuscript study must use the attachment of the player using this item.
     * Capturing use() arguments keeps this lookup independent of that cache.
     */
    @Redirect(
            method = "use(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/InteractionResultHolder;",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/relimer/ironsrestrictions/network/spells/ClientRarityData;getCurrentRarity()Lcom/relimer/ironsrestrictions/util/ConfigurableRarity;",
                    remap = false
            ),
            remap = false,
            require = 1,
            expect = 1
    )
    private ConfigurableRarity aetherfall$studyingPlayerRarity(Level level, Player player, InteractionHand hand) {
        return player.getData(DataAttachmentRegistry.RARITY_DATA).getConfigurableRarity();
    }
}
