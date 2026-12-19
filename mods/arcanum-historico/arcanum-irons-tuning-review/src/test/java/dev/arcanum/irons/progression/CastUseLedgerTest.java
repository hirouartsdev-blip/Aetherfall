package dev.arcanum.irons.progression;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CastUseLedgerTest {
    @Test
    void uniqueCastCountsOnceAcrossCallbacksAndRestoredLedger() {
        UUID player = UUID.randomUUID();
        UUID cast = UUID.randomUUID();
        CastUseLedger ledger = new CastUseLedger();
        assertTrue(ledger.record(player, cast, "arcanum_visual_bridge:fireball", "irons_spellbooks:fire", 40));
        assertFalse(ledger.record(player, cast, "irons_spellbooks:magic_arrow", "irons_spellbooks:evocation", 99));
        assertEquals(new CastUseLedger.Usage(1, 1, 40), ledger.spell(player, "arcanum_visual_bridge:fireball"));
        assertEquals(CastUseLedger.Usage.EMPTY, ledger.spell(player, "irons_spellbooks:magic_arrow"));

        CastUseLedger restored = new CastUseLedger();
        restored.restore(player, Map.of("arcanum_visual_bridge:fireball", ledger.spell(player, "arcanum_visual_bridge:fireball")),
                Map.of("irons_spellbooks:fire", ledger.school(player, "irons_spellbooks:fire")), List.of(cast));
        assertFalse(restored.record(player, cast, "arcanum_visual_bridge:fireball", "irons_spellbooks:fire", 40));
        assertTrue(restored.record(player, UUID.randomUUID(), "arcanum_visual_bridge:fireball", "irons_spellbooks:fire", 0));
        assertEquals(new CastUseLedger.Usage(2, 1, 40), restored.school(player, "irons_spellbooks:fire"));
    }

    @Test
    void recentCastHistoryIsBoundedAndTotalsDoNotOverflow() {
        UUID player = UUID.randomUUID();
        CastUseLedger ledger = new CastUseLedger();
        for (int i = 0; i <= CastUseLedger.RECENT_CAST_LIMIT; i++)
            assertTrue(ledger.record(player, new UUID(0, i), "spell", "school", 1));
        assertEquals(CastUseLedger.RECENT_CAST_LIMIT, ledger.players().get(player).recentCasts.size());
        assertFalse(ledger.players().get(player).recentCasts.contains(new UUID(0, 0)));
        assertFalse(ledger.record(player, new UUID(0, CastUseLedger.RECENT_CAST_LIMIT), "spell", "school", 1));

        var maximum = new CastUseLedger.Usage(Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE);
        assertEquals(maximum, maximum.add(Integer.MAX_VALUE));
        assertThrows(IllegalArgumentException.class,
                () -> ledger.record(player, UUID.randomUUID(), "spell", "school", -1));
    }
}
