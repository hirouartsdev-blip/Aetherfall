package dev.arcanum.irons.tuning;

import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.magic.MagicHelper;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import io.redspace.ironsspellbooks.api.util.Utils;
import io.redspace.ironsspellbooks.config.ServerConfigs;
import io.redspace.ironsspellbooks.api.item.ISpellbook;
import io.redspace.ironsspellbooks.network.SyncManaPacket;
import io.redspace.ironsspellbooks.network.casting.OnClientCastPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** All entry points run on the server thread. A client supplies values, never prices or levels. */
public final class TuningService {
    public static final ResourceLocation FIREBALL_ID = TuningCatalog.NATIVE_FIREBALL_ID;
    public static final ResourceLocation NATIVE_FIREBALL_ID = TuningCatalog.NATIVE_FIREBALL_ID;
    private static final long SESSION_TICKS = 6000;
    private static final Map<UUID, EditorSession> EDITORS = new HashMap<>();
    private static final Map<UUID, ActiveCast> CASTS = new HashMap<>();
    private static final Map<UUID, UUID> EFFECT_PERMITS = new HashMap<>();
    private static final Set<UUID> COMMITTING = new HashSet<>();
    private static final Set<UUID> REJECTED_FINISH = new HashSet<>();
    private static final Map<UUID, PendingEquip> PENDING_EQUIP = new HashMap<>();
    private record PendingEquip(TuningRequestPayload request, int readyTick) { }
    private record EditorSession(UUID token, ItemStack book, long openedAt) {}
    private record ActiveCast(TuningCastSnapshot snapshot, ItemStack book, int bookSpellLevel, long openedAt) {}

    public static void handle(TuningRequestPayload request, Player player) {
        if (!(player instanceof ServerPlayer serverPlayer)) return;
        try {
            switch (request.operation()) {
                case OPEN -> open(serverPlayer, request);
                case PREVIEW, SAVE -> update(serverPlayer, request);
                case CLOSE -> close(serverPlayer, request);
                case EQUIP -> equip(serverPlayer, request);
            }
        } catch (IllegalArgumentException | IllegalStateException failure) {
            reject(serverPlayer, request, "invalid_request");
        }
    }

    private static void open(ServerPlayer player, TuningRequestPayload request) {
        ItemStack book = editorBook(player);
        if (book == null) { reject(player, request, "no_equipped_spellbook"); return; }
        if (!MagicData.getPlayerMagicData(player).isCasting() && currentCast(player) == null
                && LegacyStarterBookMigration.upgrade(book)) player.containerMenu.broadcastChanges();
        BookSpellTuning tuning = identity(book);
        var session = new EditorSession(UUID.randomUUID(), book, player.serverLevel().getGameTime());
        EDITORS.put(player.getUUID(), session);
        send(player, state(player, request, session, tuning, TuningStatePayload.Status.OPENED, "", null));
    }

    private static void update(ServerPlayer player, TuningRequestPayload request) {
        EditorSession session = validSession(player, request.sessionToken());
        if (session == null) { reject(player, request, "session_expired_or_book_changed"); return; }
        BookSpellTuning tuning = read(session.book);
        if (!tuning.bookId().equals(request.bookId()) || tuning.revision() != request.expectedRevision()) {
            reject(player, request, "stale_revision"); return;
        }
        if (tuning.schemaVersion() != BookSpellTuning.CURRENT_SCHEMA) {
            reject(player, request, "unsupported_schema"); return;
        }
        if (!TuningCatalog.isSupported(request.spellId()) || findSpell(session.book, request.spellId()) == null) {
            reject(player, request, "spell_not_editable"); return;
        }
        SpellParameters proposed = TuningCatalog.validate(request.spellId(), request.parameters());
        if (request.operation() == TuningRequestPayload.Operation.SAVE) {
            if (MagicData.getPlayerMagicData(player).isCasting() || currentCast(player) != null) {
                reject(player, request, "cannot_save_during_cast"); return;
            }
            tuning = tuning.withSpell(request.spellId(), proposed);
            session.book.set(ArcanumTuningComponents.SPELL_TUNING.get(), tuning);
            player.containerMenu.broadcastChanges();
            send(player, state(player, request, session, tuning, TuningStatePayload.Status.SAVED, "", null));
        } else {
            send(player, state(player, request, session, tuning, TuningStatePayload.Status.PREVIEWED, "", proposed));
        }
    }

