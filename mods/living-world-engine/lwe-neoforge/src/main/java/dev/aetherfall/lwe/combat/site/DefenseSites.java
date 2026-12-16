package dev.aetherfall.lwe.combat.site;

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

    /** Construção de defesa de um povoado (uma muralha, uma torre...). */
    public record Site(UUID settlement, List<FiringSpot> firing) {}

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

    /** {@code pos} é um lugar de tiro registrado. */
    public static synchronized boolean isFiringSpot(ServerLevel level, BlockPos pos) {
        var m = SITES.get(level);
        if (m == null) return false;
        for (Site s : m.values()) for (FiringSpot f : s.firing()) if (f.stand().equals(pos)) return true;
        return false;
    }
}
