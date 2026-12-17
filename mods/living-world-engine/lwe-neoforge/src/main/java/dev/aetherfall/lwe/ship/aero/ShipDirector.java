package dev.aetherfall.lwe.ship.aero;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.sim.civ.FactionDef;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Quem manda a nave para onde, quando ninguém deu ordem (pedido do dono, 2026-12-13): cada facção usa as naves do seu
 * jeito, e cada uma desce no lugar certo.
 * <ul>
 *   <li>Abastecer, descarregar e comerciar: só em vila da própria facção (ou de quem não é inimigo).</li>
 *   <li>Vila inimiga: só se vai até ela para atacar (facções guerreiras, com canhão e munição).</li>
 *   <li>Sem inimigo por perto: leva carga entre a vila de casa e outra vila amiga.</li>
 * </ul>
 */
final class ShipDirector {
    private ShipDirector() {}

    /** De quantos em quantos ticks o diretor olha uma nave sem ordem. */
    private static final int EVERY = 600;
    /** Até onde da vila de casa a nave vai atacar ou levar carga. */
    static final double RANGE = 900;
    /** Altura de cruzeiro sobre o chão no ataque (fora do alcance de flecha, dentro do da luneta). */
    static final int RAID_HEIGHT = 24;
    /** Vila com menos moradores que isto não é alvo de saque aéreo. */
    static final int RAID_MIN_PEOPLE = 5;
    /** Dias entre dois saques aéreos à mesma vila. */
    static final long RAID_REST = 3 * 24000L;
    /** Até quando cada vila está fora da mira (tick do jogo). Não é salvo: depois de reiniciar, vale o sorteio. */
    static final java.util.Map<java.util.UUID, Long> RAIDED = new java.util.HashMap<>();

