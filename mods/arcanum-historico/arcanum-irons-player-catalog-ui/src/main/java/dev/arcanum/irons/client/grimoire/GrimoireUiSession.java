package dev.arcanum.irons.client.grimoire;

import dev.arcanum.irons.tuning.TuningNetwork;
import dev.arcanum.irons.tuning.TuningStatePayload;
import dev.arcanum.irons.tuning.TuningStatePayload.ParameterDescriptor;
import dev.arcanum.irons.tuning.TuningStatePayload.SpellPage;
import dev.arcanum.irons.tuning.catalog.BookKnowledgeStatePayload;
import dev.arcanum.irons.tuning.catalog.KnowledgeState;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Client drafts only. The backend owns book identity, validation, prices and persistence. */
final class GrimoireUiSession {
    private static final int DEBOUNCE_TICKS = 4;
    private static final int RESPONSE_TIMEOUT_TICKS = 200;
    private final Map<ResourceLocation, Draft> drafts = new LinkedHashMap<>();
    private final Map<PageKey, Boolean> editPermissions = new LinkedHashMap<>();
    private BookKnowledgeStatePayload knowledge;
    private TuningStatePayload state;
    private Pending pending;
    private int pageIndex;
    private long ticks, editedAt, viewVersion;
    private boolean forceSave, closing, finished, navigationLocked, waitingPair;
    private String error;

    GrimoireUiSession(TuningStatePayload state, BookKnowledgeStatePayload knowledge) {
        this.state = Objects.requireNonNull(state);
        if (!matchesKnowledge(state, knowledge)) throw new IllegalArgumentException("Uncorrelated book knowledge");
        updateKnowledge(state, knowledge);
        for (SpellPage page : state.pages()) drafts.putIfAbsent(page.spellId(), new Draft(page));
        for (int i = 0; i < state.pages().size(); i++)
            if (state.pages().get(i).spellId().equals(state.selectedSpell())) { pageIndex = i; break; }
    }

    List<SpellPage> pages() { return state.pages(); }
    int pageIndex() { return pageIndex; }
    long viewVersion() { return viewVersion; }
    SpellPage currentPage() { return pages().isEmpty() ? null : pages().get(pageIndex); }
    Map<String, Double> currentValues() {
        SpellPage page = currentPage();
        return page == null ? Map.of() : Map.copyOf(drafts.get(page.spellId()).values);
    }
    Integer currentCost() {
        SpellPage page = currentPage();
        if (page == null) return null;
        Draft draft = drafts.get(page.spellId());
        return draft.values.equals(draft.quotedValues) ? draft.quotedCost : null;
    }
    boolean canEdit() { return !closing && !navigationLocked && !waitingPair && error == null && canSend(currentPage()); }
    KnowledgeState currentKnowledge() { return knowledgeFor(currentPage()); }
    boolean currentUnknown() { return currentKnowledge() == KnowledgeState.UNKNOWN; }
    boolean expects(UUID request) { return pending != null && pending.request.equals(request); }
    void awaitingPair() { waitingPair = true; }
    boolean settled() { return pending == null && firstDirty() == null && error == null; }
    void beginNavigation() { navigationLocked = true; flush(); }
    void cancelNavigation() { navigationLocked = false; }
    boolean isNavigating() { return navigationLocked; }
    boolean hasError() { return error != null; }
    boolean isClosing() { return closing; }
    boolean finished() { return finished; }
    UUID token() { return state.sessionToken(); }

    String feedback() {
        if (error != null) return error;
        if (pending != null) return pending.save ? "Salvando no grimório…" : "Consultando custo…";
        if (currentUnknown()) return "Magia incompreendida. Aprenda-a na árvore.";
        if (firstDirty() != null) return "Ajustes pendentes…";
        if (navigationLocked) return "Concluindo ajustes para abrir as magias…";
        if (currentPage() != null && !currentPage().editable()) return "Somente leitura";
        return state.status() == TuningStatePayload.Status.SAVED ? "Salvo no grimório" : "Ajustes do grimório";
    }

    void page(int next) {
        flush();
        pageIndex = pages().isEmpty() ? 0 : Math.clamp(next, 0, pages().size() - 1);
        viewVersion++;
    }

    void change(String key, int direction) {
        if (!canEdit() || (direction != -1 && direction != 1)) return;
        SpellPage page = currentPage();
        ParameterDescriptor descriptor = page.descriptors().stream()
                .filter(d -> d.key().equals(key)).findFirst().orElse(null);
        if (descriptor == null) return;
        Draft draft = drafts.get(page.spellId());
        double old = draft.values.getOrDefault(key, descriptor.defaultValue());
        double next = Math.clamp(old + direction * descriptor.step(), descriptor.min(), descriptor.max());
        // Remove representation noise from a decimal step; this is never a mana calculation.
        next = Math.rint(next * 1.0e9) / 1.0e9;
        if (!Double.isFinite(next) || Double.compare(old, next) == 0) return;
        draft.values.put(key, next);
        editedAt = ticks;
        forceSave = false;
    }

