package dev.aetherfall.packfixes.compat;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

/** Enable the three cooperating hooks as one group, only for audited bytecode. */
public final class PackFixesMixinPlugin implements IMixinConfigPlugin {
    private static final Logger LOG = LoggerFactory.getLogger("AetherfallPackFixes");
    private Boolean csaEnabled;

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> mine, Set<String> others) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
    @Override public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {}

    @Override
    public synchronized boolean shouldApplyMixin(String target, String mixin) {
        if (!mixin.startsWith("dev.aetherfall.packfixes.mixin.csa.")) return false;
        if (csaEnabled == null) csaEnabled = checkCsaContracts();
        return csaEnabled;
    }

    private boolean checkCsaContracts() {
        if (Boolean.getBoolean("aetherfall.packfixes.disableCsaCache")) {
            LOG.info("CSA spacing cache disabled by explicit JVM option.");
            return false;
        }
        try (var stream = getClass().getResourceAsStream("/aetherfall_pack_fixes.contracts.json")) {
            if (stream == null) throw new IllegalStateException("Missing compatibility contracts");
            Map<String, List<String>> contracts = new Gson().fromJson(new InputStreamReader(stream, StandardCharsets.UTF_8),
                    new TypeToken<Map<String, List<String>>>() {}.getType());
            if (contracts == null || contracts.size() != 4) throw new IllegalStateException("Incomplete compatibility contracts");
            for (var contract : contracts.entrySet()) {
                ClassNode node = MixinService.getService().getBytecodeProvider().getClassNode(contract.getKey());
                if (!contract.getValue().contains(ClassContract.fingerprint(node))) {
                    LOG.warn("CSA spacing cache skipped: unrecognized code for {}. Native behavior retained.", contract.getKey());
                    return false;
                }
            }
            LOG.info("CSA spacing cache enabled: all four bytecode contracts matched; config mutation/reload hooks enabled together.");
            return true;
        } catch (Exception | LinkageError error) {
            LOG.warn("CSA spacing cache skipped: compatibility check unavailable ({}). Native behavior retained.", error.toString());
            return false;
        }
    }
}
