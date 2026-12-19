package dev.arcanum.irons.tuning;

import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.capabilities.magic.SpellContainer;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.item.ItemStack;

/**
 * Compatibility for already-loaded old containers. The saved and network codecs normally
 * migrate the ID before registry lookup. Re-decoding here also preserves duplicate native
 * slots, their levels/locks and every native container flag, rather than deleting slot data.
 */
final class LegacyStarterBookMigration {
    static boolean upgrade(ItemStack book) {
        if (!ISpellContainer.isSpellContainer(book)) return false;
        var spells = ISpellContainer.get(book);
        boolean legacy = spells.getActiveSpells().stream().anyMatch(slot ->
                LegacyFireballMigration.LEGACY_ID.equals(slot.getSpell().getSpellResource()));
        if (!legacy) return false;
        var encoded = SpellContainer.CODEC.encodeStart(NbtOps.INSTANCE, spells).result();
        if (encoded.isEmpty()) return false;
        var replacement = SpellContainer.CODEC.parse(NbtOps.INSTANCE, encoded.get()).result();
        if (replacement.isEmpty() || replacement.get().getActiveSpells().stream().anyMatch(slot ->
                LegacyFireballMigration.LEGACY_ID.equals(slot.getSpell().getSpellResource()))) return false;
        ISpellContainer.set(book, replacement.get());
        return true;
    }
    private LegacyStarterBookMigration() { }
}
