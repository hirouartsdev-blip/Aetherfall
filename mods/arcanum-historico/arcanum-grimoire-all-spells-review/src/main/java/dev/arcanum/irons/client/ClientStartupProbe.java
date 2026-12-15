package dev.arcanum.irons.client;

import com.mojang.logging.LogUtils;
import dev.arcanum.irons.validation.StartupProbe;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Opt-in title-screen/resource startup check for the isolated development client. */
final class ClientStartupProbe {
    private static int ticks;
    private static boolean finished;
    static void register() {
        if (Boolean.getBoolean(StartupProbe.PROPERTY)) NeoForge.EVENT_BUS.addListener(ClientStartupProbe::tick);
    }
    private static void tick(ClientTickEvent.Post event) {
        if (finished) return;
        var minecraft = Minecraft.getInstance();
        ticks++;
        boolean loaded = ticks > 40 && minecraft.getOverlay() == null && minecraft.screen instanceof TitleScreen;
        if (!loaded && ticks < 1200) return;
        finished = true;
        boolean ironOnly = ModList.get().isLoaded("irons_spellbooks") && !ModList.get().isLoaded("ars_nouveau");
        LogUtils.getLogger().info("ARCANUM_STARTUP_PROBE CLIENT {} ironOnly={} screen={}",
                loaded && ironOnly ? "PASS" : "FAIL", ironOnly,
                minecraft.screen == null ? "none" : minecraft.screen.getClass().getSimpleName());
        // Minecraft's normal stop path closes only this development instance; no OS process is killed.
        minecraft.stop();
    }
    private ClientStartupProbe() { }
}
