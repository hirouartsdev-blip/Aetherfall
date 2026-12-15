package dev.arcanum.visualbridge.visual;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Per-glyph meaning, independent of combinations, renderers and gameplay calculations. */
public final class GlyphSemantics {
    public enum Element { FIRE, ICE, NATURE, WIND, WATER, HOLY, VOID, LIGHTNING, EARTH, GRAVITY,
        SUMMONING, NECROMANCY, ARCANE, TIME, BLOOD, POISON }
    public enum Shape { FLAME, CRYSTAL, ORGANIC, FUNNEL, MIST, LIGHT, RIFT, ARC, ROCK, ORBIT, CIRCLE, ENERGY }
    public record Metadata(Set<Element> elements, Shape shape, String impact, boolean persistent) {
        public Metadata { elements = Set.copyOf(elements); }
    }
    private static final Map<String, Metadata> GLYPHS = new ConcurrentHashMap<>();
    static {
        define(Shape.FLAME, "burn", false, Element.FIRE, "ignite", "flare", "smelt", "firework");
        define(Shape.CRYSTAL, "freeze", false, Element.ICE, "freeze", "cold_snap");
        define(Shape.ORGANIC, "growth", false, Element.NATURE, "grow", "harvest", "fell", "animate");
        define(Shape.MIST, "pressure", false, Element.WIND, "gust", "wind_shear", "wind_burst", "windburst",
                "launch", "glide", "slowfall", "leap", "knockback", "toss", "bounce");
        define(Shape.MIST, "water", false, Element.WATER, "conjure_water", "bubble", "evaporate");
        define(Shape.LIGHT, "restore", false, Element.HOLY, "heal", "dispel", "light");
        define(Shape.RIFT, "decay", false, Element.VOID, "wither", "hex", "blink", "invisibility", "intangible", "exchange");
        define(Shape.ARC, "shock", false, Element.LIGHTNING, "lightning");
        define(Shape.ROCK, "fracture", false, Element.EARTH, "earthshake", "crush", "break", "place_block", "wall");
        define(Shape.ORBIT, "attract", false, Element.GRAVITY, "gravity", "pull", "orbit", "pickup");
        define(Shape.CIRCLE, "summon", true, Element.SUMMONING, "summon_vex", "summon_wolves", "summon_steed",
                "summon_decoy", "summon_undead", "fangs", "animate_block");
        register("ars_nouveau:glyph_summon_undead", new Metadata(EnumSet.of(Element.SUMMONING, Element.NECROMANCY), Shape.CIRCLE, "summon", true));
        register("ars_nouveau:glyph_wither", new Metadata(EnumSet.of(Element.VOID, Element.NECROMANCY), Shape.RIFT, "decay", false));
        register("ars_nouveau:glyph_hex", new Metadata(EnumSet.of(Element.VOID, Element.NECROMANCY), Shape.RIFT, "decay", false));
        define(Shape.ORBIT, "time", true, Element.TIME, "delay", "rewind", "reset");
        // Known neutral Ars effects get an arcane fallback only when no other
        // element is present (Fire + Harm therefore remains a fire spell).
        neutral("harm", "explosion", "cut", "phantom_block", "ender_chest", "interact", "snare",
                "redstone", "craft", "name", "sense_magic", "infuse", "rotate", "linger", "prestidigitation");
        // Extension points for future Arcanum glyphs. This supplies presentation
        // metadata only; these lines do not register or implement spell behavior.
        register("arcanum_visual_bridge:glyph_blood_magic",
                new Metadata(Set.of(Element.BLOOD), Shape.RIFT, "blood", false));
        register("arcanum_visual_bridge:glyph_poison_magic",
                new Metadata(Set.of(Element.POISON), Shape.MIST, "poison", false));
        register("arcanum_visual_bridge:glyph_hurricane", new Metadata(Set.of(Element.WIND), Shape.FUNNEL, "vortex", true));
        register("arcanum_visual_bridge:glyph_wind_ward", new Metadata(Set.of(Element.WIND), Shape.MIST, "ward", true));
        register("arcanum_visual_bridge:glyph_temporal_stasis", new Metadata(Set.of(Element.TIME), Shape.ORBIT, "stasis", true));
        for (String id : new String[]{"grounding", "fault", "uplift", "fracture", "stone_spires", "bastion"})
            register("arcanum_visual_bridge:glyph_" + id, new Metadata(Set.of(Element.EARTH), Shape.ROCK, "geomancy", true));
        // Neutral effects do not incorrectly make every fire + harm recipe an elemental hybrid.
    }
    private static void define(Shape shape, String impact, boolean persistent, Element element, String... ids) {
        for (String id : ids) register("ars_nouveau:glyph_" + id, new Metadata(Set.of(element), shape, impact, persistent));
    }
    private static void neutral(String... ids) {
        for (String id : ids) register("ars_nouveau:glyph_" + id, new Metadata(Set.of(), Shape.ENERGY, "arcane", false));
    }
    /** Addon API and manual override point. Registry IDs are validated, with no name heuristics. */
    public static void register(String glyphId, Metadata metadata) {
        new GlyphNode(glyphId, GlyphNode.Kind.EFFECT);
        GLYPHS.put(glyphId, java.util.Objects.requireNonNull(metadata));
    }
    public static Metadata get(String glyphId) { return GLYPHS.get(glyphId); }
    private GlyphSemantics() {}
}
