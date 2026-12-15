package dev.arcanum.irons.client.catalog;

import dev.arcanum.irons.tuning.catalog.Availability;
import dev.arcanum.irons.tuning.catalog.KnowledgeState;
import dev.arcanum.irons.tuning.catalog.PlayerCatalogEntry;
import dev.arcanum.irons.tuning.catalog.PlayerCatalogNetwork;
import dev.arcanum.irons.tuning.catalog.PlayerCatalogStatePayload;
import net.minecraft.resources.ResourceLocation;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** A client view of authoritative pages. It never changes book slots or invents learned spells. */
final class PlayerCatalogUiSession {
    private static final int RESPONSE_TIMEOUT_TICKS = 200;
    private PlayerCatalogStatePayload state;
    private Pending pending;
    private long ticks;
    private boolean closing, finished, fatal, error;
    private String message = "Catálogo confirmado pelo servidor";

    PlayerCatalogUiSession(PlayerCatalogStatePayload state) {
        this.state = Objects.requireNonNull(state);
        if (!validPage(state) || state.contextToken().equals(PlayerCatalogEntry.ZERO_UUID))
            throw new IllegalArgumentException("Invalid catalog opening");
    }

    List<PlayerCatalogEntry> entries() { return state.entries(); }
    ResourceLocation selectedSpellId() { return state.selectedSpellId(); }
    int totalEntries() { return state.totalEntries(); }
    boolean hasPrevious() { return !state.previousCursor().isEmpty(); }
    boolean hasNext() { return !state.nextCursor().isEmpty(); }
    boolean busy() { return pending != null || closing; }
    boolean usable() { return !closing && !finished && !fatal; }
    boolean hasError() { return error; }
    boolean finished() { return finished; }
    String feedback() {
        if (pending != null) return switch (pending.action) {
            case PAGE -> "Consultando magias…";
            case SELECT -> "Aguardando confirmação da seleção…";
            case CAST -> "Aguardando início da conjuração…";
            case MOVE -> "Salvando ordem das magias…";
            case CLOSE -> "Fechando catálogo…";
        };
        return message;
    }

    void page(int direction) {
        if (!ready() || (direction != -1 && direction != 1)) return;
        String cursor = direction < 0 ? state.previousCursor() : state.nextCursor();
        if (!cursor.isEmpty()) send(Action.PAGE, null, () -> PlayerCatalogNetwork.page(state, cursor));
    }

    void select(ResourceLocation id) {
        if (ready() && available(id)) send(Action.SELECT, id, () -> PlayerCatalogNetwork.select(state, id));
    }

    void cast(ResourceLocation id) {
        if (ready() && available(id) && state.selectedSpellId().equals(id))
            send(Action.CAST, id, () -> PlayerCatalogNetwork.cast(state, id));
    }

    void move(ResourceLocation id, ResourceLocation beforeId) {
        if (!ready() || entry(id) == null || id.equals(beforeId)) return;
        // IDs can be moved only against this authoritative page. Null means the global end.
        if (beforeId == null ? hasNext() : entry(beforeId) == null) return;
        send(Action.MOVE, id, () -> PlayerCatalogNetwork.move(state, id, beforeId));
    }

    void requestClose() { closing = true; }

    void tick() {
        ticks++;
        if (finished) return;
        if (pending != null) {
            if (ticks - pending.startedAt > RESPONSE_TIMEOUT_TICKS) {
                fail("O servidor não confirmou a ação. Reabra o catálogo.");
                if (closing) finished = true;
            }
            return;
        }
        if (closing) {
            if (fatal) { finished = true; return; }
            send(Action.CLOSE, null, () -> PlayerCatalogNetwork.close(state));
        }
    }

