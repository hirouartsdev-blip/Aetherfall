package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.magic.DragonMagic;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DragonMagicTest {
    @Test
    void oppositeElementsAgainstDragons() {
        assertTrue(DragonMagic.immune("fire_dragon", "irons_spellbooks:fire"));
        assertTrue(DragonMagic.strongAgainst("fire_dragon", "irons_spellbooks:ice"));
        assertTrue(DragonMagic.strongAgainst("ice_dragon", "irons_spellbooks:fire"));
        assertTrue(DragonMagic.immune("black_frost_dragon", "irons_spellbooks:ice"));
        assertTrue(DragonMagic.immune("lightning_dragon", "irons_spellbooks:lightning"));
        assertFalse(DragonMagic.immune("fire_dragon", "irons_spellbooks:holy"));
        assertFalse(DragonMagic.strongAgainst("troll", "irons_spellbooks:ice"));
    }
}
