package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.guard.GearTier;
import dev.aetherfall.lwe.sim.guard.GearTier.Material;
import dev.aetherfall.lwe.sim.guard.GearTier.Rank;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GearTierTest {
    @Test
    void rankGrowsWithExperience() {
        assertEquals(Rank.RECRUIT, GearTier.rank(0, false));
        assertEquals(Rank.SOLDIER, GearTier.rank(3, false));
        assertEquals(Rank.VETERAN, GearTier.rank(12, false));
        assertEquals(Rank.ELITE, GearTier.rank(40, false));
        // O Campeão começa uma patente acima, mas não passa de Elite.
        assertEquals(Rank.SOLDIER, GearTier.rank(0, true));
        assertEquals(Rank.ELITE, GearTier.rank(40, true));
    }

    @Test
    void theVillageCapsWhatEachOneWears() {
        // Recruta numa Cidade: malha. Veterano numa Aldeia: malha também, até a vila crescer.
        assertEquals(Material.CHAINMAIL, GearTier.of(0, false, 3));
        assertEquals(Material.CHAINMAIL, GearTier.of(12, false, 1));
        assertEquals(Material.DIAMOND, GearTier.of(12, false, 3));
        assertEquals(Material.NETHERITE, GearTier.of(30, false, 4));
        assertEquals(Material.LEATHER, GearTier.of(30, false, 0));
        assertEquals(Material.IRON, GearTier.of(0, true, 2), "Campeão recém-promovido numa Vila: ferro");
    }

    @Test
    void experienceIsSavedWithThePersona() {
        var w = Fixtures.world(1);
        var s = Fixtures.settlement(w, "Vila", Fixtures.MERCHANT_GUILD, 0, 0);
        var p = Fixtures.resident(w, s, "g", Fixtures.VILLAGER);
        p.addVeterancy(7);
        var json = dev.aetherfall.lwe.sim.persona.Persona.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, p).getOrThrow();
        var back = dev.aetherfall.lwe.sim.persona.Persona.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(7, back.veterancy());
        // Save antigo, sem o campo: começa do zero.
        json.getAsJsonObject().remove("veterancy");
        assertEquals(0, dev.aetherfall.lwe.sim.persona.Persona.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, json).getOrThrow().veterancy());
    }
}
