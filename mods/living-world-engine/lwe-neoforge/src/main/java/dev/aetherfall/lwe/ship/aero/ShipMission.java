package dev.aetherfall.lwe.ship.aero;

import dev.aetherfall.lwe.LivingWorld;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * O serviço de uma nave: patrulha (roda entre os pontos sem parar), cargueiro (leva carga de uma base a outra, descarrega
 * pela corda e volta) ou transporte (leva passageiros de uma cidade a outra; eles descem pela corda e ficam lá). Escolta
 * é à parte: a nave acompanha outra ({@link AeroShip#escortOf}).
 *
 * <p>O capitão continua pilotando sozinho: a missão só escolhe o próximo destino. Em combate a missão espera (o
 * capitão guarda a rota em {@code resume} e volta a ela depois).
 */
public final class ShipMission {
    public enum Kind { PATROL, CARGO, TRANSPORT, TRADE, RAID }

    /** Quanto tempo a nave fica parada num ponto de carga antes de chamar a tripulação de volta (ticks). */
    static final int DOCK_TICKS = 20 * 120;
    /** O mercador fica mais tempo em cada vila (ticks), baixo, para quem quiser comprar. */
    static final int TRADE_TICKS = 20 * 90;
    /** Altura em que o mercador paira sobre o chão da vila. */
    static final int TRADE_HOVER = 10;
    /** Distância a que a escolta voa da nave que acompanha. */
    // 14 era menos que a largura de dois balões: a escolta encostava na líder e as duas ficavam engatadas no ar.
    static final double ESCORT_GAP = 34;
    /** Quanto tempo a nave atacante fica rondando a vila inimiga (ticks). */
    static final int RAID_TICKS = 20 * 120;

    public Kind kind;
    public final List<Vec3> stops = new ArrayList<>();
    /** Índice do ponto para onde a nave está indo. */
    public int leg;
    /** Caixas de carga a bordo (cargueiro). */
    public int cargo;
    /** Passageiros a bordo (transporte); estão também na tripulação, para ter corpo no convés. */
    public final List<UUID> passengers = new ArrayList<>();
    /** Viagens completadas (chegadas a um ponto final, ou voltas da patrulha). */
    public int trips;
    /** Parada no ponto: até quando (tick do jogo); -1 voando. */
    long dockUntil = -1;
    /** Altura em que o mercador paira na vila (NaN fora da parada). */
    double lowY = Double.NaN;
    /** Quanto o alvo de altura do mercador desce por segundo, chegando na vila. */
    static final double TRADE_SINK = 1.0;
    /** Já mandou descer pela corda nesta parada. */
    boolean unloading;
    /** Descidas que falharam nesta parada (transporte); transitório. */
    transient int lowerTries;
    /** Mercador indo para a feira de uma vila amiga: fica lá até este tick (fim da feira) e depois volta para casa. 0 = não. */
    public long fairUntil;

    ShipMission(Kind kind) {
        this.kind = kind;
    }

    /** O último ponto da ida (cargueiro e transporte vão e voltam; a patrulha roda). */
    boolean finalStop(int i) {
        return switch (kind) {
            case PATROL -> i == 0;
            case RAID -> i == 1;
            case TRADE -> true; // cada vila é uma chegada
            default -> i == stops.size() - 1 || i == 0;
        };
    }

    double legLength(int from, int to) {
        Vec3 a = stops.get(Math.floorMod(from, stops.size())), b = stops.get(Math.floorMod(to, stops.size()));
        return Math.hypot(a.x - b.x, a.z - b.z);
    }

    /** Distância que falta voar até a próxima chegada que conta (o fim da ida, ou a volta inteira da patrulha). */
    double tripLength() {
        if (stops.size() < 2) return 0;
        if (kind == Kind.PATROL) {
            double d = 0;
            for (int i = 0; i < stops.size(); i++) d += legLength(i, i + 1);
            return d;
        }
        return dockUntil >= 0 ? legLength(leg, leg + 1) : legLength(leg - 1, leg);
    }

    /** Para onde vai a próxima viagem (parada num ponto, é o seguinte). */
    Vec3 nextStop() {
        return stops.get(dockUntil >= 0 ? (leg + 1) % stops.size() : leg);
    }

    String describe() {
        if (stops.isEmpty()) return kind.name().toLowerCase(Locale.ROOT);
        Vec3 t = stops.get(leg);
        String what = switch (kind) {
            case PATROL -> "patrulha";
            case CARGO -> "cargueiro, " + cargo + " caixas";
            case TRANSPORT -> "transporte, " + passengers.size() + " passageiros";
            case TRADE -> "mercador, " + cargo + " caixas de mercadoria";
            case RAID -> leg == 1 ? "ataque" : "voltando do ataque";
        };
        return String.format(Locale.ROOT, "%s → ponto %d/%d (%.0f %.0f)%s%s", what, leg + 1, stops.size(), t.x, t.z,
                dockUntil >= 0 ? " · parada no ponto" : "", trips > 0 ? " · " + trips + " viagens" : "");
    }

    // ------------------------------------------------------------------ tick

    /** Uma vez por segundo, para cada nave tripulada e carregada. */
    /** Lugar escolhido para parar no ponto {@link #plannedLeg} (transitório: refeito depois de reiniciar). */
    transient int plannedLeg = -1;
    transient Vec3 spot;

    static void tick(ServerLevel level, AeroShip ship, long now) {
        if (ship.supply.active) return; // reabastecendo (ShipSupply): a missão espera e volta à rota depois
        if (ship.escortOf >= 0) escort(level, ship);
        ShipMission m = ship.mission;
        if (m == null || m.stops.isEmpty()) return;
        if (ship.resume != null) return; // em combate: o capitão volta à rota quando acabar
        SubLevelAccess body = AeroShips.body(level, ship).orElse(null);
        if (body == null) return;
        var p = body.logicalPose().position();
        Vec3 pos = new Vec3(p.x(), p.y(), p.z());
        Vec3 stop = m.stops.get(m.leg);
        double dist = Math.hypot(stop.x - pos.x, stop.z - pos.z);

        if (m.dockUntil >= 0) {
            if (m.kind == Kind.RAID) { // rondando a vila inimiga: o vigia aponta os alvos, o capitão briga
                if (now < m.dockUntil) {
                    // Roda devagar em volta do centro, para a luneta ver a vila toda.
                    double a = (now % 1200) / 1200.0 * Math.PI * 2;
                    Vec3 c = m.stops.get(1);
                    Vec3 want = new Vec3(c.x + Math.cos(a) * 28, c.y, c.z + Math.sin(a) * 28);
                    if (ship.target == null || ship.target.distanceToSqr(want) > 100) { ship.target = want; AeroShips.dirty(); }
                    return;
                }
                LivingWorld.LOG.info("Living World: nave {} termina o ataque e volta para casa", ship.id);
                m.dockUntil = -1;
                advance(ship, m);
                AeroShips.dirty();
                return;
            }
            dock(level, ship, m, now);
            return;
        }
        if (ShipRope.phase(ship) != ShipRope.Phase.STOWED) {
            // Corda ainda de uma ordem anterior: ninguém sai daqui com gente pendurada ou em terra.
            if (ship.target != null) { ship.target = null; AeroShips.dirty(); }
            return;
        }
        // Parada com pouso (carga, passageiros, mercador): perto dela o capitão escolhe um lugar com o casco livre
        // embaixo e vai descendo em rampa até lá (ShipApproach).
        Vec3 aim = stop;
        if (m.kind != Kind.PATROL && m.kind != Kind.RAID) {
            if (m.plannedLeg != m.leg && dist < ShipApproach.PLAN_RANGE) {
                Vec3 sp = ShipApproach.landingSpot(level, ship, body, stop.x, stop.z, 32);
                if (sp != null) {
                    m.spot = sp;
                    m.plannedLeg = m.leg;
                    LivingWorld.LOG.info("Living World: nave {} vai parar em {} {} {} (ponto {})", ship.id, (int) sp.x, (int) sp.y, (int) sp.z, m.leg + 1);
                }
            }
            if (m.plannedLeg == m.leg && m.spot != null) {
                aim = m.spot;
                ship.landTarget = aim;
                dist = Math.hypot(aim.x - pos.x, aim.z - pos.z);
            }
        }
        if (dist <= ShipCrew.ARRIVE + 4) {
            arrive(level, ship, m, now);
            return;
        }
        if (ship.target == null || ship.target.distanceToSqr(aim) > 1) {
            ship.target = aim;
            ship.manualHelm = Float.NaN;
            AeroShips.dirty();
        }
    }

    /** Parada do mercador: na feira, a tarde inteira (até o fim dela); nas outras paradas, o tempo de sempre. */
    private static long fairDock(ShipMission m, int here, long now) {
        if (m.fairUntil > 0 && here == 1) return Math.max(now + TRADE_TICKS, m.fairUntil);
        return now + TRADE_TICKS;
    }

    private static void arrive(ServerLevel level, AeroShip ship, ShipMission m, long now) {
        int here = m.leg;
        LivingWorld.LOG.info("Living World: nave {} chegou ao ponto {} ({})", ship.id, here + 1, m.kind);
        if (m.finalStop(here)) {
            m.trips++;
            ShipContract.arrived(level, ship, here);
        }
        boolean stopsHere = m.kind != Kind.PATROL;
        boolean rope = ship.winch != null && ship.hook != null;
        if (m.kind == Kind.RAID) {
            if (here == 1) {
                LivingWorld.LOG.info("Living World: nave {} chegou na vila inimiga e começa o ataque", ship.id);
                m.dockUntil = now + RAID_TICKS;
            } else {
                // De volta em casa: acabou essa ordem; o diretor escolhe a próxima (o abastecimento completa o que faltar).
                LivingWorld.LOG.info("Living World: nave {} voltou do ataque", ship.id);
                ship.mission = null;
                ship.target = null;
            }
            AeroShips.dirty();
            return;
        }
        // Vila inimiga: ninguém desce para descarregar, comerciar ou abastecer lá (só se vai para atacar).
        dev.aetherfall.lwe.sim.settlement.Settlement foe = ShipDirector.hostileAt(level, ship, m.stops.get(here));
        if (foe != null) {
            LivingWorld.LOG.info("Living World: nave {}: {} é vila inimiga; não desce lá, segue viagem", ship.id, foe.name());
            advance(ship, m);
            AeroShips.dirty();
            return;
        }
        // Mercador da feira de volta em casa: acabou a viagem; o diretor escolhe a próxima ordem.
        if (m.kind == Kind.TRADE && m.fairUntil > 0 && here == 0 && m.trips > 1) {
            LivingWorld.LOG.info("Living World: nave {} voltou da feira", ship.id);
            ship.mission = null;
            ship.target = null;
            AeroShips.dirty();
            return;
        }
        if (m.kind == Kind.TRADE && rope) {
            // Mercador com corda: a nave desce devagar e amarra, o mercador desce para vender em terra.
            m.dockUntil = fairDock(m, here, now);
            m.unloading = false;
            if (here == 0) m.cargo = ShipTrade.STOCK;
            ship.target = null;
            ShipTrade.arrived(level, ship);
        } else if (m.kind == Kind.TRADE) {
            // Mercador sem corda: desce até pairar baixo sobre a vila, abre a venda e espera os fregueses.
            m.dockUntil = fairDock(m, here, now);
            m.unloading = true;
            if (here == 0) m.cargo = ShipTrade.STOCK; // reabastece na base
            ship.target = null;
            AeroShips.body(level, ship).ifPresent(b -> {
                var p = b.logicalPose().position();
                int ground = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(p.x()), (int) Math.floor(p.z()));
                m.lowY = ground + TRADE_HOVER;
            });
            ShipTrade.arrived(level, ship);
        } else if (stopsHere) {
            // Carga e passageiros: a nave para, desce gente pela corda e espera um pouco.
            m.dockUntil = now + DOCK_TICKS;
            m.unloading = false;
            ship.target = null;
        } else {
            advance(ship, m);
        }
        AeroShips.dirty();
    }

    private static void dock(ServerLevel level, AeroShip ship, ShipMission m, long now) {
        if (m.kind == Kind.TRADE && !(ship.winch != null && ship.hook != null)) {
            // Desce devagar até pairar baixo: num mergulho rápido, quem está no convés perde o pé e cai.
            if (!Double.isNaN(m.lowY)) AeroShips.body(level, ship).ifPresent(b -> {
                double y = b.logicalPose().position().y();
                ship.holdY = Math.max(m.lowY, Math.min(Double.isNaN(ship.holdY) ? y : ship.holdY, y - TRADE_SINK));
            });
            if (now < m.dockUntil) return;
            m.lowY = Double.NaN;
            m.dockUntil = -1;
            ShipTrade.leaving(level, ship);
            advance(ship, m);
            AeroShips.dirty();
            return;
        }
        boolean hasRope = ship.winch != null && ship.hook != null;
        boolean destination = m.leg != 0;
        if (!m.unloading) {
            m.unloading = true;
            if (m.kind == Kind.CARGO) {
                if (destination) {
                    LivingWorld.LOG.info("Living World: nave {} entregou {} caixas", ship.id, m.cargo);
                    m.cargo = 0;
                } else {
                    m.cargo = 12;
                }
            }
            if (hasRope) {
                List<UUID> first = m.kind == Kind.TRANSPORT && destination ? List.copyOf(m.passengers) : List.of();
                // Mercador: só ele desce (no gancho); carga e passageiros: mais dois para ajudar em terra.
                int count = m.kind == Kind.TRADE ? 1 : Math.max(2, first.size() + 2);
                String r = ShipRope.disembark(level, ship, count, first);
                LivingWorld.LOG.info("Living World: nave {} no ponto: {}", ship.id, r);
            }
            AeroShips.dirty();
            return;
        }
        ShipRope.Phase ph = ShipRope.phase(ship);
        // A corda ainda está descendo (ou ainda tem gente descendo por ela): a estadia inteira só conta depois que
        // todos chegaram em terra, mesmo que o prazo já tenha passado enquanto a nave ancorava.
        int stayTicks = m.kind == Kind.TRADE ? TRADE_TICKS : DOCK_TICKS;
        if (!ShipRope.recalling(ship) && (ph != ShipRope.Phase.MOORED && ph != ShipRope.Phase.STOWED || ShipRope.descending(ship))) {
            m.dockUntil = Math.max(m.dockUntil, now + stayTicks);
            return;
        }
        if (now < m.dockUntil) return;
        if (ph == ShipRope.Phase.MOORED && !ShipRope.recalling(ship)) {
            // Passageiros que desceram no destino ficam; os outros (e a tripulação) voltam.
            Set<UUID> stay = new HashSet<>();
            if (m.kind == Kind.TRANSPORT && destination)
                for (UUID id : m.passengers) if (ShipRope.ashore(ship).contains(id)) stay.add(id);
            LivingWorld.LOG.info("Living World: nave {} chama a tripulação de volta ({} ficam): {}", ship.id, stay.size(),
                    ShipRope.embark(level, ship, stay));
            m.passengers.removeAll(stay);
            var simNow = dev.aetherfall.lwe.core.LweServer.get().flatMap(dev.aetherfall.lwe.core.LweServer::sim).orElse(null);
            if (simNow != null) for (UUID id : stay) ShipDirector.settle(simNow, dev.aetherfall.lwe.world.DimensionKeys.dimension(level), id, m.stops.get(m.leg));
            AeroShips.dirty();
            return;
        }
        if (ph != ShipRope.Phase.STOWED) return; // subindo ainda
        boolean leftBehind = !ship.fallen.isEmpty();
        if (hasRope && m.lowerTries < 3 && (leftBehind || m.kind == Kind.TRANSPORT && destination && !m.passengers.isEmpty())) {
            // A descida falhou (ninguém chegou ao gancho, corda curta...) e os passageiros continuam a bordo: tenta de
            // novo antes de ir embora com eles (teste no pack, 2026-12-16).
            m.lowerTries++;
            m.unloading = false;
            m.dockUntil = now + DOCK_TICKS;
            // Ou alguém caiu do convés aqui (tranco ao recolher a corda): a nave ancora de novo para ele subir, em vez
            // de ir embora deixando gente (até passageiro) para trás.
            LivingWorld.LOG.info("Living World: nave {}: {}; ancorando de novo ({}ª vez)", ship.id,
                    leftBehind ? ship.fallen.size() + " caíram do convés e ficaram em terra" : "os passageiros não desceram", m.lowerTries + 1);
            AeroShips.dirty();
            return;
        }
        m.lowerTries = 0;
        m.dockUntil = -1;
        if (m.kind == Kind.TRADE) ShipTrade.leaving(level, ship);
        advance(ship, m);
        AeroShips.dirty();
    }

    private static void advance(AeroShip ship, ShipMission m) {
        m.leg = (m.leg + 1) % m.stops.size();
        ship.target = m.stops.get(m.leg);
        ship.manualHelm = Float.NaN;
        ShipContract.newLeg(ship);
    }

    /** Escolta: voa ao lado e um pouco atrás da nave que acompanha. Em combate, o capitão briga por conta própria. */
    private static void escort(ServerLevel level, AeroShip ship) {
        if (ship.resume != null) return;
        AeroShip lead = AeroShips.get(ship.escortOf).orElse(null);
        if (lead == null || lead == ship) {
            ship.escortOf = -1;
            return;
        }
        SubLevelAccess lb = AeroShips.body(level, lead).orElse(null);
        if (lb == null) return;
        // A líder avistou um inimigo: a escolta entra na luta também (mesmo que o vigia dela ainda não tenha visto).
        long now = level.getGameTime();
        if (lead.alarmTarget != null && now < lead.alarmUntil && (now >= ship.alarmUntil || ship.alarmTarget == null)) {
            ship.alarmTarget = lead.alarmTarget;
            ship.alarmUntil = lead.alarmUntil;
            ship.combat = "a nave " + lead.id + " está sendo atacada: a escolta vai defender";
        }
        var p = lb.logicalPose().position();
        double yaw = Math.toRadians(AeroShips.yaw(lb, lead));
        // Para a frente da líder: (-sen yaw, cos yaw). Ao lado: perpendicular; um lado para cada escolta.
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);
        double side = (ship.id % 2 == 0 ? 1 : -1) * ESCORT_GAP;
        Vec3 want = new Vec3(p.x() - fx * ESCORT_GAP * 0.5 + fz * side, p.y(), p.z() - fz * ESCORT_GAP * 0.5 - fx * side);
        if (ship.target == null || ship.target.distanceToSqr(want) > 9) {
            ship.target = want;
            ship.manualHelm = Float.NaN;
        }
    }

    // ------------------------------------------------------------------ gravar

    CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putString("kind", kind.name());
        ListTag l = new ListTag();
        for (Vec3 v : stops) {
            CompoundTag s = new CompoundTag();
            s.putDouble("x", v.x);
            s.putDouble("y", v.y);
            s.putDouble("z", v.z);
            l.add(s);
        }
        t.put("stops", l);
        t.putInt("leg", leg);
        t.putInt("cargo", cargo);
        t.putInt("trips", trips);
        if (fairUntil > 0) t.putLong("fair_until", fairUntil);
        ListTag ps = new ListTag();
        for (UUID id : passengers) ps.add(NbtUtils.createUUID(id));
        t.put("passengers", ps);
        return t;
    }

    @Nullable
    static ShipMission load(CompoundTag t) {
        Kind k;
        try {
            k = Kind.valueOf(t.getString("kind"));
        } catch (IllegalArgumentException e) {
            return null;
        }
        ShipMission m = new ShipMission(k);
        for (Tag e : t.getList("stops", Tag.TAG_COMPOUND)) {
            CompoundTag s = (CompoundTag) e;
            m.stops.add(new Vec3(s.getDouble("x"), s.getDouble("y"), s.getDouble("z")));
        }
        m.leg = m.stops.isEmpty() ? 0 : Math.floorMod(t.getInt("leg"), m.stops.size());
        m.cargo = t.getInt("cargo");
        m.trips = t.getInt("trips");
        m.fairUntil = t.getLong("fair_until");
        for (Tag e : t.getList("passengers", Tag.TAG_INT_ARRAY)) m.passengers.add(NbtUtils.loadUUID(e));
        // Parada interrompida pelo salvamento: recomeça o trecho (a corda não é salva).
        return m;
    }
}
