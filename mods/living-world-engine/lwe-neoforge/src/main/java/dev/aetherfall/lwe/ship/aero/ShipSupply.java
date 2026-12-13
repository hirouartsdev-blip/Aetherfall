package dev.aetherfall.lwe.ship.aero;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

/**
 * Reabastecimento: carvão, balas e material de reparo saem do estoque de uma vila da mesma facção da nave.
 *
 * <ul>
 *   <li>Quando algo está acabando (e não há combate), o capitão leva a nave até a vila amiga mais perto, para em cima
 *       dela e a tripulação carrega aos poucos. Acabando a carga, a nave volta para a rota que tinha.</li>
 *   <li>Parada perto de uma vila amiga e sem ordem, ela completa o que falta sem ninguém pedir.</li>
 *   <li>Nada aparece do nada: o que entra na nave sai do estoque da vila (com lançamento no livro-caixa). Se a vila não
 *       tem, a nave leva o que houver e só tenta de novo depois de um tempo.</li>
 * </ul>
 *
 * Conversões (o que as vilas já juntam): 1 carvão (ou carvão vegetal) = 1 carvão a bordo; 2 pedregulhos = 1 bala de
 * pedra; 1 tora = 4 de material de reparo, 1 tábua = 1.
 */
public final class ShipSupply {
    /** Quanto a nave leva no máximo. */
    static final int COAL_CAP = 16, AMMO_CAP = 24, REPAIR_CAP = 32;
    /** Abaixo disto vai reabastecer. */
    static final int COAL_LOW = 2, AMMO_LOW = 4, REPAIR_LOW = 4;
    /** Até onde procura uma vila amiga (blocos, no plano). */
    static final double SEARCH = 2000;
    /** Perto assim do centro da vila (no plano) já dá para carregar. */
    static final double DOCK = 28;
    /** Parada a até esta distância de uma vila amiga, completa a carga sozinha. */
    static final double TOP_OFF = 64;
    /** Altura acima do centro da vila onde a nave para para carregar. */
    static final double HOVER = 22;
    /** Um lote de carga a cada tantos ticks (a tripulação levando caixas pela corda/escada). */
    static final int BATCH_TICKS = 20;
    /** Sem estoque na vila: espera tanto antes de tentar de novo (5 min). */
    static final int RETRY_TICKS = 6000;

    private static final Key COAL = new Key("minecraft", "coal"), CHARCOAL = new Key("minecraft", "charcoal"),
            COBBLE = new Key("minecraft", "cobblestone");

    /** Estado do reabastecimento de uma nave (salvo junto com ela). */
    public static final class State {
        /** Vila para onde vai (ou onde está carregando). */
        @Nullable UUID port;
        /** Ponto acima da vila para onde o capitão foi mandado. */
        @Nullable Vec3 goal;
        /** Rota para retomar depois de carregar (nulo: ficar parado onde estava). */
        @Nullable Vec3 back;
        boolean active, loading;
        long lastBatch, nextTry;
        /** Pedra que sobrou de uma bala (2 pedregulhos por bala). */
        int cobbleChange;
        /** Última notícia (mostrada no info). */
        String last = "";

        void save(CompoundTag t) {
            CompoundTag s = new CompoundTag();
            if (port != null) s.putUUID("port", port);
            putVec(s, "goal", goal);
            putVec(s, "back", back);
            s.putBoolean("active", active);
            s.putBoolean("loading", loading);
            s.putLong("next_try", nextTry);
            s.putInt("cobble", cobbleChange);
            s.putString("last", last);
            t.put("supply", s);
        }

        void load(CompoundTag t) {
            if (!t.contains("supply")) return;
            CompoundTag s = t.getCompound("supply");
            port = s.hasUUID("port") ? s.getUUID("port") : null;
            goal = getVec(s, "goal");
            back = getVec(s, "back");
            active = s.getBoolean("active");
            loading = s.getBoolean("loading");
            nextTry = s.getLong("next_try");
            cobbleChange = s.getInt("cobble");
            last = s.getString("last");
        }

        private static void putVec(CompoundTag t, String k, @Nullable Vec3 v) {
            if (v == null) return;
            t.putDouble(k + "x", v.x);
            t.putDouble(k + "y", v.y);
            t.putDouble(k + "z", v.z);
        }

