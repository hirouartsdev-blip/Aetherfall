package dev.aetherfall.lwe.world;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.settlement.Founding;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.space.Location;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;

/**
 * Acampamento preso (A10): nasceu num lugar apertado e não consegue erguer nada. Se em {@link #STUCK_TICKS} não pôs
 * nem {@link #MIN_PLACED} blocos e não terminou nenhuma construção, o grupo procura um lugar com espaço por perto
 * (32 a 96 blocos, só em área carregada) e se muda para lá com o estoque.
 */
public final class CampMover {
    static final long STUCK_TICKS = 2L * 24000L;
    static final int MIN_PLACED = 10;
    static final int TRIES = 12;

    private final MinecraftServer server;
    private final WorldSim sim;
    private final SplittableRandom random = new SplittableRandom();
    /** Desde quando cada povoado está sem progresso (não é salvo: depois de reiniciar, conta de novo). */
    private final Map<UUID, Long> since = new HashMap<>();
    private final Map<UUID, Integer> lastPlaced = new HashMap<>();

    public CampMover(MinecraftServer server, WorldSim sim, BudgetScheduler scheduler) {
        this.server = server;
        this.sim = sim;
        scheduler.register("livingworld:camp_mover", 20 * 60, 23, (now, budget) -> { check(now); return true; });
    }

    void check(long now) {
        for (Settlement s : sim.communities().settlements()) {
            if (s.abandoned() || s.residentList().isEmpty()) { forget(s.id()); continue; }
            boolean anyDone = false;
            int placed = 0;
            for (Building b : s.buildings()) {
                if (b.stage() == Building.Stage.DONE) anyDone = true;
                placed += b.placed();
            }
            if (anyDone || placed >= MIN_PLACED) { forget(s.id()); continue; }
            Integer prev = lastPlaced.put(s.id(), placed);
            if (prev == null || placed > prev) since.put(s.id(), now);
            long from = since.getOrDefault(s.id(), now);
            if (now - from < STUCK_TICKS) continue;
            if (move(s, now)) return; // um por vez
        }
    }

    private void forget(UUID id) { since.remove(id); lastPlaced.remove(id); }

    /** Procura lugar e muda o grupo; true se mudou. */
    public boolean move(Settlement s, long now) {
        ServerLevel level = server.getLevel(DimensionKeys.levelKey(s.center().dimension()));
        if (level == null) return false;
        for (int i = 0; i < TRIES; i++) {
            double a = random.nextDouble() * Math.PI * 2, d = 32 + random.nextDouble() * 64;
            int x = (int) Math.floor(s.center().x() + Math.cos(a) * d), z = (int) Math.floor(s.center().z() + Math.sin(a) * d);
            BlockPos col = new BlockPos(x, 0, z);
            if (!level.hasChunk(x >> 4, z >> 4)) continue;
            if (Founder.terrainWhyNot(level, col).isPresent()) continue;
            if (tooCloseToOthers(s, x, z)) continue;
            BlockPos ground = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            Location at = DimensionKeys.location(level, Vec3.atBottomCenterOf(ground));
            Optional<Settlement> moved = Founding.relocate(sim, s, at, now);
            if (moved.isEmpty()) return false;
            forget(s.id());
            LivingWorld.LOG.info("Living World: {} não tinha espaço para construir e se mudou para {}", s.name(), at);
            LweServer.get().flatMap(LweServer::surveyor).ifPresent(sv -> sv.requestNow(moved.get()));
            LweServer.get().ifPresent(LweServer::markDirty);
            return true;
        }
        return false;
    }

    private boolean tooCloseToOthers(Settlement self, int x, int z) {
        for (Settlement o : sim.communities().settlements()) {
            if (o == self) continue;
            double dx = o.center().x() - x, dz = o.center().z() - z;
            if (dx * dx + dz * dz < 64.0 * 64.0) return true;
        }
        return false;
    }
}
