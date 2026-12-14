package dev.aetherfall.expeditions.mixin;
import dev.aetherfall.expeditions.ExpeditionService;
import net.neoforged.fml.ModList;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.violetmoon.zeta.event.play.entity.living.ZLivingDrops;
/** Quark's totem otherwise cancels the event before Corpse can capture the inventory. */
@Pseudo
@Mixin(targets="org.violetmoon.quark.addons.oddities.module.TotemOfHoldingModule",remap=false)
public class QuarkDeathMixin {
    @Inject(method="onPlayerDrops",at=@At("HEAD"),cancellable=true)
    private void expedition$oneDeathContainer(ZLivingDrops.Lowest event,CallbackInfo ci){
        if(ModList.get().isLoaded("corpse")&&event.getEntity().level().dimension().equals(ExpeditionService.VOID))ci.cancel();
    }
}
