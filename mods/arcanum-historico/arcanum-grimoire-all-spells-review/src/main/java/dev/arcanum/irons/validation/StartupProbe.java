package dev.arcanum.irons.validation;

import com.mojang.logging.LogUtils;
import dev.arcanum.irons.item.ArcanumItems;
import dev.arcanum.irons.tuning.LegacyFireballMigration;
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
        if (Boolean.getBoolean("arcanum.portalProbe")) {
            try { dev.arcanum.irons.nativeportal.PortalRuntimeProbe.run(server.overworld()); }
            catch (Throwable failure) { LogUtils.getLogger().error("ARCANUM_PORTAL_PROBE FAIL", failure); }
        }
        if (Boolean.getBoolean("arcanum.spellColorProbe")) {
            try { dev.arcanum.irons.manacolor.spell.SpellEffectColorRuntimeProbe.run(server.overworld()); }
            catch (Throwable failure) { LogUtils.getLogger().error("ARCANUM_SPELL_COLOR_PROBE FAIL", failure); }
        }
        if (Boolean.getBoolean("arcanum.spellVisualProbe")) {
            try { dev.arcanum.irons.manacolor.visual.SpellManaVisualRuntimeProbe.run(server.overworld()); }
            catch (Throwable failure) { LogUtils.getLogger().error("ARCANUM_NATIVE_VISUAL_PROBE FAIL", failure); }
        }
        if (Boolean.getBoolean("arcanum.nativeBookProbe")) {
            try { dev.arcanum.irons.tuning.NativeBookRuntimeProbe.run(server.overworld()); }
            catch (Throwable failure) { LogUtils.getLogger().error("ARCANUM_NATIVE_BOOK_PROBE FAIL", failure); }
        }
        boolean ironOnly = ModList.get().isLoaded("irons_spellbooks") && !ModList.get().isLoaded("ars_nouveau");
        var book = ArcanumItems.pilotGrimoire();
        boolean unifiedFireball = !SpellRegistry.REGISTRY.containsKey(LegacyFireballMigration.LEGACY_ID)
                && SpellRegistry.getSpell(LegacyFireballMigration.LEGACY_ID) == SpellRegistry.FIREBALL_SPELL.get();
        boolean ready = ironOnly && unifiedFireball && ISpellContainer.isSpellContainer(book)
                && ISpellContainer.get(book).getActiveSpellCount() > 0
                && server.getCommands().getDispatcher().getRoot().getChild("arcanum") != null;
        LogUtils.getLogger().info("ARCANUM_STARTUP_PROBE SERVER {} ironOnly={} registeredSpells={} unifiedFireball={}",
                ready ? "PASS" : "FAIL", ironOnly, SpellRegistry.REGISTRY.size(), unifiedFireball);
        server.execute(() -> server.halt(false));
    }
    private StartupProbe() { }
}