        @Nullable
        private static Vec3 getVec(CompoundTag t, String k) {
            return t.contains(k + "x") ? new Vec3(t.getDouble(k + "x"), t.getDouble(k + "y"), t.getDouble(k + "z")) : null;
        }
    }

    private ShipSupply() {}

    /** O que está acabando (vazio: nada). */
    static String lacking(AeroShip ship) {
        StringBuilder b = new StringBuilder();
        if (ship.coal <= COAL_LOW) b.append("carvão ");
        if (!ship.cannons.isEmpty() && ship.ammo <= AMMO_LOW) b.append("balas ");
        if (ship.repairStock <= REPAIR_LOW) b.append("material ");
        return b.toString().trim();
    }

    static boolean full(AeroShip ship) {
        return ship.coal >= COAL_CAP && (ship.cannons.isEmpty() || ship.ammo >= AMMO_CAP) && ship.repairStock >= REPAIR_CAP;
    }

    /**
     * Chamado com o capitão no timão, antes de ele pilotar. Pode trocar o destino da nave (ir para a vila, voltar
     * para a rota). {@code faction} é a facção do capitão.
     */
    static void tick(ServerLevel level, AeroShip ship, SubLevelAccess body, WorldSim sim, Optional<Key> faction, long now) {
        State st = ship.supply;
        var p = body.logicalPose().position();
        boolean combat = now < ship.alarmUntil || ship.resume != null;
        if (st.active) {
            if (combat) return; // o combate guarda a rota (que agora é a vila) e volta para ela quando acabar
            Settlement port = st.port == null ? null : sim.communities().settlement(st.port).orElse(null);
            if (port == null) {
                finish(ship, "a vila sumiu");
                return;
            }
            // Alguém deu outra ordem (comando, tática): larga o reabastecimento e obedece.
            if (ship.target != null && st.goal != null && ship.target.distanceToSqr(st.goal) > 1) {
                st.active = st.loading = false;
                st.last = "reabastecimento cancelado por outra ordem";
                AeroShips.dirty();
                return;
            }
            double d = flat(p.x(), p.z(), port);
            if (!st.loading) {
                if (d <= DOCK) {
                    st.loading = true;
                    st.lastBatch = now;
                    ship.target = null; // fica parada em cima da vila enquanto carrega
                    ship.holdY = Math.max(p.y(), port.center().y() + HOVER);
                    st.last = "carregando em " + port.name();
                    LivingWorld.LOG.info("Living World: nave {} carregando em {}", ship.id, port.name());
                    AeroShips.dirty();
                } else if (ship.target == null) {
                    ship.target = st.goal; // chegou "perto" mas não o bastante: mais um pouco
                }
                return;
            }
            if (now - st.lastBatch < BATCH_TICKS) return;
            st.lastBatch = now;
            int moved = batch(sim, port, ship, st, now);
            if (full(ship)) finish(ship, "carga completa em " + port.name());
            else if (moved == 0) {
                st.nextTry = now + RETRY_TICKS;
                finish(ship, port.name() + " sem estoque (" + lacking(ship) + ")");
            }
            return;
        }
        if (combat || faction.isEmpty() || now < st.nextTry) return;
        String low = lacking(ship);
        Key dim = DimensionKeys.dimension(level);
        if (!low.isEmpty()) {
            Settlement port = nearestFriendly(sim, faction.get(), dim, p.x(), p.z(), SEARCH);
            if (port == null) {
                st.nextTry = now + RETRY_TICKS;
                st.last = "falta " + low + ", sem vila amiga por perto";
                return;
            }
            start(ship, st, port, p.x(), p.y(), p.z(), true);
            st.last = "falta " + low + ": indo reabastecer em " + port.name();
            LivingWorld.LOG.info("Living World: nave {}: falta {}, indo reabastecer em {}", ship.id, low, port.name());
            return;
        }
        // Parada perto de uma vila amiga: completa o que falta.
        if (ship.target == null && !full(ship)) {
            Settlement port = nearestFriendly(sim, faction.get(), dim, p.x(), p.z(), TOP_OFF);
            if (port != null && hasAnything(port)) start(ship, st, port, p.x(), p.y(), p.z(), false);
        }
    }

    private static void start(AeroShip ship, State st, Settlement port, double x, double y, double z, boolean keepRoute) {
        st.active = true;
        st.loading = false;
        st.port = port.id();
        st.goal = new Vec3(port.center().x(), Math.max(y, port.center().y() + HOVER), port.center().z());
        // Sem rota: depois de carregar, fica parada em cima da vila (é onde estava, ou perto).
        st.back = keepRoute ? ship.target : null;
        ship.target = st.goal;
        ship.climb = 0;
        AeroShips.dirty();
    }

