package dev.arcanum.irons.mixin.combatclash;

import java.util.List;
import java.util.Set;
import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Restrict invasive hooks to the exact installed contracts audited for this candidate. */
public final class CombatClashMixinPlugin implements IMixinConfigPlugin {
    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        var mods = LoadingModList.get();
        if (mods == null) return false;
        String id = targetClassName.startsWith("bmc_re.") ? "better_mob_combat_reimagined" : "bettercombat";
        String version = id.equals("bettercombat") ? "2.4.0+1.21.1" : "1.1.17";
        return mods.getMods().stream().anyMatch(mod -> mod.getModId().equals(id) && mod.getVersion().toString().equals(version));
    }
    @Override public void acceptTargets(Set<String> ownTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String target, ClassNode node, String name, IMixinInfo info) {}
    @Override public void postApply(String target, ClassNode node, String name, IMixinInfo info) {}
}