    void receive(PlayerCatalogStatePayload response) {
        if (pending == null || !pending.request.equals(response.requestId())) return;
        Pending sent = pending;
        pending = null;
        if (sent.action == Action.CLOSE && response.status() == PlayerCatalogStatePayload.Status.CLOSED) {
            message = "Catálogo fechado";
            error = false;
            finished = true;
            return;
        }
        if (!response.contextToken().equals(state.contextToken()) || response.accessRevision() < state.accessRevision()
                || response.orderRevision() < state.orderRevision() || !validPage(response)) {
            fail("O catálogo mudou. Reabra-o.");
            if (closing) finished = true;
            return;
        }
        if (response.status() == PlayerCatalogStatePayload.Status.REJECTED) {
            state = response; // A stale request can return a fresh, authoritative page.
            error = true;
            message = rejectionMessage(response.reason());
            if (sent.action == Action.CLOSE) { fatal = true; finished = true; }
            return;
        }
        boolean accepted = switch (sent.action) {
            case PAGE -> response.status() == PlayerCatalogStatePayload.Status.PAGE;
            case SELECT -> response.status() == PlayerCatalogStatePayload.Status.SELECTED
                    && sent.spellId.equals(response.selectedSpellId()) && availableIn(response, sent.spellId);
            case CAST -> response.status() == PlayerCatalogStatePayload.Status.CAST_STARTED
                    && sent.spellId.equals(response.selectedSpellId());
            case MOVE -> response.status() == PlayerCatalogStatePayload.Status.ORDER_SAVED
                    || response.status() == PlayerCatalogStatePayload.Status.NO_CHANGE;
            case CLOSE -> false;
        };
        if (!accepted) { fail("Resposta inesperada do servidor. Reabra o catálogo."); return; }
        state = response;
        error = false;
        message = switch (sent.action) {
            case SELECT -> "Seleção confirmada pelo servidor";
            case CAST -> "Conjuração iniciada pelo servidor";
            case MOVE -> response.status() == PlayerCatalogStatePayload.Status.NO_CHANGE
                    ? "A ordem já estava salva" : "Ordem salva pelo servidor";
            default -> "Catálogo confirmado pelo servidor";
        };
    }

    private boolean ready() { return usable() && pending == null; }
    private PlayerCatalogEntry entry(ResourceLocation id) {
        return state.entries().stream().filter(e -> e.spellId().equals(id)).findFirst().orElse(null);
    }
    private boolean available(ResourceLocation id) { return availableIn(state, id); }
    private static boolean availableIn(PlayerCatalogStatePayload page, ResourceLocation id) {
        return page.entries().stream().anyMatch(e -> e.spellId().equals(id)
                && e.knowledge() != KnowledgeState.UNKNOWN && e.availability() == Availability.AVAILABLE);
    }
    private static boolean validPage(PlayerCatalogStatePayload page) {
        var ids = new HashSet<ResourceLocation>();
        int previousIndex = -1;
        for (PlayerCatalogEntry entry : page.entries()) {
            if (!ids.add(entry.spellId()) || entry.logicalIndex() <= previousIndex
                    || entry.logicalIndex() >= page.totalEntries()) return false;
            previousIndex = entry.logicalIndex();
        }
        return true;
    }
    private void send(Action action, ResourceLocation id, Request sender) {
        try {
            UUID request = sender.send();
            pending = new Pending(request, action, id, ticks);
            error = false;
        } catch (RuntimeException disconnected) {
            fail("Sem conexão. A ação não foi confirmada.");
        }
    }
    private void fail(String text) { pending = null; fatal = true; error = true; message = text; }
    static String rejectionMessage(String reason) {
        return switch (reason) {
            case "spell_unknown" -> "Magia incompreendida. Aprenda-a na árvore.";
            case "condition_unmet" -> "A magia está aprendida, mas seu requisito não está ativo.";
            case "stale_revision" -> "O catálogo foi atualizado. Confirme a ação novamente.";
            case "provider_unavailable" -> "O servidor não pôde consultar o conhecimento das magias.";
            case "book_not_equipped", "no_equipped_spellbook" -> "Equipe este livro para selecionar ou conjurar.";
            case "context_expired_or_book_changed" -> "O livro ou a sessão mudou. Reabra o catálogo.";
            case "spell_disabled" -> "Esta magia está desativada no servidor.";
            case "invalid_level" -> "O nível da magia não está disponível.";
            case "cast_rejected" -> "A conjuração não foi iniciada pelo servidor.";
            case "selection_mismatch" -> "Confirme a seleção antes de conjurar.";
            case "spell_not_in_catalog" -> "Esta magia não pertence ao catálogo atual.";
            default -> "A ação foi recusada pelo servidor.";
        };
    }
    private enum Action { PAGE, SELECT, CAST, MOVE, CLOSE }
    @FunctionalInterface private interface Request { UUID send(); }
    private record Pending(UUID request, Action action, ResourceLocation spellId, long startedAt) {}
}
