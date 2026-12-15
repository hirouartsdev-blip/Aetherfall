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

    /** Real slots have priority. Unlock-only access never writes ISpellContainer or tuning state pages. */
    public static SpellData resolve(ServerPlayer player, ItemStack book, ResourceLocation spellId) {
        if (!ISpellContainer.isSpellContainer(book)) return null;
        ISpellContainer container = ISpellContainer.get(book);
        if (container.getMaxSpellCount() < 0 || container.getMaxSpellCount() > BookSpellTuning.MAX_SPELLS) return null;
        for (int slot = 0; slot < container.getMaxSpellCount(); slot++) {
            SpellData data = container.getSpellAtIndex(slot);
            if (data != null && data.getLevel() > 0 && spellId.equals(data.getSpell().getSpellResource())) return data;
        }
        OptionalInt authorized = resolver.unlockedLevel(player, spellId);
        if (authorized == null || authorized.isEmpty()) return null;
        var spell = SpellRegistry.getSpell(spellId);
        int level = authorized.getAsInt();
        if (!spellId.equals(spell.getSpellResource()) || level < 1 || level > spell.getMaxLevel()) return null;
        return new SpellData(spell, level, true);
    }
    private TuningSpellAccess() {}
}
