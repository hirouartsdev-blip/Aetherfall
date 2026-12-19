package dev.arcanum.irons.tuning;

import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Objects;

/** Four Arcanum spells and native Fireball tuning; unknown saved spell data remains read-only. */
public final class TuningCatalog {
    public static final ResourceLocation FIREBALL_ID = ResourceLocation.fromNamespaceAndPath("arcanum", "fireball");
    public static final ResourceLocation NATIVE_FIREBALL_ID = ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "fireball");
    public static final ResourceLocation CRUSH_ID = ResourceLocation.fromNamespaceAndPath("arcanum", "crush");
    public static final ResourceLocation HURRICANE_ID = ResourceLocation.fromNamespaceAndPath("arcanum", "hurricane");
    public static final ResourceLocation FIRE_HURRICANE_ID = ResourceLocation.fromNamespaceAndPath("arcanum", "fire_hurricane");

    private static final List<TuningStatePayload.ParameterDescriptor> THREE_DESCRIPTORS = List.of(
            descriptor("size"), descriptor("speed"), descriptor("range"));
    private static final List<TuningStatePayload.ParameterDescriptor> CRUSH_DESCRIPTORS = List.of(
            descriptor("size"), descriptor("range"));

    public static boolean isSupported(ResourceLocation id) {
        return FIREBALL_ID.equals(id) || NATIVE_FIREBALL_ID.equals(id) || CRUSH_ID.equals(id)
                || HURRICANE_ID.equals(id) || FIRE_HURRICANE_ID.equals(id);
    }

    public static SpellParameters defaults(ResourceLocation id) {
        if (CRUSH_ID.equals(id)) {
            return new SpellParameters(CrushTuning.DEFAULT.toMap());
        }
        if (FIREBALL_ID.equals(id) || NATIVE_FIREBALL_ID.equals(id)) {
            return new SpellParameters(FireballTuning.DEFAULT.toMap());
        }
        if (HURRICANE_ID.equals(id) || FIRE_HURRICANE_ID.equals(id)) {
            return new SpellParameters(HurricaneTuning.DEFAULT.toMap());
        }
        return SpellParameters.EMPTY;
    }

    /** Strict request validation; this method never supplies missing fields or clamps requests. */
    public static SpellParameters validate(ResourceLocation id, SpellParameters parameters) {
        if (!isSupported(id)) {
            throw new IllegalArgumentException("Spell tuning is read-only: " + id);
        }
        if (parameters == null) {
            throw new IllegalArgumentException("Missing spell parameters");
        }
        if (CRUSH_ID.equals(id)) {
            return new SpellParameters(CrushTuning.fromMap(parameters.values()).toMap());
        }
        if (FIREBALL_ID.equals(id) || NATIVE_FIREBALL_ID.equals(id)) {
            return new SpellParameters(FireballTuning.fromMap(parameters.values()).toMap());
        }
        return new SpellParameters(HurricaneTuning.fromMap(parameters.values()).toMap());
    }

    public static List<TuningStatePayload.ParameterDescriptor> descriptors(ResourceLocation id) {
        if (CRUSH_ID.equals(id)) {
            return CRUSH_DESCRIPTORS;
        }
        return isSupported(id) ? THREE_DESCRIPTORS : List.of();
    }

    /** The caller supplies the configured native cost; no spell base is hardcoded here. */
    public static int quote(ResourceLocation id, int nativeBase, SpellParameters parameters) {
        if (!isSupported(id)) {
            return Math.max(0, nativeBase);
        }
        SpellParameters validated = validate(id, parameters);
        if (NATIVE_FIREBALL_ID.equals(id)) {
            // Native body and native mana flow keep their configured cost unchanged.
            return Math.max(0, nativeBase);
        }
        if (CRUSH_ID.equals(id)) {
            return CrushManaCost.calculate(nativeBase, CrushTuning.fromMap(validated.values()));
        }
        // Hurricane variants reuse the exact approved Fireball formula with their own native base.
        return FireballManaCost.calculate(nativeBase, FireballTuning.fromMap(validated.values()));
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
