package dev.arcanum.visualbridge.visual;

import java.util.List;
import java.util.Set;

/** Bounded cosmetic composition; no entity, damage, or spell mechanics live here. */
public record ElementalStyle(int mask) {
    public static final int FIRE = 1, ICE = 2, NATURE = 4, HOLY = 8, VOID = 16, TIME = 32;
    // Keep the first six bit values stable: they're already used by saved smoke
    // reports and network payloads. New schools append bits rather than shifting them.
    public static final int WIND = 64, WATER = 128, LIGHTNING = 256, EARTH = 512,
            GRAVITY = 1024, SUMMONING = 2048, NECROMANCY = 4096, ARCANE = 8192,
            BLOOD = 16384, POISON = 32768;
    private static final int ALL = FIRE | ICE | NATURE | HOLY | VOID | TIME | WIND | WATER
            | LIGHTNING | EARTH | GRAVITY | SUMMONING | NECROMANCY | ARCANE | BLOOD | POISON;
    private static final String PREFIX = "arcanum_visual_bridge:projectile_elements_";
    public ElementalStyle {
        if (mask < 1 || (mask & ~ALL) != 0) throw new IllegalArgumentException("Unsupported elemental composition");
    }
    public boolean has(int element) { return (mask & element) != 0; }
    public int count() { return Integer.bitCount(mask); }
    public String key() { return mask == FIRE ? VisualProfile.FIRE_PROJECTILE : PREFIX + mask; }
    public List<Integer> layers() {
        return List.of(FIRE, ICE, NATURE, HOLY, VOID, TIME, WIND, WATER, LIGHTNING, EARTH,
                GRAVITY, SUMMONING, NECROMANCY, ARCANE, BLOOD, POISON).stream().filter(this::has).toList();
    }
    public static ElementalStyle fromKey(String key) {
        if (VisualProfile.FIRE_PROJECTILE.equals(key)) return new ElementalStyle(FIRE);
        if (key == null || !key.startsWith(PREFIX)) return null;
        try { return new ElementalStyle(Integer.parseInt(key.substring(PREFIX.length()))); }
        catch (IllegalArgumentException ignored) { return null; }
    }
    public static boolean supported(String key) { return fromKey(key) != null; }
    public static ElementalStyle fromElements(Set<GlyphSemantics.Element> elements) {
        int mask = 0;
        if (elements.contains(GlyphSemantics.Element.FIRE)) mask |= FIRE;
        if (elements.contains(GlyphSemantics.Element.ICE)) mask |= ICE;
        if (elements.contains(GlyphSemantics.Element.NATURE)) mask |= NATURE;
        if (elements.contains(GlyphSemantics.Element.HOLY)) mask |= HOLY;
        if (elements.contains(GlyphSemantics.Element.VOID)) mask |= VOID;
        if (elements.contains(GlyphSemantics.Element.TIME)) mask |= TIME;
        if (elements.contains(GlyphSemantics.Element.WIND)) mask |= WIND;
        if (elements.contains(GlyphSemantics.Element.WATER)) mask |= WATER;
        if (elements.contains(GlyphSemantics.Element.LIGHTNING)) mask |= LIGHTNING;
        if (elements.contains(GlyphSemantics.Element.EARTH)) mask |= EARTH;
        if (elements.contains(GlyphSemantics.Element.GRAVITY)) mask |= GRAVITY;
        if (elements.contains(GlyphSemantics.Element.SUMMONING)) mask |= SUMMONING;
        if (elements.contains(GlyphSemantics.Element.NECROMANCY)) mask |= NECROMANCY;
        if (elements.contains(GlyphSemantics.Element.ARCANE)) mask |= ARCANE;
        if (elements.contains(GlyphSemantics.Element.BLOOD)) mask |= BLOOD;
        if (elements.contains(GlyphSemantics.Element.POISON)) mask |= POISON;
        return mask == 0 ? null : new ElementalStyle(mask);
    }
}
