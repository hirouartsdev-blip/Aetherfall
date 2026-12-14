package dev.aetherfall.lwe.combat;

import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.embodiment.EmbodimentManager;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.civ.DiplomacyTable;
import dev.aetherfall.lwe.sim.civ.DiplomaticStatus;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.settlement.SettlementTier;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Luta encenada para teste (comando {@code /lwe combat stage} e GameTests): cria acampamentos de mentira, lutadores
 * com corpo e põe as facções em guerra. {@link #clear} desfaz tudo (apaga os lutadores e os acampamentos e devolve a
 * diplomacia como estava). Só para mundo de teste.
 */
public final class CombatStage {
    public static final Key GUILD = Key.lwe("merchant_guild"), LEGION = Key.lwe("pillager_legion"), CLAN = Key.lwe("mossfang_clan");

    /** Um lado da luta. */
    public record Side(Settlement home, List<CivilianBody> bodies) {}

    private static final List<Settlement> camps = new ArrayList<>();
    private static final List<Persona> people = new ArrayList<>();
    private static final Map<String, DiplomacyTable.Relation> saved = new HashMap<>();
    private static final Map<String, Key[]> savedPairs = new HashMap<>();

    private CombatStage() {}

    static WorldSim sim() {
        return LweServer.get().flatMap(LweServer::sim).orElseThrow();
    }

    static EmbodimentManager bodies() {
        return LweServer.get().flatMap(LweServer::embodiment).orElseThrow();
    }

    /** Acampamento de mentira de uma facção, no nível dado (o nível manda no material da armadura). */
    public static Settlement camp(ServerLevel level, Key faction, Vec3 at, String name, SettlementTier tier) {
        Settlement s = new Settlement(UUID.randomUUID(), name, Optional.of(faction), DimensionKeys.location(level, at), 24, List.of(), Optional.empty());
        sim().communities().addSettlement(s);
        s.setTier(tier);
        camps.add(s);
        return s;
    }

    /** Um lutador com corpo, já no chão em {@code at}. */
    public static CivilianBody fighter(ServerLevel level, Settlement home, Key species, String job, Vec3 at, int veterancy) {
        return fighter(level, home, species, job, at, veterancy, null);
    }

    /**
     * Um lutador com corpo; {@code crossbow} diz se ele tem que ser besteiro ou não (nulo: tanto faz). Quem é besteiro
     * depende da Persona; para acertar, sorteia de novo até dar o pedido (no máximo 40 vezes).
     */
    public static CivilianBody fighter(ServerLevel level, Settlement home, Key species, String job, Vec3 at, int veterancy,
                                       @org.jetbrains.annotations.Nullable Boolean crossbow) {
        Persona p = null;
        for (int tries = 0; tries < 40; tries++) {
            p = sim().createPersona(job, species, home.faction(), DimensionKeys.location(level, at), level.getGameTime()).orElseThrow();
            if (crossbow == null || CombatRoles.crossbowmanById(p.id(), species, job) == crossbow) break;
            sim().personas().remove(p.id());
        }
        if (!sim().assignProfession(p, Key.lwe(job))) throw new IllegalStateException("profissão recusada: " + job + " para " + species);
        sim().moveIn(home, p);
        if (veterancy > 0) p.addVeterancy(veterancy);
        people.add(p);
        bodies().pin(p.id());
        CivilianBody b = (CivilianBody) bodies().embodyAt(level, p, at).orElseThrow();
        return b;
    }

    /** Põe as civilizações das duas facções em guerra (guarda como estava para {@link #clear}). */
    public static void war(Key factionA, Key factionB, long now) {
        var defs = sim().definitions();
        Key a = defs.faction(factionA).flatMap(f -> f.civilization()).orElseThrow();
        Key b = defs.faction(factionB).flatMap(f -> f.civilization()).orElseThrow();
        String k = a + "|" + b;
        if (!saved.containsKey(k)) {
            saved.put(k, sim().diplomacy().get(a, b, defs));
            savedPairs.put(k, new Key[] {a, b});
        }
        sim().diplomacy().set(a, b, DiplomaticStatus.WAR, -100, now);
    }

