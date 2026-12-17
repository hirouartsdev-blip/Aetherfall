package dev.aetherfall.lwe.music;

import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.life.VillageLeisure;
import dev.aetherfall.lwe.sim.life.Activity;
import dev.aetherfall.lwe.sim.life.LifeBook;
import dev.aetherfall.lwe.sim.music.MusicMood;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.SimTime;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Quando a vila tem música sozinha (sem comando), a partir do que a simulação já decide:
 * <ul>
 *   <li><b>funeral</b> (dia da morte, túmulo posto): um músico toca música triste perto do túmulo; os outros ficam quietos;</li>
 *   <li><b>festa</b> da vila (casamento, colheita, vila que cresceu): música alegre na praça, com dança e palmas;</li>
 *   <li><b>feira</b>: uma banda na rua (quem passa pode doar esmeraldas).</li>
 * </ul>
 * O banquete dos ogros é do {@link dev.aetherfall.lwe.culture.OgreLife}. Só vilas com jogador a até 96 blocos e chunk
 * do centro carregado (nunca carrega chunk); confere cada vila no máximo a cada 30 s.
 */
public final class MusicDirector {
    private MusicDirector() {}

    private static final Map<UUID, Long> CHECKED = new HashMap<>();
    /** Funerais que já tiveram música (túmulo + dia): uma vez por enterro. */
    private static final Set<String> FUNERALS = new HashSet<>();
    /** Próxima música de festa/feira por vila (descanso de 1 minuto entre uma música e outra). */
    private static final Map<UUID, Long> NEXT = new HashMap<>();

    public static void tick(ServerLevel level) {
        long now = level.getGameTime();
        if (now % 100 != 0) return;
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        if (sim == null) return;
        var dim = DimensionKeys.dimension(level);
        for (Settlement s : sim.communities().settlements()) {
            if (!s.center().dimension().equals(dim)) continue;
            Vec3 c = new Vec3(s.center().x(), s.center().y(), s.center().z());
            if (!level.hasChunkAt(BlockPos.containing(c)) || level.getNearestPlayer(c.x, c.y, c.z, 96, false) == null) continue;
            Long last = CHECKED.get(s.id());
            if (last != null && now - last < 600) continue;
            CHECKED.put(s.id(), now);
            if (GroupMusic.ofSettlement(s.id()).isPresent()) continue;
            village(level, sim, s, now);
        }
        if (FUNERALS.size() > 512) FUNERALS.clear();
    }

    static void village(ServerLevel level, WorldSim sim, Settlement s, long now) {
        // Funeral: tem prioridade sobre festa e feira.
        for (LifeBook.Grave g : sim.life().book().gravesOf(s.id())) {
            if (!g.placed() || now - g.died() >= SimTime.TICKS_PER_DAY) continue;
            String key = g.persona() + "@" + SimTime.day(g.died());
            if (FUNERALS.contains(key)) return;
            List<CivilianBody> crowd = crowd(level, sim, s, now, new Vec3(g.x() + 0.5, g.y(), g.z() + 0.5), true);
            if (crowd.isEmpty()) return;
            if (GroupMusic.start(level, new Vec3(g.x() + 0.5, g.y(), g.z() + 0.5), MusicMood.SAD, crowd, 1800,
                    "funeral de " + g.name(), s.id()).isPresent()) FUNERALS.add(key);
            return;
        }
        Long next = NEXT.get(s.id());
        if (next != null && now < next) return;
        boolean festival = sim.life().festival(s, now).isPresent(), fair = sim.life().marketDay(s, now);
        if (!festival && !fair) return;
        Vec3 square = VillageLeisure.gatheringOf(level, s, now);
        // Feira: a banda fica numa esquina, um pouco fora da praça (onde os mercadores estão).
        Vec3 at = festival ? square : square.add(5, 0, 3);
        List<CivilianBody> crowd = crowd(level, sim, s, now, at, false);
        if (crowd.size() < (festival ? 2 : 1)) return;
        String why = festival ? "festa: " + sim.life().festival(s, now).get().why() : "feira de " + s.name();
        if (GroupMusic.start(level, at, festival ? MusicMood.HAPPY : MusicMood.STREET, festival ? crowd : crowd.subList(0, Math.min(3, crowd.size())),
                2400, why, s.id()).isPresent()) NEXT.put(s.id(), now + 2400 + 1200);
    }

    /** Moradores com corpo, perto, em folga (ou no enterro), que não estão em posto de combate. */
    static List<CivilianBody> crowd(ServerLevel level, WorldSim sim, Settlement s, long now, Vec3 at, boolean funeral) {
        List<CivilianBody> out = new ArrayList<>();
        double r = s.radius() + 8;
        for (CivilianBody b : level.getEntitiesOfClass(CivilianBody.class, new AABB(at, at).inflate(r, 8, r),
                b -> b.isAlive() && b.getTarget() == null && !b.onDuty() && !dev.aetherfall.lwe.combat.CombatBrain.holdsPosition(b))) {
            Persona p = b.persona().orElse(null);
            if (p == null || sim.homeOf(p).map(h -> !h.id().equals(s.id())).orElse(true)) continue;
            Activity a = sim.activityOf(p, now);
            if (a != Activity.LEISURE && !(funeral && a == Activity.EAT)) continue;
            if (GroupMusic.of(b).isPresent()) continue;
            out.add(b);
        }
        // Adultos primeiro (são os que podem tocar); crianças também ouvem e dançam.
        out.sort((x, y) -> Boolean.compare(x.isChild(), y.isChild()));
        return out;
    }

    public static void reset() {
        CHECKED.clear();
        FUNERALS.clear();
        NEXT.clear();
    }
}
