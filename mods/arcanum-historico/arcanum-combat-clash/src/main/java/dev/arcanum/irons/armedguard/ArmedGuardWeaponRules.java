package dev.arcanum.irons.armedguard;

import java.util.Locale;
import java.util.Set;

/** Category rules deliberately do not guess from an item's name or its Java SwordItem superclass. */
public final class ArmedGuardWeaponRules {
    private static final Set<String> BLADES = Set.of(
        "sword", "longsword", "broadsword", "greatsword", "great_sword", "claymore", "katana", "rapier",
        "cutlass", "sabre", "saber", "scimitar", "machete", "coral_blade", "hook_sword", "dragonslayer",
        "spellbreaker", "truthseeker", "scythe", "glaive", "halberd", "warglaive", "twinblade", "twin_blade",
        "dagger", "knife", "soul_knife", "sai");
    private static final Set<String> SUPPORTED_GUARD = Set.of(
        "sword", "longsword", "broadsword", "greatsword", "great_sword", "claymore", "katana",
        "dragonslayer", "spellbreaker", "truthseeker", "scythe", "glaive", "halberd", "twinblade", "twin_blade");

    public static boolean eligible(String category, boolean explicitlyAllowed, boolean explicitlyDenied) {
        if (explicitlyDenied) return false;
        // Explicit item IDs correct modpack exceptions, e.g. a broadsword using a battlestaff animation preset.
        if (explicitlyAllowed) return true;
        if (category == null) return false;
        return BLADES.contains(normalize(category));
    }
    public static boolean twoHanded(String category, boolean eligible, boolean resolvedTwoHanded,
                                    boolean explicitlyTwoHanded, boolean explicitlyOneHanded) {
        return eligible && !explicitlyOneHanded && (resolvedTwoHanded || explicitlyTwoHanded
            || (category != null && SUPPORTED_GUARD.contains(normalize(category))));
    }
    private static String normalize(String category) {
        String normalized = category.trim().toLowerCase(Locale.ROOT);
        int namespace = normalized.lastIndexOf(':');
        return namespace >= 0 ? normalized.substring(namespace + 1) : normalized;
    }
    private ArmedGuardWeaponRules() {}
}
