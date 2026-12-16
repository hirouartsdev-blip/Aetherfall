package dev.aetherfall.lwe.combat.site;

import dev.aetherfall.lwe.sim.combat.GateTactics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;

/**
 * Registro das defesas de cada povoado (combinado com a parte das construções em 2026-12-16): quem constrói chama
 * {@link #register} quando um trecho de muralha, portão ou torre fica pronto e de novo quando muda (cresce, quebra,
 * conserta, abre, fecha); o combate só lê. Não vai no save: quem constrói registra de novo ao carregar. Sem nada
 * registrado, o combate usa o terreno (morros, telhados).
 *
 * <p>O combate pede para fechar os portões quando o inimigo chega ({@link #requestClose}); quem constrói escuta com
 * {@link #addCloseListener}, fecha e atualiza o estado no registro.
 */
public final class DefenseSites {
    private static final Map<UUID, DefenseSite> SITES = new ConcurrentHashMap<>();
    private static final List<BiConsumer<UUID, Boolean>> CLOSE_LISTENERS = new CopyOnWriteArrayList<>();
    private static final List<BiConsumer<UUID, String>> BROKEN_LISTENERS = new CopyOnWriteArrayList<>();

    private DefenseSites() {}

    /** Registra (ou troca) as defesas do povoado. */
    public static void register(UUID settlement, DefenseSite site) {
        SITES.put(settlement, site);
    }

    public static void unregister(UUID settlement) {
        SITES.remove(settlement);
    }

    /** As defesas registradas neste mundo (dimensão). */
    public static List<DefenseSite> sites(ServerLevel level) {
        List<DefenseSite> out = new ArrayList<>();
        for (DefenseSite s : SITES.values()) if (s.dimension().equals(level.dimension())) out.add(s);
        return out;
    }

    /** O combate pede para fechar ({@code true}) ou deixa abrir de novo ({@code false}) os portões do povoado. */
    public static void requestClose(UUID settlement, boolean close) {
        for (BiConsumer<UUID, Boolean> l : CLOSE_LISTENERS) l.accept(settlement, close);
    }

    /** Quem constrói escuta os pedidos de fechar/abrir. */
    public static void addCloseListener(BiConsumer<UUID, Boolean> listener) {
        CLOSE_LISTENERS.add(listener);
    }

    public static void removeCloseListener(BiConsumer<UUID, Boolean> listener) {
        CLOSE_LISTENERS.remove(listener);
    }

    /**
     * Os inimigos quebraram o portão {@code gateId} do povoado. Portão de blocos comuns: o combate já tirou os blocos
     * (a vila repõe pela obra). Portão do Create: os blocos ficam; quem constrói decide o que fazer e atualiza o estado.
     */
    public static void notifyBroken(UUID settlement, String gateId) {
        for (BiConsumer<UUID, String> l : BROKEN_LISTENERS) l.accept(settlement, gateId);
    }

    public static void addBrokenListener(BiConsumer<UUID, String> listener) {
        BROKEN_LISTENERS.add(listener);
    }

    public static void removeBrokenListener(BiConsumer<UUID, String> listener) {
        BROKEN_LISTENERS.remove(listener);
    }

    /** Estado do portão agora: o que quem construiu disser, ou pelos blocos (aberto, fechado, faltando). */
    public static GateTactics.State state(ServerLevel level, GateInfo g) {
        if (g.state() != null) return g.state();
        int missing = 0, open = 0;
        for (BlockPos p : g.blocks()) {
            var s = level.getBlockState(p);
            if (s.isAir() || s.canBeReplaced()) missing++;
            else if (s.hasProperty(BlockStateProperties.OPEN) && s.getValue(BlockStateProperties.OPEN)) open++;
        }
        return GateTactics.state(g.blocks().size(), missing, open);
    }

    /** Lugares para atirar do alto a até {@code radius} blocos (na horizontal): ameias e topos de torre. */
    public static List<BlockPos> firingSpotsNear(ServerLevel level, BlockPos center, int radius) {
        List<BlockPos> out = new ArrayList<>();
        long r2 = (long) radius * radius;
        for (DefenseSite s : sites(level)) {
            for (DefenseSite.FiringSpot f : s.firingSpots()) if (near(f.stand(), center, r2)) out.add(f.stand());
            for (BlockPos t : s.towerTops()) if (near(t, center, r2)) out.add(t);
        }
        return out;
    }

    /** {@code pos} é lugar de tiro registrado (ameia ou topo de torre). */
    public static boolean isFiringSpot(ServerLevel level, BlockPos pos) {
        for (DefenseSite s : sites(level)) {
            for (DefenseSite.FiringSpot f : s.firingSpots()) if (f.stand().equals(pos)) return true;
            if (s.towerTops().contains(pos)) return true;
        }
        return false;
    }

    private static boolean near(BlockPos p, BlockPos c, long r2) {
        long dx = p.getX() - c.getX(), dz = p.getZ() - c.getZ();
        return dx * dx + dz * dz <= r2;
    }
}
