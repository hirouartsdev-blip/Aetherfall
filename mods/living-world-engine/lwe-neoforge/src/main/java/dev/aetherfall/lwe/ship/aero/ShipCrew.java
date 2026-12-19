package dev.aetherfall.lwe.ship.aero;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweConfig;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.embodiment.EmbodimentManager;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.entity.PersonaBody;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A tripulação de uma nave (regras do dono do pack, aprovacoes.md "Tripulação das aeronaves"):
 * <ol>
 *   <li>o capitão pilota de pé na frente do timão;</li>
 *   <li>longe do timão, a nave fica sem comando (o timão é solto);</li>
 *   <li>virar, subir, descer, andar e parar saem das mãos do capitão, nos controles da própria nave;</li>
 *   <li>capitão morto: o próximo da tripulação (em ordem de comando) vai até o timão e assume;</li>
 *   <li>todos mortos: controles soltos, queimador e hélice desligados — a nave cai.</li>
 * </ol>
 * Nada empurra a nave: o capitão só mexe nos controles; quem move é a física do Sable e do Aeronautics.
 */
final class ShipCrew {
    /** Distância em que o inimigo avistado põe a tripulação nos postos de combate. */
    static final double BATTLE = 64;
    /** Ao chegar a menos disso (blocos, no plano) do posto o capitão está "no timão". */
    static final double AT_POST = 0.8;
    /** Ao alcance do timão: um capitão novo parava a 0,8x bloco do posto e ficava "indo para o timão" para sempre. */
    static final double HELM_REACH = 1.3;
    /** Distância mínima entre naves (centro a centro): os balões têm uns 20 blocos de largura. */
    static final double AVOID = 32;
    /** Ticks por carvão no motor portátil (o mesmo do carvão numa fornalha). */
    static final int COAL_TICKS = 1600;
    static final double ARRIVE = 16;

    private ShipCrew() {}

