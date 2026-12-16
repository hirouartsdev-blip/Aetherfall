package dev.aetherfall.lwe.combat.site;

import dev.aetherfall.lwe.sim.combat.GateTactics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Onde as construções de defesa dizem ao combate o que existe: lugares de tiro (ameias da passarela do muro, topo das
 * torres) e portões. Quem constrói (outra parte do mod) registra cada construção pronta; o combate só lê. Não vai no
 * save: quem constrói registra de novo ao carregar. Sem nada registrado, o combate usa o terreno (morros, telhados).
 */
public final class DefenseSites {
    /** Lugar de tiro: onde o atirador fica em pé ({@code stand}) e para onde é "fora" do muro. */
    public record FiringSpot(BlockPos stand, Direction outward) {}

    /**
     * Portão: {@code center} é o bloco do chão no meio do vão (onde se pisa), {@code outward} aponta para fora da vila,
     * {@code width} é a largura do vão e {@code blocks} são os blocos do portão (porta, portão de cerca, grade). Os
     * inimigos só quebram esses blocos. {@code stateOverride}: para portão que não é de blocos comuns (Create), quem
     * constrói diz o estado.
     */
    public record Gate(String id, BlockPos center, Direction outward, int width, List<BlockPos> blocks,
                       @org.jetbrains.annotations.Nullable java.util.function.Supplier<GateTactics.State> stateOverride) {
        public Gate(String id, BlockPos center, Direction outward, int width, List<BlockPos> blocks) {
            this(id, center, outward, width, blocks, null);
        }
    }

    /** Construção de defesa de um povoado (uma muralha, uma torre...). */
    public record Site(UUID settlement, List<FiringSpot> firing, List<Gate> gates) {
        public Site(UUID settlement, List<FiringSpot> firing) {
            this(settlement, firing, List.of());
        }
    }

    private static final Map<ServerLevel, Map<String, Site>> SITES = new WeakHashMap<>();

    private DefenseSites() {}

    /** Registra (ou troca) a construção {@code key} do povoado. */
    public static synchronized void register(ServerLevel level, String key, Site site) {
        SITES.computeIfAbsent(level, l -> new ConcurrentHashMap<>()).put(key, site);
    }

    public static synchronized void unregister(ServerLevel level, String key) {
        var m = SITES.get(level);
        if (m != null) m.remove(key);
    }

    /** Lugares de tiro a até {@code radius} blocos (na horizontal) de {@code center}. */
    public static synchronized List<FiringSpot> firingSpotsNear(ServerLevel level, BlockPos center, int radius) {
        List<FiringSpot> out = new ArrayList<>();
        var m = SITES.get(level);
        if (m == null) return out;
        long r2 = (long) radius * radius;
        for (Site s : m.values())
            for (FiringSpot f : s.firing()) {
                long dx = f.stand().getX() - center.getX(), dz = f.stand().getZ() - center.getZ();
                if (dx * dx + dz * dz <= r2) out.add(f);
            }
        return out;
    }

    /** Todas as construções registradas neste mundo. */
    public static synchronized List<Site> sites(ServerLevel level) {
        var m = SITES.get(level);
        return m == null ? List.of() : List.copyOf(m.values());
    }

    /** Estado do portão agora: pelos blocos (aberto, fechado, faltando) ou pelo que quem construiu disser. */
    public static GateTactics.State state(ServerLevel level, Gate g) {
        if (g.stateOverride() != null) return g.stateOverride().get();
        int missing = 0, open = 0;
        for (BlockPos p : g.blocks()) {
            var s = level.getBlockState(p);
            if (s.isAir() || s.canBeReplaced()) missing++;
            else if (s.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN)
                    && s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN)) open++;
        }
        return GateTactics.state(g.blocks().size(), missing, open);
    }

    /** {@code pos} é um lugar de tiro registrado. */
    public static synchronized boolean isFiringSpot(ServerLevel level, BlockPos pos) {
        var m = SITES.get(level);
        if (m == null) return false;
        for (Site s : m.values()) for (FiringSpot f : s.firing()) if (f.stand().equals(pos)) return true;
        return false;
    }
}
