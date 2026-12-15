package dev.arcanum.irons.client;

import dev.arcanum.irons.client.grimoire.GrimoireClientEntry;
import dev.arcanum.irons.client.color.FireballManaColorClientLifecycle;
import dev.arcanum.irons.item.ArcanumGrimoireItem;
import dev.arcanum.irons.item.ArcanumItems;
import io.redspace.ironsspellbooks.render.SpellBookCurioRenderer;
import io.redspace.ironsspellbooks.api.util.Utils;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.common.NeoForge;
import top.theillusivec4.curios.api.client.CuriosRendererRegistry;

public final class ArcanumClient {
    public static void register(IEventBus modBus) {
        dev.arcanum.irons.client.armedguard.ArmedGuardClient.register(modBus);
        dev.arcanum.irons.client.combatclash.CombatClashClient.register(modBus);
        dev.arcanum.irons.client.combatclash.CombatClashPoseLibrary.register(modBus);
        dev.arcanum.irons.client.combatclash.slam.GroundSlamClient.register(modBus);
        GrimoireClientEntry.register(modBus);
        FireballManaColorClientLifecycle.register(modBus);
        dev.arcanum.irons.client.color.particles.SpellManaParticles.register(modBus);
        dev.arcanum.irons.client.color.spell.SpellManaRenderLifecycle.register(modBus);
        ArcanumGrimoireItem.OPEN_EDITOR = GrimoireClientEntry::open;
        modBus.addListener(ArcanumClient::setup);
        NeoForge.EVENT_BUS.addListener(ArcanumClient::manaLayer);
        ClientStartupProbe.register();
    }
    private static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> CuriosRendererRegistry.register(ArcanumItems.GRIMOIRE.get(), SpellBookCurioRenderer::new));
    }
    private static void manaLayer(RenderGuiLayerEvent.Pre event) {
        if (!event.getName().equals(ResourceLocation.fromNamespaceAndPath("ars_nouveau", "mana_hud"))) return;
        var player = Minecraft.getInstance().player;
        if (player != null && Utils.getPlayerSpellbookStack(player).getItem() == ArcanumItems.GRIMOIRE.get()) {
            event.setCanceled(true);
        }
    }
    private ArcanumClient() { }
}