    static void tick(ServerLevel level, AeroShip ship, long now) {
        Optional<SubLevelAccess> body = AeroShips.body(level, ship);
        if (body.isEmpty()) return;
        if (ship.state != AeroShip.State.CREWED) return;
        LweServer lwe = LweServer.get().orElse(null);
        if (lwe == null || lwe.sim().isEmpty() || lwe.embodiment().isEmpty()) return;
        WorldSim sim = lwe.sim().get();
        EmbodimentManager emb = lwe.embodiment().get();

        // Quem ainda está vivo, em ordem de comando: capitão, vigia (se a nave tem posto de vigia), um
        // artilheiro por canhão e o resto (conserto e convés).
        int alive = 0;
        CivilianBody captain = null, lookout = null;
        UUID lookoutId = null;
        List<CivilianBody> gunners = new ArrayList<>();
        List<UUID> gunnerIds = new ArrayList<>();
        List<CivilianBody> others = new ArrayList<>();
        boolean mage = false;
        List<UUID> otherIds = new ArrayList<>();
        List<BlockPos> free = freeDeck(level, ship);
        promoteNearest(level, ship, sim, emb);
        orderGuns(level, ship, body.get(), now);
        List<UUID> dead = new ArrayList<>();
        // Passageiros (transporte) não são tripulação: não pegam canhão, luneta nem besta, e no ataque se escondem
        // (pedido do dono, 2026-12-16). Só assumem o timão se não sobrar nenhum tripulante vivo.
        java.util.Set<UUID> riders = ship.mission == null ? java.util.Set.of() : java.util.Set.copyOf(ship.mission.passengers);
        boolean crewLeft = false;
        for (UUID id : ship.crew)
            if (!riders.contains(id) && !ship.fallen.contains(id) && sim.personas().get(id).filter(Persona::alive).isPresent()) { crewLeft = true; break; }
        List<CivilianBody> hiders = new ArrayList<>();
        List<UUID> hiderIds = new ArrayList<>();
        for (UUID id : ship.crew) {
            Optional<Persona> p = sim.personas().get(id).filter(Persona::alive);
            if (p.isEmpty()) {
                emb.unpin(id);
                dead.add(id);
                continue;
            }
            alive++;
            if (ShipRope.busy(ship, id)) continue; // na corda, em terra ou na manivela
            if (ship.fallen.contains(id)) {
                // Caiu: está em terra e só volta pela corda (ShipRope). Se na verdade está de pé na nave, desmarca.
                var fb = emb.body(id).filter(x -> x instanceof CivilianBody && x.isAlive()).map(x -> (CivilianBody) x).orElse(null);
                // Fixado, o laço geral de corpos não cria quem está em terra: cria aqui, onde a Persona ficou.
                if (fb == null) fb = emb.embody(level, p.get()).filter(x -> x instanceof CivilianBody && x.isAlive()).map(x -> (CivilianBody) x).orElse(null);
                Vec3 d0 = at(level, ship, ship.post);
                if (fb == null || d0 == null || !fb.onGround() || onTerrain(level, fb) || fb.position().distanceToSqr(d0) > 30 * 30
                        || fb.getY() < d0.y - 8 || fb.getY() > d0.y + 4) continue;
                ship.fallen.remove(id);
                AeroShips.dirty();
            }
            boolean rider = riders.contains(id);
            BlockPos where;
            if (rider && (captain != null || crewLeft)) {
                List<BlockPos> main = new ArrayList<>();
                for (BlockPos f : free) if (f.getY() == ship.post.getY()) main.add(f);
                if (main.isEmpty()) main = free;
                where = main.isEmpty() ? ship.post : main.get(Math.floorMod(id.hashCode(), main.size()));
            } else if (captain == null) where = ship.post;
            else if (lookout == null && ship.lookout != null) where = ship.lookout;
            else if (gunners.size() < ship.cannons.size()) where = gun(ship, gunners.size()).post();
            else {
                // Os outros nascem espalhados pelo convés (antes nasciam todos juntos na cabine do capitão).
                // Só no convés principal (a altura do posto do capitão) e num lugar livre: antes sorteava qualquer casa
                // do mapa, até a do andar de cima na beirada, e às vezes o tripulante nascia caindo.
                List<BlockPos> main = new ArrayList<>();
                for (BlockPos f : free) if (f.getY() == ship.post.getY()) main.add(f);
                if (main.isEmpty()) main = free;
                where = main.isEmpty() ? ship.post : main.get(Math.floorMod(id.hashCode(), main.size()));
            }
            CivilianBody b = crewBody(level, ship, emb, p.get(), where);
            if (b == null) continue;
            boolean isMage = dev.aetherfall.lwe.magic.MageCombat.isMage(b);
            if (isMage) mage = true;

            // Banco do Create prende quem pisa nele (a tag create:ignore_seat evita; isto solta quem já sentou).
            if (b.getVehicle() instanceof com.simibubi.create.content.contraptions.actors.seat.SeatEntity) b.stopRiding();
            // Física de verdade: quem cai da nave cai (com dano) e fica em terra. Não sobe voando de volta; só volta
            // pela corda, quando a nave ancorar e chamar todo mundo (pedido do dono, 2026-12-13).
            Vec3 deckAt = at(level, ship, ship.post);
            boolean off = deckAt != null && !b.onRope() && !b.climbing() && (b.onGround() && onTerrain(level, b)
                    || b.position().distanceToSqr(deckAt) > 40 * 40 || b.getY() < deckAt.y - 6);
            if (off && (b.onGround() && onTerrain(level, b) || b.position().distanceToSqr(deckAt) > 40 * 40)) {
                ship.fallen.add(id);
                b.setDuty(null, null);
                AeroShips.dirty();
                LivingWorld.LOG.info("Living World: nave {}: {} caiu da nave e ficou em terra (em {}; fazendo {})", ship.id, b.getName().getString(),
                        b.blockPosition().toShortString(), ShipLife.describe(ship, id));
                continue;
            }
            if (rider && (captain != null || crewLeft)) {
                hiders.add(b);
                hiderIds.add(id);
                hold(b, null);
            } else if (captain == null) {
                captain = b;
                // De pé um pouco atrás do timão, para não entrar no manche.
                // Já perto do volante: fica nele direto. Antes ele alternava entre "ir para o posto" e "ficar atrás do
                // timão" (1,5 bloco de distância) e, com a nave virando, trocava de alvo e girava sem parar.
                Vec3 bh = behindHelm(level, ship);
                boolean near = bh != null && Math.pow(b.getX() - bh.x, 2) + Math.pow(b.getZ() - bh.z, 2) < 2.5 * 2.5 && Math.abs(b.getY() - bh.y) < 1.2;
                if (near) ship.life.remove(id);
                if (near || ShipLife.station(level, ship, b, ship.post, overHelm(level, ship))) b.setDuty(bh, overHelm(level, ship));
                hold(b, null);
            } else if (lookout == null && ship.lookout != null && !isMage) {
                lookout = b;
                lookoutId = id;
            } else if (gunners.size() < ship.cannons.size() && !isMage) { // o mago luta com magia, não no canhão
                gunners.add(b);
                gunnerIds.add(id);
                hold(b, null);
            } else {
                others.add(b);
                otherIds.add(id);
                hold(b, null);
            }
        }
        ship.mageAboard = mage;
        // Atiradores: o mago e os tripulantes livres (sem timão, vigia ou canhão), que pegam a besta no alarme (ShipLife).
        ship.shootersAboard = others.size() + (mage && others.stream().noneMatch(dev.aetherfall.lwe.magic.MageCombat::isMage) ? 1 : 0);
        if (!dead.isEmpty()) {
            // Morto não volta: sai da tripulação (e libera a vaga).
            ship.crew.removeAll(dead);
            ship.fallen.removeAll(dead);
            ship.life.keySet().removeAll(dead);
            AeroShips.dirty();
            LivingWorld.LOG.info("Living World: nave {}: {} morto(s) saem da tripulação", ship.id, dead.size());
        }
        ship.aliveCrew = alive;
        ShipRepair.scan(level, ship);
        // O vigia que desceu para cortar a árvore (ShipUntangle) larga a vigia enquanto corta.
        boolean lookoutCutting = lookoutId != null && lookoutId.equals(ShipUntangle.cutter(ship));
        if (lookout != null && !lookoutCutting) ShipLookout.tick(level, ship, body.get(), lookout, now);
        else if (!gunners.isEmpty()) ShipLookout.selfWatch(level, ship, body.get(), gunners.get(0), now);
        boolean alarm = now < ship.alarmUntil;
        // Inimigo longe (um Illager lá no chão a 100 blocos): o vigia segue de olho, mas a tripulação não larga o conserto.
        if (alarm && ship.alarmTarget != null) {
            var foe0 = level.getEntity(ship.alarmTarget);
            Vec3 h = at(level, ship, ship.helm);
            if (foe0 == null || h != null && foe0.position().distanceToSqr(h) > BATTLE * BATTLE) alarm = false;
        }
        reshuffleIdle(ship, now);
        for (int i = 0; i < gunners.size(); i++) {
            CivilianBody g = gunners.get(i);
            AeroShip.Cannon c = gun(ship, i);
            if (alarm || (ship.fireAt != null && now < ship.fireUntil)) {
                // Alarme: volta correndo para o canhão (larga o conserto) e atira quando puder.
                ship.jobs.remove(gunnerIds.get(i));
                g.setClimb(null);
                if (ShipLife.station(level, ship, g, c.post(), center(level, ship, c.pos))) g.setDuty(at(level, ship, c.post()), center(level, ship, c.pos));
                ShipGunnery.tick(level, ship, body.get(), c, g, now);
            } else if (!gunnerIds.get(i).equals(ShipUntangle.cutter(ship))) {
                // Sem inimigo à vista: pode sair do canhão, ajudar no conserto ou dar uma volta no convés.
                idle(level, ship, g, gunnerIds.get(i), free);
            }
        }
        // Alerta: um vai para a manivela, os outros para a amurada do lado do inimigo, de besta.
        net.minecraft.world.entity.Entity foe = alarm && ship.alarmTarget != null ? level.getEntity(ship.alarmTarget) : null;
        // Peça de comando arrancada (timão, acelerador, motor, queimador): mesmo em combate, um vai consertar já.
        int fixer = ShipRepair.controlDown(level, ship) && !others.isEmpty() && ship.repairStock > 0 ? others.size() - 1 : -1;
        UUID cutter = alarm ? null : ShipUntangle.cutter(ship);
        for (int i = 0; i < others.size(); i++) {
            if (otherIds.get(i).equals(cutter)) continue; // cortando a árvore que prendeu a nave (ShipUntangle)
            if (i == fixer) {
                ShipLife.calm(ship, others.get(i), otherIds.get(i));
                idle(level, ship, others.get(i), otherIds.get(i), free);
                continue;
            }
            if (foe instanceof net.minecraft.world.entity.LivingEntity le && le.isAlive()) {
                ship.jobs.remove(otherIds.get(i));
                ShipLife.battle(level, ship, others.get(i), otherIds.get(i), le, i, now);
            } else {
                ShipLife.calm(ship, others.get(i), otherIds.get(i));
                idle(level, ship, others.get(i), otherIds.get(i), free);
            }
        }
        for (int i = 0; i < hiders.size(); i++) {
            if (foe instanceof net.minecraft.world.entity.LivingEntity le && le.isAlive()) {
                ship.jobs.remove(hiderIds.get(i));
                ShipLife.hide(level, ship, hiders.get(i), hiderIds.get(i), le, now);
            } else {
                // Calmo: passeia pelo convés (sem pegar serviço de conserto, que é da tripulação).
                ShipLife.calm(ship, hiders.get(i), hiderIds.get(i));
                BlockPos spot = free.isEmpty() ? ship.post : idleSpot(level, ship, hiderIds.get(i), free);
                if (!ShipLife.idle(level, ship, hiders.get(i), hiderIds.get(i), now)) hiders.get(i).setDuty(at(level, ship, spot), null);
            }
        }
        if (alive == 0) {
            if (!ship.crew.isEmpty()) lost(level, ship); // nave recém-montada, ainda sem ninguém, não está "perdida"
            else ship.status = "sem tripulação";
            return;
        }
        if (captain == null) {
            if (ShipRope.op(ship).phase != ShipRope.Phase.STOWED) {
                // Todos em terra pela corda (até o capitão): a nave fica amarrada e o serviço em terra continua
                // (reabastecimento, acampamento), para saber a hora de chamar todo mundo de volta.
                ship.status = "toda a tripulação em terra; nave amarrada";
                Optional<dev.aetherfall.lwe.sim.id.Key> faction = Optional.empty();
                for (UUID id : ship.crew) {
                    var pp = sim.personas().get(id).filter(Persona::alive);
                    if (pp.isPresent()) { faction = pp.get().faction(); break; }
                }
                ShipSupply.tick(level, ship, body.get(), sim, faction, now);
                return;
            }
            ship.status = "tripulação fora do mundo carregado";
            return;
        }
        UUID capId = captain.personaId().orElse(null);
        if (capId != null && !capId.equals(ship.lastCaptain)) {
            if (ship.lastCaptain != null)
                LivingWorld.LOG.info("Living World: nave {}: {} assume o timão", ship.id, captain.getName().getString());
            ship.lastCaptain = capId;
        }
        refuel(level, ship);
        // Peça de comando arrancada e ninguém sobrando para consertar (todos nos canhões e na vigia): o próprio
        // capitão larga o timão quebrado e conserta; enquanto isso o balão segura a altura.
        String fixing = null;
        if (fixer < 0 && capId != null && ShipRepair.controlDown(level, ship) && ship.repairStock > 0
                && ShipRepair.work(level, ship, captain, capId, ship.post)) fixing = ship.status;
        else if (captain.climbing()) captain.setClimb(null); // terminou o conserto: desce e volta para trás do timão
        if (fixing != null || (captain.distanceToPostSqr() > HELM_REACH * HELM_REACH && !byHelm(body.get(), ship, captain))) {
            // Regra 2: ninguém no timão = nave sem comando. A hélice para: sem ela a nave não sai voando sozinha.
            AeroShips.releaseHelm(level, ship);
            if (Boolean.TRUE.equals(AeroShips.engineLever(level, ship))) AeroShips.engineLever(level, ship, false);
            // Sem ninguém no timão a nave só perde o comando: não anda nem vira, mas o balão segura a altura (o ar
            // quente não some porque o capitão morreu). Antes ela despencava até o chão.
            var p0 = body.get().logicalPose().position();
            if (Double.isNaN(ship.orphanY)) ship.orphanY = p0.y();
            ship.thrustWant = 0;
            altitude(level, ship, AeroShips.velocity(body.get()), p0.y(), ship.orphanY, now);
            ship.status = fixing != null ? fixing + " (o capitão)"
                    : captain.getName().getString() + " indo para o timão (a " + String.format("%.1f", Math.sqrt(captain.distanceToPostSqr())) + " bloco"
                    + whereRel(body.get(), ship, captain) + ")";
            return;
        }
        ship.orphanY = Double.NaN;
        float courage = sim.personas().get(capId).map(p -> p.personality().get(dev.aetherfall.lwe.sim.civ.Trait.COURAGE)).orElse(0.5f);
        ShipSupply.tick(level, ship, body.get(), sim, sim.personas().get(capId).flatMap(Persona::faction), now);
        pilot(level, ship, body.get(), now, captain, courage);
        if (!alarm) {
            // Presa em árvore: um da folga (ou um artilheiro, sem inimigo) corta os galhos (pedido do dono, 2026-12-16).
            List<CivilianBody> cand = new ArrayList<>();
            List<UUID> candIds = new ArrayList<>();
            for (int i = 0; i < others.size(); i++) if (i != fixer) { cand.add(others.get(i)); candIds.add(otherIds.get(i)); }
            if (cand.isEmpty()) { cand.addAll(gunners); candIds.addAll(gunnerIds); }
            // Tripulação reduzida (os outros caíram ou morreram): o vigia larga a vigia e vai.
            if (cand.isEmpty() && lookout != null) { cand.add(lookout); candIds.add(lookoutId); }
            String before = ship.status;
            ShipUntangle.tick(level, ship, body.get(), captain, cand, candIds, now);
            if (ShipUntangle.cutter(ship) == null) ship.status = before;
        }
    }