    void reset() {
        if (!canEdit()) return;
        Draft draft = drafts.get(currentPage().spellId());
        for (ParameterDescriptor descriptor : currentPage().descriptors())
            draft.values.put(descriptor.key(), descriptor.defaultValue());
        editedAt = ticks;
        forceSave = false;
        viewVersion++;
    }

    void flush() { forceSave = true; }
    void requestClose() { closing = true; forceSave = true; }

    /** Called by the entry point even after Screen.removed, until the last save is acknowledged. */
    void tick() {
        ticks++;
        if (finished) return;
        if (pending != null) {
            if (ticks - pending.startedAt > RESPONSE_TIMEOUT_TICKS) fail("Sem confirmação. Reabra o livro.");
            else return;
        }
        if (error != null) {
            if (closing) finish();
            return;
        }
        ResourceLocation id = firstDirty();
        if (id == null) {
            if (closing) finish();
            return;
        }
        if (!forceSave && ticks - editedAt < DEBOUNCE_TICKS) return;
        SpellPage target = pages().stream().filter(p -> p.spellId().equals(id)).findFirst().orElse(null);
        if (!canSend(target)) {
            fail(knowledgeFor(target) == KnowledgeState.UNKNOWN
                    ? "Magia incompreendida. O rascunho não foi salvo."
                    : "A edição não está autorizada. O rascunho não foi salvo.");
            return;
        }
        Draft draft = drafts.get(id);
        Map<String, Double> values = Map.copyOf(draft.values);
        boolean save = forceSave || closing || values.equals(draft.quotedValues);
        try {
            UUID request = save ? TuningNetwork.save(state, id, values) : TuningNetwork.preview(state, id, values);
            pending = new Pending(request, id, values, save, ticks);
        } catch (RuntimeException unavailableConnection) {
            fail("Sem conexão. Ajustes não confirmados.");
        }
    }

    void receive(TuningStatePayload response, BookKnowledgeStatePayload metadata) {
        if (pending == null || !response.requestId().equals(pending.request)) return;
        Pending sent = pending;
        pending = null;
        waitingPair = false;
        if (response.status() == TuningStatePayload.Status.REJECTED) {
            if (state.bookId().equals(response.bookId()) && state.sessionToken().equals(response.sessionToken())
                    && response.revision() >= state.revision() && matchesKnowledge(response, metadata))
                updateKnowledge(response, metadata);
            fail(rejectionMessage(response.reason()));
            return;
        }
        if (!state.bookId().equals(response.bookId()) || !state.sessionToken().equals(response.sessionToken())) {
            fail("O grimório mudou. Reabra o livro.");
            return;
        }
        TuningStatePayload.Status expected = sent.save ? TuningStatePayload.Status.SAVED : TuningStatePayload.Status.PREVIEWED;
        if (response.status() != expected || response.revision() < state.revision()) {
            fail("Resposta desatualizada. Reabra o livro.");
            return;
        }
        if (!matchesKnowledge(response, metadata)) {
            fail("O servidor não confirmou o conhecimento das páginas. Reabra o livro.");
            return;
        }
        updateKnowledge(response, metadata);
        SpellPage quoted = response.pages().stream().filter(p -> p.spellId().equals(sent.spellId)).findFirst().orElse(null);
        if (quoted == null) { fail("A magia mudou. Reabra o livro."); return; }
        Draft draft = drafts.get(sent.spellId);
        if (!sent.save) {
            if (draft.values.equals(sent.values)) {
                draft.quotedValues = sent.values;
                draft.quotedCost = quoted.quotedCost();
            }
            return;
        }
        ResourceLocation selected = currentPage() == null ? null : currentPage().spellId();
        for (SpellPage page : response.pages()) {
            Draft existing = drafts.get(page.spellId());
            if (existing == null) { drafts.put(page.spellId(), new Draft(page)); continue; }
            boolean preserveNewerDraft = page.spellId().equals(sent.spellId)
                    ? !existing.values.equals(sent.values) : existing.dirty();
            Map<String, Double> canonical = valuesFor(page);
            existing.savedValues = canonical;
            if (!preserveNewerDraft) existing.values = new LinkedHashMap<>(canonical);
            existing.quotedValues = canonical;
            existing.quotedCost = page.quotedCost();
        }
        // Never silently lose an unsaved page if the server's book membership changes.
        for (var entry : drafts.entrySet())
            if (entry.getValue().dirty() && response.pages().stream().noneMatch(p -> p.spellId().equals(entry.getKey()))) {
                fail("A lista de magias mudou. Reabra o livro."); return;
            }
        state = response;
        pageIndex = 0;
        for (int i = 0; i < pages().size(); i++)
            if (pages().get(i).spellId().equals(selected)) { pageIndex = i; break; }
        viewVersion++;
    }

