package dev.arcanum.irons.tuning;

import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Map;

/** Save compatibility only: the former Fireball ID never represents a registered spell. */
public final class LegacyFireballMigration {
    public static final ResourceLocation LEGACY_ID = ResourceLocation.fromNamespaceAndPath("arcanum", "fireball");
    public static final ResourceLocation NATIVE_ID = ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "fireball");

    /** Called before Iron's resolves a saved/networked spell ID to a registered spell. */
    public static ResourceLocation canonicalId(ResourceLocation id) {
        return LEGACY_ID.equals(id) ? NATIVE_ID : id;
    }

    /** Old string-based cooldown/casting and learned-spell readers use the same alias. */
    public static String canonicalId(String id) {
        return LEGACY_ID.toString().equals(id) ? NATIVE_ID.toString() : id;
    }

    /**
     * Rename an unambiguous legacy key without changing any parameter, identity, or revision.
     * If both keys exist the native settings remain active and the old key remains a read-only
     * backup. Do not merge individual fields: two deliberately different setups must stay intact.
     * A rename cannot grow a full 64-entry component. Future schemas are never rewritten.
     */
    static Map<ResourceLocation, SpellParameters> migrateSavedParameters(int schema,
                                                                        Map<ResourceLocation, SpellParameters> spells) {
        if (schema != BookSpellTuning.CURRENT_SCHEMA || !spells.containsKey(LEGACY_ID)
                || spells.containsKey(NATIVE_ID)) return spells;
        var migrated = new LinkedHashMap<ResourceLocation, SpellParameters>(spells);
        SpellParameters legacy = migrated.remove(LEGACY_ID);
        migrated.put(NATIVE_ID, legacy);
        return migrated;
    }

    private LegacyFireballMigration() { }
}
