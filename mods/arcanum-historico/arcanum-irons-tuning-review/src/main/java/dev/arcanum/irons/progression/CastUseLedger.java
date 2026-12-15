package dev.arcanum.irons.progression;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Pure accounting for accepted casts; it never changes mana or skill points. */
public final class CastUseLedger {
    static final int RECENT_CAST_LIMIT = 256;

    /** These are usage statistics, not a second XP balance or a spell-power bonus. */
    public record Usage(long successfulUses, long paidUses, long manaSpent) {
        public static final Usage EMPTY = new Usage(0, 0, 0);

        public Usage {
            if (successfulUses < 0 || paidUses < 0 || paidUses > successfulUses || manaSpent < 0)
                throw new IllegalArgumentException("Invalid cast usage totals");
        }

        Usage add(int actualManaCost) {
            return new Usage(saturatingAdd(successfulUses, 1),
                    saturatingAdd(paidUses, actualManaCost > 0 ? 1 : 0),
                    saturatingAdd(manaSpent, actualManaCost));
        }
    }

    static final class PlayerUsage {
        final Map<String, Usage> spells = new LinkedHashMap<>();
        final Map<String, Usage> schools = new LinkedHashMap<>();
        final LinkedHashSet<UUID> recentCasts = new LinkedHashSet<>();

        boolean claim(UUID castId) {
            if (!recentCasts.add(castId)) return false;
            while (recentCasts.size() > RECENT_CAST_LIMIT)
                recentCasts.remove(recentCasts.iterator().next());
            return true;
        }
    }

    private final Map<UUID, PlayerUsage> players = new LinkedHashMap<>();

    boolean record(UUID playerId, UUID castId, String spellId, String schoolId, int actualManaCost) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(castId, "castId");
        Objects.requireNonNull(spellId, "spellId");
        Objects.requireNonNull(schoolId, "schoolId");
        if (actualManaCost < 0) throw new IllegalArgumentException("Mana cost cannot be negative");
        PlayerUsage player = players.computeIfAbsent(playerId, ignored -> new PlayerUsage());
        if (!player.claim(castId)) return false;
        player.spells.put(spellId, player.spells.getOrDefault(spellId, Usage.EMPTY).add(actualManaCost));
        player.schools.put(schoolId, player.schools.getOrDefault(schoolId, Usage.EMPTY).add(actualManaCost));
        return true;
    }

    Usage spell(UUID playerId, String spellId) {
        PlayerUsage player = players.get(playerId);
        return player == null ? Usage.EMPTY : player.spells.getOrDefault(spellId, Usage.EMPTY);
    }

    Usage school(UUID playerId, String schoolId) {
        PlayerUsage player = players.get(playerId);
        return player == null ? Usage.EMPTY : player.schools.getOrDefault(schoolId, Usage.EMPTY);
    }

    Map<UUID, PlayerUsage> players() { return Collections.unmodifiableMap(players); }

    void restore(UUID playerId, Map<String, Usage> spells, Map<String, Usage> schools,
                 Collection<UUID> recentCasts) {
        PlayerUsage player = new PlayerUsage();
        player.spells.putAll(spells);
        player.schools.putAll(schools);
        recentCasts.forEach(player::claim);
        players.put(playerId, player);
    }

    static long saturatingAdd(long total, long increment) {
        return total > Long.MAX_VALUE - increment ? Long.MAX_VALUE : total + increment;
    }
}