    /** O capitão no timão: aponta a proa para o destino, liga ou desliga a hélice e ajusta a altitude. */
    private static void pilot(ServerLevel level, AeroShip ship, SubLevelAccess body, long now, CivilianBody captain, float courage) {
        var pos = body.logicalPose().position();
        Vec3 v = AeroShips.velocity(body);
        double targetY;
        float helm = 0;
        boolean engineOn = false, back = false;
        double speed = CRUISE_SPEED; // blocos/s que o capitão quer à frente (hélice assistida)
        String doing;
        net.minecraft.world.entity.Entity enemy = engageTarget(level, ship, now);
        SubLevelAccess leadBody = ship.escortOf >= 0 && ship.escortOf != ship.id
                ? AeroShips.get(ship.escortOf).filter(l -> l.state == AeroShip.State.CREWED).flatMap(l -> AeroShips.body(level, l)).orElse(null) : null;
        if (enemy != null) {
            // Combate: o capitão compara as forças e manobra (atacar, rodear, recuar, perseguir, desviar).
            if (ship.resume == null) {
                ship.resume = ship.target != null ? ship.target : new Vec3(pos.x(), Double.isNaN(ship.holdY) ? pos.y() : ship.holdY, pos.z());
                ship.engagedFrom = new Vec3(pos.x(), pos.y(), pos.z());
                LivingWorld.LOG.info("Living World: nave {} em combate com {}", ship.id, enemy.getName().getString());
            }
            ShipTactics.Steer st = ShipTactics.steer(level, ship, body, enemy, now, courage, captain.getName().getString());
            double err = commit(ship, Mth.wrapDegrees(st.heading() - AeroShips.yaw(body, ship)));
            helm = (float) Mth.clamp(-err * 1.5, -45, 45);
            engineOn = st.engine();
            // Combate no alto: pelo menos COMBAT_FLOOR blocos acima do chão (quem cai de lá não se levanta).
            targetY = Math.max(st.targetY(), clearance(level, pos.x(), pos.z(), st.heading()) + COMBAT_FLOOR - CLEAR) + ship.climb;
            doing = st.doing();
            speed = st.speed();
        } else if (leadBody != null) {
            // Escolta: o capitão segue a líder pilotando (timão e hélice), sem nada que prenda uma nave na outra.
            // Mira um ponto à frente do lugar dela na formação (assim entra em paralelo em vez de ficar rodando em
            // volta) e acelera se ficou para trás, alivia se passou à frente.
            ShipTactics.calm(ship, now);
            AeroShip lead = AeroShips.get(ship.escortOf).orElseThrow();
            var lp = leadBody.logicalPose().position();
            double ly = Math.toRadians(AeroShips.yaw(leadBody, lead));
            double fx = -Math.sin(ly), fz = Math.cos(ly);
            double gapSide = (ship.id % 2 == 0 ? 1 : -1) * ShipMission.ESCORT_GAP;
            double sx = lp.x() - fx * ShipMission.ESCORT_GAP * 0.5 + fz * gapSide;
            double sz = lp.z() - fz * ShipMission.ESCORT_GAP * 0.5 - fx * gapSide;
            double ex = sx - pos.x(), ez = sz - pos.z();
            double gap = Math.sqrt(ex * ex + ez * ez);
            double along = ex * fx + ez * fz; // > 0: o lugar está à frente (ficou para trás)
            double look = Mth.clamp(gap, 25, 80);
            double ax = sx + fx * look - pos.x(), az = sz + fz * look - pos.z();
            double want = Math.toDegrees(Math.atan2(-ax, az));
            double err = commit(ship, Mth.wrapDegrees(want - AeroShips.yaw(body, ship)));
            helm = (float) Mth.clamp(-err * 1.5, -45, 45);
            Vec3 lv = AeroShips.velocity(leadBody);
            double leadSpeed = Math.sqrt(lv.x * lv.x + lv.z * lv.z);
            speed = Mth.clamp(leadSpeed + along / 6.0, 1.5, 7.0);
            engineOn = gap > 8 || leadSpeed > 0.5;
            targetY = Math.max(lp.y(), clearance(level, pos.x(), pos.z(), want)) + ship.climb;
            doing = String.format(java.util.Locale.ROOT, "seguindo a nave %d em formação (%.0f blocos do lugar, %s)", lead.id, gap,
                    along > 10 ? "acelerando" : along < -10 ? "aliviando" : "no ritmo");
        } else if (ship.target != null) {
            ShipTactics.calm(ship, now);
            double dx = ship.target.x - pos.x(), dz = ship.target.z - pos.z();
            double dist = Math.sqrt(dx * dx + dz * dz);
            double want = Math.toDegrees(Math.atan2(-dx, dz));
            double err = commit(ship, Mth.wrapDegrees(want - AeroShips.yaw(body, ship)));
            // Timão positivo vira a proa para o lado de yaw menor (medido no pack).
            helm = (float) Mth.clamp(-err * 1.5, -45, 45);
            // A hélice gira junto com o leme: sem empurrão a nave não vira. Fica ligada até chegar.
            engineOn = dist > ARRIVE;
            // Perto do destino vai freando (a hélice assistida não deixa a nave passar do ponto).
            speed = Mth.clamp(dist / 10.0, 1.5, CRUISE_SPEED);
            if (ship.landTarget != null) speed = Math.min(speed, 3.0);
            // Não bater no terreno: o capitão olha o chão embaixo e à frente (só onde já está carregado)
            // e sobe se for preciso. Se mesmo assim ficar preso, pede mais altura.
            // Viagem em altitude de cruzeiro (CRUISE blocos acima do chão e das árvores); só desce perto do destino.
            double floor = dist > 60 ? cruise(level, pos.x(), pos.z(), want) : clearance(level, pos.x(), pos.z(), want);
            targetY = Math.max(ship.target.y, floor) + ship.climb;
            String landNote = "";
            if (ship.landTarget != null && ship.target.distanceToSqr(ship.landTarget) < 1) {
                // Pouso: desce em rampa enquanto anda, olhando o caminho com a largura do casco (ShipApproach).
                if (ship.routeFor == null || !ship.routeFor.equals(ship.target)) {
                    ship.routeFor = ship.target;
                    ship.routeY = pos.y();
                }
                // A rampa segue o quanto a nave consegue descer (~0,8 bloco/s) para a velocidade em que anda.
                double fwd = Math.max(1.5, Math.sqrt(v.x * v.x + v.z * v.z));
                double slope = Mth.clamp(0.8 / fwd, 0.08, ShipApproach.GLIDE);
                double glide = ship.target.y + Math.max(0, dist - ARRIVE) * slope;
                double wantY = Math.max(ship.target.y, Math.min(ship.routeY, glide));
                double safe = ShipApproach.pathSafe(level, ship, body, pos.x(), pos.z(), AeroShips.yaw(body, ship), ship.target);
                if (dist > 80) safe = Math.max(safe, cruise(level, pos.x(), pos.z(), want)); // longe: altitude de cruzeiro
                targetY = Math.max(wantY, safe) + ship.climb;
                if (safe > wantY + 1.5) {
                    landNote = String.format(java.util.Locale.ROOT, " · algo embaixo do caminho: segura %.0f blocos acima da rampa e desce depois", safe - wantY);
                    // Vai bater logo à frente: para de avançar até subir o bastante, depois segue.
                    if (safe > pos.y() + 4) {
                        engineOn = false;
                        landNote = " · ia bater: sobe antes de seguir";
                        // Ainda embalada para a frente: só desligar não basta, dá ré para frear (se a nave tem ré).
                        double rad = Math.toRadians(AeroShips.yaw(body, ship));
                        double ahead = -Math.sin(rad) * v.x + Math.cos(rad) * v.z;
                        if (AeroShips.canReverse(ship) && ahead > 0.4) {
                            back = true;
                            landNote = " · ia bater: dá ré e sobe antes de seguir";
                        }
                    }
                } else if (wantY < ship.routeY - 1) {
                    landNote = " · descendo em rampa para pousar";
                }
            }
            double hs = Math.sqrt(v.x * v.x + v.z * v.z);
            if (hs < 0.15 && dist > ARRIVE) {
                if (ship.stuckSince < 0) ship.stuckSince = now;
                else if (now - ship.stuckSince > 200 && ship.climb < 40) {
                    ship.climb += 8;
                    ship.stuckSince = now;
                    if (AeroShips.canReverse(ship)) ship.backUntil = now + 100; // bateu de frente: recua um pouco enquanto sobe
                    LivingWorld.LOG.info("Living World: nave {} presa, o capitão sobe mais {} blocos{}", ship.id, 8,
                            AeroShips.canReverse(ship) ? " e dá ré" : "");
                }
            } else if (hs > 0.4) {
                ship.stuckSince = -1;
            }
            if (now < ship.backUntil) { back = true; landNote += " · bateu de frente: dando ré"; }
            doing = String.format(java.util.Locale.ROOT, "rumo a %.0f %.0f %.0f (%.0f blocos, desvio %.0f°)", ship.target.x, ship.target.y, ship.target.z, dist, err) + landNote;
            if (dist <= ARRIVE) {
                ship.holdY = targetY;
                ship.climb = 0;
                ship.target = null;
                AeroShips.dirty();
                doing = "chegou";
            }
        } else {
            ShipTactics.calm(ship, now);
            if (ship.resume != null) {
                // Fim do combate: volta para onde estava (ou retoma a rota).
                ship.target = ship.resume;
                ship.resume = null;
                ship.engagedFrom = null;
                AeroShips.dirty();
            }
            if (Double.isNaN(ship.holdY)) {
                ship.holdY = pos.y();
                AeroShips.dirty();
            }
            targetY = ship.holdY;
            doing = "parada";
            if (ship.nudge != null) {
                // Ajuste fino para ancorar: sem virar a proa, uns blocos para a frente (hélice) ou para trás (ré),
                // desligando antes de chegar para a nave parar no lugar pelo arrasto.
                double rad = Math.toRadians(AeroShips.yaw(body, ship));
                double fx = -Math.sin(rad), fz = Math.cos(rad);
                double along = (ship.nudge.x - pos.x()) * fx + (ship.nudge.z - pos.z()) * fz;
                double ahead = fx * v.x + fz * v.z;
                double brake = Math.abs(ahead) * 2.5 + 1.0;
                if (along > brake && ahead < 0.8) engineOn = true;
                else if (along < -brake && ahead > -0.8 && AeroShips.canReverse(ship)) back = true;
                doing = String.format(java.util.Locale.ROOT, "ajustando a posição para ancorar (%.1f blocos %s)", Math.abs(along), along >= 0 ? "à frente" : "atrás");
            }
        }
        // Não bater em outra nave: a menos de AVOID blocos (de centro a centro, na mesma faixa de altura), vira para
        // longe dela e a de número menor sobe. Antes as naves de uma frota (ou duas rodeando o mesmo inimigo) se
        // encostavam, os balões engatavam e elas ficavam paradas no ar atirando.
        if (engineOn && ship.nudge == null) {
            AeroShip near = null;
            Vec3 nearPos = null;
            double best = AVOID * AVOID;
            for (AeroShip o : AeroShips.all()) {
                if (o == ship || o.state == AeroShip.State.WRECKED || !level.isLoaded(o.helm)) continue;
                if (o.escortOf == ship.id) continue; // a líder segue a rota; quem abre espaço é a escolta
                var ob = AeroShips.body(level, o).orElse(null);
                if (ob == null) continue;
                var op = ob.logicalPose().position();
                double dx = op.x() - pos.x(), dz = op.z() - pos.z();
                if (Math.abs(op.y() - pos.y()) > 24) continue;
                double d2 = dx * dx + dz * dz;
                if (d2 < best) { best = d2; near = o; nearPos = new Vec3(op.x(), op.y(), op.z()); }
            }
            if (near != null) {
                double d = Math.sqrt(best);
                double away = Math.toDegrees(Math.atan2(-(pos.x() - nearPos.x), pos.z() - nearPos.z));
                float out = (float) Mth.clamp(-Mth.wrapDegrees(away - AeroShips.yaw(body, ship)) * 1.5, -45, 45);
                double w = Mth.clamp((AVOID - d) / (AVOID * 0.4), 0, 1); // perto demais: só desvia
                helm = (float) (helm * (1 - w) + out * w);
                if (ship.id < near.id) targetY += 12 * w + 4;
                speed = Math.max(speed, 4);
                doing += String.format(java.util.Locale.ROOT, " (abrindo distância da nave %d, %.0f blocos)", near.id, d);
            }
        }
        ship.thrustWant = back ? -2.0 : engineOn && ship.nudge == null ? speed : 0;
        AeroShips.helm(level, ship, helm);
        captain.holdHelm(helm); // mãos no volante, braços girando com ele
        Boolean lever = AeroShips.engineLever(level, ship);
        if (back) {
            if (!ship.backing) LivingWorld.LOG.info("Living World: nave {}: {} inverte a hélice e dá ré", ship.id, captain.getName().getString());
            AeroShips.engineBack(level, ship);
            ship.backing = true;
        } else if (ship.backing || lever != null && lever != engineOn) {
            AeroShips.engineLever(level, ship, engineOn); // também volta a alavanca de ré para "a frente"
            ship.backing = false;
        }
        // Altitude: o ar quente demora uns segundos a responder e um ponto da alavanca é grosso demais (num a
        // nave desce, no seguinte já sobe rápido). Se o capitão mexesse só olhando a velocidade de agora, a nave
        // ficava subindo e descendo sem parar. Então ele:
        //  - olha a velocidade de daqui a pouco (a de agora mais a aceleração), não só a de agora;
        //  - guarda na cabeça uma alavanca "entre pontos" que vai corrigindo aos poucos;
        //  - e alterna os dois pontos vizinhos na proporção certa (5 e 6, por exemplo, meio a meio).
        // Quer subir ou descer devagar: no máximo 1 bloco/s, cada vez mais devagar perto da altura certa.
        altitude(level, ship, v, pos.y(), targetY, now);
        ship.status = captain.getName().getString() + (level.getBlockState(ship.helm).isAir() ? " no posto, timão destruído (sem virar), " : " no timão, ") + doing;
    }

