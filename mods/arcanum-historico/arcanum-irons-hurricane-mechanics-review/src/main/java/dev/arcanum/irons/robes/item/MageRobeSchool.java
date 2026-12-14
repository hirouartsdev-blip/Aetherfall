package dev.arcanum.irons.robes.item;

/** Names and default cloth dyes copied from the live Arcanum skill-tree school roots. */
public enum MageRobeSchool {
    ARCANE("arcane", "Arcane", 0xB7A1EA),
    EARTH("earth", "Earth", 0xBD9671),
    FIRE("fire", "Fire", 0xE57357),
    GRAVITY("gravity", "Gravity", 0x9F9BAD),
    HOLY("holy", "Holy", 0xE4CF77),
    ICE("ice", "Ice", 0x83CFF3),
    LIGHTNING("lightning", "Lightning", 0xE5DC6D),
    NATURE("nature", "Nature", 0x88BD70),
    NECROMANCY("necromancy", "Necromancy", 0xC4C2B1),
    SUMMONING("summoning", "Summoning", 0xA5D19C),
    TIME("time", "Temporal", 0xDABCF1),
    VOID("void", "Void", 0xB994DD),
    WATER("water", "Water", 0x64ACDD),
    WIND("wind", "Wind", 0xD7E6EF);

    private final String path;
    private final String displayName;
    private final int defaultTint;

    MageRobeSchool(String path, String displayName, int defaultTint) {
        this.path = path;
        this.displayName = displayName;
        this.defaultTint = defaultTint;
    }

    public String path() { return path; }
    public String displayName() { return displayName; }
    public int defaultTint() { return defaultTint; }
}
