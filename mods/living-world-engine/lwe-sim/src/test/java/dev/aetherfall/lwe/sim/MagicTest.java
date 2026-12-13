package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.build.BuildingFunction;
import dev.aetherfall.lwe.sim.build.BuildingPlan;
import dev.aetherfall.lwe.sim.civ.Definitions;
import dev.aetherfall.lwe.sim.civ.FactionDef;
import dev.aetherfall.lwe.sim.civ.FactionValues;

import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.life.ProfessionDef;
import dev.aetherfall.lwe.sim.life.Schedule;
import dev.aetherfall.lwe.sim.civ.SpeciesDef;
import dev.aetherfall.lwe.sim.life.WorkKind;
import dev.aetherfall.lwe.sim.magic.Circle;
import dev.aetherfall.lwe.sim.magic.Grimoire;
import dev.aetherfall.lwe.sim.magic.SpellInfo;
import dev.aetherfall.lwe.sim.magic.SpellInfo.Role;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;
import dev.aetherfall.lwe.sim.world.WorldSim;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;

import static dev.aetherfall.lwe.sim.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

/** Magos: aprendem com a biblioteca e o nível da vila, ficam mais fortes com o estudo e a luta. */
class MagicTest {
    static final Key MAGE = Key.lwe("mage");
    static final BuildingPlan LIBRARY = VillageTest.plan("library", BuildingFunction.LIBRARY, 0);
    static final String FIRE = "irons_spellbooks:fire", HOLY = "irons_spellbooks:holy";

    static final List<SpellInfo> SPELLS = List.of(
            new SpellInfo("irons_spellbooks:firebolt", FIRE, 0, 10, Role.ATTACK),
            new SpellInfo("irons_spellbooks:heal", HOLY, 0, 10, Role.SUPPORT),
            new SpellInfo("irons_spellbooks:wisp", HOLY, 0, 5, Role.ATTACK),
            new SpellInfo("irons_spellbooks:fireball", FIRE, 1, 5, Role.ATTACK),
            new SpellInfo("irons_spellbooks:greater_heal", HOLY, 2, 1, Role.SUPPORT),
            new SpellInfo("irons_spellbooks:sunbeam", HOLY, 3, 5, Role.ATTACK),
            new SpellInfo("irons_spellbooks:angel_wing", HOLY, 4, 1, Role.MOVE),
            new SpellInfo("irons_spellbooks:shield", HOLY, 2, 10, Role.DEFENSE),
            new SpellInfo("irons_spellbooks:telekinesis", "irons_spellbooks:ender", 0, 5, Role.UTILITY));

    static WorldSim world(long seed) {
        Definitions defs = Definitions.builder()
                .species(new SpeciesDef(VILLAGER, true, 600, Map.of(), List.of(VillageTest.GATHERER, VillageTest.GUARD, MAGE), Optional.empty(), 9, 0.8f))
                .faction(new FactionDef(MERCHANT_GUILD, "Guilda", Optional.empty(), List.of(VILLAGER), List.of(), FactionValues.DEFAULT))
                .profession(new ProfessionDef(VillageTest.GATHERER, WorkKind.GATHER, Schedule.DEFAULT, false))
                .profession(new ProfessionDef(VillageTest.GUARD, WorkKind.PATROL, Schedule.DEFAULT, true))
                .profession(new ProfessionDef(MAGE, WorkKind.STUDY, Schedule.DEFAULT, true, 1.5f, Optional.empty(), Map.of(),
                        true, Map.of(VILLAGER, List.of(HOLY))))
                .build();
        WorldSim w = new WorldSim(defs, dev.aetherfall.lwe.sim.world.SimConfig.DEFAULT,
                dev.aetherfall.lwe.sim.world.WorldData.fresh(seed), new dev.aetherfall.lwe.sim.time.BudgetScheduler());
        w.setCatalog(dev.aetherfall.lwe.sim.life.ItemCatalog.of(Map.of(VillageTest.BREAD, 5)));
        w.setBlueprints(new dev.aetherfall.lwe.sim.build.Blueprints(List.of(VillageTest.HOUSE, VillageTest.FARM, LIBRARY), List.of()));
        w.magic().setCatalog(SPELLS);
        return w;
    }

    static Settlement village(WorldSim w, int gatherers) {
        Settlement s = settlement(w, "Vila", MERCHANT_GUILD, 0, 0);
        for (int i = 0; i < gatherers; i++) w.assignProfession(resident(w, s, "c" + i, VILLAGER), VillageTest.GATHERER);
        return s;
    }

    static Persona mage(WorldSim w, Settlement s) {
        Persona p = resident(w, s, "Mago", VILLAGER);
        assertTrue(w.assignProfession(p, MAGE));
        return p;
    }