    static void tick(ServerLevel level, AeroShip ship, long now) {
        if (!ship.auto || ship.mission != null || ship.escortOf >= 0 || ship.supply.active || ship.resume != null) return;
        // Chamado a cada 20 ticks (em now ≡ -id mod 20). Antes a conta era sobre "now" direto e só batia para naves
        // de número múltiplo de 5: as outras nunca recebiam missão.
        if ((now / 20 + ship.id * 37L) % (EVERY / 20) != 0) return;
        if (ShipRope.phase(ship) != ShipRope.Phase.STOWED || ship.crew.size() < 2) return;
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        if (sim == null) return;
        Optional<Key> f = faction(sim, ship);
        if (f.isEmpty()) return;
        Vec3 pos = ship.paper ? ship.paperPos : AeroShips.body(level, ship).map(b -> { var p = b.logicalPose().position(); return new Vec3(p.x(), p.y(), p.z()); }).orElse(null);
        if (pos == null) return;
        Key dim = DimensionKeys.dimension(level);
        Settlement home = ShipSupply.nearestFriendly(sim, f.get(), dim, pos.x, pos.z, 4000);
        if (home == null) return;
        List<Settlement> enemies = new ArrayList<>(), friends = new ArrayList<>();
        for (Settlement s : sim.communities().settlements()) {
            if (s == home || s.abandoned() || !s.center().dimension().equals(dim) || s.faction().isEmpty()) continue;
            if (flat(home, s) > RANGE) continue;
            if (hostile(sim, f.get(), s.faction().get())) {
                // Guerra rara: vila pequena não vale o saque, e a mesma vila só é saqueada de nave a cada 3 dias.
                if (s.residentList().size() >= RAID_MIN_PEOPLE && now >= RAIDED.getOrDefault(s.id(), 0L)) enemies.add(s);
            }
            else friends.add(s);
        }
        enemies.sort(Comparator.comparingDouble(s -> flat(home, s)));
        friends.sort(Comparator.comparingDouble(s -> flat(home, s)));
        float militarism = sim.definitions().faction(f.get()).map(d -> d.values().militarism()).orElse(0.5f);
        boolean armed = (ship.paper ? ship.paperGuns > 0 : !ship.cannons.isEmpty()) && ship.ammo > 0;
        boolean rope = ship.paper ? ship.paperRope : ship.winch != null && ship.hook != null;
        ShipMission m = null;
        // Dia de feira numa vila amiga (de manhã, antes das 15h): uma nave mercante vai vender lá e passa a tarde.
        Settlement fair = fairToday(level, sim, friends, now);
        if (fair != null && level.random.nextFloat() < 0.8f) {
            m = new ShipMission(ShipMission.Kind.TRADE);
            m.stops.add(over(level, home, 0));
            m.stops.add(over(level, fair, 0));
            m.cargo = ShipTrade.STOCK;
            m.leg = 1;
            long dayTime = Math.floorMod(level.getDayTime(), 24000L);
            m.fairUntil = now + Math.max(0, FAIR_END - dayTime);
            FAIR_SENT.put(fair.id(), dev.aetherfall.lwe.sim.time.SimTime.day(now));
            LivingWorld.LOG.info("Living World: nave {} ({}) sai de {} para a feira de {}", ship.id, f.get(), home.name(), fair.name());
            ShipNews.tell(dev.aetherfall.lwe.sim.chronicle.NewsKind.TRADE_ROUTE, fair.id(),
                    "Uma nave mercante de " + home.name() + " está a caminho da feira de " + fair.name() + ".");
        } else if (armed && !enemies.isEmpty() && level.random.nextFloat() < militarism) {
            Settlement t = enemies.get(0);
            m = new ShipMission(ShipMission.Kind.RAID);
            RAIDED.put(t.id(), now + RAID_REST);
            m.stops.add(over(level, home, 30));
            m.stops.add(over(level, t, RAID_HEIGHT));
            m.leg = 1;
            LivingWorld.LOG.info("Living World: nave {} ({}) sai de {} para atacar {} ({})", ship.id, f.get(), home.name(), t.name(),
                    t.faction().map(Key::toString).orElse("?"));
        } else if (rope && seats(ship) > 0 && !friends.isEmpty() && home.residentList().size() >= 10 && level.random.nextFloat() < 0.3f) {
            // Moradores que vão morar na vila amiga: embarcam como passageiros e descem lá pela corda.
            Settlement t = friends.get(level.random.nextInt(Math.min(3, friends.size())));
            m = new ShipMission(ShipMission.Kind.TRANSPORT);
            m.stops.add(over(level, home, 0));
            m.stops.add(over(level, t, 0));
            List<UUID> taken = new ArrayList<>();
            for (AeroShip o : AeroShips.all()) taken.addAll(o.crew);
            for (UUID id : home.residentList()) {
                if (m.passengers.size() >= Math.min(2, seats(ship))) break;
                if (taken.contains(id) || home.leader().map(id::equals).orElse(false)) continue;
                if (sim.personas().get(id).map(Persona::alive).orElse(false)) m.passengers.add(id);
            }
            if (m.passengers.isEmpty()) m = null;
            else {
                ship.crew.addAll(m.passengers);
                m.leg = 1;
                LivingWorld.LOG.info("Living World: nave {} ({}) leva {} morador(es) de {} para morar em {}", ship.id, f.get(), m.passengers.size(), home.name(), t.name());
                ShipNews.tell(dev.aetherfall.lwe.sim.chronicle.NewsKind.MIGRANTS, home.id(), m.passengers.size() + " morador(es) de " + home.name() + " partiram de nave para morar em " + t.name() + ".");
            }
        } else if (rope && !friends.isEmpty()) {
            Settlement t = friends.get(level.random.nextInt(Math.min(3, friends.size())));
            m = new ShipMission(ShipMission.Kind.CARGO);
            m.stops.add(over(level, home, 0));
            m.stops.add(over(level, t, 0));
            m.cargo = 12;
            m.leg = 1;
            LivingWorld.LOG.info("Living World: nave {} ({}) leva carga de {} para {}", ship.id, f.get(), home.name(), t.name());
        }
        if (m == null) return;
        ship.mission = m;
        ship.target = m.stops.get(m.leg);
        ship.manualHelm = Float.NaN;
        AeroShips.dirty();
    }

    /** Fim da feira: 21h (tempo do dia do Minecraft; 0 = 6h). Depois das 15h (9000) a nave já não sai para ela. */
    static final long FAIR_END = 15000, FAIR_LAST_DEPARTURE = 9000;
    /** Vila que já recebeu uma nave mercante na feira de hoje (vila → dia). Não é salvo. */
    static final java.util.Map<UUID, Long> FAIR_SENT = new java.util.HashMap<>();

    /** A vila amiga mais perto com feira hoje que ainda não tem nave mercante a caminho; null se nenhuma. */
    @javax.annotation.Nullable
    static Settlement fairToday(ServerLevel level, WorldSim sim, List<Settlement> friends, long now) {
        if (Math.floorMod(level.getDayTime(), 24000L) >= FAIR_LAST_DEPARTURE) return null;
        long day = dev.aetherfall.lwe.sim.time.SimTime.day(now);
        for (Settlement s : friends) // já em ordem de distância
            if (sim.life().marketDay(s, now) && FAIR_SENT.getOrDefault(s.id(), -1L) != day) return s;
        return null;
    }

