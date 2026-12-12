package dev.aetherfall.lwe.sim;

import dev.aetherfall.lwe.sim.life.*;

import dev.aetherfall.lwe.sim.civ.CivilizationDef;
import dev.aetherfall.lwe.sim.civ.Definitions;
import dev.aetherfall.lwe.sim.civ.DiplomaticStatus;
import dev.aetherfall.lwe.sim.civ.FactionDef;
import dev.aetherfall.lwe.sim.civ.FactionValues;
import dev.aetherfall.lwe.sim.civ.Inclination;
import dev.aetherfall.lwe.sim.civ.Personality;
import dev.aetherfall.lwe.sim.civ.SpeciesDef;
import dev.aetherfall.lwe.sim.civ.Trait;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.memory.EpisodicMemory;
import dev.aetherfall.lwe.sim.memory.Mind;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.space.Location;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.world.SimConfig;
import dev.aetherfall.lwe.sim.world.WorldData;
import dev.aetherfall.lwe.sim.world.WorldSim;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Definições e mundos de teste. */
public final class Fixtures {
    public static final Key GOBLIN = Key.lwe("goblin");
    public static final Key OGRE = Key.lwe("ogre");
    public static final Key HUMAN = Key.lwe("human");
    public static final Key VILLAGER = Key.lwe("villager");
    public static final Key ILLAGER = Key.lwe("illager");
    public static final Key ZOMBIE = Key.of("minecraft", "zombie");

    public static final Key GOBLINOID = Key.lwe("goblinoid_compact");
    public static final Key ILLAGER_EMPIRE = Key.lwe("illager_empire");
    public static final Key VILLAGER_LEAGUE = Key.lwe("villager_league");

    public static final Key MOSSFANG_CLAN = Key.lwe("mossfang_clan");
    public static final Key IRONBELLY_CLAN = Key.lwe("ironbelly_clan");
    public static final Key PILLAGER_LEGION = Key.lwe("pillager_legion");
    public static final Key MERCHANT_GUILD = Key.lwe("merchant_guild");

    /** Vigia noturno: trabalha das 20h às 4h e dorme de manhã. */
    public static final Schedule NIGHT_WATCH = new Schedule(List.of(
            new Schedule.Entry(4, Activity.EAT), new Schedule.Entry(5, Activity.SLEEP),
            new Schedule.Entry(13, Activity.EAT), new Schedule.Entry(14, Activity.LEISURE),
            new Schedule.Entry(19, Activity.EAT), new Schedule.Entry(20, Activity.WORK)));

    private Fixtures() {}

    public static Definitions definitions() {
        return Definitions.builder()
                .species(new SpeciesDef(GOBLIN, true, 300, Map.of(Trait.CURIOSITY, new Inclination(0.7f, 0.15f),
                        Trait.COURAGE, new Inclination(0.35f, 0.2f)), List.of(Key.lwe("engineer"), Key.lwe("trader")), Optional.empty(), 9))
                .species(new SpeciesDef(OGRE, true, 500, Map.of(Trait.COURAGE, new Inclination(0.8f, 0.1f)),
                        List.of(Key.lwe("hauler"), Key.lwe("warrior")), Optional.empty(), 18))
                .species(new SpeciesDef(HUMAN, true, 600, Map.of(), List.of(), Optional.empty(), 9))
                .species(new SpeciesDef(VILLAGER, true, 600, Map.of(Trait.SOCIABILITY, new Inclination(0.7f, 0.1f)), List.of(), Optional.empty(), 9))
                .species(new SpeciesDef(ILLAGER, true, 600, Map.of(Trait.AGGRESSION, new Inclination(0.7f, 0.1f)), List.of(), Optional.empty(), 9))
                .species(new SpeciesDef(ZOMBIE, false, 100, Map.of(), List.of(), Optional.empty(), 9))
                .profession(new ProfessionDef(Key.lwe("engineer"), WorkKind.CRAFT, Schedule.DEFAULT, false))
                .profession(new ProfessionDef(Key.lwe("trader"), WorkKind.TRADE, Schedule.DEFAULT, false))
                .profession(new ProfessionDef(Key.lwe("hauler"), WorkKind.HAUL, Schedule.DEFAULT, false))
                .profession(new ProfessionDef(Key.lwe("warrior"), WorkKind.PATROL, NIGHT_WATCH, true))
                .civilization(new CivilizationDef(GOBLINOID, "Pacto Goblinoide", DiplomaticStatus.NEUTRAL))
                .civilization(new CivilizationDef(ILLAGER_EMPIRE, "Império Illager", DiplomaticStatus.HOSTILE))
                .civilization(new CivilizationDef(VILLAGER_LEAGUE, "Liga Villager", DiplomaticStatus.NEUTRAL))
                .faction(new FactionDef(MOSSFANG_CLAN, "Clã Presa-de-Musgo", Optional.of(GOBLINOID), List.of(GOBLIN, OGRE), List.of(), FactionValues.DEFAULT))
                .faction(new FactionDef(IRONBELLY_CLAN, "Clã Pança-de-Ferro", Optional.of(GOBLINOID), List.of(GOBLIN, OGRE), List.of(), FactionValues.DEFAULT))
                // Goblins e Ogros também servem à Legião Pillager: espécie não define facção.
                .faction(new FactionDef(PILLAGER_LEGION, "Legião Pillager", Optional.of(ILLAGER_EMPIRE), List.of(ILLAGER, GOBLIN, OGRE), List.of(), FactionValues.DEFAULT))
                .faction(new FactionDef(MERCHANT_GUILD, "Guilda Mercante", Optional.of(VILLAGER_LEAGUE), List.of(), List.of(), FactionValues.DEFAULT))
                .build();
    }

    public static Location at(double x, double z) {
        return new Location(Location.OVERWORLD, x, 64, z);
    }

    public static WorldSim world(long seed) {
        return world(seed, SimConfig.DEFAULT);
    }

    public static WorldSim world(long seed, SimConfig config) {
        return new WorldSim(definitions(), config, WorldData.fresh(seed), new BudgetScheduler());
    }

    public static Settlement settlement(WorldSim w, String name, Key faction, double x, double z) {
        Settlement s = new Settlement(UUID.nameUUIDFromBytes(name.getBytes()), name, Optional.of(faction), at(x, z), 64, List.of(), Optional.empty());
        w.communities().addSettlement(s);
        return s;
    }

    public static Persona resident(WorldSim w, Settlement s, String name, Key species) {
        Persona p = w.createPersona(name, species, s.faction(), s.center(), 0).orElseThrow();
        w.moveIn(s, p);
        return p;
    }

    /** Persona solta (fora do registro) com personalidade escolhida, para testes de memória. */
    public static Persona loose(Personality personality) {
        return new Persona(UUID.randomUUID(), "teste", GOBLIN, Optional.empty(), Optional.empty(), Optional.empty(),
                personality, new Mind(new EpisodicMemory(32)), at(0, 0), 0, 1f, true, new Inventory(9), Needs.fresh());
    }
}
