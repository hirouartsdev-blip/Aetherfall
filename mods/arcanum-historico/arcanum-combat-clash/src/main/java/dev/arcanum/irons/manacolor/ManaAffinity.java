package dev.arcanum.irons.manacolor;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Shared elemental identity for personal mana, the familiar and spell-color snapshots. */
public enum ManaAffinity {
    ARCANE("arcane", "Arcano", 0x6653B4, "arcano", "arcana", "roxo"),
    EARTH("earth", "Terra", 0x916548, "terra", "marrom"),
    FIRE("fire", "Fogo", 0x81384B, "fogo", "carmesim", "vermelho"),
    GRAVITY("gravity", "Gravidade", 0x59626E, "gravidade", "cinza"),
    HOLY("holy", "Sagrado", 0xECE6CD, "sagrado", "sagrada", "marfim"),
    ICE("ice", "Gelo", 0x8AD7E3, "gelo", "ciano"),
    LIGHTNING("lightning", "Raio", 0xEAC837, "raio", "raios", "relampago", "relâmpago", "dourado", "amarelo"),
    NATURE("nature", "Natureza", 0x71A349, "natureza", "verde"),
    NECROMANCY("necromancy", "Necromancia", 0x141416, "necromancia", "preto", "negro"),
    SUMMONING("summoning", "Invocação", 0x3A8A80, "invocacao", "invocação", "turquesa"),
    TIME("time", "Tempo", 0xCC9158, "tempo", "temporal", "ambar", "âmbar", "laranja"),
    VOID("void", "Vazio", 0x382545, "vazio", "violeta"),
    WATER("water", "Água", 0x326ABA, "agua", "água", "azul"),
    WIND("wind", "Vento", 0xC9D6DB, "vento", "branco");

    public static final int PALETTE_VERSION = 1;
    public static final List<ManaAffinity> ALL = List.of(values());
    private final String id;
    private final String displayName;
    private final int rgb;
    private final List<String> aliases;

    ManaAffinity(String id, String displayName, int rgb, String... aliases) {
        this.id = id;
        this.displayName = displayName;
        this.rgb = rgb;
        this.aliases = List.of(aliases);
    }

    public String id() { return id; }
    public String displayName() { return displayName; }
    public int rgb() { return rgb; }
    public String hex() { return String.format(Locale.ROOT, "#%06X", rgb); }
    public String translationKey() { return "arcanum.mana.affinity." + id; }

    public static Optional<ManaAffinity> named(String value) {
        if (value == null) return Optional.empty();
        String normalized = value.toLowerCase(Locale.ROOT);
        return ALL.stream().filter(a -> a.id.equals(normalized) || a.aliases.contains(normalized)).findFirst();
    }

    public static Optional<ManaAffinity> exact(int rgb) {
        return ALL.stream().filter(a -> a.rgb == rgb).findFirst();
    }

    /** Preserve the old color family; the old independently rolled Element is not authoritative. */
    public static Optional<ManaAffinity> legacy(int rgb) {
        return Optional.ofNullable(switch (rgb) {
            case 0xFF85CC, 0xFF7777, 0xFF3030 -> FIRE;
            case 0x75B9FF, 0x2288FF -> WATER;
            case 0xB48AFF, 0xA848EF -> ARCANE;
            case 0x80E8A0, 0x20D070 -> NATURE;
            case 0xFFD77B, 0xFFD04A -> LIGHTNING;
            case 0x79E8EF -> ICE;
            case 0xF1F3FF, 0xEAEAFF -> WIND;
            case 0x69DBC7 -> SUMMONING;
            case 0xFFB174 -> TIME;
            case 0xE785FF -> VOID;
            default -> null;
        });
    }

    /** Custom HEX colors keep their RGB; this supplies their nearest visual affinity without a reroll. */
    public static ManaAffinity nearest(int rgb) {
        ManaColorCache.checkRgb(rgb);
        var exact = exact(rgb);
        if (exact.isPresent()) return exact.get();
        double[] color = hsv(rgb);
        if (color[2] <= 0.25 && color[1] <= 0.25) return NECROMANCY;
        ManaAffinity result = ARCANE;
        double best = Double.POSITIVE_INFINITY;
        for (ManaAffinity candidate : ALL) {
            double[] target = hsv(candidate.rgb);
            double hue = Math.abs(color[0] - target[0]);
            hue = Math.min(hue, 1 - hue);
            double saturation = color[1] - target[1], value = color[2] - target[2];
            double distance = hue * hue * 8 * Math.min(color[1], target[1])
                    + saturation * saturation * 0.65 + value * value * 0.15;
            if (distance < best) { best = distance; result = candidate; }
        }
        return result;
    }

    private static double[] hsv(int rgb) {
        double r = (rgb >>> 16 & 255) / 255d, g = (rgb >>> 8 & 255) / 255d, b = (rgb & 255) / 255d;
        double max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), delta = max - min;
        double hue = delta == 0 ? 0 : max == r ? (g - b) / delta / 6
                : max == g ? ((b - r) / delta + 2) / 6 : ((r - g) / delta + 4) / 6;
        if (hue < 0) hue += 1;
        return new double[]{hue, max == 0 ? 0 : delta / max, max};
    }
}
