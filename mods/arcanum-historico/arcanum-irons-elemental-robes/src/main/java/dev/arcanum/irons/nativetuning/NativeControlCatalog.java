package dev.arcanum.irons.nativetuning;

import dev.arcanum.irons.nativeaddons.NativeAddonCatalog;
import dev.arcanum.irons.nativescalars.NativeScalarCatalog;
import dev.arcanum.irons.tuning.SpellParameters;
import dev.arcanum.irons.tuning.TuningStatePayload.ParameterDescriptor;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Shared strict wire contract for controls whose individual native backends have been audited. */
public final class NativeControlCatalog {
    public record Control(String key, String label, String help, double min, double max,
                          double step, double defaultValue, String unit, double costExponent) { }

    public static List<Control> controls(String id) {
        var scalars = NativeScalarCatalog.controls(id);
        if (!scalars.isEmpty()) return scalars.stream().map(c -> new Control(c.key(), c.label(), c.help(),
                c.min(), c.max(), c.step(), c.defaultValue(), c.unit(), c.costExponent())).toList();
        return NativeAddonCatalog.controls(id).stream().map(c -> new Control(c.key(), c.label(), c.help(),
                c.min(), c.max(), c.step(), c.defaultValue(), "multiplier", addonExponent(c.key()))).toList();
    }
    public static Set<String> ids() {
        var ids = new java.util.HashSet<>(NativeScalarCatalog.ids()); ids.addAll(NativeAddonCatalog.spellIds());
        return Set.copyOf(ids);
    }
    public static SpellParameters defaults(String id) {
        Map<String, Double> values = new LinkedHashMap<>();
        controls(id).forEach(c -> values.put(c.key(), c.defaultValue())); return new SpellParameters(values);
    }
    public static SpellParameters validate(String id, SpellParameters input) {
        var controls = controls(id);
        if (controls.isEmpty() || input == null
                || !input.values().keySet().equals(controls.stream().map(Control::key).collect(Collectors.toSet())))
            throw new IllegalArgumentException("Unexpected native spell parameter fields: " + id);
        Map<String, Double> normalized = new LinkedHashMap<>();
        for (var c : controls) {
            double value = input.values().get(c.key());
            double steps = (value - c.min()) / c.step();
            if (!Double.isFinite(value) || value < c.min() - 1e-9 || value > c.max() + 1e-9
                    || Math.abs(steps - Math.rint(steps)) > 1e-7)
                throw new IllegalArgumentException("Invalid native control " + id + "/" + c.key());
            normalized.put(c.key(), Math.round((c.min() + Math.rint(steps) * c.step()) * 1e9) / 1e9);
        }
        return new SpellParameters(normalized);
    }
    public static List<ParameterDescriptor> descriptors(String id) {
        return controls(id).stream().map(c -> new ParameterDescriptor(c.key(), c.min(), c.max(), c.step(),
                c.defaultValue(), c.unit(), c.label(), c.help())).toList();
    }
    public static int quote(String id, int nativeCost, SpellParameters input) {
        var values = validate(id, input).values();
        double factor = 1.0;
        for (var control : controls(id)) factor *= Math.pow(values.get(control.key()) / control.defaultValue(), control.costExponent());
        // Keeps combined area/quantity/strength edits affordable but never free; neutral defaults are exact.
        factor = Math.clamp(factor, .25, 64.0);
        return (int) Math.min(Integer.MAX_VALUE, Math.ceil(Math.max(0, nativeCost) * factor - 1e-9));
    }
    private static double addonExponent(String key) {
        if (key.contains("radius")) return 2;
        if (key.contains("duration")) return .75;
        if (key.contains("range") || key.contains("distance")) return .5;
        return 1;
    }
    private NativeControlCatalog() { }
}
