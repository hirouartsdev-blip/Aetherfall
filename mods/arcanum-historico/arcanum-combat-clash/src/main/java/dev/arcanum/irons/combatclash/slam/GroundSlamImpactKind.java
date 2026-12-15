package dev.arcanum.irons.combatclash.slam;

/** Server-selected attack shape. IDs are explicit protocol values, never client activation choices. */
public enum GroundSlamImpactKind {
    DESCENDING_CUT(0, 8, false), GROUND_SLAM(1, 12, true), GROUND_PUNCH(2, 10, true);

    private final int id, recoveryTicks;
    private final boolean debris;
    GroundSlamImpactKind(int id, int recoveryTicks, boolean debris) {
        this.id = id; this.recoveryTicks = recoveryTicks; this.debris = debris;
    }
    public int id() { return id; }
    public int recoveryTicks() { return recoveryTicks; }
    public boolean createsDebris() { return debris; }
    public static GroundSlamImpactKind fromId(int id) {
        return switch (id) { case 0 -> DESCENDING_CUT; case 1 -> GROUND_SLAM; case 2 -> GROUND_PUNCH; default -> null; };
    }

    /** Explicit datapack overrides win; bare hands/fist presets otherwise punch, heavy weapons impact. */
    static GroundSlamImpactKind choose(boolean cutTag, boolean impactTag, boolean fistTag,
            boolean fist, boolean heavy) {
        if (cutTag) return DESCENDING_CUT;
        if (impactTag) return GROUND_SLAM;
        if (fistTag || fist) return GROUND_PUNCH;
        return heavy ? GROUND_SLAM : DESCENDING_CUT;
    }
}
