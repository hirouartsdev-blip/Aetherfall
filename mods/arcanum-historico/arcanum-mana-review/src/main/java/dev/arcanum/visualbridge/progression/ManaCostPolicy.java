package dev.arcanum.visualbridge.progression;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/** Matches actual, ordered Ars recipe IDs without guessing an action from its particles or name. */
public final class ManaCostPolicy {
    private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9/._-]+");

    public static boolean validRule(Object value) {
        return value instanceof String text && parse(text) != null;
    }

    public static double multiplierFor(List<String> recipe, List<? extends String> rules, double fallback) {
        for (String text : rules) {
            Rule rule = parse(text);
            if (rule != null && rule.recipe().equals(recipe)) return rule.multiplier();
        }
        return fallback;
    }

    private static Rule parse(String text) {
        if (text == null) return null;
        int separator = text.indexOf('=');
        if (separator < 0 || separator != text.lastIndexOf('=')) return null;
        List<String> recipe = Arrays.stream(text.substring(0, separator).split(",", -1))
                .map(String::trim).toList();
        if (recipe.stream().anyMatch(id -> !ID.matcher(id).matches())) return null;
        try {
            double multiplier = Double.parseDouble(text.substring(separator + 1).trim());
            if (!Double.isFinite(multiplier) || multiplier < 0.1 || multiplier > 10.0) return null;
            return new Rule(recipe, multiplier);
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    private record Rule(List<String> recipe, double multiplier) {}
    private ManaCostPolicy() {}
}