    private ResourceLocation firstDirty() {
        return drafts.entrySet().stream().filter(e -> e.getValue().dirty()).map(Map.Entry::getKey).findFirst().orElse(null);
    }

    private void finish() {
        try { TuningNetwork.close(state.sessionToken()); }
        catch (RuntimeException unavailableConnection) { /* The session expires on the backend. */ }
        finished = true;
    }

    private void fail(String message) { error = message; pending = null; viewVersion++; }

    /** Both packets must cover the same physical pages; missing metadata never means UNKNOWN. */
    static boolean matchesKnowledge(TuningStatePayload state, BookKnowledgeStatePayload metadata) {
        if (metadata == null || !state.requestId().equals(metadata.requestId())
                || !state.sessionToken().equals(metadata.sessionToken()) || !state.bookId().equals(metadata.bookId())
                || state.revision() != metadata.bookRevision() || state.pages().size() != metadata.entries().size()) return false;
        var expected = new HashSet<PageKey>();
        for (SpellPage page : state.pages()) if (!expected.add(new PageKey(page.slot(), page.spellId()))) return false;
        var received = new HashSet<PageKey>();
        for (BookKnowledgeStatePayload.Entry entry : metadata.entries()) {
            PageKey key = new PageKey(entry.physicalSlot(), entry.spellId());
            if (!received.add(key) || !expected.contains(key)) return false;
        }
        return expected.equals(received);
    }

    private void updateKnowledge(TuningStatePayload response, BookKnowledgeStatePayload metadata) {
        knowledge = metadata;
        editPermissions.clear();
        for (SpellPage page : response.pages()) editPermissions.put(new PageKey(page.slot(), page.spellId()), page.editable());
        viewVersion++;
    }
    private KnowledgeState knowledgeFor(SpellPage page) {
        if (page == null || knowledge == null) return null;
        return knowledge.entries().stream().filter(e -> e.physicalSlot() == page.slot() && e.spellId().equals(page.spellId()))
                .map(BookKnowledgeStatePayload.Entry::knowledge).findFirst().orElse(null);
    }
    private boolean canSend(SpellPage page) {
        KnowledgeState value = knowledgeFor(page);
        return page != null && value != null && value != KnowledgeState.UNKNOWN
                && Boolean.TRUE.equals(editPermissions.get(new PageKey(page.slot(), page.spellId())));
    }

    private static String rejectionMessage(String reason) {
        return switch (reason) {
            case "stale_revision", "revision_conflict" -> "O livro foi atualizado. Reabra-o.";
            case "book_changed", "wrong_book", "no_spellbook", "no_equipped_spellbook" -> "O grimório mudou. Reabra o livro.";
            case "invalid_parameters", "unsupported_spell", "spell_not_editable", "invalid_request" -> "Ajustes recusados pelo servidor.";
            case "session_expired", "invalid_session", "session_expired_or_book_changed" -> "A sessão expirou. Reabra o livro.";
            case "cannot_save_during_cast" -> "Termine a conjuração e reabra o livro.";
            case "unsupported_schema" -> "Este livro permite apenas leitura.";
            case "spell_unknown" -> "Magia incompreendida. O rascunho não foi salvo.";
            case "provider_unavailable" -> "O servidor não confirmou o conhecimento. O rascunho não foi salvo.";
            default -> "Não foi salvo. Reabra o livro.";
        };
    }

    private static Map<String, Double> valuesFor(SpellPage page) {
        Map<String, Double> values = new LinkedHashMap<>(page.parameters().values());
        for (ParameterDescriptor descriptor : page.descriptors())
            values.putIfAbsent(descriptor.key(), descriptor.defaultValue());
        return Map.copyOf(values);
    }

    private static final class Draft {
        private Map<String, Double> values, savedValues, quotedValues;
        private int quotedCost;
        Draft(SpellPage page) {
            savedValues = valuesFor(page);
            values = new LinkedHashMap<>(savedValues);
            quotedValues = savedValues;
            quotedCost = page.quotedCost();
        }
        boolean dirty() { return !values.equals(savedValues); }
    }

    private record Pending(UUID request, ResourceLocation spellId, Map<String, Double> values,
                           boolean save, long startedAt) {}
    private record PageKey(int slot, ResourceLocation spellId) {}
}
