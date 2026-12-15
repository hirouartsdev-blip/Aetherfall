package dev.arcanum.irons.tuning;

import net.minecraft.resources.ResourceLocation;
import dev.arcanum.irons.nativeportal.PortalTuning;
import dev.arcanum.irons.nativetuning.NativeControlCatalog;

import java.util.List;
import java.util.Objects;

/** Real native spell controls; retired/unknown saved entries remain lossless and read-only. */
public final class TuningCatalog {
    public static final ResourceLocation FIREBALL_ID = ResourceLocation.fromNamespaceAndPath("arcanum", "fireball");
    public static final ResourceLocation NATIVE_FIREBALL_ID = ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "fireball");
    public static final ResourceLocation NATIVE_PORTAL_ID = ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "portal");
    public static final ResourceLocation CRUSH_ID = ResourceLocation.fromNamespaceAndPath("arcanum", "crush");
    public static final ResourceLocation HURRICANE_ID = ResourceLocation.fromNamespaceAndPath("arcanum", "hurricane");
    public static final ResourceLocation FIRE_HURRICANE_ID = ResourceLocation.fromNamespaceAndPath("arcanum", "fire_hurricane");

    private static final List<TuningStatePayload.ParameterDescriptor> THREE_DESCRIPTORS = List.of(
            descriptor("size"), descriptor("speed"), descriptor("range"));
    private static final List<TuningStatePayload.ParameterDescriptor> PORTAL_DESCRIPTORS = List.of(
            new TuningStatePayload.ParameterDescriptor("size", PortalTuning.MIN, PortalTuning.MAX,
                    PortalTuning.STEP, PortalTuning.DEFAULT.size(), "multiplier"));

    public static boolean isSupported(ResourceLocation id) {
        return NATIVE_FIREBALL_ID.equals(id) || NATIVE_PORTAL_ID.equals(id)
                || !NativeControlCatalog.controls(id.toString()).isEmpty();
    }

    public static SpellParameters defaults(ResourceLocation id) {
        if (NATIVE_FIREBALL_ID.equals(id)) {
            return new SpellParameters(FireballTuning.DEFAULT.toMap());
        }
        if (NATIVE_PORTAL_ID.equals(id)) {
            return new SpellParameters(PortalTuning.DEFAULT.toMap());
        }
        return NativeControlCatalog.defaults(id.toString());
    }

    /** Strict request validation; this method never supplies missing fields or clamps requests. */
    public static SpellParameters validate(ResourceLocation id, SpellParameters parameters) {
        if (!isSupported(id)) {
            throw new IllegalArgumentException("Spell tuning is read-only: " + id);
        }
        if (parameters == null) {
            throw new IllegalArgumentException("Missing spell parameters");
        }
        if (NATIVE_PORTAL_ID.equals(id)) {
            return new SpellParameters(PortalTuning.fromMap(parameters.values()).toMap());
        }
        if (NATIVE_FIREBALL_ID.equals(id)) {
            return new SpellParameters(FireballTuning.fromMap(parameters.values()).toMap());
        }
        return NativeControlCatalog.validate(id.toString(), parameters);
    }

    public static List<TuningStatePayload.ParameterDescriptor> descriptors(ResourceLocation id) {
        if (NATIVE_PORTAL_ID.equals(id)) {
            return PORTAL_DESCRIPTORS;
        }
        return NATIVE_FIREBALL_ID.equals(id) ? THREE_DESCRIPTORS : NativeControlCatalog.descriptors(id.toString());
    }

    /** The caller supplies the configured native cost; no spell base is hardcoded here. */
    public static int quote(ResourceLocation id, int nativeBase, SpellParameters parameters) {
        if (!isSupported(id)) {
            return Math.max(0, nativeBase);
        }
        SpellParameters validated = validate(id, parameters);
        if (NATIVE_PORTAL_ID.equals(id)) return Math.max(0, nativeBase);
        if (NATIVE_FIREBALL_ID.equals(id)) return FireballManaCost.calculate(nativeBase, FireballTuning.fromMap(validated.values()));
        return NativeControlCatalog.quote(id.toString(), nativeBase, validated);
    }

    /** Invalid known saved values fall back in memory; the saved component is never rewritten. */
    public static SpellParameters effectiveSaved(ResourceLocation id, BookSpellTuning tuning) {
        Objects.requireNonNull(id, "id");
        SpellParameters saved = tuning == null ? SpellParameters.EMPTY : tuning.getSpell(id);
        if (!isSupported(id)) {
            return saved;
        }
        try {
            return validate(id, saved);
        } catch (IllegalArgumentException invalidSavedValues) {
            return defaults(id);
        }
    }

    private static TuningStatePayload.ParameterDescriptor descriptor(String key) {
        FireballTuning.Parameter p = FireballTuning.parameters().get(key);
        return new TuningStatePayload.ParameterDescriptor(key, p.min(), p.max(), p.step(), p.defaultValue(), "multiplier");
    }

    private TuningCatalog() {
    }
}
