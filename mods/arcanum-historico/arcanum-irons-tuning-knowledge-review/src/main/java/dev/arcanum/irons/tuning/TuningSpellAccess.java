package dev.arcanum.irons.tuning;

import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.Objects;
import java.util.OptionalInt;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Set;

/** Optional server-only unlock bridge. It grants access without fabricating or modifying book slots. */
public final class TuningSpellAccess {
    public enum GrantKnowledgeStatus { UNGATED, UNKNOWN, KNOWN }

    /** Learning survives a temporary inactive condition; authorization does not. */
    public record GrantKnowledge(GrantKnowledgeStatus status, int learnedBaseLevel,
                                 int authorizedBaseLevel, String reason) {
        public GrantKnowledge {
            Objects.requireNonNull(status); Objects.requireNonNull(reason);
            if (reason.length() > 128 || learnedBaseLevel < 0 || authorizedBaseLevel < 0
                    || authorizedBaseLevel > learnedBaseLevel
                    || (status == GrantKnowledgeStatus.KNOWN && learnedBaseLevel < 1)
                    || (status != GrantKnowledgeStatus.KNOWN && (learnedBaseLevel != 0 || authorizedBaseLevel != 0)))
                throw new IllegalArgumentException("Invalid grant knowledge");
        }
        public static GrantKnowledge ungated() { return new GrantKnowledge(GrantKnowledgeStatus.UNGATED, 0, 0, ""); }
        public static GrantKnowledge unknown(String reason) { return new GrantKnowledge(GrantKnowledgeStatus.UNKNOWN, 0, 0, reason); }
    }

    /** Includes every currently tree-managed ID, with UNKNOWN entries for unlearned grants. */
    public record GrantSnapshot(Map<ResourceLocation, GrantKnowledge> spells, boolean available) {
        public static final GrantSnapshot EMPTY = new GrantSnapshot(Map.of());
        public GrantSnapshot(Map<ResourceLocation, GrantKnowledge> spells) { this(spells, true); }
        public GrantSnapshot {
            Objects.requireNonNull(spells);
            if (spells.size() > 4096) throw new IllegalArgumentException("Grant snapshot too large");
            spells = Map.copyOf(spells);
            for (var entry : spells.entrySet()) {
                if (entry.getKey().toString().length() > 256 || entry.getValue().status() == GrantKnowledgeStatus.UNGATED)
                    throw new IllegalArgumentException("Invalid managed grant entry");
            }
        }
    }

    @FunctionalInterface public interface GrantKnowledgeProvider {
        /** Server definitions and persisted learned nodes only; never infer learning from a book. */
        GrantSnapshot snapshot(ServerPlayer player);
    }
    private static final GrantKnowledgeProvider NO_KNOWLEDGE_PROVIDER = player -> GrantSnapshot.EMPTY;
    private static volatile GrantKnowledgeProvider knowledgeProvider = NO_KNOWLEDGE_PROVIDER;
    private static volatile Set<ResourceLocation> declaredManagedIds = Set.of();
    private static volatile boolean managedScopeReady;

    /** PST may publish canonical definitions before reading a player's attachment; never pass book IDs here. */
    public static void declareManagedSpellIds(Set<ResourceLocation> ids) {
        Objects.requireNonNull(ids);
        if (ids.size() > 4096 || ids.stream().anyMatch(id -> id == null || id.toString().length() > 256))
            throw new IllegalArgumentException("Invalid managed spell declarations");
        declaredManagedIds = Set.copyOf(ids);
        managedScopeReady = true;
    }

    public static synchronized void registerGrantKnowledgeProvider(GrantKnowledgeProvider provider) {
        Objects.requireNonNull(provider, "provider");
        if (knowledgeProvider != NO_KNOWLEDGE_PROVIDER && knowledgeProvider != provider)
            throw new IllegalStateException("Grant knowledge provider already registered");
        knowledgeProvider = provider;
    }

    public static GrantSnapshot grants(ServerPlayer player) {
        try { return readGrants(player); }
        catch (RuntimeException failure) { return unavailableSnapshot(); }
    }

    private static GrantSnapshot readGrants(ServerPlayer player) {
        GrantSnapshot supplied;
        try {
            if (knowledgeProvider == NO_KNOWLEDGE_PROVIDER && !declaredManagedIds.isEmpty())
                return unavailableSnapshot();
            supplied = Objects.requireNonNull(knowledgeProvider.snapshot(player), "grant snapshot");
        }
        catch (RuntimeException failure) {
            return unavailableSnapshot();
        }
        if (!supplied.available()) return unavailableSnapshot();
        // Declaration is a separate canonical source, not inferred from a possibly incomplete player snapshot.
        if (knowledgeProvider != NO_KNOWLEDGE_PROVIDER
                && (!managedScopeReady || !declaredManagedIds.equals(supplied.spells().keySet())))
            return unavailableSnapshot();
        Map<ResourceLocation, GrantKnowledge> normalized = new LinkedHashMap<>();
        for (var entry : supplied.spells().entrySet()) {
            ResourceLocation id = entry.getKey();
            GrantKnowledge value = entry.getValue();
            var spell = SpellRegistry.getSpell(id);
            if (!id.equals(spell.getSpellResource()) || spell.getMaxLevel() < 1)
                value = GrantKnowledge.unknown("unknown_spell");
            else if (value.status() == GrantKnowledgeStatus.KNOWN) {
                if (value.learnedBaseLevel() > spell.getMaxLevel()) value = GrantKnowledge.unknown("invalid_level");
                else if (!spell.isEnabled()) value = new GrantKnowledge(GrantKnowledgeStatus.KNOWN, value.learnedBaseLevel(), 0, "spell_disabled");
                else if (value.authorizedBaseLevel() > spell.getMaxLevel())
                    value = new GrantKnowledge(GrantKnowledgeStatus.KNOWN, value.learnedBaseLevel(), 0, "invalid_level");
            }
            normalized.put(id, value);
        }
        return new GrantSnapshot(normalized, supplied.available());
    }

