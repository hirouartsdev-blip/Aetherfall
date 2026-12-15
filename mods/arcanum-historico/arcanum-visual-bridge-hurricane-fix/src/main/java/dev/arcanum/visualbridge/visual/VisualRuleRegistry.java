package dev.arcanum.visualbridge.visual;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

/** First matching rule wins; higher priorities allow specific combinations to override defaults. */
public final class VisualRuleRegistry {
    private final CopyOnWriteArrayList<VisualRule> rules = new CopyOnWriteArrayList<>();

    public synchronized void register(VisualRule rule) {
        Objects.requireNonNull(rule, "rule");
        String id = Objects.requireNonNull(rule.id(), "rule.id");
        if (rules.stream().anyMatch(existing -> existing.id().equals(id))) {
            throw new IllegalArgumentException("Duplicate visual rule: " + id);
        }
        rules.add(rule);
        rules.sort(Comparator.comparingInt(VisualRule::priority).reversed());
    }

    public List<VisualRule> rules() {
        return List.copyOf(rules);
    }

    public Optional<VisualProfile> resolve(SpellVisualDescriptor spell, ProjectileVisualContext context) {
        for (VisualRule rule : rules) {
            Optional<VisualProfile> profile = rule.resolve(spell, context);
            if (profile.isPresent()) {
                return profile;
            }
        }
        return Optional.empty();
    }
}
