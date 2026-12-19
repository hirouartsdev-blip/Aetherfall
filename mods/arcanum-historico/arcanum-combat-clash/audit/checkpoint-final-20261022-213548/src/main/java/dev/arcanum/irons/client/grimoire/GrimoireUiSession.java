package dev.arcanum.irons.client.grimoire;

import dev.arcanum.irons.tuning.TuningNetwork;
import dev.arcanum.irons.tuning.TuningStatePayload;
import dev.arcanum.irons.tuning.TuningStatePayload.ParameterDescriptor;
import dev.arcanum.irons.tuning.TuningStatePayload.SpellPage;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Client drafts only. The backend owns book identity, validation, prices and persistence. */
final class GrimoireUiSession {
    private static final int DEBOUNCE_TICKS = 4;
    private static final int RESPONSE_TIMEOUT_TICKS = 200;
    private final Map<ResourceLocation, Draft> drafts = new LinkedHashMap<>();
    private TuningStatePayload state;
    private Pending pending;
    private int pageIndex;
    private long ticks, editedAt, viewVersion;
    private boolean forceSave, closing, finished, equipRequested;
    private String error;

    GrimoireUiSession(TuningStatePayload state) {
        this.state = Objects.requireNonNull(state);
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
    boolean canEdit() { return !closing && !equipRequested && error == null && currentPage() != null && currentPage().editable(); }
    String bookName() { return state.bookName(); }
    boolean equipped() { return state.equipped(); }
    boolean canEquip() { return !closing && error == null && !equipRequested && !equipped(); }
    void requestEquip() { if (canEquip()) { equipRequested = true; forceSave = true; } }
    boolean hasError() { return error != null; }
    boolean isClosing() { return closing; }
    boolean finished() { return finished; }
    UUID token() { return state.sessionToken(); }

    String feedback() {
        if (error != null) return error;
        if (pending != null) return pending.equip ? "Equipando este grimório…" : pending.save ? "Salvando no grimório…" : "Consultando custo…";
        if (firstDirty() != null) return "Ajustes pendentes…";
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
            if (equipRequested && !closing && !equipped()) {
                try {
                    pending = new Pending(TuningNetwork.equip(state), state.selectedSpell(), Map.of(), false, true, ticks);
                } catch (RuntimeException unavailableConnection) { fail("Sem conexão. Equipamento não confirmado."); }
                return;
            }
            equipRequested = false;
            if (closing) finish();
            return;
        }
        if (!forceSave && ticks - editedAt < DEBOUNCE_TICKS) return;
        Draft draft = drafts.get(id);
        Map<String, Double> values = Map.copyOf(draft.values);
        boolean save = forceSave || closing || values.equals(draft.quotedValues);
        try {
            UUID request = save ? TuningNetwork.save(state, id, values) : TuningNetwork.preview(state, id, values);
            pending = new Pending(request, id, values, save, false, ticks);
        } catch (RuntimeException unavailableConnection) {
            fail("Sem conexão. Ajustes não confirmados.");
        }
    }

    void receive(TuningStatePayload response) {
        if (pending == null || !response.requestId().equals(pending.request)) return;
        Pending sent = pending;
        pending = null;
        if (response.status() == TuningStatePayload.Status.REJECTED) {
            fail(rejectionMessage(response.reason()));
            return;
        }
        if (!state.bookId().equals(response.bookId()) || !state.sessionToken().equals(response.sessionToken())) {
            fail("O grimório mudou. Reabra o livro.");
            return;
        }
        TuningStatePayload.Status expected = sent.equip ? TuningStatePayload.Status.EQUIPPED
                : sent.save ? TuningStatePayload.Status.SAVED : TuningStatePayload.Status.PREVIEWED;
        if (response.status() != expected || response.revision() < state.revision()) {
            fail("Resposta desatualizada. Reabra o livro.");
            return;
        }
        if (sent.equip) {
            if (!response.equipped()) { fail("O servidor não confirmou o equipamento."); return; }
            state = response;
            drafts.clear();
            for (SpellPage page : response.pages()) drafts.putIfAbsent(page.spellId(), new Draft(page));
            pageIndex = Math.clamp(pageIndex, 0, Math.max(0, pages().size() - 1));
            equipRequested = false;
            viewVersion++;
            return;
        }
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

    private static String rejectionMessage(String reason) {
        return switch (reason) {
            case "stale_revision", "revision_conflict" -> "O livro foi atualizado. Reabra-o.";
            case "book_changed", "wrong_book", "no_spellbook", "no_equipped_spellbook" -> "O grimório mudou. Reabra o livro.";
            case "invalid_parameters", "unsupported_spell", "spell_not_editable", "invalid_request" -> "Ajustes recusados pelo servidor.";
            case "session_expired", "invalid_session", "session_expired_or_book_changed" -> "A sessão expirou. Reabra o livro.";
            case "cannot_save_during_cast" -> "Termine a conjuração e reabra o livro.";
            case "cannot_equip_book" -> "Não foi possível equipar. Confira o espaço de grimório.";
            case "unsupported_schema" -> "Este livro permite apenas leitura.";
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
                           boolean save, boolean equip, long startedAt) {}
}