    /** Chão em (x, z). */
    public static Vec3 ground(ServerLevel level, double x, double z) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
        return new Vec3(x, y, z);
    }

    /**
     * 6 guardas Villager (um Campeão e veteranos) contra 6 Pillagers (2 besteiros) frente a frente, a 20 blocos um do
     * outro, com {@code center} no meio. Villager a oeste, Pillager a leste.
     */
    public static List<Side> villagersVsPillagers(ServerLevel level, Vec3 center) {
        long now = level.getGameTime();
        war(GUILD, LEGION, now);
        Settlement v = camp(level, GUILD, center.add(-40, 0, 0), "Vila da Encenação", SettlementTier.VILLAGE);
        Settlement p = camp(level, LEGION, center.add(40, 0, 0), "Posto da Encenação", SettlementTier.VILLAGE);
        List<CivilianBody> vs = new ArrayList<>(), ps = new ArrayList<>();
        String[] vjobs = {"champion", "guard", "guard", "guard", "guard", "guard"};
        int[] vvet = {12, 12, 4, 4, 0, 0};
        // Um besteiro (o último) e o resto de escudo.
        for (int i = 0; i < 6; i++)
            vs.add(fighter(level, v, Key.lwe("villager"), vjobs[i], ground(level, center.x - 10 - (i % 2) * 2, center.z + (i / 2 - 1) * 2.5),
                    vvet[i], i == 0 ? null : i == 5));
        String[] pjobs = {"soldier", "soldier", "soldier", "soldier", "scout", "scout"};
        int[] pvet = {12, 4, 4, 0, 0, 0};
        for (int i = 0; i < 6; i++)
            ps.add(fighter(level, p, Key.lwe("illager"), pjobs[i], ground(level, center.x + 10 + (i % 2) * 2, center.z + (i / 2 - 1) * 2.5),
                    pvet[i], i >= 4 ? null : false));
        return List.of(new Side(v, vs), new Side(p, ps));
    }

    /** Bando Goblin (6 guerreiros) e um Ogro contra 4 guardas Villager. */
    public static List<Side> goblinRaid(ServerLevel level, Vec3 center) {
        long now = level.getGameTime();
        war(GUILD, CLAN, now);
        Settlement v = camp(level, GUILD, center.add(-40, 0, 0), "Vila da Encenação", SettlementTier.VILLAGE);
        Settlement g = camp(level, CLAN, center.add(40, 0, 0), "Toca da Encenação", SettlementTier.VILLAGE);
        List<CivilianBody> vs = new ArrayList<>(), gs = new ArrayList<>();
        for (int i = 0; i < 4; i++)
            vs.add(fighter(level, v, Key.lwe("villager"), "guard", ground(level, center.x - 8, center.z + (i - 1.5) * 2), 4, false));
        for (int i = 0; i < 6; i++)
            gs.add(fighter(level, g, Key.lwe("goblin"), "warrior", ground(level, center.x + 9 + (i % 3), center.z + (i / 3 - 0.5) * 3), 0));
        gs.add(fighter(level, g, Key.lwe("ogre"), "warrior", ground(level, center.x + 14, center.z), 4));
        return List.of(new Side(v, vs), new Side(g, gs));
    }

    /** Apaga tudo o que foi encenado e devolve a diplomacia. */
    public static int clear(long now) {
        int n = people.size();
        for (Persona p : people) {
            bodies().unpin(p.id());
            bodies().body(p.id()).ifPresent(net.minecraft.world.entity.Entity::discard);
            if (p.alive()) sim().killPersona(p, now);
            sim().personas().remove(p.id());
        }
        people.clear();
        for (Settlement s : camps) sim().abandonSettlement(s);
        camps.clear();
        for (var e : saved.entrySet()) {
            Key[] pair = savedPairs.get(e.getKey());
            sim().diplomacy().set(pair[0], pair[1], e.getValue().status(), e.getValue().score(), now);
        }
        saved.clear();
        savedPairs.clear();
        return n;
    }
}
