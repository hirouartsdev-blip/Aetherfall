package dev.arcanum.irons.tuning.catalog;

import dev.arcanum.irons.tuning.BookSpellTuning;
import dev.arcanum.irons.tuning.TuningService;
import dev.arcanum.irons.tuning.TuningSpellAccess;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Server-thread catalog protocol. Selection is an identifier, never a synthetic physical slot. */
public final class PlayerCatalogService {
    private static final long CONTEXT_TICKS = 6000L;
    private static final int MAX_CURSORS = 129;
    private static final int MAX_REPLAYS = 128;
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static final Map<UUID, LinkedHashMap<UUID, Replay>> REPLAYS = new HashMap<>();

    private record Replay(PlayerCatalogRequestPayload request, PlayerCatalogStatePayload state) {}
    private record BookEntry(int slot, int level) {}
    private static final class Session {
        final UUID token = UUID.randomUUID();
        final ItemStack book;
        final long openedAt;
        final int pageSize;
        long accessRevision = 1L;
        long orderRevision;
        int pageStart;
        ResourceLocation selected = PlayerCatalogEntry.NO_SELECTION;
        List<PlayerCatalogEntry> entries = List.of();
        final LinkedHashMap<String, Integer> cursors = new LinkedHashMap<>();
        Session(ItemStack book, long openedAt, int pageSize) {
            this.book = book; this.openedAt = openedAt; this.pageSize = pageSize;
        }
    }
    private static final class CatalogFailure extends RuntimeException {
        final String reason;
        CatalogFailure(String reason) { super(reason); this.reason = reason; }
    }

    public static void handle(PlayerCatalogRequestPayload request, Player player) {
        if (!(player instanceof ServerPlayer serverPlayer)) return;
        LinkedHashMap<UUID, Replay> cache = REPLAYS.computeIfAbsent(player.getUUID(), ignored -> new LinkedHashMap<>());
        Replay replay = cache.get(request.requestId());
        if (replay != null) {
            // Request IDs are idempotency keys only for identical canonical arguments.
            send(serverPlayer, replay.request().equals(request) ? replay.state()
                    : empty(request, PlayerCatalogStatePayload.Status.REJECTED, "request_id_reused"));
            return;
        }
        PlayerCatalogStatePayload result;
        try {
            checkShape(request);
            result = process(serverPlayer, request);
        } catch (CatalogFailure failure) {
            if (failure.reason.equals("provider_unavailable")) SESSIONS.remove(player.getUUID());
            result = rejection(serverPlayer, request, failure.reason);
        } catch (RuntimeException failure) {
            SESSIONS.remove(player.getUUID());
            result = empty(request, PlayerCatalogStatePayload.Status.REJECTED, "provider_unavailable");
        }
        cache.put(request.requestId(), new Replay(request, result));
        while (cache.size() > MAX_REPLAYS) cache.remove(cache.keySet().iterator().next());
        send(serverPlayer, result);
    }

    private static void checkShape(PlayerCatalogRequestPayload request) {
        if (request.requestId().equals(PlayerCatalogEntry.ZERO_UUID)) throw new CatalogFailure("invalid_request");
        boolean action = switch (request.operation()) { case SELECT, CAST, MOVE -> true; default -> false; };
        if (!action && !request.spellId().equals(PlayerCatalogEntry.NO_SELECTION)) throw new CatalogFailure("invalid_request");
        if (request.operation() != PlayerCatalogRequestPayload.Operation.MOVE && request.beforeSpellId() != null)
            throw new CatalogFailure("invalid_request");
        if (request.operation() != PlayerCatalogRequestPayload.Operation.PAGE && !request.cursor().isEmpty())
            throw new CatalogFailure("invalid_request");
        if (request.operation() == PlayerCatalogRequestPayload.Operation.OPEN
                && (!request.contextToken().equals(PlayerCatalogEntry.ZERO_UUID)
                || request.expectedAccessRevision() != 0L || request.expectedOrderRevision() != 0L))
            throw new CatalogFailure("invalid_request");
    }