    private static GrantSnapshot unavailableSnapshot() { return unavailableSnapshot(Set.of()); }
    private static GrantSnapshot unavailableSnapshot(Set<ResourceLocation> additionallyDeclared) {
        Map<ResourceLocation, GrantKnowledge> unavailable = new LinkedHashMap<>();
        for (ResourceLocation id : declaredManagedIds)
            unavailable.put(id, GrantKnowledge.unknown("provider_unavailable"));
        for (ResourceLocation id : additionallyDeclared)
            unavailable.put(id, GrantKnowledge.unknown("provider_unavailable"));
        return new GrantSnapshot(unavailable, false);
    }

    public static void clearDeclarations() { declaredManagedIds = Set.of(); managedScopeReady = false; }

    public static GrantKnowledge knowledge(ServerPlayer player, ResourceLocation spellId) {
        GrantSnapshot snapshot = grants(player);
        if (knowledgeProvider != NO_KNOWLEDGE_PROVIDER && !managedScopeReady)
            return GrantKnowledge.unknown("provider_unavailable");
        return snapshot.spells().getOrDefault(spellId, GrantKnowledge.ungated());
    }

    /** UNKNOWN blocks edits; a learned grant with an inactive condition can still be inspected/tuned. */
    public static boolean canEdit(ServerPlayer player, ResourceLocation spellId) {
        return knowledge(player, spellId).status() != GrantKnowledgeStatus.UNKNOWN;
    }

    public static boolean allowsBookCast(ServerPlayer player, ResourceLocation spellId) {
        GrantKnowledge knowledge = knowledge(player, spellId);
        return knowledge.status() == GrantKnowledgeStatus.UNGATED
                || (knowledge.status() == GrantKnowledgeStatus.KNOWN && knowledge.authorizedBaseLevel() > 0);
    }

    @FunctionalInterface
    public interface UnlockedLevelResolver {
        /** Return server-authorized BASE level from persistent unlocks, never client-selected or effective level. */
        OptionalInt unlockedLevel(ServerPlayer player, ResourceLocation spellId);
    }
    private static final UnlockedLevelResolver EMPTY = (player, id) -> OptionalInt.empty();
    private static volatile UnlockedLevelResolver resolver = EMPTY;

    /** Register once during setup; the resolver must resolve storage using the supplied player's server. */
    public static synchronized void registerUnlockedLevelResolver(UnlockedLevelResolver access) {
        Objects.requireNonNull(access, "access");
        if (resolver != EMPTY && resolver != access) throw new IllegalStateException("Unlock resolver already registered");
        resolver = access;
    }

    /** Real slots have priority. Unlock-only access never writes ISpellContainer or tuning state pages. */
    public static SpellData resolve(ServerPlayer player, ItemStack book, ResourceLocation spellId) {
        GrantKnowledge knowledge = knowledge(player, spellId);
        if (knowledge.status() == GrantKnowledgeStatus.UNKNOWN
                || (knowledge.status() == GrantKnowledgeStatus.KNOWN && knowledge.authorizedBaseLevel() == 0)) return null;
        if (!ISpellContainer.isSpellContainer(book)) return null;
        ISpellContainer container = ISpellContainer.get(book);
        if (container.getMaxSpellCount() < 0 || container.getMaxSpellCount() > BookSpellTuning.MAX_SPELLS) return null;
        for (int slot = 0; slot < container.getMaxSpellCount(); slot++) {
            SpellData data = container.getSpellAtIndex(slot);
            if (data != null && data.getLevel() > 0 && spellId.equals(data.getSpell().getSpellResource())
                    && data.getSpell().isEnabled() && data.getLevel() <= data.getSpell().getMaxLevel()) return data;
        }
        OptionalInt authorized = knowledge.status() == GrantKnowledgeStatus.KNOWN
                ? OptionalInt.of(knowledge.authorizedBaseLevel()) : resolver.unlockedLevel(player, spellId);
        if (authorized == null || authorized.isEmpty()) return null;
        var spell = SpellRegistry.getSpell(spellId);
        int level = authorized.getAsInt();
        if (!spellId.equals(spell.getSpellResource()) || !spell.isEnabled() || level < 1 || level > spell.getMaxLevel()) return null;
        return new SpellData(spell, level, true);
    }
    private TuningSpellAccess() {}
}
