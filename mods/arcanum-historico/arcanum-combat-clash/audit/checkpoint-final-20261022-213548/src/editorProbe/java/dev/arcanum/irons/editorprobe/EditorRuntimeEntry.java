package dev.arcanum.irons.editorprobe;

import com.mojang.logging.LogUtils;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import dev.arcanum.irons.tuning.TuningCatalog;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Development source set only. Failures are explicit and written before this isolated server stops. */
@EventBusSubscriber(modid = "arcanum")
public final class EditorRuntimeEntry {
    @SubscribeEvent public static void started(ServerStartedEvent event) {
        if (!Boolean.getBoolean("arcanum.editorProbe")) return;
        var server = event.getServer();
        try {
            int editable = 0;
            for (var spell : SpellRegistry.REGISTRY) {
                if (spell == SpellRegistry.none()) continue;
                if (!TuningCatalog.isSupported(spell.getSpellResource())) throw new IllegalStateException("Uncovered registered spell: " + spell.getSpellId());
                editable++;
            }
            if (editable != 126 || SpellRegistry.REGISTRY.containsKey(TuningCatalog.FIREBALL_ID))
                throw new IllegalStateException("Unexpected unified native catalog: " + editable);
            LogUtils.getLogger().info("ARCANUM_EDITOR_CATALOG PASS registered=126 editable=126 retiredFireballAbsent=true");
            NativeScalarRuntimeAcceptance.run(server.overworld());
            NativeAddonRuntimeAcceptance.run(server.overworld());
            NativeLifecycleRuntimeAcceptance.run(server.overworld());
            dev.arcanum.irons.tuning.NativeBookRuntimeProbe.run(server.overworld());
            LogUtils.getLogger().info("ARCANUM_EDITOR_SERVER_ACCEPTANCE PASS");
        } catch (Throwable failure) { LogUtils.getLogger().error("ARCANUM_EDITOR_SERVER_ACCEPTANCE FAIL", failure); }
        finally { server.execute(() -> server.halt(false)); }
    }
}