    private static void close(ServerPlayer player, TuningRequestPayload request) {
        EditorSession session = EDITORS.get(player.getUUID());
        if (session != null && session.token.equals(request.sessionToken())) EDITORS.remove(player.getUUID());
        send(player, empty(request, TuningStatePayload.Status.CLOSED, ""));
    }

    private static void equip(ServerPlayer player, TuningRequestPayload request) {
        EditorSession session = validSession(player, request.sessionToken());
        if (session == null) { reject(player, request, "session_expired_or_book_changed"); return; }
        BookSpellTuning tuning = read(session.book);
        if (!tuning.bookId().equals(request.bookId()) || tuning.revision() != request.expectedRevision()) {
            reject(player, request, "stale_revision"); return;
        }
        if (MagicData.getPlayerMagicData(player).isCasting() || currentCast(player) != null) {
            reject(player, request, "cannot_save_during_cast"); return;
        }
        if (equippedBook(player) != session.book && !TuningBookEquipment.equip(player, session.book)) {
            reject(player, request, "cannot_equip_book"); return;
        }
        // Let Curios apply equipment attributes before quoting the effective spell level/cost.
        PENDING_EQUIP.put(player.getUUID(), new PendingEquip(request, player.server.getTickCount() + 2));
    }

    public static void tick(MinecraftServer server) {
        var ready = PENDING_EQUIP.entrySet().stream().filter(e -> server.getTickCount() >= e.getValue().readyTick).toList();
        for (var entry : ready) {
            PENDING_EQUIP.remove(entry.getKey());
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) continue;
            TuningRequestPayload request = entry.getValue().request;
            EditorSession session = validSession(player, request.sessionToken());
            if (session == null || equippedBook(player) != session.book) { reject(player, request, "book_changed"); continue; }
            send(player, state(player, request, session, read(session.book), TuningStatePayload.Status.EQUIPPED, "", null));
        }
    }

    private static EditorSession validSession(ServerPlayer player, UUID token) {
        EditorSession session = EDITORS.get(player.getUUID());
        if (session == null || !session.token.equals(token)) return null;
        boolean stillPresent = validBook(session.book) && (equippedBook(player) == session.book
                || player.getMainHandItem() == session.book || player.getOffhandItem() == session.book);
        if (!stillPresent || player.serverLevel().getGameTime() - session.openedAt > SESSION_TICKS) {
            EDITORS.remove(player.getUUID()); return null;
        }
        return session;
    }

    private static void reject(ServerPlayer player, TuningRequestPayload request, String reason) {
        EditorSession session = validSession(player, request.sessionToken());
        send(player, session == null ? empty(request, TuningStatePayload.Status.REJECTED, reason)
                : state(player, request, session, read(session.book), TuningStatePayload.Status.REJECTED, reason, null));
    }

    private static TuningStatePayload empty(TuningRequestPayload request, TuningStatePayload.Status status, String reason) {
        return new TuningStatePayload(request.requestId(), status, reason, BookSpellTuning.ZERO_UUID,
                BookSpellTuning.ZERO_UUID, 0, request.spellId(), List.of());
    }

    private static TuningStatePayload state(ServerPlayer player, TuningRequestPayload request, EditorSession session,
                                           BookSpellTuning tuning, TuningStatePayload.Status status,
                                           String reason, SpellParameters preview) {
        ISpellContainer container = ISpellContainer.get(session.book);
        List<TuningStatePayload.SpellPage> pages = new ArrayList<>();
        Map<ResourceLocation, Integer> preferredSlots = new java.util.LinkedHashMap<>();
        for (int slot = 0; slot < container.getMaxSpellCount(); slot++) {
            SpellData data = container.getSpellAtIndex(slot);
            if (data == null || data.getLevel() < 1) continue;
            var id = data.getSpell().getSpellResource();
            Integer prior = preferredSlots.get(id);
            if (prior == null || container.getSpellAtIndex(prior).getLevel() < data.getLevel()) preferredSlots.put(id, slot);
        }
        for (int slot = 0; slot < container.getMaxSpellCount(); slot++) {
            SpellData data = container.getSpellAtIndex(slot);
            if (data == null || data.getLevel() < 1) continue;
            var spell = data.getSpell();
            ResourceLocation id = spell.getSpellResource();
            if (preferredSlots.get(id) != slot) continue;
            int level = Math.max(1, spell.getLevelFor(data.getLevel(), player));
            boolean known = TuningCatalog.isSupported(id);
            boolean editable = known && tuning.schemaVersion() == BookSpellTuning.CURRENT_SCHEMA;
            SpellParameters params = TuningCatalog.effectiveSaved(id, tuning);
            if (preview != null && id.equals(request.spellId())) params = preview;
            int nativeCost = spell.getManaCost(level);
            int cost = TuningCatalog.quote(id, nativeCost, params);
            pages.add(new TuningStatePayload.SpellPage(slot, id, level, data.isLocked(), editable,
                    params, editable ? TuningCatalog.descriptors(id) : List.of(), cost));
        }
        ResourceLocation selected = pages.stream().anyMatch(p -> p.spellId().equals(request.spellId()))
                ? request.spellId() : pages.isEmpty() ? FIREBALL_ID : pages.getFirst().spellId();
        return new TuningStatePayload(request.requestId(), status, reason, session.token, tuning.bookId(),
                tuning.revision(), selected, pages,
                session.book.getHoverName().getString().substring(0, Math.min(256, session.book.getHoverName().getString().length())),
                equippedBook(player) == session.book);
    }

    private static void send(ServerPlayer player, TuningStatePayload state) {
        PacketDistributor.sendToPlayer(player, state);
    }

    private static ItemStack equippedBook(ServerPlayer player) {
        ItemStack book = Utils.getPlayerSpellbookStack(player);
        return validBook(book) ? book : null;
    }

    /** Editor may inspect any valid held book; casting always resolves Curios spellbook0 instead. */
    public static ItemStack editorBook(ServerPlayer player) {
        ItemStack main = player.getMainHandItem(), off = player.getOffhandItem();
        if (validBook(main)) return main;
        if (validBook(off)) return off;
        return equippedBook(player);
    }

    private static boolean validBook(ItemStack book) {
        if (book == null || book.isEmpty() || !(book.getItem() instanceof ISpellbook)
                || !ISpellContainer.isSpellContainer(book)) return false;
        int slots = ISpellContainer.get(book).getMaxSpellCount();
        return slots >= 0 && slots <= BookSpellTuning.MAX_SPELLS;
    }

    private static BookSpellTuning read(ItemStack book) {
        return book.getOrDefault(ArcanumTuningComponents.SPELL_TUNING.get(), BookSpellTuning.EMPTY);
    }

    private static BookSpellTuning identity(ItemStack book) {
        BookSpellTuning tuning = read(book);
        if (tuning.schemaVersion() == BookSpellTuning.CURRENT_SCHEMA && tuning.bookId().equals(BookSpellTuning.ZERO_UUID)) {
            tuning = new BookSpellTuning(tuning.schemaVersion(), UUID.randomUUID(), tuning.revision(), tuning.spells());
            book.set(ArcanumTuningComponents.SPELL_TUNING.get(), tuning);
        }
        return tuning;
    }

    /** Server-only initializer for a new own grimorio, preserving existing entries and future schemas. */
    public static BookSpellTuning initializeBook(ItemStack book) {
        if (!validBook(book)) throw new IllegalArgumentException("Not a spellbook");
        return identity(book);
    }

    private static SpellData findSpell(ItemStack book, ResourceLocation id) {
        ISpellContainer container = ISpellContainer.get(book);
        SpellData highest = null;
        for (int slot = 0; slot < container.getMaxSpellCount(); slot++) {
            SpellData data = container.getSpellAtIndex(slot);
            if (data != null && data.getLevel() > 0 && id.equals(data.getSpell().getSpellResource())
                    && (highest == null || data.getLevel() > highest.getLevel())) highest = data;
        }
        return highest;
    }

    /** Caller supplies native server-resolved level and super.getManaCost(level), before opening a cost context. */
    public static TuningCastSnapshot prepareCast(ServerPlayer player, ResourceLocation spellId,
                                                 int effectiveLevel, int baseManaIron) {
        return prepareCast(player, spellId, effectiveLevel, baseManaIron, null);
    }

    /** A native recast may reuse parameters frozen by its first placement. */
    public static TuningCastSnapshot prepareCast(ServerPlayer player, ResourceLocation spellId,
                                                 int effectiveLevel, int baseManaIron, SpellParameters frozen) {
        if (!TuningCatalog.isSupported(spellId) || effectiveLevel < 1 || baseManaIron < 0)
            throw new IllegalArgumentException("Unsupported cast");
        ItemStack book = equippedBook(player);
        if (book == null) throw new IllegalStateException("No equipped spellbook");
        SpellData data = TuningSpellAccess.resolve(player, book, spellId, effectiveLevel);
        if (data == null) throw new IllegalStateException("Spell absent from equipped book and authorized unlocks");
        BookSpellTuning tuning = identity(book);
        if (tuning.schemaVersion() != BookSpellTuning.CURRENT_SCHEMA) throw new IllegalStateException("Unsupported tuning schema");
        SpellParameters parameters = frozen == null ? TuningCatalog.effectiveSaved(spellId, tuning)
                : TuningCatalog.validate(spellId, frozen);
        var snapshot = new TuningCastSnapshot(UUID.randomUUID(), player.getUUID(), tuning.bookId(), tuning.revision(),
                spellId, effectiveLevel, parameters, TuningCatalog.quote(spellId, baseManaIron, parameters));
        if (currentCast(player) != null) throw new IllegalStateException("Cast snapshot already active");
        REJECTED_FINISH.remove(player.getUUID());
        CASTS.put(player.getUUID(), new ActiveCast(snapshot, book, data.getLevel(), player.serverLevel().getGameTime()));
        return snapshot;
    }

    public static TuningCastSnapshot currentCast(ServerPlayer player) {
        ActiveCast active = CASTS.get(player.getUUID());
        if (active != null && player.serverLevel().getGameTime() - active.openedAt > 72000) {
            CASTS.remove(player.getUUID()); return null;
        }
        return active == null ? null : active.snapshot;
    }

    public static boolean validateFinish(ServerPlayer player, TuningCastSnapshot snapshot) {
        return validateCastState(player, snapshot)
                && (!paysMana(player) || MagicData.getPlayerMagicData(player).getMana() >= snapshot.manaCost());
    }

    /** State-only recheck after the native debit; do not require the pre-payment balance again. */
    public static boolean validateAfterPayment(ServerPlayer player, TuningCastSnapshot snapshot) {
        return validateCastState(player, snapshot);
    }

    /**
     * Spell effects require this permit before consuming their controller state.
     * A rejected direct/reentrant callback must leave the legitimate outer cast untouched.
     */
    public static boolean mayApplyEffect(ServerPlayer player, TuningCastSnapshot snapshot) {
        if (player == null || snapshot == null || !player.getUUID().equals(snapshot.playerId())
                || player.isDeadOrDying() || player.isRemoved()) return false;
        if (!snapshot.castId().equals(EFFECT_PERMITS.get(player.getUUID()))) return false;
        ActiveCast active = CASTS.get(player.getUUID());
        return active != null && active.snapshot.equals(snapshot);
    }

    private static boolean validateCastState(ServerPlayer player, TuningCastSnapshot snapshot) {
        return validateNativeRuntime(player, snapshot)
                && MagicData.getPlayerMagicData(player).getCastDurationRemaining() <= 0;
    }

    /** Native channels also commit installments before their final tick. */
    public static boolean validateNativeRuntime(ServerPlayer player, TuningCastSnapshot snapshot) {
        if (snapshot == null || !player.getUUID().equals(snapshot.playerId()) || player.isDeadOrDying() || player.isRemoved()) return false;
        ActiveCast active = CASTS.get(player.getUUID());
        if (active == null || !active.snapshot.equals(snapshot) || currentCast(player) == null
                || equippedBook(player) != active.book) return false;
        BookSpellTuning tuning = read(active.book);
        SpellData data = TuningSpellAccess.resolve(player, active.book, snapshot.spellId(), snapshot.level());
        if (!tuning.bookId().equals(snapshot.bookId()) || tuning.revision() != snapshot.revision()
                || data == null || data.getLevel() != active.bookSpellLevel) return false;
        MagicData magic = MagicData.getPlayerMagicData(player);
        if (!magic.isCasting() || !magic.getCastingSpellId().equals(snapshot.spellId().toString())
                || magic.getCastingSpellLevel() != snapshot.level() || magic.getCastSource() != CastSource.SPELLBOOK) return false;
        return true;
    }

    static boolean paysMana(ServerPlayer player) {
        return !(player.isCreative() && !ServerConfigs.CREATIVE_MANA_COST.get());
    }

    /**
     * Narrow adapter of Iron 3.16.3 AbstractSpell.castSpell, replacing super.castSpell for this pilot.
     * Posts its native event ONCE and retains its debit/cooldown/packets, with a guard before debit.
     * External changes to the quoted cost or frozen level reject the cast. True means onCast returned,
     * not that an entity was spawned; the spell owns that success acknowledgement.
     */
    public static boolean executeNativeCast(AbstractSpell spell, Level world, ServerPlayer player,
                                            TuningCastSnapshot snapshot, CastSource source, boolean triggerCooldown) {
        // Native Fireball keeps Iron's original body, events and payment as its sole owner.
        // Reject before the adapter acquires ownership or its finally can clear a native snapshot.
        if (snapshot == null || NATIVE_FIREBALL_ID.equals(snapshot.spellId())
                || NATIVE_FIREBALL_ID.equals(spell.getSpellResource())) return false;
        // Reentrant rejection must not clear the outer owner's active snapshot.
        if (!COMMITTING.add(player.getUUID())) return false;
        boolean completed = false;
        try {
            if (world != player.level() || source != CastSource.SPELLBOOK
                    || !spell.getSpellResource().equals(snapshot.spellId()) || !validateFinish(player, snapshot)) return false;
            MagicData magic = MagicData.getPlayerMagicData(player);
            var recasts = magic.getPlayerRecasts();
            // The one-shot pilot has no recast discount or secondary recast contract.
            if (recasts.hasRecastForSpell(spell.getSpellId())) return false;
            try (var ignored = snapshot.openCostContext()) {
                var event = new SpellOnCastEvent(player, spell.getSpellId(), snapshot.level(), snapshot.manaCost(), spell.getSchoolType(), source);
                NeoForge.EVENT_BUS.post(event);
                if (event.getManaCost() != snapshot.manaCost() || event.getSpellLevel() != snapshot.level()
                        || !validateFinish(player, snapshot)) return false;
                if (source.consumesMana() && paysMana(player)) {
                    float requestedMana = magic.getMana() - event.getManaCost();
                    magic.setMana(requestedMana);
                    PacketDistributor.sendToPlayer(player, new SyncManaPacket(magic));
                    // ChangeManaEvent may cancel/change native payment. Never grant this effect for a different price.
                    // External partial debits cannot be refunded atomically through Iron's public API.
                    if (!Float.isFinite(magic.getMana()) || Float.compare(magic.getMana(), requestedMana) != 0) return false;
                }
                // Mana listeners may invalidate book/cast state even when the requested balance was applied.
                if (!validateCastState(player, snapshot)) return false;
                // Neither SpellOnCastEvent nor ChangeManaEvent listeners receive an effect permit.
                EFFECT_PERMITS.put(player.getUUID(), snapshot.castId());
                try {
                    spell.onCast(world, snapshot.level(), player, source, magic);
                } finally {
                    EFFECT_PERMITS.remove(player.getUUID(), snapshot.castId());
                }
                if (REJECTED_FINISH.contains(player.getUUID())) return false;
                boolean hasRecasts = recasts.hasRecastForSpell(spell.getSpellId());
                if (!hasRecasts && triggerCooldown && !(player.isCreative() && !ServerConfigs.CREATIVE_COOLDOWN.get())) {
                    MagicHelper.MAGIC_MANAGER.addCooldown(player, spell, source);
                }
                PacketDistributor.sendToPlayer(player, new OnClientCastPacket(spell.getSpellId(), snapshot.level(), source, magic.getAdditionalCastData()));
                completed = true;
                return true;
            }
        } finally {
            EFFECT_PERMITS.remove(player.getUUID());
            COMMITTING.remove(player.getUUID());
            if (!completed) REJECTED_FINISH.add(player.getUUID());
            clearCast(player, snapshot);
        }
    }

    /** Call once from spell.onServerCastComplete: pass cancelled || this result to native completion. */
    public static boolean consumeRejectedFinish(ServerPlayer player) { return REJECTED_FINISH.remove(player.getUUID()); }

    /** onCast calls this if addFreshEntity failed: stop success packets/cooldown, without inventing refunds. */
    public static void rejectEffect(ServerPlayer player, TuningCastSnapshot snapshot) {
        ActiveCast active = CASTS.get(player.getUUID());
        if (active != null && active.snapshot.equals(snapshot)) REJECTED_FINISH.add(player.getUUID());
    }

    public static void clearCast(ServerPlayer player, TuningCastSnapshot snapshot) {
        ActiveCast active = CASTS.get(player.getUUID());
        if (active != null && active.snapshot.equals(snapshot)) CASTS.remove(player.getUUID());
    }

    public static void clearPlayer(UUID playerId) {
        EDITORS.remove(playerId); CASTS.remove(playerId); EFFECT_PERMITS.remove(playerId);
        COMMITTING.remove(playerId); REJECTED_FINISH.remove(playerId);
        PENDING_EQUIP.remove(playerId);
    }
    public static void clearAll() { EDITORS.clear(); CASTS.clear(); EFFECT_PERMITS.clear(); COMMITTING.clear(); REJECTED_FINISH.clear(); PENDING_EQUIP.clear(); }
    private TuningService() {}
}
