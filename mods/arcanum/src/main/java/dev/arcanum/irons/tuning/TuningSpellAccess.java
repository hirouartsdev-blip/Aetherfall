package dev.arcanum.irons.tuning;

import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.Objects;
import java.util.OptionalInt;

/** Optional server-only unlock bridge. It grants access without fabricating or modifying book slots. */
public final class TuningSpellAccess {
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

    /** Real slots have priority; duplicate spell IDs resolve to the highest retained base level. */
    public static SpellData resolve(ServerPlayer player, ItemStack book, ResourceLocation spellId) {
        return resolveInternal(player, book, spellId, 0);
    }

    /**
     * Resolve the exact effective level requested by Iron's, including its equipment/event bonuses.
     * A migrated book may retain two Fireball slots with different levels. Both remain castable;
     * a request cannot borrow authorization from the other slot or fabricate a spell level.
     */
    public static SpellData resolve(ServerPlayer player, ItemStack book, ResourceLocation spellId,
                                    int effectiveLevel) {
        return effectiveLevel < 1 ? null : resolveInternal(player, book, spellId, effectiveLevel);
    }

    private static SpellData resolveInternal(ServerPlayer player, ItemStack book, ResourceLocation spellId,
                                             int effectiveLevel) {
        if (!ISpellContainer.isSpellContainer(book)) return null;
        ResourceLocation canonicalId = LegacyFireballMigration.canonicalId(Objects.requireNonNull(spellId, "spellId"));
        ISpellContainer container = ISpellContainer.get(book);
        if (container.getMaxSpellCount() < 0 || container.getMaxSpellCount() > BookSpellTuning.MAX_SPELLS) return null;
        SpellData highest = null;
        boolean hasRealSpell = false;
        for (int slot = 0; slot < container.getMaxSpellCount(); slot++) {
            SpellData data = container.getSpellAtIndex(slot);
            if (data == null || data.getLevel() < 1 || !canonicalId.equals(data.getSpell().getSpellResource())) continue;
            hasRealSpell = true;
            if (effectiveLevel != 0 && data.getSpell().getLevelFor(data.getLevel(), player) != effectiveLevel) continue;
            if (highest == null || data.getLevel() > highest.getLevel()) highest = data;
        }
        if (hasRealSpell) return highest;
        // Unlock-only access never writes ISpellContainer or tuning state pages.
        OptionalInt authorized = resolver.unlockedLevel(player, canonicalId);
        if (authorized == null || authorized.isEmpty()) return null;
        var spell = SpellRegistry.getSpell(canonicalId);
        int level = authorized.getAsInt();
        if (!canonicalId.equals(spell.getSpellResource()) || level < 1 || level > spell.getMaxLevel()
                || (effectiveLevel != 0 && spell.getLevelFor(level, player) != effectiveLevel)) return null;
        return new SpellData(spell, level, true);
    }
    private TuningSpellAccess() {}
}