    private static PlayerCatalogStatePayload process(ServerPlayer player, PlayerCatalogRequestPayload request) {
        if (request.operation() == PlayerCatalogRequestPayload.Operation.OPEN) {
            Session session = new Session(TuningService.editorBook(player), ticks(player), request.pageSize());
            session.entries = catalog(player, session);
            session.orderRevision = store(player).snapshot(player.getUUID()).revision();
            SESSIONS.put(player.getUUID(), session);
            return page(request, session, PlayerCatalogStatePayload.Status.OPENED, "");
        }
        Session session = session(player, request.contextToken());
        if (session == null) return empty(request, PlayerCatalogStatePayload.Status.REJECTED, "context_expired_or_book_changed");
        refresh(player, session);
        if (request.expectedAccessRevision() != session.accessRevision
                || request.expectedOrderRevision() != session.orderRevision)
            return page(request, session, PlayerCatalogStatePayload.Status.REJECTED, "stale_revision");

        return switch (request.operation()) {
            case OPEN -> throw new CatalogFailure("invalid_request");
            case CLOSE -> {
                SESSIONS.remove(player.getUUID());
                yield empty(request, PlayerCatalogStatePayload.Status.CLOSED, "");
            }
            case PAGE -> {
                Integer index = request.cursor().isEmpty() ? 0 : session.cursors.get(request.cursor());
                if (index == null || index < 0 || index >= Math.max(1, session.entries.size()))
                    yield page(request, session, PlayerCatalogStatePayload.Status.REJECTED, "invalid_cursor");
                session.pageStart = index;
                yield page(request, session, PlayerCatalogStatePayload.Status.PAGE, "");
            }
            case SELECT -> {
                PlayerCatalogEntry entry = availableSelection(player, session, request.spellId());
                session.selected = entry.spellId();
                session.pageStart = (entry.logicalIndex() / session.pageSize) * session.pageSize;
                yield page(request, session, PlayerCatalogStatePayload.Status.SELECTED, "");
            }
            case CAST -> {
                if (!session.selected.equals(request.spellId())) throw new CatalogFailure("selection_mismatch");
                availableSelection(player, session, request.spellId());
                boolean started = TuningService.castSelected(player, request.spellId());
                yield page(request, session, started ? PlayerCatalogStatePayload.Status.CAST_STARTED
                        : PlayerCatalogStatePayload.Status.REJECTED, started ? "" : "cast_rejected");
            }
            case MOVE -> {
                if (session.accessRevision == Long.MAX_VALUE) throw new CatalogFailure("access_revision_overflow");
                Set<ResourceLocation> ids = new LinkedHashSet<>();
                for (PlayerCatalogEntry entry : session.entries) ids.add(entry.spellId());
                PlayerSpellOrderStore.MoveResult result = store(player).move(player.getUUID(), request.expectedOrderRevision(),
                        request.spellId(), request.beforeSpellId(), ids);
                switch (result.status()) {
                    case SAVED, NO_CHANGE -> { }
                    case STALE -> throw new CatalogFailure("stale_revision");
                    case OVERFLOW -> throw new CatalogFailure("order_overflow");
                    case INVALID -> throw new CatalogFailure("spell_not_in_catalog");
                    case UNSUPPORTED_SCHEMA -> throw new CatalogFailure("unsupported_order_schema");
                }
                if (result.status() == PlayerSpellOrderStore.MoveStatus.SAVED) applyOrder(player, session, ids);
                yield page(request, session, result.status() == PlayerSpellOrderStore.MoveStatus.SAVED
                        ? PlayerCatalogStatePayload.Status.ORDER_SAVED : PlayerCatalogStatePayload.Status.NO_CHANGE, "");
            }
        };
    }

    /** Reorder the snapshot already validated for this request without invoking a provider after the mutation. */
    private static void applyOrder(ServerPlayer player, Session session, Set<ResourceLocation> ids) {
        Map<ResourceLocation, PlayerCatalogEntry> existing = new HashMap<>();
        for (PlayerCatalogEntry entry : session.entries) existing.put(entry.spellId(), entry);
        List<PlayerCatalogEntry> ordered = new ArrayList<>(existing.size());
        for (ResourceLocation id : store(player).orderedCatalog(player.getUUID(), ids)) {
            PlayerCatalogEntry entry = existing.get(id);
            ordered.add(new PlayerCatalogEntry(entry.spellId(), entry.physicalSlot(), entry.bookBaseLevel(),
                    entry.learnedBaseLevel(), entry.authorizedBaseLevel(), entry.resolvedCastBaseLevel(),
                    entry.originFlags(), entry.knowledge(), entry.availability(), ordered.size()));
        }
        session.entries = List.copyOf(ordered);
        session.orderRevision = store(player).snapshot(player.getUUID()).revision();
        session.accessRevision++;
        session.cursors.clear();
    }

    private static PlayerCatalogEntry availableSelection(ServerPlayer player, Session session, ResourceLocation id) {
        PlayerCatalogEntry selected = null;
        for (PlayerCatalogEntry entry : session.entries) if (id.equals(entry.spellId())) { selected = entry; break; }
        if (selected == null) throw new CatalogFailure("spell_not_in_catalog");
        if (selected.availability() != Availability.AVAILABLE) {
            String reason = switch (selected.availability()) {
                case NOT_LEARNED -> "spell_unknown";
                case UNKNOWN -> "provider_unavailable";
                case CONDITION_UNMET -> "condition_unmet";
                case DISABLED -> "spell_disabled";
                case INVALID_LEVEL -> "invalid_level";
                case NO_BOOK -> "no_equipped_spellbook";
                case AVAILABLE -> "invalid_request";
            };
            throw new CatalogFailure(reason);
        }
        if (session.book == null || TuningService.castingBook(player) != session.book)
            throw new CatalogFailure("book_not_equipped");
        return selected;
    }

