package dev.aetherfall.rewards.mixin;
import java.util.*;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.*;
public final class OptionalMixins implements IMixinConfigPlugin {
    public void onLoad(String pkg){}
    public String getRefMapperConfig(){return null;}
    public boolean shouldApplyMixin(String target,String mixin){
        if(!mixin.endsWith("BountifulRewardMixin")&&!mixin.endsWith("ExpeditionBudgetMixin")&&!mixin.endsWith("GoblinStockMixin")&&!mixin.endsWith("PreparedBossMixin")&&!mixin.endsWith("StashUseMixin")&&!mixin.endsWith("LootrFreshMixin")&&!mixin.endsWith("SimplySwordsPityMixin")&&!mixin.endsWith("SeasonalGiftMixin")&&!mixin.endsWith("TelepathicDeliveryMixin"))return true;
        try { org.spongepowered.asm.service.MixinService.getService().getBytecodeProvider().getClassNode(target);return true; }
        catch(Exception ex){return false;}
    }
    public void acceptTargets(Set<String> mine,Set<String> others){}
    public List<String> getMixins(){return null;}
    public void preApply(String target,ClassNode node,String mixin,IMixinInfo info){}
    public void postApply(String target,ClassNode node,String mixin,IMixinInfo info){}
}
