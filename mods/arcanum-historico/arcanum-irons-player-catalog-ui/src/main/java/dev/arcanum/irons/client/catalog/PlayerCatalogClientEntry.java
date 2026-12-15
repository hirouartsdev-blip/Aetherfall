package dev.arcanum.irons.client.catalog;

import com.mojang.blaze3d.platform.InputConstants;
import dev.arcanum.irons.client.grimoire.GrimoireClientEntry;
import dev.arcanum.irons.tuning.catalog.PlayerCatalogNetwork;
import dev.arcanum.irons.tuning.catalog.PlayerCatalogStatePayload;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;

import java.util.UUID;

/** The catalog has its own context and ACK stream, independent of the book's tuning session. */
public final class PlayerCatalogClientEntry {
    private static final KeyMapping OPEN_CATALOG = new KeyMapping("Abrir magias Arcanum", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), "Arcanum");
    private static PlayerCatalogUiSession session;
    private static UUID opening;
    private static ClientLevel catalogLevel;
    private static int openAge;
    private static boolean registered, bookAfterClose;

    public static void register(IEventBus modBus) {
        if (registered) return;
        registered = true;
        modBus.addListener(PlayerCatalogClientEntry::registerKeys);
        modBus.addListener(PlayerCatalogClientEntry::clientSetup);
        NeoForge.EVENT_BUS.addListener(PlayerCatalogClientEntry::tick);
    }
    private static void registerKeys(RegisterKeyMappingsEvent event) { event.register(OPEN_CATALOG); }
    private static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> PlayerCatalogNetwork.CLIENT_STATE = PlayerCatalogClientEntry::receive);
    }

    public static void open() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null || opening != null || session != null
                || GrimoireClientEntry.isBusy()) return;
        try {
            catalogLevel = mc.level;
            opening = PlayerCatalogNetwork.open(24);
            openAge = 0;
        } catch (RuntimeException disconnected) { tell("Não foi possível abrir as magias."); }
    }

    public static boolean isBusy() { return session != null || opening != null; }

    static void openBook(PlayerCatalogUiSession source) {
        if (source != session || source.busy() || !source.usable()) return;
        bookAfterClose = true;
        source.requestClose();
    }
    static void cancelBookNavigation(PlayerCatalogUiSession source) {
        if (source == session) bookAfterClose = false;
    }

    private static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || (catalogLevel != null && catalogLevel != mc.level)) {
            if (mc.screen instanceof ArcanumSpellCatalogScreen) mc.setScreen(null);
            session = null; opening = null; catalogLevel = null; bookAfterClose = false;
            while (OPEN_CATALOG.consumeClick()) { }
            return;
        }
        if (opening != null && ++openAge > 200) {
            opening = null;
            tell("O servidor não confirmou a abertura das magias.");
        }
        if (session != null) {
            session.tick();
            if (session.finished()) {
                boolean openBook = bookAfterClose && !session.hasError();
                if (session.hasError()) tell(session.feedback());
                if (mc.screen instanceof ArcanumSpellCatalogScreen) mc.setScreen(null);
                session = null; catalogLevel = null; bookAfterClose = false;
                if (openBook && mc.screen == null) GrimoireClientEntry.open();
            }
        }
        while (OPEN_CATALOG.consumeClick()) if (mc.screen == null) open();
    }

    private static void receive(PlayerCatalogStatePayload response) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || catalogLevel != mc.level) return;
        if (opening != null && opening.equals(response.requestId())) {
            opening = null;
            if (response.status() != PlayerCatalogStatePayload.Status.OPENED) {
                tell(PlayerCatalogUiSession.rejectionMessage(response.reason())); return;
            }
            if (mc.screen != null) { PlayerCatalogNetwork.close(response); return; }
            try { session = new PlayerCatalogUiSession(response); }
            catch (IllegalArgumentException invalidOpening) { tell("Resposta inválida ao abrir as magias."); return; }
            mc.setScreen(new ArcanumSpellCatalogScreen(session));
            return;
        }
        if (session != null) session.receive(response);
    }
    private static void tell(String message) {
        if (Minecraft.getInstance().player != null)
            Minecraft.getInstance().player.displayClientMessage(Component.literal(message), true);
    }
    private PlayerCatalogClientEntry() {}
}
