package dev.aetherfall.lwe.world;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweConfig;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Founding;
import dev.aetherfall.lwe.sim.settlement.FoundingDef;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.space.Location;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * Villager comum solto (do ovo, de comando, curado de zumbi) fora de vila do jogo vira aldeão do mod, com o corpo de
 * jogador (pedido do dono, 2026-12-17: "Do mod com corpo de jogador").
 *
 * <ul>
 *   <li><b>Dentro de um povoado do mod:</b> entra como morador dele.</li>
 *   <li><b>Em grupo, longe de povoado:</b> {@link #MIN_GROUP} ou mais villagers a até {@link #GROUP_RADIUS} blocos uns dos
 *   outros fundam um acampamento ali, com a reserva de comida e sementes de um povoado novo; daí em diante a vila cresce
 *   sozinha (casa, plantação, criadouro, muro).</li>
 *   <li><b>Sozinho e longe de tudo:</b> espera (um villager só não funda vila).</li>
 * </ul>
 * O villager comum some e a Persona dele (nome, profissão) ganha o corpo do mod no mesmo lugar. Villager dentro de
 * vila do jogo fica com {@link VillageAdopter} (que mantém o villager comum como corpo). Filhote espera crescer.
 * Só olha chunks já carregados perto de jogadores; nunca carrega nada.
 */
public final class LooseVillagers {
    /** Villagers juntos para fundar um acampamento. */
    public static final int MIN_GROUP = 2;
    /** Distância máxima entre villagers do mesmo grupo. */
    static final double GROUP_RADIUS = 16;
    /** Raio em volta de cada jogador onde se procura villager solto. */
    static final double SCAN = 96;

    private final MinecraftServer server;
    private final WorldSim sim;

    public LooseVillagers(MinecraftServer server, WorldSim sim, BudgetScheduler scheduler) {
        this.server = server;
        this.sim = sim;
        scheduler.register("livingworld:loose_villagers", 20 * 10, 9, this::pass);
    }

    private boolean pass(long now, Budget budget) {
        if (!LweConfig.FOUNDING_ADOPT.get()) return true;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!budget.hasTime()) return false;
            ServerLevel level = p.serverLevel();
            List<Villager> loose = new ArrayList<>();
            for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(p.blockPosition()).inflate(SCAN, 48, SCAN))) {
                if (v.isBaby() || v.isRemoved() || v.getPersistentData().hasUUID(VillageAdopter.TAG)) continue;
                // Dentro de vila do jogo: é do VillageAdopter.
                if (level.structureManager().getStructureWithPieceAt(v.blockPosition(), StructureTags.VILLAGE).isValid()) continue;
                loose.add(v);
            }
            if (!loose.isEmpty()) settle(level, loose, now);
        }
        return true;
    }

    /** Põe os villagers soltos num povoado (o de perto, ou um acampamento novo do grupo). Devolve quantos viraram aldeões. */
    public int settle(ServerLevel level, List<Villager> loose, long now) {
        int done = 0;
        List<Villager> left = new ArrayList<>();
        for (Villager v : loose) {
            Optional<Settlement> home = settlementAt(level, v.position());
            if (home.isPresent()) {
                if (convert(level, home.get(), v, now)) done++;
            } else left.add(v);
        }
        // Grupos (vizinho de vizinho) longe de povoados.
        while (!left.isEmpty()) {
            List<Villager> group = new ArrayList<>();
            group.add(left.remove(0));
            for (int i = 0; i < group.size(); i++) {
                Villager a = group.get(i);
                for (var it = left.iterator(); it.hasNext(); ) {
                    Villager b = it.next();
                    if (a.position().distanceTo(b.position()) <= GROUP_RADIUS) { group.add(b); it.remove(); }
                }
            }
            if (group.size() < MIN_GROUP) continue;
            Optional<Settlement> camp = found(level, group, now);
            if (camp.isEmpty()) continue;
            for (Villager v : group) if (convert(level, camp.get(), v, now)) done++;
            LivingWorld.LOG.info("Living World: {} villagers soltos fundaram {} em {}", group.size(), camp.get().name(), camp.get().center());
        }
        if (done > 0) LweServer.get().ifPresent(LweServer::markDirty);
        return done;
    }

    /** O povoado do mod em cujo raio este ponto está. */
    Optional<Settlement> settlementAt(ServerLevel level, Vec3 at) {
        Location here = DimensionKeys.location(level, at);
        for (Settlement s : sim.communities().settlements()) {
            if (s.abandoned() || !s.center().dimension().equals(here.dimension())) continue;
            if (s.center().horizontalDistance(here) <= s.radius()) return Optional.of(s);
        }
        return Optional.empty();
    }

    /** Acampamento novo no meio do grupo, com a reserva de um povoado recém-fundado. */
    Optional<Settlement> found(ServerLevel level, List<Villager> group, long now) {
        double x = 0, z = 0;
        for (Villager v : group) { x += v.getX(); z += v.getZ(); }
        x /= group.size(); z /= group.size();
        int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
        Location at = DimensionKeys.location(level, new Vec3(x, y, z));
        if (!Founding.farFromSettlements(sim.communities(), at, 96)) return Optional.empty();
        Optional<FoundingDef> def = LweServer.foundingDefinitions().stream()
                .filter(d -> d.members().stream().anyMatch(m -> m.species().equals(Key.lwe("villager")))).findFirst();
        if (def.isEmpty()) return Optional.empty();
        String name = Founding.name(def.get(), sim.communities(), new SplittableRandom(group.get(0).getUUID().getLeastSignificantBits()));
        Settlement s = new Settlement(UUID.randomUUID(), name, Optional.of(def.get().faction()), at, 64, List.of(), Optional.empty());
        sim.communities().addSettlement(s);
        sim.foundingKit(s, def.get().provision(), def.get().provisionDays(), now);
        LweServer.get().flatMap(LweServer::surveyor).ifPresent(sv -> sv.requestNow(s));
        return Optional.of(s);
    }

    /** O villager comum vira aldeão do mod: Persona com o nome e a profissão dele, e o corpo do mod no lugar. */
    boolean convert(ServerLevel level, Settlement s, Villager v, long now) {
        if (s.residentList().size() >= s.tier().maxResidents()) return false; // vila cheia: ele continua solto
        Location at = DimensionKeys.location(level, v.position());
        String name = v.hasCustomName() ? v.getCustomName().getString() : VillageAdopter.name(v.getUUID());
        Optional<Persona> created = sim.createPersona(name, Key.lwe("villager"), s.faction(), at, now);
        if (created.isEmpty()) return false;
        Persona p = created.get();
        sim.assignProfession(p, VillageAdopter.profession(v.getVillagerData().getProfession()));
        sim.moveIn(s, p);
        v.discard(); // o corpo do mod (corpo de jogador) aparece no mesmo lugar, pela encarnação de sempre
        return true;
    }
}