    private static List<PlayerCatalogEntry> catalog(ServerPlayer player, Session session) {
        Map<ResourceLocation, TuningSpellAccess.GrantKnowledge> grants;
        try {
            TuningSpellAccess.GrantSnapshot snapshot = TuningSpellAccess.grants(player);
            if (!snapshot.available()) throw new CatalogFailure("provider_unavailable");
            grants = snapshot.spells();
        }
        catch (RuntimeException failure) { throw new CatalogFailure("provider_unavailable"); }
        if (grants == null || grants.size() > CatalogWire.MAX_ENTRIES) throw new CatalogFailure("provider_unavailable");
        Map<ResourceLocation, BookEntry> bookEntries = new LinkedHashMap<>();
        if (session.book != null) {
            ISpellContainer container = ISpellContainer.get(session.book);
            int slots = container.getMaxSpellCount();
            if (slots < 0 || slots > BookSpellTuning.MAX_SPELLS) throw new CatalogFailure("invalid_book");
            for (int slot = 0; slot < slots; slot++) {
                SpellData data = container.getSpellAtIndex(slot);
                if (data == null || data.getLevel() < 1) continue;
                ResourceLocation id = data.getSpell().getSpellResource();
                if (!PlayerCatalogEntry.NO_SELECTION.equals(id)) bookEntries.putIfAbsent(id, new BookEntry(slot, data.getLevel()));
            }
        }
        Set<ResourceLocation> ids = new LinkedHashSet<>(bookEntries.keySet());
        grants.forEach((id, knowledge) -> {
            if (knowledge != null && knowledge.status() == TuningSpellAccess.GrantKnowledgeStatus.KNOWN
                    && knowledge.learnedBaseLevel() > 0 && !PlayerCatalogEntry.NO_SELECTION.equals(id)) ids.add(id);
        });
        if (ids.size() > CatalogWire.MAX_ENTRIES) throw new CatalogFailure("catalog_overflow");
        List<ResourceLocation> ordered = store(player).orderedCatalog(player.getUUID(), ids);
        List<PlayerCatalogEntry> entries = new ArrayList<>(ordered.size());
        for (ResourceLocation id : ordered) {
            // This authoritative snapshot classifies every managed ID; an absent ID is outside that scope.
            TuningSpellAccess.GrantKnowledge grant = grants.getOrDefault(id, TuningSpellAccess.GrantKnowledge.ungated());
            KnowledgeState knowledge = switch (grant.status()) {
                case UNGATED -> KnowledgeState.UNGATED;
                case UNKNOWN -> KnowledgeState.UNKNOWN;
                case KNOWN -> KnowledgeState.KNOWN;
            };
            BookEntry physical = bookEntries.get(id);
            int bookLevel = physical == null ? 0 : physical.level();
            int learned = grant.learnedBaseLevel(), authorized = grant.authorizedBaseLevel();
            int origins = physical == null ? 0 : PlayerCatalogEntry.BOOK;
            if (knowledge == KnowledgeState.KNOWN && learned > 0) origins |= PlayerCatalogEntry.PLAYER_UNLOCK;
            var spell = SpellRegistry.getSpell(id);
            int resolvedLevel = 0;
            Availability availability;
            if (knowledge == KnowledgeState.UNKNOWN) availability = switch (grant.reason()) {
                case "provider_unavailable", "unknown_spell" -> Availability.UNKNOWN;
                case "invalid_level" -> Availability.INVALID_LEVEL;
                default -> Availability.NOT_LEARNED;
            };
            else if (!id.equals(spell.getSpellResource())) availability = Availability.UNKNOWN;
            else if (!spell.isEnabled()) availability = Availability.DISABLED;
            else if (knowledge == KnowledgeState.KNOWN && authorized < 1) availability = Availability.CONDITION_UNMET;
            else if (session.book == null) availability = Availability.NO_BOOK;
            else if ((physical != null && (bookLevel < 1 || bookLevel > spell.getMaxLevel()))
                    || (physical == null && (authorized < 1 || authorized > spell.getMaxLevel()))) availability = Availability.INVALID_LEVEL;
            else {
                SpellData resolved;
                try { resolved = TuningSpellAccess.resolve(player, session.book, id); }
                catch (RuntimeException failure) { throw new CatalogFailure("provider_unavailable"); }
                if (resolved == null || !id.equals(resolved.getSpell().getSpellResource()) || resolved.getLevel() < 1
                        || resolved.getLevel() > spell.getMaxLevel()) availability = Availability.INVALID_LEVEL;
                else { resolvedLevel = resolved.getLevel(); availability = Availability.AVAILABLE; }
            }
            entries.add(new PlayerCatalogEntry(id, physical == null ? -1 : physical.slot(), bookLevel,
                    learned, authorized, resolvedLevel, origins, knowledge, availability, entries.size()));
        }
        return List.copyOf(entries);
    }