    @Test
    void theVillageTeachesMoreWithLibrariesAndTiers() {
        WorldSim w = world(1);
        Settlement s = village(w, 0);
        var m = w.magic();
        assertEquals(0, m.knowledgeCap(s), "sem biblioteca: só magia comum");
        VillageTest.built(s, LIBRARY, 1);
        s.setTier(SettlementTier.VILLAGE);
        assertEquals(1, m.knowledgeCap(s), "Vila com biblioteca: incomum");
        s.setTier(SettlementTier.TOWN);
        assertEquals(2, m.knowledgeCap(s), "Cidade com biblioteca: rara");
        VillageTest.built(s, LIBRARY, 1);
        assertEquals(3, m.knowledgeCap(s), "Cidade com duas: épica");
        s.setTier(SettlementTier.CAPITAL);
        assertEquals(4, m.knowledgeCap(s), "Capital com duas: lendária");
    }

    @Test
    void aMageLearnsAnAttackFirstThenHisSchoolAndGrowsUp() {
        WorldSim w = world(2);
        Settlement s = village(w, 0);
        Persona p = mage(w, s);
        var m = w.magic();
        var rnd = new SplittableRandom(3);
        SpellInfo first = m.study(p, rnd).orElseThrow();
        assertEquals(Role.ATTACK, first.role(), "a primeira magia é de ataque");
        assertEquals(HOLY, first.school(), "da escola preferida da espécie");
        assertEquals(0, first.rarity(), "sem biblioteca, só comum");
        m.study(p, rnd).orElseThrow();
        assertEquals(2, p.grimoire().spells().size());
        assertTrue(m.study(p, rnd).isEmpty(), "Aprendiz guarda só 2 magias");
        assertFalse(p.grimoire().spells().contains("irons_spellbooks:telekinesis"), "utilidade não serve em luta");

        // Com biblioteca e anos de estudo, chega a Mestre e aprende as raras que a vila ensina.
        VillageTest.built(s, LIBRARY, 1);
        s.setTier(SettlementTier.TOWN);
        for (int day = 0; day < 40; day++) m.study(p, rnd);
        assertEquals(Circle.MASTER, m.circle(p));
        assertTrue(p.grimoire().spells().contains("irons_spellbooks:greater_heal"));
        assertFalse(p.grimoire().spells().contains("irons_spellbooks:sunbeam"), "épica: a vila ainda não ensina");
        assertTrue(m.usable(p).stream().allMatch(x -> x.rarity() <= 2));
        assertEquals(6, m.levelOf(p, SPELLS.get(0)), "Mestre lança no nível 6");
        assertEquals(1, m.levelOf(p, SPELLS.get(4)), "mas nunca acima do máximo da magia");
    }

    @Test
    void theVillageTrainsMagesOnlyWithALibrary() {
        WorldSim w = world(3);
        Settlement s = village(w, 12);
        s.setTier(SettlementTier.VILLAGE);
        assertEquals(0, w.villages().keepMages(s), "sem biblioteca, sem mago");
        VillageTest.built(s, LIBRARY, 1);
        assertEquals(1, w.villages().keepMages(s));
        assertEquals(0, w.villages().keepMages(s));
        // Mago não conta como guarda: a vila ainda forma os guardas do nível.
        assertEquals(2, w.villages().keepGuards(s));
        long guards = s.residentList().stream().map(id -> w.personas().get(id).orElseThrow())
                .filter(p -> p.profession().equals(Optional.of(VillageTest.GUARD))).count();
        assertEquals(2, guards);
    }

    @Test
    void aMageFightsHarderAsHeGrows() {
        WorldSim w = world(4);
        Settlement s = village(w, 0);
        Persona p = mage(w, s);
        float apprentice = w.war().fighter(p).power();
        p.grimoire().addArcana(Circle.MAGE.arcana());
        assertEquals(apprentice * 1.5f, w.war().fighter(p).power(), 1e-4, "Mago: +25% por grau");
        assertTrue(w.war().isFighter(p));
    }

    @Test
    void whatTheMageKnowsSurvivesTheSaveAndForgetsRemovedSpells() {
        WorldSim w = world(5);
        Settlement s = village(w, 0);
        Persona p = mage(w, s);
        p.grimoire().addArcana(20);
        p.grimoire().learn("irons_spellbooks:firebolt");
        p.grimoire().learn("addon_removido:spell");
        var json = Persona.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, p).getOrThrow();
        Persona back = Persona.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(20, back.grimoire().arcana());
        assertEquals(List.of("irons_spellbooks:firebolt", "addon_removido:spell"), back.grimoire().spells());
        assertEquals(1, w.magic().prune(back));
        assertEquals(List.of("irons_spellbooks:firebolt"), back.grimoire().spells());
        // Quem nunca estudou não grava nada novo no save.
        Persona plain = resident(w, s, "Fulano", VILLAGER);
        assertFalse(Persona.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, plain).getOrThrow()
                .getAsJsonObject().has("grimoire"));
        assertTrue(new Grimoire().empty());
    }
}
