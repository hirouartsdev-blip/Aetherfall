package dev.arcanum.irons.client.combatclash;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/** The right endpoint always means victory for the local participant, including participant two. */
final class CombatClashHud {
    static void register(RegisterGuiLayersEvent e) {
        e.registerAbove(VanillaGuiLayers.EXPERIENCE_LEVEL, ResourceLocation.fromNamespaceAndPath("arcanum", "combat_clash"), CombatClashHud::render);
    }
    private static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (!CombatClashClientConfig.SHOW_METER.get() || mc.options.hideGui || mc.screen != null || mc.player == null) return;
        var state = CombatClashClient.snapshot(mc.player);
        if (state == null) return;
        int width = Math.min(160, g.guiWidth() - 12);
        int x = Math.clamp(g.guiWidth()/2-width/2+CombatClashClientConfig.HORIZONTAL_OFFSET.get(), 2, Math.max(2,g.guiWidth()-width-2));
        int baseline = Math.max(88, Math.max(mc.gui.leftHeight, mc.gui.rightHeight)+33);
        int y = Math.clamp(g.guiHeight()-baseline+CombatClashClientConfig.VERTICAL_OFFSET.get(), 24, Math.max(24,g.guiHeight()-20));
        int middle = x+width/2;
        int marker = x+3+Math.round((CombatClashClient.strain(mc.player)+1)*.5f*(width-7));
        // Five GUI pixels, matching the vanilla experience bar's height.
        g.fill(x,y,x+width,y+5,0xEE10140D);
        g.fill(x+1,y+1,middle,y+4,0xFF692E25);
        g.fill(middle,y+1,x+width-1,y+4,0xFF395B20);
        g.fill(x+1,y+1,x+width-1,y+2,0xFF9C9F62);
        for(int i=10;i<width;i+=10) g.fill(x+i,y+2,x+i+1,y+4,0xFF1B2116);
        g.fill(middle,y+1,middle+1,y+4,0xFFBDBA88);
        g.fill(marker-3,y-1,marker+4,y+6,0xFF151515);
        g.fill(marker-2,y,marker+3,y+5,0xFFFFFFFF);
    }
    private CombatClashHud() {}
}