    /** Altura: o queimador, com o atraso do ar quente (ver os comentários em pilot). Também sem ninguém no timão. */
    private static void altitude(ServerLevel level, AeroShip ship, Vec3 v, double posY, double targetY, long now) {
        if (now - ship.lastVyAt >= 20) {
            int t = AeroShips.throttle(level, ship);
            if (t >= 0) {
                double dt = Double.isNaN(ship.lastVy) ? 1 : (now - ship.lastVyAt) / 20.0;
                double accel = Double.isNaN(ship.lastVy) ? 0 : (v.y - ship.lastVy) / dt;
                ship.lastVy = v.y;
                ship.lastVyAt = now;
                double err = targetY - posY;
                if (Double.isNaN(err) || Double.isNaN(ship.burnerWant) && t < 0) {
                    LivingWorld.LOG.warn("Living World: nave {}: altura desejada inválida ({}), segura onde está", ship.id, targetY);
                    err = 0;
                }
                double want = Mth.clamp(err / 6.0, -1.0, 1.0);
                double soon = v.y + Mth.clamp(accel, -1, 1) * LAG;
                if (Double.isNaN(ship.burnerWant)) ship.burnerWant = t;
                ship.burnerWant = Mth.clamp(ship.burnerWant + BURNER_I * (want - v.y) * dt, 0, 15);
                double u = Mth.clamp(ship.burnerWant + BURNER_P * (want - soon), 0, 15);
                int base = (int) Math.floor(u);
                ship.dither += u - base;
                int next = base;
                if (ship.dither >= 1) { ship.dither -= 1; next = Math.min(15, base + 1); }
                if (next != t) {
                    AeroShips.throttle(level, ship, next);
                    ship.lastThrottleChange = now;
                }
            }
        }
    }