    private static void finish(AeroShip ship, String why) {
        State st = ship.supply;
        st.active = st.loading = false;
        st.last = why;
        if (st.back != null) ship.target = st.back;
        st.back = null;
        st.goal = null;
        LivingWorld.LOG.info("Living World: nave {}: {}", ship.id, why);
        AeroShips.dirty();
    }

    /** Um lote de carga: um pouco de cada coisa que falta. Devolve quantas unidades entraram na nave. */
    private static int batch(WorldSim sim, Settlement port, AeroShip ship, State st, long now) {
        int moved = 0;
        if (ship.coal < COAL_CAP) {
            int want = Math.min(2, COAL_CAP - ship.coal);
            int got = sim.stockOut(port, COAL, want, StockReason.WITHDRAWN, now);
            if (got < want) got += sim.stockOut(port, CHARCOAL, want - got, StockReason.WITHDRAWN, now);
            ship.coal += got;
            moved += got;
        }
        if (!ship.cannons.isEmpty() && ship.ammo < AMMO_CAP) {
            int want = Math.min(2, AMMO_CAP - ship.ammo);
            int need = Math.max(0, want * 2 - st.cobbleChange);
            int got = sim.stockOut(port, COBBLE, need, StockReason.WITHDRAWN, now) + st.cobbleChange;
            int balls = got / 2;
            st.cobbleChange = got - balls * 2;
            ship.ammo += balls;
            moved += balls;
        }
        if (ship.repairStock < REPAIR_CAP) {
            int room = REPAIR_CAP - ship.repairStock;
            Key log = port.stockpile().first(k -> k.path().endsWith("_log"));
            if (log != null && room >= 4) {
                int logs = sim.stockOut(port, log, Math.min(2, room / 4), StockReason.WITHDRAWN, now);
                ship.repairStock += logs * 4;
                moved += logs * 4;
            } else {
                Key planks = port.stockpile().first(k -> k.path().endsWith("_planks"));
                if (planks != null) {
                    int n = sim.stockOut(port, planks, Math.min(4, room), StockReason.WITHDRAWN, now);
                    ship.repairStock += n;
                    moved += n;
                }
            }
        }
        if (moved > 0) {
            LweServer.get().ifPresent(LweServer::markDirty);
            AeroShips.dirty();
        }
        return moved;
    }

    private static boolean hasAnything(Settlement s) {
        var inv = s.stockpile();
        return inv.count(COAL) + inv.count(CHARCOAL) + inv.count(COBBLE) > 0
                || inv.first(k -> k.path().endsWith("_log") || k.path().endsWith("_planks")) != null;
    }

    @Nullable
    static Settlement nearestFriendly(WorldSim sim, Key faction, Key dim, double x, double z, double max) {
        Settlement best = null;
        double bestD = max;
        for (Settlement s : sim.communities().settlements()) {
            if (!s.faction().map(faction::equals).orElse(false)) continue;
            if (!s.center().dimension().equals(dim)) continue;
            double d = flat(x, z, s);
            if (d < bestD) {
                bestD = d;
                best = s;
            }
        }
        return best;
    }

    private static double flat(double x, double z, Settlement s) {
        double dx = s.center().x() - x, dz = s.center().z() - z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** Pedido por comando: vai reabastecer agora (na vila amiga mais perto), mesmo sem estar faltando. */
    static String order(ServerLevel level, AeroShip ship, WorldSim sim, Optional<Key> faction, Vec3 pos) {
        if (faction.isEmpty()) return "a tripulação não tem facção";
        Settlement port = nearestFriendly(sim, faction.get(), DimensionKeys.dimension(level), pos.x, pos.z, SEARCH);
        if (port == null) return "nenhuma vila de " + faction.get() + " a menos de " + (int) SEARCH + " blocos";
        ship.supply.nextTry = 0;
        start(ship, ship.supply, port, pos.x, pos.y, pos.z, true);
        ship.supply.last = "indo reabastecer em " + port.name();
        return ship.supply.last;
    }

    /** Uma linha para o info. */
    static String describe(AeroShip ship) {
        return ship.supply.last.isEmpty() ? "" : " · abastecimento: " + ship.supply.last;
    }
}
