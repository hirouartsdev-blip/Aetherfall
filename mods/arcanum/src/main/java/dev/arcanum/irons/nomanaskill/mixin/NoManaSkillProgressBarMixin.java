package dev.arcanum.irons.nomanaskill.mixin;

import daripher.skilltree.client.widget.ProgressBar;
import daripher.skilltree.config.ServerConfig;
import dev.arcanum.irons.nomanaskill.NoManaSkillClientState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = ProgressBar.class, remap = false)
public abstract class NoManaSkillProgressBarMixin {
    @Redirect(method = {"renderProgress", "getExperienceProgress"}, at = @At(value = "INVOKE",
            target = "Ldaripher/skilltree/config/ServerConfig;getSkillPointCost(I)I"))
    private int arcanum$realProgressCost(int level) {
        return NoManaSkillClientState.pointCost(ServerConfig.getSkillPointCost(level));
    }
}
