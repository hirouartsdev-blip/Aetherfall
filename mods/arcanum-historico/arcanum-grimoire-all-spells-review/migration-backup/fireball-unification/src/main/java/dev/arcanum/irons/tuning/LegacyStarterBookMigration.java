package dev.arcanum.irons.tuning;

import dev.arcanum.irons.item.ArcanumItems;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import net.minecraft.world.item.ItemStack;

/** Upgrade the old starter spell in-place while retaining the book, slots, level, locks and saved parameters. */
final class LegacyStarterBookMigration {
    static boolean upgrade(ItemStack book) {
        if (!book.is(ArcanumItems.GRIMOIRE.get()) || !ISpellContainer.isSpellContainer(book)) return false;
        var tuning = book.getOrDefault(ArcanumTuningComponents.SPELL_TUNING.get(), BookSpellTuning.EMPTY);
        if (tuning.schemaVersion() != BookSpellTuning.CURRENT_SCHEMA || tuning.revision() == Integer.MAX_VALUE) return false;
        var spells = ISpellContainer.get(book);
        int legacySlot = -1;
        for (var slot : spells.getActiveSpells()) {
            var id = slot.spellData().getSpell().getSpellResource();
            if (TuningCatalog.NATIVE_FIREBALL_ID.equals(id)) return false;
            if (TuningCatalog.FIREBALL_ID.equals(id)) legacySlot = slot.index();
        }
        if (legacySlot < 0) return false;
        var old = spells.getSpellAtIndex(legacySlot);
        var nativeSpell = SpellRegistry.FIREBALL_SPELL.get();
        if (old.getLevel() < 1 || old.getLevel() > nativeSpell.getMaxLevel()) return false;
        var replacement = spells.mutableCopy();
        if (!replacement.removeSpellAtIndex(legacySlot)
                || !replacement.addSpellAtIndex(nativeSpell, old.getLevel(), legacySlot, old.isLocked())) return false;
        // Retain the old key for compatibility; never overwrite an existing native tuning entry.
        if (!tuning.spells().containsKey(TuningCatalog.NATIVE_FIREBALL_ID)) {
            tuning = tuning.withSpell(TuningCatalog.NATIVE_FIREBALL_ID,
                    TuningCatalog.effectiveSaved(TuningCatalog.FIREBALL_ID, tuning));
        } else {
            tuning = new BookSpellTuning(tuning.schemaVersion(), tuning.bookId(), tuning.revision() + 1, tuning.spells());
        }
        ISpellContainer.set(book, replacement.toImmutable());
        book.set(ArcanumTuningComponents.SPELL_TUNING.get(), tuning);
        return true;
    }
    private LegacyStarterBookMigration() { }
}
