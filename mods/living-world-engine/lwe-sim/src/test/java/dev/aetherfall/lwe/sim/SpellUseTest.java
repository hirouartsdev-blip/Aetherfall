package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.combat.SpellUse;
import dev.aetherfall.lwe.sim.combat.SpellUse.Kind;
import dev.aetherfall.lwe.sim.combat.SpellUse.P;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Magias do mago NPC: o que ele usa, o que não usa e quando é seguro para os aliados. */
class SpellUseTest {
    static final P MAGE = new P(0, 0, 0);

    @Test
    void uselessSpellsAreNeverUsed() {
        for (String n : List.of("pocket_dimension", "summon_ender_chest", "portal", "recall", "telekinesis", "planar_sight", "touch_dig", "summon_horse"))
            assertEquals(Kind.NEVER, SpellUse.of("irons_spellbooks:" + n).kind(), n);
        assertEquals(Kind.NEVER, SpellUse.of("outromod:magic_bag_inventory").kind(), "addon de bolsa fica de fora pelo nome");
        assertFalse(SpellUse.safe(SpellUse.of("irons_spellbooks:pocket_dimension"), MAGE, new P(10, 0, 0), List.of(), List.of()));
    }

    @Test
    void addonSpellsGetAKindByName() {
        assertEquals(Kind.AREA_TARGET, SpellUse.of("addon:meteor_storm").kind());
        assertEquals(Kind.CONE, SpellUse.of("addon:frost_breath").kind());
        assertEquals(Kind.BOLT, SpellUse.of("addon:arcane_bolt").kind());
        assertEquals(Kind.ALLY_AREA, SpellUse.of("addon:mass_heal").kind());
    }

    @Test
    void boltsNeedAClearLine() {
        var bolt = SpellUse.of("irons_spellbooks:firebolt");
        P enemy = new P(12, 0, 0);
        assertTrue(SpellUse.safe(bolt, MAGE, enemy, List.of(new P(5, 0, 4)), List.of(enemy)));
        assertFalse(SpellUse.safe(bolt, MAGE, enemy, List.of(new P(6, 0, 0.3)), List.of(enemy)), "aliado na frente");
        assertFalse(SpellUse.safe(bolt, MAGE, new P(40, 0, 0), List.of(), List.of()), "longe demais");
    }

    @Test
    void areaSpellsNeverLandOnAllies() {
        var fireball = SpellUse.of("irons_spellbooks:fireball");
        P enemy = new P(15, 0, 0);
        assertTrue(SpellUse.safe(fireball, MAGE, enemy, List.of(new P(5, 0, 0)), List.of(enemy)));
        assertFalse(SpellUse.safe(fireball, MAGE, enemy, List.of(new P(13, 0, 1)), List.of(enemy)), "aliado colado no alvo");
        assertFalse(SpellUse.safe(fireball, MAGE, new P(3, 0, 0), List.of(), List.of()), "cairia em cima do mago");
        double[] z = SpellUse.dangerZone(fireball, MAGE, enemy);
        assertEquals(15, z[0], 1e-9);
        assertTrue(z[3] > fireball.radius(), "a zona de perigo tem folga");
    }

    @Test
    void selfAreaOnlyWithEnemiesCloseAndNoAllies() {
        var wave = SpellUse.of("irons_spellbooks:frostwave");
        assertTrue(SpellUse.safe(wave, MAGE, new P(3, 0, 0), List.of(), List.of(new P(3, 0, 0))));
        assertFalse(SpellUse.safe(wave, MAGE, new P(3, 0, 0), List.of(new P(2, 0, 2)), List.of(new P(3, 0, 0))), "pegaria o aliado");
        assertFalse(SpellUse.safe(wave, MAGE, new P(12, 0, 0), List.of(), List.of(new P(12, 0, 0))), "ninguém dentro");
    }

    @Test
    void breathConesSpareAlliesToTheSide() {
        var breath = SpellUse.of("irons_spellbooks:fire_breath");
        P enemy = new P(6, 0, 0);
        assertTrue(SpellUse.safe(breath, MAGE, enemy, List.of(new P(0, 0, 5)), List.of(enemy)), "aliado do lado");
        assertFalse(SpellUse.safe(breath, MAGE, enemy, List.of(new P(4, 0, 0.5)), List.of(enemy)), "aliado no cone");
    }

    @Test
    void escapeOnlyWhenCaughtAndBuffsNeedAllies() {
        var tp = SpellUse.of("irons_spellbooks:teleport");
        assertFalse(SpellUse.safe(tp, MAGE, new P(15, 0, 0), List.of(), List.of(new P(15, 0, 0))));
        assertTrue(SpellUse.safe(tp, MAGE, new P(3, 0, 0), List.of(), List.of(new P(3, 0, 0))));
        var fortify = SpellUse.of("irons_spellbooks:fortify");
        assertFalse(SpellUse.safe(fortify, MAGE, MAGE, List.of(), List.of()), "sem aliado perto não abençoa ninguém");
        assertTrue(SpellUse.safe(fortify, MAGE, MAGE, List.of(new P(3, 0, 0)), List.of()));
    }

    @Test
    void comandosDeGolemNaoEntramNaEscolhaComum() {
        for (String id : List.of("aethergolems:command_walk", "aethergolems:command_attack", "aethergolems:command_hand",
                "aethergolems:command_sleep", "aethergolems:awaken_golem", "aethergolems:awaken_nature_golem", "aethergolems:golem_core"))
            assertEquals(Kind.NEVER, SpellUse.of(id).kind(), id);
        assertEquals(Kind.CONTROL, SpellUse.of("aethergolems:levitate").kind());
        assertNotEquals(Kind.NEVER, SpellUse.of("aethergolems:zoltraak").kind());
    }
}
