package dev.arcanum.irons.tuning;

import net.minecraft.resources.ResourceLocation;
import java.util.Objects;
import java.util.UUID;

/** Server-created immutable cast data, held by the spell/controller until commit or cancellation. */
public record TuningCastSnapshot(UUID castId, UUID playerId, UUID bookId, int revision,
                                 ResourceLocation spellId, int level, SpellParameters parameters, int manaCost) {
    private static final ResourceLocation FIREBALL_ID = ResourceLocation.fromNamespaceAndPath("arcanum", "fireball");
    private static final ResourceLocation NATIVE_FIREBALL_ID = ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "fireball");
    private static final ResourceLocation CRUSH_ID = ResourceLocation.fromNamespaceAndPath("arcanum", "crush");
    private static final ResourceLocation HURRICANE_ID = ResourceLocation.fromNamespaceAndPath("arcanum", "hurricane");
    private static final ResourceLocation FIRE_HURRICANE_ID = ResourceLocation.fromNamespaceAndPath("arcanum", "fire_hurricane");

    public TuningCastSnapshot {
        Objects.requireNonNull(castId, "castId");
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(bookId, "bookId");
        Objects.requireNonNull(spellId, "spellId");
        Objects.requireNonNull(parameters, "parameters");
        if (level < 1 || manaCost < 0 || revision < 0) throw new IllegalArgumentException("Invalid cast snapshot");
        parameters = TuningCatalog.validate(spellId, parameters);
    }

    /** Compatibility constructor for the separate own and native Fireball entries. */
    public TuningCastSnapshot(UUID castId, UUID playerId, UUID bookId, int revision,
                              ResourceLocation spellId, int level, FireballTuning fireball, int manaCost) {
        this(castId, playerId, bookId, revision, spellId, level,
                fireballParameters(spellId, fireball), manaCost);
    }

    public FireballTuning fireball() {
        if (!isFireballId(spellId)) {
            throw new IllegalStateException("Snapshot is not a Fireball spell: " + spellId);
        }
        return FireballTuning.fromMap(parameters.values());
    }

    public CrushTuning crush() {
        requireSpell(CRUSH_ID, "Crush");
        return CrushTuning.fromMap(parameters.values());
    }

    public HurricaneTuning hurricane() {
        if (!HURRICANE_ID.equals(spellId) && !FIRE_HURRICANE_ID.equals(spellId)) {
            throw new IllegalStateException("Snapshot is not a Hurricane spell: " + spellId);
        }
        return HurricaneTuning.fromMap(parameters.values());
    }

    private static SpellParameters fireballParameters(ResourceLocation spellId, FireballTuning fireball) {
        if (!isFireballId(spellId)) {
            throw new IllegalArgumentException("Fireball constructor requires arcanum:fireball or irons_spellbooks:fireball");
        }
        return new SpellParameters(Objects.requireNonNull(fireball, "fireball").toMap());
    }

    private static boolean isFireballId(ResourceLocation spellId) {
        return FIREBALL_ID.equals(spellId) || NATIVE_FIREBALL_ID.equals(spellId);
    }

    private void requireSpell(ResourceLocation expected, String label) {
        if (!expected.equals(spellId)) {
            throw new IllegalStateException("Snapshot is not a " + label + " spell: " + spellId);
        }
    }

    public IronManaCostContext.Scope openCostContext() {
        return IronManaCostContext.open(spellId.toString(), level, manaCost);
    }
}
