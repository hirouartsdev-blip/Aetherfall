package dev.arcanum.irons.client.grimoire;

import com.mojang.blaze3d.platform.InputConstants;
import dev.arcanum.irons.grimoire.NativeBookEditorTrigger;
import dev.arcanum.irons.client.catalog.PlayerCatalogClientEntry;
import dev.arcanum.irons.tuning.TuningNetwork;
import dev.arcanum.irons.tuning.TuningStatePayload;
import dev.arcanum.irons.tuning.catalog.BookKnowledgeStatePayload;
import dev.arcanum.irons.tuning.catalog.PlayerCatalogNetwork;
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
import java.util.LinkedHashMap;
import java.util.Map;

/** The only UI entry point. Register this from the root mod's CLIENT branch. */
public final class GrimoireClientEntry {
    private static final KeyMapping EDIT_BOOK = new KeyMapping("Editar grimório Arcanum", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), "Arcanum");
    private static GrimoireUiSession session;
    private static UUID opening;
    private static int openAge;
    private static ClientLevel editorLevel;
    private static boolean registered, reopen, catalogQueued, catalogAfterClose;
    private static final Map<UUID, TuningStatePayload> waitingStates = new LinkedHashMap<>();
    private static final Map<UUID, BookKnowledgeStatePayload> waitingKnowledge = new LinkedHashMap<>();

    public static void register(IEventBus modBus) {
        if (registered) return;
        registered = true;
        PlayerCatalogClientEntry.register(modBus);
        NativeBookEditorTrigger.OPEN_EDITOR = GrimoireClientEntry::open;
        modBus.addListener(GrimoireClientEntry::registerKeys);
        modBus.addListener(GrimoireClientEntry::clientSetup);
        NeoForge.EVENT_BUS.addListener(GrimoireClientEntry::tick);
    }

    private static void registerKeys(RegisterKeyMappingsEvent event) { event.register(EDIT_BOOK); }
    private static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            TuningNetwork.CLIENT_STATE = GrimoireClientEntry::receive;
            PlayerCatalogNetwork.CLIENT_BOOK_KNOWLEDGE = GrimoireClientEntry::receiveKnowledge;
        });
    }

    /** Can also be called by a client-side book action; it never casts or mutates a stack. */
    public static void open() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null || opening != null
                || PlayerCatalogClientEntry.isBusy()) return;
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

    public static boolean isBusy() { return session != null || opening != null; }

    static void openCatalog(GrimoireUiSession source) {
        if (source != session || source.hasError() || source.isClosing() || catalogQueued) return;
        catalogQueued = true;
        source.beginNavigation();
    }

    static void bookRemoved(GrimoireUiSession source) {
        if (source == session && catalogQueued) {
            catalogQueued = false;
            source.cancelNavigation();
        }
    }

    private static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || (editorLevel != null && editorLevel != mc.level)) {
            // No requests survive a world/server change. Saved book data belongs to the server.
            if (mc.screen instanceof ArcanumGrimoireScreen) mc.setScreen(null);
            session = null; opening = null; reopen = false; editorLevel = null;
            catalogQueued = false; catalogAfterClose = false;
            waitingStates.clear(); waitingKnowledge.clear();
            while (EDIT_BOOK.consumeClick()) { }
            return;
        }
        if (opening != null && ++openAge > 200) {
            opening = null; waitingStates.clear(); waitingKnowledge.clear();
            tell("O servidor não confirmou a abertura e o conhecimento do grimório.");
        }
        if (session != null) {
            session.tick();
            if (catalogQueued && session.hasError()) {
                catalogQueued = false;
                session.cancelNavigation();
                tell(session.feedback());
            }
            if (catalogQueued && session.settled()) {
                catalogQueued = false;
                catalogAfterClose = true;
                session.requestClose();
                mc.setScreen(null);
            }
            if (session.finished()) {
                boolean openCatalog = catalogAfterClose && !session.hasError();
                if (session.hasError()) tell(session.feedback());
                session = null; editorLevel = null;
                catalogAfterClose = false;
                waitingStates.clear(); waitingKnowledge.clear();
                if (openCatalog && mc.screen == null) PlayerCatalogClientEntry.open();
                else if (reopen) { reopen = false; open(); }
            }
        }
        waitingStates.keySet().removeIf(request -> !expects(request));
        waitingKnowledge.keySet().removeIf(request -> !expects(request));
        while (EDIT_BOOK.consumeClick()) if (mc.screen == null) open();
    }

    private static void receive(TuningStatePayload state) {
        if (!validWorld() || !expects(state.requestId())) return;
        if (session != null && session.expects(state.requestId())) session.awaitingPair();
        waitingStates.put(state.requestId(), state);
        pair(state.requestId());
    }

    private static void receiveKnowledge(BookKnowledgeStatePayload metadata) {
        if (!validWorld() || !expects(metadata.requestId())) return;
        if (session != null && session.expects(metadata.requestId())) session.awaitingPair();
        waitingKnowledge.put(metadata.requestId(), metadata);
        pair(metadata.requestId());
    }

    private static boolean validWorld() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.level != null && editorLevel == mc.level;
    }
    private static boolean expects(UUID request) {
        return opening != null && opening.equals(request) || session != null && session.expects(request);
    }
    private static void pair(UUID request) {
        TuningStatePayload state = waitingStates.get(request);
        BookKnowledgeStatePayload metadata = waitingKnowledge.get(request);
        if (state == null || metadata == null) return;
        waitingStates.remove(request); waitingKnowledge.remove(request);
        apply(state, metadata);
    }

    private static void apply(TuningStatePayload state, BookKnowledgeStatePayload metadata) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || editorLevel != mc.level) return;
        if (opening != null && opening.equals(state.requestId())) {
            opening = null;
            if (state.status() != TuningStatePayload.Status.OPENED) {
                tell("Segure ou equipe um grimório para editar suas magias."); return;
            }
            if (mc.screen != null) { TuningNetwork.close(state.sessionToken()); return; }
            if (!GrimoireUiSession.matchesKnowledge(state, metadata)) {
                TuningNetwork.close(state.sessionToken());
                tell("O servidor não confirmou o conhecimento das páginas. Reabra o livro.");
                return;
            }
            session = new GrimoireUiSession(state, metadata);
            mc.setScreen(new ArcanumGrimoireScreen(session));
            return;
        }
        if (session != null) session.receive(state, metadata);
    }

    private static void tell(String message) {
        if (Minecraft.getInstance().player != null)
            Minecraft.getInstance().player.displayClientMessage(Component.literal(message), true);
    }
    private GrimoireClientEntry() {}
}
