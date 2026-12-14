package dev.arcanum.irons.nomanaskill;

import daripher.skilltree.client.screen.SkillTreeScreen;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;

public final class NoManaSkillClientLifecycle {
    public static void register() {
        NeoForge.EVENT_BUS.addListener(NoManaSkillClientLifecycle::logout);
        NoManaSkillClientState.refreshUi = () -> {
            if (Minecraft.getInstance().screen instanceof SkillTreeScreen tree) tree.init();
        };
    }
    private static void logout(ClientPlayerNetworkEvent.LoggingOut event) { NoManaSkillClientState.clear(); }
    private NoManaSkillClientLifecycle() {}
}
