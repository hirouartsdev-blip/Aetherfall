package dev.arcanum.irons.client.grimoire;

import com.mojang.blaze3d.platform.InputConstants;
import dev.arcanum.irons.grimoire.NativeBookEditorTrigger;
import dev.arcanum.irons.client.manafamiliar.ManaFamiliarClient;
import dev.arcanum.irons.tuning.TuningNetwork;
import dev.arcanum.irons.tuning.TuningStatePayload;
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

/** The only UI entry point. Register this from the root mod's CLIENT branch. */
public final class GrimoireClientEntry {
    private static final KeyMapping EDIT_BOOK = new KeyMapping("Editar grimório Arcanum", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), "Arcanum");
    private static GrimoireUiSession session;
    private static UUID opening;
    private static int openAge;
    private static ClientLevel editorLevel;
    private static boolean registered, reopen;

    public static void register(IEventBus modBus) {
        if (registered) return;
        registered = true;
        NativeBookEditorTrigger.OPEN_EDITOR = GrimoireClientEntry::open;
        modBus.addListener(GrimoireClientEntry::registerKeys);
        modBus.addListener(GrimoireClientEntry::clientSetup);
        NeoForge.EVENT_BUS.addListener(GrimoireClientEntry::tick);
    }

    private static void registerKeys(RegisterKeyMappingsEvent event) { event.register(EDIT_BOOK); }
    private static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> TuningNetwork.CLIENT_STATE = GrimoireClientEntry::receive);
    }

    /** Can also be called by a client-side book action; it never casts or mutates a stack. */
    public static void open() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null || opening != null) return;
        if (session != null) { reopen = true; tell("Concluindo o salvamento do grimório…"); return; }
        try { editorLevel = mc.level; opening = TuningNetwork.open(); openAge = 0; }
        catch (RuntimeException unavailableConnection) { tell("Não foi possível abrir o grimório."); }
    }

    static void reload(GrimoireUiSession source) {
        if (source != session) return;
        reopen = true;
        source.requestClose();
        Minecraft.getInstance().setScreen(null);
    }

    private static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || (editorLevel != null && editorLevel != mc.level)) {
            // No requests survive a world/server change. Saved book data belongs to the server.
            if (mc.screen instanceof ArcanumGrimoireScreen) mc.setScreen(null);
            session = null; opening = null; reopen = false; editorLevel = null;
            while (EDIT_BOOK.consumeClick()) { }
            return;
        }
        if (opening != null && ++openAge > 200) { opening = null; tell("O servidor não confirmou a abertura do grimório."); }
        if (session != null) {
            session.tick();
            if (session.finished()) {
                if (session.hasError()) tell(session.feedback());
                session = null; editorLevel = null;
                if (reopen) { reopen = false; open(); }
            }
        }
        // Old profiles may still bind the editor to H. Preserve H/P familiar controls and Shift+right editor access.
        while (EDIT_BOOK.consumeClick())
            if (mc.screen == null && !ManaFamiliarClient.conflictsWith(EDIT_BOOK)) open();
    }

    private static void receive(TuningStatePayload state) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || editorLevel != mc.level) return;
        if (opening != null && opening.equals(state.requestId())) {
            opening = null;
            if (state.status() != TuningStatePayload.Status.OPENED) {
                tell("Segure ou equipe um grimório para editar suas magias."); return;
            }
            if (mc.screen != null) { TuningNetwork.close(state.sessionToken()); return; }
            session = new GrimoireUiSession(state);
            mc.setScreen(new ArcanumGrimoireScreen(session));
            return;
        }
        if (session != null) session.receive(state);
    }

    private static void tell(String message) {
        if (Minecraft.getInstance().player != null)
            Minecraft.getInstance().player.displayClientMessage(Component.literal(message), true);
    }
    private GrimoireClientEntry() {}
}
