package dev.arcanum.irons.nativeaddons;

/** Integer controls are checked at their real native boundary, including overflow. */
public final class NativeAddonValuesAcceptance {
    public static void main(String[] args) {
        check(NativeAddonValues.ticks(160, 1) == 160, "Default elastic bond remains eight seconds");
        check(NativeAddonValues.ticks(160, .5) == 80, "Half-duration bond lasts four seconds");
        check(NativeAddonValues.ticks(160, 2) == 320, "Double-duration bond lasts sixteen seconds");
        check(NativeAddonValues.ticks(105, 1.3) == 137, "Duration rounds once to whole ticks");
        check(NativeAddonValues.ticks(Integer.MAX_VALUE, 2) == Integer.MAX_VALUE, "No integer overflow");
        check(NativeAddonValues.ticks(0, 2) == 0, "Native zero duration preserved");
        check(NativeAddonValues.ticks(-1, 1) == -1, "Native sentinel untouched by default");
        check(NativeAddonCatalog.spellIds().size() == 15, "Exactly fifteen registered addon spells");
        int controls = 0;
        for (String id : NativeAddonCatalog.spellIds()) {
            for (NativeAddonCatalog.Control control : NativeAddonCatalog.controls(id)) {
                check(control.defaultValue() == 1.0, id + " neutral default");
                check(control.min() >= .5 && control.max() <= 2, id + " safe bounds");
                check(!control.help().isBlank() && !control.label().isBlank(), id + " concrete help");
                controls++;
            }
        }
        check(controls == 34, "All thirty-four native effect controls described");
        System.out.println("PASS: addon integer values, neutral defaults, bounds and 15 spell catalog (34 controls)");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
