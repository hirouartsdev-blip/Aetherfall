package dev.arcanum.irons.validation;

import com.mojang.logging.LogUtils;
import dev.arcanum.irons.item.ArcanumItems;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Opt-in development startup check; disabled in normal profiles. It stops its own test server normally. */
public final class StartupProbe {
    public static final String PROPERTY = "arcanum.startupProbe";
    public static void register() {
        if (Boolean.getBoolean(PROPERTY)) NeoForge.EVENT_BUS.addListener(StartupProbe::started);
    }
    private static void started(ServerStartedEvent event) {
        var server = event.getServer();
        boolean ironOnly = ModList.get().isLoaded("irons_spellbooks") && !ModList.get().isLoaded("ars_nouveau");
        var book = ArcanumItems.pilotGrimoire();
        boolean ready = ironOnly && ISpellContainer.isSpellContainer(book)
                && ISpellContainer.get(book).getActiveSpellCount() > 0
                && server.getCommands().getDispatcher().getRoot().getChild("arcanum") != null;
        LogUtils.getLogger().info("ARCANUM_STARTUP_PROBE SERVER {} ironOnly={} registeredSpells={}",
                ready ? "PASS" : "FAIL", ironOnly, SpellRegistry.REGISTRY.size());
        server.execute(() -> server.halt(false));
    }
    private StartupProbe() { }
}
