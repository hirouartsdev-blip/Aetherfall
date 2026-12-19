package dev.arcanum.irons.nativescalars;

import java.util.LinkedHashMap;
import java.util.Map;

/** Executable acceptance of scalar limits/quotes; actual mixin effects need the server probe. */
public final class NativeScalarAcceptance {
    private static int checks;

    public static void main(String[] args) {
        equal(109, NativeScalarCatalog.ids().size(), "all remaining registered Iron spells have real controls");
        equal(179, NativeScalarCatalog.ids().stream().mapToInt(id -> NativeScalarCatalog.controls(id).size()).sum(), "audited controls");
        check(NativeScalarCatalog.controls("irons_spellbooks:fireball").isEmpty(), "fireball retains dedicated backend");
        check(NativeScalarCatalog.controls("irons_spellbooks:portal").isEmpty(), "portal retains dedicated pair backend");
        check(NativeScalarCatalog.controls("irons_spellbooks:soulfire_ray").isEmpty(), "unregistered source class excluded");
        check(NativeScalarCatalog.controls("irons_spellbooks:thunder_step").isEmpty(), "unregistered source class excluded");
        for (String id : NativeScalarCatalog.ids()) {
            Map<String, Double> defaults = NativeScalarCatalog.defaults(id);
            check(defaults.values().stream().allMatch(v -> v == 1.0), id + " keeps native defaults");
            equal(37, NativeScalarCatalog.quote(id, 37, defaults), id + " native quote unchanged");
            check(NativeScalarCatalog.validate(id, defaults).equals(defaults), id + " defaults valid");
            var missing = new LinkedHashMap<>(defaults);
            missing.remove(missing.keySet().iterator().next());
            rejects(() -> NativeScalarCatalog.validate(id, missing), id + " missing key rejected");
            var unknown = new LinkedHashMap<>(defaults);
            unknown.put("parameter3", 1.0);
            rejects(() -> NativeScalarCatalog.validate(id, unknown), id + " artificial key rejected");
            for (var c : NativeScalarCatalog.controls(id)) {
                check(!c.label().isBlank() && !c.help().isBlank() && !c.nativeUnit().isBlank(), id + " has meaningful help");
                var nonFinite = new LinkedHashMap<>(defaults);
                nonFinite.put(c.key(), Double.NaN);
                rejects(() -> NativeScalarCatalog.validate(id, nonFinite), id + " NaN rejected");
                var offStep = new LinkedHashMap<>(defaults);
                offStep.put(c.key(), c.min() + c.step() / 2);
                rejects(() -> NativeScalarCatalog.validate(id, offStep), id + " off-step rejected");
                var beyond = new LinkedHashMap<>(defaults);
                beyond.put(c.key(), c.max() + c.step());
                rejects(() -> NativeScalarCatalog.validate(id, beyond), id + " above bound rejected");
                var edge = new LinkedHashMap<>(defaults);
                edge.put(c.key(), c.min());
                NativeScalarCatalog.validate(id, edge);
                edge.put(c.key(), c.max());
                NativeScalarCatalog.validate(id, edge);
                check(NativeScalarCatalog.quote(id, Integer.MAX_VALUE, edge) >= 0, id + " quote cannot overflow");
            }
        }
        equal(15, NativeScalarMath.integer(10, 1.5, 64, 1), "quantity changes the integer backend value");
        equal(1, NativeScalarMath.integer(1, .5, 64, 1), "quantity never creates a zero-unit summon");
        equal(64, NativeScalarMath.integer(60, 1.5, 64, 1), "quantity bounded");
        equal(72000, NativeScalarMath.integer(60000, 2, 72000, 1), "duration bounded");
        equal(80000, NativeScalarMath.integer(80000, 1, 72000, 1), "native configured duration preserved");
        equal(1, NativeScalarMath.amplifier(0, 2), "level 1 effect can become level 2");
        equal(3, NativeScalarMath.amplifier(1, 2), "amplifier multiplication uses native level");
        check(Float.floatToRawIntBits(NativeScalarMath.floating(-0f, 1)) == Float.floatToRawIntBits(-0f), "native float exact at default");
        check(NativeScalarMath.floating(7, 1.5) == 10.5f, "real damage scaling");
        check(NativeScalarMath.decimal(.1, 2) == .2, "attribute bonus scaling");
        var fast = new LinkedHashMap<>(NativeScalarCatalog.defaults("irons_spellbooks:recall"));
        fast.put("cast_time", .5);
        equal(74, NativeScalarCatalog.quote("irons_spellbooks:recall", 37, fast), "faster utility costs more mana");
        equal(0, NativeScalarCatalog.quote("irons_spellbooks:recall", 0, fast), "configured free spell remains free");
        System.out.println("PASS NativeScalarAcceptance: " + checks + " checks, 109 spells, 179 audited controls");
    }

    private static void equal(int expected, int actual, String message) { check(expected == actual, message + ": expected=" + expected + " actual=" + actual); }
    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); checks++; }
    private static void rejects(Runnable action, String message) {
        try { action.run(); } catch (IllegalArgumentException expected) { checks++; return; }
        throw new AssertionError(message);
    }
}