    private static void refresh(ServerPlayer player, Session session) {
        List<PlayerCatalogEntry> current = catalog(player, session);
        long orderRevision = store(player).snapshot(player.getUUID()).revision();
        if (!session.entries.equals(current) || session.orderRevision != orderRevision) {
            if (session.accessRevision == Long.MAX_VALUE) {
                SESSIONS.remove(player.getUUID());
                throw new CatalogFailure("access_revision_overflow");
            }
            session.accessRevision++;
            session.entries = current;
            session.orderRevision = orderRevision;
            session.cursors.clear();
            session.pageStart = Math.min(session.pageStart, Math.max(0, ((current.size() - 1) / session.pageSize) * session.pageSize));
        }
        if (!session.selected.equals(PlayerCatalogEntry.NO_SELECTION)) {
            boolean available = false;
            for (PlayerCatalogEntry entry : current) if (entry.spellId().equals(session.selected)
                    && entry.availability() == Availability.AVAILABLE) { available = true; break; }
            if (!available || TuningService.castingBook(player) != session.book) session.selected = PlayerCatalogEntry.NO_SELECTION;
        }
    }

    private static Session session(ServerPlayer player, UUID token) {
        Session session = SESSIONS.get(player.getUUID());
        if (session == null || !session.token.equals(token)) return null;
        long age = ticks(player) - session.openedAt;
        if (age < 0 || age > CONTEXT_TICKS || TuningService.editorBook(player) != session.book) {
            SESSIONS.remove(player.getUUID());
            return null;
        }
        return session;
    }

    private static PlayerCatalogStatePayload rejection(ServerPlayer player, PlayerCatalogRequestPayload request, String reason) {
        Session session = session(player, request.contextToken());
        return session == null ? empty(request, PlayerCatalogStatePayload.Status.REJECTED, reason)
                : page(request, session, PlayerCatalogStatePayload.Status.REJECTED, reason);
    }

    private static PlayerCatalogStatePayload page(PlayerCatalogRequestPayload request, Session session,
                                                   PlayerCatalogStatePayload.Status status, String reason) {
        int start = Math.min(session.pageStart, session.entries.size());
        int end = Math.min(start + session.pageSize, session.entries.size());
        String previous = start > 0 ? cursor(session, Math.max(0, start - session.pageSize)) : "";
        String next = end < session.entries.size() ? cursor(session, end) : "";
        return new PlayerCatalogStatePayload(request.requestId(), status, reason, session.token, session.accessRevision,
                session.orderRevision, session.selected, session.entries.subList(start, end), session.entries.size(), previous, next);
    }

    private static String cursor(Session session, int index) {
        for (Map.Entry<String, Integer> cursor : session.cursors.entrySet()) if (cursor.getValue() == index) return cursor.getKey();
        String token = UUID.randomUUID().toString();
        session.cursors.put(token, index);
        while (session.cursors.size() > MAX_CURSORS) session.cursors.remove(session.cursors.keySet().iterator().next());
        return token;
    }

    private static PlayerCatalogStatePayload empty(PlayerCatalogRequestPayload request, PlayerCatalogStatePayload.Status status, String reason) {
        return new PlayerCatalogStatePayload(request.requestId(), status, reason, PlayerCatalogEntry.ZERO_UUID,
                0L, 0L, PlayerCatalogEntry.NO_SELECTION, List.of(), 0, "", "");
    }

    private static PlayerSpellOrderStore store(ServerPlayer player) { return PlayerSpellOrderStore.get(player.serverLevel().getServer()); }
    private static long ticks(ServerPlayer player) { return player.serverLevel().getServer().overworld().getGameTime(); }
    private static void send(ServerPlayer player, PlayerCatalogStatePayload state) { PacketDistributor.sendToPlayer(player, state); }
    public static void clearPlayer(UUID playerId) { SESSIONS.remove(playerId); REPLAYS.remove(playerId); }
    public static void clearAll() { SESSIONS.clear(); REPLAYS.clear(); }
    private PlayerCatalogService() {}
}