    /** O canhão do i-ésimo artilheiro, na ordem de prioridade (ver {@link #orderGuns}). */
    static AeroShip.Cannon gun(AeroShip ship, int i) {
        if (ship.gunOrder.size() != ship.cannons.size()) return ship.cannons.get(i);
        return ship.cannons.get(ship.gunOrder.get(i));
    }

    /**
     * Com menos artilheiros do que canhões, os que há vão para os canhões virados para o inimigo: fugindo, o de
     * popa; perseguindo, o de proa; rodeando, o do lado de dentro da volta. Reavaliado a cada 10 s, para ninguém
     * ficar correndo de um canhão para outro a cada curva.
     */
    private static void orderGuns(ServerLevel level, AeroShip ship, SubLevelAccess body, long now) {
        if (now - ship.gunOrderAt < 200 && ship.gunOrder.size() == ship.cannons.size()) return;
        ship.gunOrderAt = now;
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < ship.cannons.size(); i++) idx.add(i);
        var e = ship.alarmTarget != null && now < ship.alarmUntil ? level.getEntity(ship.alarmTarget) : null;
        if (e != null) {
            var pose = body.logicalPose();
            Vec3 me = new Vec3(pose.position().x(), pose.position().y(), pose.position().z());
            Vec3 to = e.position().subtract(me).multiply(1, 0, 1).normalize();
            java.util.Map<Integer, Double> score = new java.util.HashMap<>();
            for (int i : idx) {
                AeroShip.Cannon c = ship.cannons.get(i);
                Vec3 cp = new Vec3(c.pos.getX() + 0.5, c.pos.getY(), c.pos.getZ() + 0.5);
                Vec3 f = pose.transformPosition(cp.add(c.facing.getStepX(), 0, c.facing.getStepZ())).subtract(pose.transformPosition(cp));
                score.put(i, -(f.x * to.x + f.z * to.z));
            }
            idx.sort(java.util.Comparator.comparingDouble(score::get));
        }
        ship.gunOrder.clear();
        ship.gunOrder.addAll(idx);
    }

    /**
     * O capitão é o primeiro vivo da lista. Morreu (ou caiu): assume quem está mais perto do timão, não o próximo da
     * lista, que podia estar na outra ponta da nave (e a nave ficava sem comando enquanto ele atravessava).
     */
    private static void promoteNearest(ServerLevel level, AeroShip ship, WorldSim sim, EmbodimentManager emb) {
        if (ship.crew.isEmpty() || ship.lastCaptain == null) return;
        UUID first = null;
        for (UUID id : ship.crew) {
            if (sim.personas().get(id).filter(Persona::alive).isEmpty() || ship.fallen.contains(id) || ShipRope.busy(ship, id)) continue;
            first = id;
            break;
        }
        if (first == null || first.equals(ship.lastCaptain)) return;
        if (sim.personas().get(ship.lastCaptain).filter(Persona::alive).isPresent() && !ship.fallen.contains(ship.lastCaptain)) return;
        Vec3 helm = behindHelm(level, ship);
        if (helm == null) return;
        UUID best = null;
        double bd = Double.MAX_VALUE;
        for (UUID id : ship.crew) {
            if (sim.personas().get(id).filter(Persona::alive).isEmpty() || ship.fallen.contains(id) || ShipRope.busy(ship, id)) continue;
            var b = emb.body(id).orElse(null);
            if (b == null) continue;
            double d = b.position().distanceToSqr(helm);
            if (d < bd) { bd = d; best = id; }
        }
        if (best == null) return;
        ship.crew.remove(best);
        ship.crew.add(0, best);
        AeroShips.dirty();
    }

    /**
     * O inimigo a perseguir: o que o vigia apontou, vivo, com alarme ativo e a no máximo
     * {@code ships.engageLeash} blocos de onde a nave estava quando o combate começou.
     */
    @Nullable
    private static net.minecraft.world.entity.Entity engageTarget(ServerLevel level, AeroShip ship, long now) {
        if (!LweConfig.ENGAGE.get() || now >= ship.alarmUntil || ship.alarmTarget == null) return null;
        var e = level.getEntity(ship.alarmTarget);
        if (e == null || !e.isAlive()) return null;
        // Manobra de combate só contra outra nave (ou alguém bem perto): rodear um sujeito no chão lá embaixo é
        // desperdício (e a nave ficava gastando bala de canhão num tripulante inimigo que sobrou no mato).
        if (ShipTactics.shipOf(level, e) == null && e.distanceToSqr(AeroShips.worldPos(level, ship, ship.post).orElse(e.position())) > 30 * 30) return null;
        if (ship.engagedFrom != null && !ship.tactic.fleeing()) {
            double leash = LweConfig.ENGAGE_LEASH.get();
            double dx = e.getX() - ship.engagedFrom.x, dz = e.getZ() - ship.engagedFrom.z;
            if (dx * dx + dz * dz > leash * leash) return null;
        }
        return e;
    }

    /** Quantos segundos o ar quente do balão demora a responder à alavanca (o capitão olha esse tanto à frente). */
    private static final double LAG = 3.0;
    /** Quanto o capitão corrige a alavanca por (bloco/s) de diferença: de uma vez, e aos poucos (por segundo). */
    private static final double BURNER_P = 0.8, BURNER_I = 0.25;

    /** Distância mínima do chão: a quilha fica uns 5 blocos abaixo do timão; o capitão quer mais 10 de folga. */
    static final double HULL = 5, CLEAR = 10;
    /**
     * Altitude de cruzeiro e piso do combate, em blocos acima do chão embaixo do timão. Antes a nave viajava e lutava
     * a 15 blocos do chão (só a folga mínima), parecendo um barco no mato; o dono quer as naves no alto de verdade.
     */
    static final double CRUISE = 45, COMBAT_FLOOR = 35;
    /** Velocidade de viagem (blocos/s) com a hélice assistida. */
    static final double CRUISE_SPEED = 5;

    /** Altura de cruzeiro para o timão: o chão mais alto aqui e à frente, mais {@link #CRUISE}. */
    private static double cruise(ServerLevel level, double x, double z, double headingDeg) {
        return clearance(level, x, z, headingDeg) + CRUISE - CLEAR;
    }

    /** Altura mínima segura para o timão: o mais alto do chão (árvores incluídas) aqui e até 32 blocos à frente. */
    private static double clearance(ServerLevel level, double x, double z, double headingDeg) {
        double rad = Math.toRadians(headingDeg);
        double fx = -Math.sin(rad), fz = Math.cos(rad);
        int top = Integer.MIN_VALUE;
        for (int d = 0; d <= 32; d += 8) {
            int bx = Mth.floor(x + fx * d), bz = Mth.floor(z + fz * d);
            if (!level.hasChunk(bx >> 4, bz >> 4)) continue; // nunca carregar chunk para olhar o chão
            top = Math.max(top, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, bx, bz));
        }
        return top == Integer.MIN_VALUE ? Double.NEGATIVE_INFINITY : top + HULL + CLEAR;
    }

    /** Engenharia básica: com alguém vivo a bordo, o carvão vai para o motor quando o fogo está acabando. */
    private static void refuel(ServerLevel level, AeroShip ship) {
        if (ship.coal <= 0) return;
        int burn = AeroShips.fuel(level, ship);
        if (burn >= 0 && burn < 600) {
            AeroShips.fuel(level, ship, burn + COAL_TICKS);
            ship.coal--;
            AeroShips.dirty();
        }
    }

    /** Regra 5: ninguém vivo a bordo. Soltar tudo e desligar: sem ar quente e sem hélice a nave cai. */
    static void lost(ServerLevel level, AeroShip ship) {
        AeroShips.releaseHelm(level, ship);
        AeroShips.throttle(level, ship, 0);
        AeroShips.engineLever(level, ship, false);
        ship.state = AeroShip.State.LOST;
        ship.target = null;
        ship.status = "sem tripulação: caindo";
        AeroShips.dirty();
        LivingWorld.LOG.info("Living World: nave {} perdeu toda a tripulação e está caindo", ship.id);
    }

    /** A nave saiu do mundo carregado: a tripulação deixa de ser fixada (some com a nave, como qualquer NPC). */
    static void unloaded(AeroShip ship) {
        LweServer.get().flatMap(LweServer::embodiment).ifPresent(e -> ship.crew.forEach(e::unpin));
    }

    /** O corpo do tripulante; se ele não estiver no mundo, aparece no posto dele, na nave. */
    @Nullable
    private static CivilianBody crewBody(ServerLevel level, AeroShip ship, EmbodimentManager emb, Persona p, BlockPos spot) {
        emb.pin(p.id());
        Optional<PersonaBody> b = emb.body(p.id());
        if (b.isEmpty()) {
            // Está em terra: o corpo aparece onde a Persona está (no chão), não no convés.
            if (ship.fallen.contains(p.id())) return emb.embody(level, p).filter(x -> x instanceof CivilianBody && x.isAlive()).map(x -> (CivilianBody) x).orElse(null);
            Vec3 where = at(level, ship, spot);
            if (where == null) return null;
            b = emb.embodyAt(level, p, where);
        }
        return b.filter(x -> x instanceof CivilianBody && x.isAlive()).map(x -> (CivilianBody) x).orElse(null);
    }

    /**
     * Desvio com lado firme: de popa para o alvo (perto de 180°), qualquer balanço trocava o sinal e o timão ia de
     * um lado ao outro sem a nave nunca virar. Acima de 150° o capitão segue virando para o lado que escolheu.
     */
    static double commit(AeroShip ship, double err) {
        if (Math.abs(err) > 150 && ship.turnDir != 0 && Math.signum(err) != ship.turnDir) err = ship.turnDir * (360 - Math.abs(err));
        ship.turnDir = err >= 0 ? 1 : -1;
        return err;
    }

    /**
     * Pisando no terreno do mundo (caiu da nave)? Os blocos da nave ficam no plot do Sable: embaixo de quem está no
     * convés, no mundo, não há nada. Antes a regra era "3 blocos abaixo do timão", e o convés de baixo da Akis contava
     * como queda.
     */
    static boolean onTerrain(ServerLevel level, CivilianBody b) {
        BlockPos below = BlockPos.containing(b.getX(), b.getY() - 0.2, b.getZ());
        return !level.getBlockState(below).getCollisionShape(level, below).isEmpty();
    }

    /** Fora do posto: conserta o que faltar; se não há nada, fica num lugar de folga do convés. */
    private static void idle(ServerLevel level, AeroShip ship, CivilianBody b, UUID id, List<BlockPos> free) {
        BlockPos spot = free.isEmpty() ? ship.post : idleSpot(level, ship, id, free);
        if (ShipRepair.work(level, ship, b, id, spot)) { ShipLife.forget(ship, id); return; }
        // Folga: anda pelo barco e faz alguma coisa (ShipLife); sem mapa da nave, fica num lugar do convés.
        if (!ShipLife.idle(level, ship, b, id, level.getGameTime())) b.setDuty(at(level, ship, spot), null);
    }

    /**
     * Lugar de folga: um ponto livre do convés longe dos colegas (pelo menos 3 blocos, se der), sorteado entre os
     * que servem. Antes era "número sorteado módulo tamanho da lista", e a lista segue a ordem dos blocos: quem
     * sorteava números perto ficava no bloco vizinho, e todo mundo se amontoava num canto.
     */
    private static BlockPos idleSpot(ServerLevel level, AeroShip ship, UUID id, List<BlockPos> free) {
        BlockPos have = ship.idleSpot.get(id);
        if (have != null && free.contains(have)) return have;
        List<BlockPos> others = new ArrayList<>();
        for (var e : ship.idleSpot.entrySet()) if (!e.getKey().equals(id) && ship.crew.contains(e.getKey())) others.add(e.getValue());
        BlockPos pick = null;
        for (double minD : new double[] {9, 4, 2.25, 0}) { // 3 blocos, 2, 1,5, qualquer um
            List<BlockPos> ok = new ArrayList<>();
            for (BlockPos f : free) {
                boolean far = true;
                for (BlockPos o : others) if (o.distSqr(f) < minD || o.equals(f)) { far = false; break; }
                if (far) ok.add(f);
            }
            if (!ok.isEmpty()) { pick = ok.get(level.random.nextInt(ok.size())); break; }
        }
        if (pick == null) pick = free.get(level.random.nextInt(free.size()));
        ship.idleSpot.put(id, pick);
        return pick;
    }

    /** De tempos em tempos (30 s) um da folga troca de lugar: andam pelo convés em vez de ficarem parados. */
    private static void reshuffleIdle(AeroShip ship, long now) {
        if (now - ship.idleShuffle < 600) return;
        ship.idleShuffle = now;
        ship.idleSpot.keySet().removeIf(k -> !ship.crew.contains(k));
        if (ship.idleSpot.isEmpty()) return;
        List<UUID> ids = new ArrayList<>(ship.idleSpot.keySet());
        ship.idleSpot.remove(ids.get((int) (Math.random() * ids.size()))); // escolhe outro lugar longe dos colegas
    }

    /** Tira a luneta de quem não é mais vigia. */
    static void hold(CivilianBody b, @Nullable net.minecraft.world.item.ItemStack stack) {
        net.minecraft.world.item.ItemStack want = stack == null ? net.minecraft.world.item.ItemStack.EMPTY : stack;
        net.minecraft.world.item.ItemStack have = b.getMainHandItem();
        if (stack == null && !have.is(net.minecraft.world.item.Items.SPYGLASS)) return;
        if (!net.minecraft.world.item.ItemStack.isSameItem(have, want))
            b.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, want.copy());
    }

    /**
     * Lado do timão onde fica o volante (e o capitão), no plot: o FACING do próprio bloco. O {@code ship.post} não
     * serve para isso: o volante do Simulated tem a sua propriedade FACING (não a do HorizontalDirectionalBlock), então
     * a montagem deixava o posto em cima do próprio timão e a direção dava zero.
     */
    private static net.minecraft.core.Direction helmSide(ServerLevel level, AeroShip ship) {
        net.minecraft.world.level.block.state.BlockState st = level.getBlockState(ship.helm);
        for (net.minecraft.world.level.block.state.properties.Property<?> p : st.getProperties()) {
            if (p.getName().equals("facing") && st.getValue(p) instanceof net.minecraft.core.Direction d && d.getAxis().isHorizontal())
                return d;
        }
        int dx = ship.post.getX() - ship.helm.getX(), dz = ship.post.getZ() - ship.helm.getZ();
        net.minecraft.core.Direction d = net.minecraft.core.Direction.fromDelta(Integer.signum(dx), 0, Integer.signum(dz));
        return d != null && d.getAxis().isHorizontal() ? d : net.minecraft.core.Direction.NORTH;
    }

    /**
     * Onde o capitão fica: HELM_BACK blocos do centro do timão, do lado do volante. O volante sai do bloco (o plano dele fica a
     * ~0,8 bloco do centro); assim o corpo fica a uns 0,3 bloco do aro, sem atravessar o manche, e as mãos alcançam o
     * volante. Num modelo com posto do capitão marcado ({@code captain} no ship_layouts), fica de pé ali.
     */
    /** Para o log: onde está alguém em relação ao timão (casas do plot) e se está no chão, subindo ou agarrado. */
    /**
     * Encostado no próprio timão (a menos de 1,6 bloco dele no plano, no mesmo andar): alcança o leme como um
     * jogador. O capitão às vezes parava do lado do timão, longe do ponto "atrás" dele, e a nave nunca partia.
     */
    static boolean byHelm(SubLevelAccess body, AeroShip ship, CivilianBody b) {
        Vec3 r = body.logicalPose().transformPositionInverse(b.position());
        double dx = r.x - ship.helm.getX() - 0.5, dz = r.z - ship.helm.getZ() - 0.5, dy = r.y - ship.helm.getY();
        return dx * dx + dz * dz < 1.6 * 1.6 && dy > -1.5 && dy < 1.5 && !b.climbing();
    }

    static String whereRel(SubLevelAccess body, AeroShip ship, CivilianBody b) {
        Vec3 r = body.logicalPose().transformPositionInverse(b.position());
        return String.format(java.util.Locale.ROOT, "; está em %.1f %.1f %.1f do timão%s%s%s", r.x - ship.helm.getX() - 0.5, r.y - ship.helm.getY(),
                r.z - ship.helm.getZ() - 0.5, b.onGround() ? ", no chão" : ", no ar", b.climbing() ? ", escalando" : "", b.catching() ? ", agarrando" : "");
    }

    /** Quanto o capitão fica atrás do centro do timão: de braços esticados, como um jogador pilotando. */
    static final double HELM_BACK = 1.5;

    @Nullable
    static Vec3 behindHelm(ServerLevel level, AeroShip ship) {
        net.minecraft.core.Direction d = helmSide(level, ship);
        double px = ship.captainSpot != null ? ship.captainSpot.getX() + 0.5 : ship.helm.getX() + 0.5 + d.getStepX() * HELM_BACK;
        double pz = ship.captainSpot != null ? ship.captainSpot.getZ() + 0.5 : ship.helm.getZ() + 0.5 + d.getStepZ() * HELM_BACK;
        int y0 = ship.captainSpot != null ? ship.captainSpot.getY() : ship.helm.getY();
        // De pé no chão: num timão preso na parede (ou no teto) o bloco do timão fica acima do piso.
        Vec3 plot = new Vec3(px, floorY(level, px, pz, y0) + 0.02, pz);
        return AeroShips.body(level, ship).map(b -> b.logicalPose().transformPosition(plot)).orElse(null);
    }

    /**
     * Altura dos pés de quem fica de pé em (x, z) do plot, procurando o piso de {@code y0} + 1 até 4 blocos abaixo
     * (laje e escada contam pela altura de verdade do bloco).
     */
    static double floorY(ServerLevel level, double x, double z, int y0) {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        for (int y = y0 + 1; y >= y0 - 4; y--) {
            BlockPos at = new BlockPos(bx, y, bz);
            var below = level.getBlockState(at.below()).getCollisionShape(level, at.below());
            boolean free = level.getBlockState(at).getCollisionShape(level, at).isEmpty()
                    && level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty();
            if (free && !below.isEmpty()) return y - 1 + below.max(net.minecraft.core.Direction.Axis.Y);
        }
        return y0;
    }

    /** Para onde o capitão olha: por cima do volante, para a frente (olhar o centro do timão de perto entortava o pescoço). */
    @Nullable
    static Vec3 overHelm(ServerLevel level, AeroShip ship) {
        net.minecraft.core.Direction d = helmSide(level, ship);
        Vec3 plot = new Vec3(ship.helm.getX() + 0.5 - d.getStepX() * 3, ship.helm.getY() + 1.2, ship.helm.getZ() + 0.5 - d.getStepZ() * 3);
        return AeroShips.body(level, ship).map(b -> b.logicalPose().transformPosition(plot)).orElse(null);
    }

    /** Lugares do convés que não são o posto do capitão, um canhão ou o lugar de um artilheiro. */
    private static List<BlockPos> freeDeck(ServerLevel level, AeroShip ship) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos d : ship.deck) {
            BlockPos below = d.below();
            // Nunca em cima de um controle (timão, alavancas, motor) nem de um canhão.
            boolean taken = d.equals(ship.post) || d.equals(ship.helm) || d.equals(ship.lookout) || d.equals(ship.captainSpot)
                    || below.equals(ship.helm) || below.equals(ship.throttle) || below.equals(ship.engineLever)
                    || below.equals(ship.engine) || below.equals(ship.burner)
                    || d.equals(ship.crank) || d.equals(ship.crankPost) || d.equals(ship.board); // manivela, quem gira e a portinhola
            for (AeroShip.Cannon c : ship.cannons) taken |= d.equals(c.pos) || d.equals(c.post()) || below.equals(c.pos);
            // O convés muda depois da montagem (corda instalada, estrago): só vale onde ainda há chão e espaço livre.
            taken |= d.equals(ship.winch) || level.getBlockState(below).getCollisionShape(level, below).isEmpty()
                    || !level.getBlockState(d).getCollisionShape(level, d).isEmpty();
            if (!taken) out.add(d);
        }
        return out;
    }

    /** Onde ficar de pé: o chão do bloco, no mundo. */
    @Nullable
    static Vec3 at(ServerLevel level, AeroShip ship, BlockPos plot) {
        return AeroShips.body(level, ship).map(b -> b.logicalPose().transformPosition(new Vec3(plot.getX() + 0.5, plot.getY() + 0.05, plot.getZ() + 0.5))).orElse(null);
    }

    @Nullable
    static Vec3 center(ServerLevel level, AeroShip ship, BlockPos plot) {
        return AeroShips.worldPos(level, ship, plot).orElse(null);
    }
}