    /** Ponto sobre o centro da vila, {@code above} blocos acima do chão. */
    static Vec3 over(ServerLevel level, Settlement s, int above) {
        int x = (int) Math.floor(s.center().x()), z = (int) Math.floor(s.center().z());
        int y = level.isLoaded(new net.minecraft.core.BlockPos(x, 64, z)) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) : (int) s.center().y();
        return new Vec3(s.center().x(), y + above, s.center().z());
    }

    /** Quem desceu numa vila passa a morar nela (sai da vila de antes). */
    static void settle(WorldSim sim, Key dim, UUID id, Vec3 at) {
        Settlement to = settlementAt(sim, dim, at.x, at.z);
        if (to == null) return;
        for (Settlement x : sim.communities().settlements())
            if (x != to && x.residents().contains(id)) sim.communities().moveOut(x, id);
        sim.communities().moveIn(to, id);
        LweServer.get().ifPresent(LweServer::markDirty);
    }

    /** A facção da nave: a do capitão (ou do primeiro tripulante que tem uma). */
    static Optional<Key> faction(WorldSim sim, AeroShip ship) {
        for (UUID id : ship.crew) {
            Optional<Key> f = sim.personas().get(id).flatMap(Persona::faction);
            if (f.isPresent()) return f;
        }
        return Optional.empty();
    }

    /** As civilizações das duas facções estão hostis ou em guerra. */
    static boolean hostile(WorldSim sim, Key a, Key b) {
        if (a.equals(b)) return false;
        var defs = sim.definitions();
        Optional<Key> ca = defs.faction(a).flatMap(FactionDef::civilization), cb = defs.faction(b).flatMap(FactionDef::civilization);
        if (ca.isEmpty() || cb.isEmpty() || ca.get().equals(cb.get())) return false;
        return sim.diplomacy().get(ca.get(), cb.get(), defs).status().isHostile();
    }

    /** A vila em que fica o ponto (dentro do raio dela, com folga), se houver. */
    @Nullable
    static Settlement settlementAt(WorldSim sim, Key dim, double x, double z) {
        Settlement best = null;
        double bd = Double.MAX_VALUE;
        for (Settlement s : sim.communities().settlements()) {
            if (s.abandoned() || !s.center().dimension().equals(dim)) continue;
            double dx = s.center().x() - x, dz = s.center().z() - z, d = Math.sqrt(dx * dx + dz * dz);
            if (d <= s.radius() + 24 && d < bd) { bd = d; best = s; }
        }
        return best;
    }

    /** O ponto fica numa vila inimiga da nave? (Aí ela não desce para descarregar, comerciar nem abastecer.) */
    @Nullable
    static Settlement hostileAt(ServerLevel level, AeroShip ship, Vec3 p) {
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        if (sim == null) return null;
        Optional<Key> f = faction(sim, ship);
        if (f.isEmpty()) return null;
        Settlement s = settlementAt(sim, DimensionKeys.dimension(level), p.x, p.z);
        return s != null && s.faction().isPresent() && hostile(sim, f.get(), s.faction().get()) ? s : null;
    }

    /** Lista das vilas: facção, civilização, posição e com quem está em guerra (para montar testes). */
    static String towns(ServerLevel level) {
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        if (sim == null) return "sem simulação";
        Key dim = DimensionKeys.dimension(level);
        StringBuilder sb = new StringBuilder();
        List<Settlement> all = sim.communities().settlements().stream().filter(s -> s.center().dimension().equals(dim) && !s.abandoned()).toList();
        for (Settlement s : all) {
            sb.append(String.format(Locale.ROOT, "%s [%s] em %.0f %.0f %.0f, %d moradores; inimigos:", s.name(),
                    s.faction().map(Key::toString).orElse("sem facção"), s.center().x(), s.center().y(), s.center().z(), s.residents().size()));
            for (Settlement o : all)
                if (o != s && s.faction().isPresent() && o.faction().isPresent() && hostile(sim, s.faction().get(), o.faction().get()))
                    sb.append(String.format(Locale.ROOT, " %s (%.0f blocos)", o.name(), flat(s, o)));
            sb.append('\n');
        }
        return sb.toString();
    }

    private static double flat(Settlement a, Settlement b) {
        double dx = a.center().x() - b.center().x(), dz = a.center().z() - b.center().z();
        return Math.sqrt(dx * dx + dz * dz);
    }

    /**
     * Lugares livres para passageiros: o que cabe a bordo ({@code max_crew} do modelo) menos a tripulação. A Starter
     * (2 lugares) não leva passageiro: com 4 pessoas em 3 casas de convés alguém caía, e sem quem girasse a manivela
     * ninguém descia (teste no pack, 2026-12-16). Modelo sem limite: 2.
     */
    static int seats(AeroShip ship) {
        return ship.maxCrew > 0 ? Math.max(0, ship.maxCrew - ship.crew.size()) : 2;
    }
}
