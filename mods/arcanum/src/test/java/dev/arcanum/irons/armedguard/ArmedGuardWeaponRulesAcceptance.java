package dev.arcanum.irons.armedguard;

/** Runs without Minecraft; prevents broad modded SwordItem tags from admitting blunt weapons again. */
public final class ArmedGuardWeaponRulesAcceptance {
    private static int checks;
    public static void main(String[] args) {
        for (String blade : new String[] {"sword", "claymore", "longsword", "greatsword", "katana", "rapier", "cutlass",
                "scythe", "glaive", "halberd", "dragonslayer", "hook_sword", "dagger", "sai"}) {
            check(ArmedGuardWeaponRules.eligible(blade, false, false), "blade accepted: " + blade);
            check(!ArmedGuardWeaponRules.eligible(blade, true, true), "deny tag wins: " + blade);
        }
        for (String blunt : new String[] {"hammer", "greathammer", "mace", "staff", "battlestaff", "wand", "axe",
                "greataxe", "double_axe", "heavy_axe", "flail", "anchor", "fist", "club", "morningstar"}) {
            check(!ArmedGuardWeaponRules.eligible(blunt, false, false), "not a blade despite sword superclass/tag: " + blunt);
            check(!ArmedGuardWeaponRules.twoHanded(blunt, false, true, true, false), "two-handed does not grant guard: " + blunt);
        }
        check(ArmedGuardWeaponRules.eligible("battlestaff", true, false), "explicit broadsword exception corrects animation category");
        check(ArmedGuardWeaponRules.eligible("sickle", true, false), "explicit cutlass exception corrects animation category");
        check(!ArmedGuardWeaponRules.eligible("hammer", true, true), "known hammer denial survives a sword preset/allow tag");
        check(!ArmedGuardWeaponRules.eligible(null, false, false), "unknown weapon fails closed");
        check(ArmedGuardWeaponRules.eligible(null, true, false), "explicit vanilla sword fallback works without Better Combat");
        check(ArmedGuardWeaponRules.eligible("bettercombat:KATANA", false, false), "namespaced category normalized");
        for (String supported : new String[] {"sword", "claymore", "longsword", "greatsword", "katana"}) {
            check(ArmedGuardWeaponRules.twoHanded(supported, true, false, false, false), "guard uses support hand even for one-handed attacks: " + supported);
            check(!ArmedGuardWeaponRules.twoHanded(supported, true, true, true, true), "explicit one-handed override wins: " + supported);
        }
        for (String shortBlade : new String[] {"dagger", "rapier", "cutlass", "sai"}) {
            check(!ArmedGuardWeaponRules.twoHanded(shortBlade, true, false, false, false), "short blade remains one-handed: " + shortBlade);
            check(ArmedGuardWeaponRules.twoHanded(shortBlade, true, true, false, false), "resolved two-handed preset respected: " + shortBlade);
        }
        check(ArmedGuardWeaponRules.twoHanded(null, true, false, true, false), "vanilla fallback support-hand tag respected");
        System.out.println("Armed guard weapon rules: " + checks + " checks passed.");
    }
    private static void check(boolean condition, String message) { checks++; if (!condition) throw new AssertionError(message); }
    private ArmedGuardWeaponRulesAcceptance() {}
}
