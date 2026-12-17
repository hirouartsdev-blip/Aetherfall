package dev.aetherfall.lwe.ship.aero;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.magic.MagicService;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Naves longe dos jogadores, em qualidade baixa (como o Distant Horizons faz com o terreno): a nave sai do Sable e
 * vira só um registro, que voa em linha reta a velocidade de cruzeiro, gasta carvão, cumpre a missão do diretor e
 * troca tiros com outro registro inimigo por sorteio. Quando um jogador chega perto, a nave é montada de novo no
 * lugar onde o registro está, com a mesma tripulação, carga e estragos, e volta a ser física.
 *
 * <p>Também é aqui o estaleiro: vila grande da facção, com madeira e carvão no estoque, constrói uma nave e escolhe
 * a tripulação entre os moradores (um mago, se houver).
 */
final class PaperShips {
    /** Jogador a menos disto (na horizontal): o registro vira nave. Mais longe que {@link #FAR}: a nave vira registro. */
    static final double NEAR = 96, FAR = 128;
    /** Velocidade no papel para nave que ainda não voou de verdade (depois, a medida: {@link AeroShip#cruise}). */
    static final double SPEED = 2, ARRIVE = 16;
    /** Duas naves inimigas no papel a menos disto se enfrentam. */
    static final double FIGHT = 64;
    /** Estaleiro: a cada quantos ticks as vilas pensam em construir. */
    static final int YARD_EVERY = 20 * 300;
    /** Custo em madeira (tábuas; tronco vale 4) e carvão para a primeira viagem. */
    static final int YARD_WOOD = 96, YARD_COAL = 6;
    /** Descanso em casa entre uma missão e outra (ticks: meio dia de jogo). */
    static final int REST = 12000;

    private PaperShips() {}

    static void tick(ServerLevel level, ShipsData data, long now) {
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        for (AeroShip s : new ArrayList<>(data.ships)) {
            if ((now + s.id) % 20 != 0) continue;
            if (s.paper) fly(level, data, sim, s, now);
            else if (s.auto && s.state == AeroShip.State.CREWED && aboard(s) && !stow(level, s, now, false)) keepLoaded(level, s);
            if (!s.paper) forget(level, data, s, now);
        }
        if (sim != null && now % YARD_EVERY == 0) yard(level, data, sim, now);
        if (now % 40 == 0) sendFar(level, data);
        if (now % 200 == 0) dedupe(level, data);
    }

    /** Cada jogador recebe as naves no papel ao alcance de vista distante (o cliente com DH as desenha). */
    private static void sendFar(ServerLevel level, ShipsData data) {
        for (ServerPlayer pl : level.players()) {
            List<dev.aetherfall.lwe.ship.far.FarShips.Far> l = new ArrayList<>();
            for (AeroShip s : data.ships) {
                if (!s.paper) continue;
                double d = Math.hypot(s.paperPos.x - pl.getX(), s.paperPos.z - pl.getZ());
                if (d >= dev.aetherfall.lwe.ship.far.FarShips.RANGE) continue;
                dev.aetherfall.lwe.ship.far.FarShapes.ensure(level, pl, s.template);
                l.add(new dev.aetherfall.lwe.ship.far.FarShips.Far(s.id, s.template, (float) s.paperPos.x, (float) s.paperPos.y, (float) s.paperPos.z, s.paperYaw));
            }
            dev.aetherfall.lwe.ship.far.FarShips.send(pl, l);
        }
    }

    // ------------------------------------------------------------------ nave → registro

    static boolean stow(ServerLevel level, AeroShip s, long now, boolean force) {
        var body = AeroShips.body(level, s).orElse(null);
        if (!(body instanceof ServerSubLevel sub)) return false;
        var p = body.logicalPose().position();
        Vec3 pos = new Vec3(p.x(), p.y(), p.z());
        if ((!force && (playerNear(level, pos, FAR) || s.crew.isEmpty() || now < s.restoreUntil)) || ShipRope.phase(s) != ShipRope.Phase.STOWED || !s.contracts.isEmpty())
            return false;
        // Combate, alarme ou reabastecimento em andamento: só segura a nave no mundo se alguém pode ver. Sem jogador
        // perto, o resto acontece no papel (antes duas naves inimigas se viam, nenhuma virava papel e a outra voltava).
        if (!force && (s.alarmUntil > now || s.supply.active || s.resume != null) && playerNear(level, pos, FAR * 2)) return false;
        s.paperPos = pos;
        s.paperYaw = (float) AeroShips.yaw(body, s);
        // No papel o abastecimento e o combate são resumidos: o que estava em andamento termina aqui.
        s.supply.active = false;
        s.resume = null;
        s.alarmUntil = 0;
        s.paperBroken.clear();
        for (int i = 0; i < s.designPos.size(); i++)
            if (level.getBlockState(s.designPos.get(i)).getBlock() != s.designState.get(i).getBlock()) s.paperBroken.add(i);
        s.paperGuns = s.cannons.size();
        s.paperRope = s.winch != null && s.hook != null;
        var emb = LweServer.get().flatMap(LweServer::embodiment).orElse(null);
        for (UUID id : new ArrayList<>(s.crew)) {
            if (s.fallen.contains(id)) { s.crew.remove(id); continue; } // ficou em terra: volta a ser morador comum
            if (emb == null) continue;
            emb.unpin(id);
            emb.body(id).ifPresent(b -> b.discard());
        }
        s.fallen.clear();
        s.jobs.clear();
        s.damaged.clear();
        // Tira junto o que está preso à nave por junta (o leme do airship é outro sub-level): sobrando sozinho, o
        // Sable reclama "Sub-level dependency does not exist" toda vez que o chunk carrega.
        // Só as partes que os blocos da própria nave criaram (o rolamento guarda o "SubLevelID" da peça que gira):
        // a corrente de ligações do Sable também pega outra nave encostada ou presa por corda.
        var container = SubLevelContainer.getContainer(level);
        for (BlockPos dp : s.designPos) {
            var be = level.getBlockEntity(dp);
            if (be == null) continue;
            var tag = be.saveWithoutMetadata(level.registryAccess());
            if (!tag.hasUUID("SubLevelID")) continue;
            var part = container.getSubLevel(tag.getUUID("SubLevelID"));
            if (part != null && part != sub && !isShip(level, part)) container.removeSubLevel(part, SubLevelRemovalReason.REMOVED);
        }
        container.removeSubLevel(sub, SubLevelRemovalReason.REMOVED);
        s.paper = true;
        AeroShips.dirty();
        LivingWorld.LOG.info("Living World: nave {} longe dos jogadores: segue no papel em {} {} {} ({} blocos quebrados)",
                s.id, (int) pos.x, (int) pos.y, (int) pos.z, s.paperBroken.size());
        return true;
    }

    /** O sub-level é o corpo de alguma nave conhecida? */
    private static boolean isShip(ServerLevel level, Object sub) {
        for (AeroShip o : AeroShips.all()) if (AeroShips.body(level, o).orElse(null) == sub) return true;
        return false;
    }

    /**
     * Dois registros apontando para o mesmo corpo (o de uma nave que perdeu o corpo e o plot foi reaproveitado): fica
     * o mais novo; o antigo sai da lista e a tripulação dele volta a ser gente comum.
     */
    private static void dedupe(ServerLevel level, ShipsData data) {
        java.util.Map<Object, AeroShip> owner = new java.util.HashMap<>();
        for (AeroShip s : new ArrayList<>(data.ships)) {
            if (s.paper) continue;
            Object b = AeroShips.body(level, s).orElse(null);
            if (b == null) continue;
            AeroShip prev = owner.putIfAbsent(b, s);
            if (prev == null) continue;
            AeroShip old = prev.id < s.id ? prev : s;
            owner.put(b, prev.id < s.id ? s : prev);
            data.ships.remove(old);
            LweServer.get().flatMap(LweServer::embodiment).ifPresent(e -> old.crew.forEach(e::unpin));
            data.setDirty();
            LivingWorld.LOG.warn("Living World: nave {} apontava para o corpo da nave {}; registro antigo removido", old.id, owner.get(b).id);
        }
    }

    /** Mantém o chão embaixo da nave física carregado até ela poder virar registro (antes, ela congelava). */
    private static final net.minecraft.server.level.TicketType<net.minecraft.world.level.ChunkPos> KEEP =
            net.minecraft.server.level.TicketType.create("lwe_ship", java.util.Comparator.comparingLong(net.minecraft.world.level.ChunkPos::toLong), 100);

    /** Dias de jogo que uma nave sem ninguém e fora do mundo carregado ainda fica na lista. */
    static final long FORGET = 3 * 24000L;

    /**
     * Nave sem tripulação e sem casco carregado há dias: sai da lista. O casco (se existe) fica onde está, como
     * destroço que o jogador pode achar; ninguém mais cuida dele. Antes a lista crescia sem parar.
     */
    private static void forget(ServerLevel level, ShipsData data, AeroShip s, long now) {
        boolean orphan = !aboard(s) && AeroShips.body(level, s).isEmpty();
        if (!orphan) { if (s.orphanSince != 0) { s.orphanSince = 0; AeroShips.dirty(); } return; }
        if (s.orphanSince == 0) { s.orphanSince = now; AeroShips.dirty(); return; }
        if (now - s.orphanSince < FORGET) return;
        data.ships.remove(s);
        AeroShips.dirty();
        // Quem caiu e ficou em terra volta a ser morador comum (a nave não vem mais buscar).
        var emb = LweServer.get().flatMap(LweServer::embodiment).orElse(null);
        if (emb != null) for (UUID id : s.crew) emb.unpin(id);
        if (!s.crew.isEmpty()) ShipNews.tell(dev.aetherfall.lwe.sim.chronicle.NewsKind.SHIP_LOST, s.home, "Uma nave de " + ShipNews.town(s.home) + " ficou abandonada; a tripulação voltou por terra.");
        LivingWorld.LOG.info("Living World: nave {} ({}) esquecida: sem tripulação e fora do mundo há {} dias", s.id, s.template, (now - s.orphanSince) / 24000);
    }

    /** No papel, carvão para menos disto: vai reabastecer (1 carvão dura ~1 minuto de voo). */
    static final int PAPER_COAL_LOW = 6;

    /**
     * Sem carvão longe de porto: a nave fica pairando. Depois de um dia assim a tripulação desiste, desce e volta
     * a pé para casa; a nave some da lista e vira notícia.
     */
    private static void stranded(ServerLevel level, ShipsData data, @Nullable WorldSim sim, AeroShip s, long now) {
        if (s.orphanSince == 0) { s.orphanSince = now; AeroShips.dirty(); return; }
        if (now - s.orphanSince < 24000) return;
        data.ships.remove(s);
        AeroShips.dirty();
        var emb = LweServer.get().flatMap(LweServer::embodiment).orElse(null);
        if (emb != null) for (UUID id : s.crew) emb.unpin(id);
        if (sim != null && s.home != null) {
            Settlement home = sim.communities().settlements().stream().filter(x -> x.id().equals(s.home)).findFirst().orElse(null);
            if (home != null) {
                var loc = DimensionKeys.location(level, new Vec3(home.center().x(), home.center().y(), home.center().z()));
                for (UUID id : s.crew) sim.personas().get(id).filter(Persona::alive).ifPresent(p -> sim.movePersona(p, loc));
            }
        }
        LivingWorld.LOG.info("Living World: nave {} sem carvão longe de porto: a tripulação desistiu e voltou a pé", s.id);
        ShipNews.tell(dev.aetherfall.lwe.sim.chronicle.NewsKind.SHIP_LOST, s.home, "Uma nave de " + ShipNews.town(s.home) + " ficou sem carvão no meio do caminho; a tripulação voltou a pé.");
    }

    /** Alguém da tripulação ainda está a bordo (não caiu nem ficou em terra)? */
    static boolean aboard(AeroShip s) {
        for (UUID id : s.crew) if (!s.fallen.contains(id)) return true;
        return false;
    }

    private static void keepLoaded(ServerLevel level, AeroShip s) {
        var body = AeroShips.body(level, s);
        if (body.isPresent()) {
            var p = body.get().logicalPose().position();
            s.paperPos = new Vec3(p.x(), p.y(), p.z()); // última posição vista
        } else if (s.paperPos.equals(Vec3.ZERO)) return;
        // Sem corpo (o chunk descarregou ou o servidor reiniciou): carrega o chunk da última posição; o Sable traz a
        // nave de volta e, sem jogador perto, ela vira papel no próximo segundo.
        var cp = new net.minecraft.world.level.ChunkPos(BlockPos.containing(s.paperPos));
        level.getChunkSource().addRegionTicket(KEEP, cp, 3, cp);
    }

    // ------------------------------------------------------------------ registro → nave

    static boolean unstow(ServerLevel level, AeroShip s) {
        // O giro de montagem cuja proa fica mais perto do rumo do registro.
        Rotation best = Rotation.NONE;
        double bd = 999;
        for (Rotation r : Rotation.values()) {
            var d = r.rotate(s.bowBase);
            double yaw = Math.toDegrees(Math.atan2(-d.getStepX(), d.getStepZ()));
            double diff = Math.abs(net.minecraft.util.Mth.wrapDegrees(yaw - s.paperYaw));
            if (diff < bd) { bd = diff; best = r; }
        }
        BlockPos at = BlockPos.containing(s.paperPos).offset(-8, -4, -8);
        AeroShip n = null;
        // Procura espaço livre: subindo e, se preciso, um pouco para os lados (casas, morro e árvores perto do porto).
        String why = null;
        outer:
        for (int dy = 0; dy <= 48; dy += 8)
            for (int[] side : new int[][]{{0, 0}, {12, 0}, {-12, 0}, {0, 12}, {0, -12}}) {
                BlockPos tryAt = at.offset(side[0], dy, side[1]);
                if (tryAt.getY() + 24 > level.getMaxBuildHeight()) break outer;
                try {
                    n = AeroShips.spawn(level, s.template, tryAt, best, s.id);
                    break outer;
                } catch (AeroShips.ShipException e) {
                    why = e.getMessage();
                    if (why != null && why.contains("não está carregada")) break outer; // esperar o chão carregar
                }
            }
        if (n == null) {
            if (level.getGameTime() >= s.unstowLogAt) {
                LivingWorld.LOG.info("Living World: nave {} ({}) não conseguiu voltar ao mundo perto do jogador em {} {} {}: {}",
                        s.id, s.template, (int) s.paperPos.x, (int) s.paperPos.y, (int) s.paperPos.z, why);
                s.unstowLogAt = level.getGameTime() + 1200;
            }
            return false;
        }
        n.crew.addAll(s.crew);
        // Perto do jogador a vila pode ter dado corpo a um tripulante no chão (onde a Persona estava): esse corpo some
        // e ele aparece no convés. Antes o corpo do chão era reaproveitado e contava como "caiu da nave".
        var emb = LweServer.get().flatMap(LweServer::embodiment).orElse(null);
        if (emb != null) for (UUID id : n.crew) emb.body(id).ifPresent(b -> b.discard());
        n.target = s.target;
        n.holdY = s.holdY;
        n.coal = s.coal;
        n.ammo = s.ammo;
        n.repairStock = s.repairStock;
        n.auto = s.auto;
        n.escortOf = s.escortOf;
        n.mission = s.mission;
        n.home = s.home;
        n.paperPos = s.paperPos; // última posição conhecida: se o chão descarregar antes do primeiro tique, é aqui que ela é buscada
        if (n.mission != null) { n.mission.dockUntil = -1; n.mission.unloading = false; }
        for (int i : s.paperBroken)
            if (i >= 0 && i < n.designPos.size() && !n.designPos.get(i).equals(n.helm))
                level.setBlock(n.designPos.get(i), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        AeroShips.dirty();
        LivingWorld.LOG.info("Living World: nave {} ({}) volta ao mundo perto de um jogador em {} {} {}, {} tripulantes",
                n.id, n.template, (int) s.paperPos.x, (int) s.paperPos.y, (int) s.paperPos.z, n.crew.size());
        return true;
    }

    // ------------------------------------------------------------------ voo no papel (1 vez por segundo)

    private static void fly(ServerLevel level, ShipsData data, @Nullable WorldSim sim, AeroShip s, long now) {
        if (s.supply.active || s.resume != null) { s.supply.active = false; s.resume = null; } // registros antigos
        if (sim != null) s.crew.removeIf(id -> sim.personas().get(id).map(p -> !p.alive()).orElse(true));
        if (s.state != AeroShip.State.CREWED || s.crew.isEmpty()) {
            data.ships.remove(s);
            AeroShips.dirty();
            LivingWorld.LOG.info("Living World: nave {} sem tripulação no papel: perdida", s.id);
            ShipNews.tell(dev.aetherfall.lwe.sim.chronicle.NewsKind.SHIP_LOST, s.home, "Uma nave de " + ShipNews.town(s.home) + " sumiu: a tripulação nunca voltou.");
            return;
        }
        // Só monta onde o mundo está rodando de verdade (entidades andando), não na beirada carregada à toa: antes a
        // nave voltava a 94 blocos do jogador com distância de simulação 6, o chão descarregava em seguida e ela ficava
        // congelada fora do mundo, sem virar registro de novo.
        if (playerNear(level, s.paperPos, NEAR) && level.isPositionEntityTicking(BlockPos.containing(s.paperPos)) && now >= s.unstowRetry) {
            if (unstow(level, s)) return;
            s.unstowRetry = now + 100; // não tenta montar a cada tick: 5 s até a próxima
        }
        if (sim == null) return;
        Key dim = DimensionKeys.dimension(level);
        Optional<Key> faction = ShipDirector.faction(sim, s);

        // Nave física inimiga perto (está em combate ou com a corda, por isso não virou registro): este registro é
        // montado para a luta acontecer de verdade, com canhões e tripulação.
        if (faction.isPresent() && level.isLoaded(BlockPos.containing(s.paperPos)))
            for (AeroShip o : data.ships) {
                if (o.paper || o.state != AeroShip.State.CREWED) continue;
                Optional<Key> of = ShipDirector.faction(sim, o);
                var ob = AeroShips.body(level, o).orElse(null);
                if (ob == null || of.isEmpty() || !ShipDirector.hostile(sim, faction.get(), of.get())) continue;
                var op = ob.logicalPose().position();
                if (Math.hypot(op.x() - s.paperPos.x, op.z() - s.paperPos.z) < FIGHT * 1.5 && playerNear(level, s.paperPos, FAR * 2) && unstow(level, s)) return;
            }
        // Combate: outro registro inimigo perto. Cada um atira uma vez por segundo enquanto tiver bala.
        for (AeroShip o : data.ships) {
            if (o == s || !o.paper || faction.isEmpty() || o.paperPos.distanceTo(s.paperPos) > FIGHT) continue;
            Optional<Key> of = ShipDirector.faction(sim, o);
            if (of.isEmpty() || !ShipDirector.hostile(sim, faction.get(), of.get())) continue;
            if (s.ammo > 0 && s.paperGuns > 0) {
                s.ammo--;
                if (level.random.nextFloat() < 0.15f * Math.min(4, s.paperGuns)) hit(level, data, sim, o, now);
            }
            return; // parada, trocando tiros
        }
        if (!s.paperBroken.isEmpty() && s.repairStock > 0 && level.random.nextInt(5) == 0) {
            s.paperBroken.remove(s.paperBroken.size() - 1);
            s.repairStock--;
        }

        if (now >= s.paperRest) ShipDirector.tick(level, s, now);
        Settlement port = null;
        // Pouco carvão (ou bala, para quem tem canhão): desvia para o porto amigo mais perto, mesmo no meio da missão,
        // e depois retoma. Porto que não tinha o item fica de lado por um dia (antes a nave esperava lá para sempre).
        boolean dry = now < s.supplyDryUntil;
        boolean low = s.coal < PAPER_COAL_LOW || (!dry && s.paperGuns > 0 && s.ammo < ShipSupply.AMMO_LOW);
        if (low && faction.isPresent()) port = ShipSupply.nearestFriendly(sim, faction.get(), dim, s.paperPos.x, s.paperPos.z, ShipSupply.SEARCH);

        Vec3 goal = port != null ? ShipDirector.over(level, port, 30) : s.target;
        if (s.escortOf >= 0) {
            AeroShip lead = AeroShips.get(s.escortOf).orElse(null);
            Vec3 lp = lead == null ? null : lead.paper ? lead.paperPos : AeroShips.body(level, lead).map(b -> { var q = b.logicalPose().position(); return new Vec3(q.x(), q.y(), q.z()); }).orElse(null);
            if (lead == null || lead.state != AeroShip.State.CREWED) s.escortOf = -1;
            else if (lp != null) goal = lp.add(ShipMission.ESCORT_GAP, 0, 0);
        }
        if (goal == null) return;
        double dx = goal.x - s.paperPos.x, dz = goal.z - s.paperPos.z, d = Math.hypot(dx, dz);
        double cruise = goal.y + (s.mission != null && s.mission.kind == ShipMission.Kind.RAID ? 0 : 24);
        if (d > ARRIVE) {
            if (s.coal <= 0) { stranded(level, data, sim, s, now); return; } // sem carvão a hélice para: fica pairando
            s.orphanSince = 0;
            double step = Math.min(d, Double.isNaN(s.cruise) ? SPEED : s.cruise);
            double dy = Math.max(-1, Math.min(1, cruise - s.paperPos.y));
            s.paperPos = s.paperPos.add(dx / d * step, dy, dz / d * step);
            s.paperYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            if (level.random.nextInt(60) == 0) s.coal--;
            if ((now / 20) % 10 == 0) movePeople(level, sim, s);
            AeroShips.dirty();
            return;
        }
        if (s.escortOf >= 0) return;
        if (port != null && ShipDirector.settlementAt(sim, dim, s.paperPos.x, s.paperPos.z) == port) {
            // Atracada no porto: tenta carregar (de minuto em minuto quando o porto estava sem). Sem carvão, espera aqui
            // até a vila ter; sem bala, segue sem.
            if (!dry || (now / 20) % 60 == 0)
                for (int i = 0; i < 40 && ShipSupply.batch(sim, port, s, s.supply, now) > 0; i++) {}
            if (!dry && (s.coal < PAPER_COAL_LOW || s.paperGuns > 0 && s.ammo < ShipSupply.AMMO_LOW)) {
                s.supplyDryUntil = now + 24000;
                LivingWorld.LOG.info("Living World: nave {} (no papel): {} está sem {}", s.id, port.name(), s.coal < PAPER_COAL_LOW ? "carvão; espera atracada" : "balas; segue sem");
            }
            if (s.mission == null && s.target != null && ShipDirector.settlementAt(sim, dim, s.target.x, s.target.z) == port) s.target = null;
            return;
        }
        arrive(level, sim, s, dim, now);
    }

    /** Chegou ao ponto da missão: o que a nave de verdade faria lá, resumido. */
    private static void arrive(ServerLevel level, WorldSim sim, AeroShip s, Key dim, long now) {
        ShipMission m = s.mission;
        if (m == null || m.stops.isEmpty()) { s.target = null; return; }
        Settlement here = ShipDirector.settlementAt(sim, dim, s.paperPos.x, s.paperPos.z);
        Settlement h0 = s.home == null ? null : sim.communities().settlements().stream().filter(x -> x.id().equals(s.home)).findFirst().orElse(null);
        final Settlement home = h0 != null ? h0 : ShipDirector.faction(sim, s).map(f -> ShipSupply.nearestFriendly(sim, f, dim, m.stops.get(0).x, m.stops.get(0).z, 200)).orElse(null);
        boolean done = false;
        switch (m.kind) {
            case RAID -> {
                if (m.leg == 1 && here != null) {
                    int took = 0;
                    for (int k = 0; k < 4; k++) {
                        Key item = here.stockpile().first(x -> here.stockpile().count(x) >= 4);
                        if (item == null) break;
                        int n = sim.stockOut(here, item, 8, StockReason.PLUNDERED, now);
                        if (home != null) sim.stockIn(home, item, n, StockReason.LOOT, now);
                        took += n;
                    }
                    List<UUID> res = new ArrayList<>(here.residents());
                    here.leader().ifPresent(res::remove);
                    int killed = 0;
                    if (res.size() > 3 && s.ammo > 0)
                        for (int k = 0; k < 1; k++)
                            if (level.random.nextFloat() < 0.25f) {
                                UUID v = res.remove(level.random.nextInt(res.size()));
                                sim.personas().get(v).ifPresent(p -> sim.killPersona(p, now));
                                killed++;
                            }
                    s.ammo = Math.max(0, s.ammo - 6);
                    for (int k = level.random.nextInt(4); k > 0; k--) s.paperBroken.add(level.random.nextInt(Math.max(1, s.designPos.size() > 0 ? s.designPos.size() : 300)));
                    LivingWorld.LOG.info("Living World: nave {} (no papel) ataca {}: {} itens saqueados, {} mortos", s.id, here.name(), took, killed);
                    ShipNews.tell(dev.aetherfall.lwe.sim.chronicle.NewsKind.RAID, here.id(), "Uma nave de " + ShipNews.town(s.home) + " desceu sobre " + here.name() + " e levou " + took + " coisas do estoque" + (killed > 0 ? "; " + killed + " morador(es) morreram." : "."));
                    m.leg = 0;
                } else done = true;
            }
            case CARGO -> {
                if (m.leg == 1 && here != null && home != null && here != home) {
                    Key item = home.stockpile().first(x -> home.stockpile().count(x) >= 32);
                    int n = item == null ? 0 : sim.stockOut(home, item, Math.max(1, m.cargo), StockReason.TRADED, now);
                    if (n > 0) sim.stockIn(here, item, n, StockReason.TRADED, now);
                    LivingWorld.LOG.info("Living World: nave {} (no papel) entrega {} {} em {}", s.id, n, item == null ? "-" : item.path(), here.name());
                    if (n > 0) ShipNews.tell(dev.aetherfall.lwe.sim.chronicle.NewsKind.TRADE_ROUTE, here.id(), "Chegou a " + here.name() + " uma nave de carga de " + ShipNews.town(s.home) + ".");
                    m.leg = 0;
                } else done = true;
            }
            case TRANSPORT -> {
                if (m.leg == m.stops.size() - 1) {
                    Vec3 ground = m.stops.get(m.leg);
                    for (UUID id : m.passengers) {
                        s.crew.remove(id);
                        sim.personas().get(id).ifPresent(p -> sim.movePersona(p, DimensionKeys.location(level, ground)));
                        ShipDirector.settle(sim, dim, id, ground);
                    }
                    m.passengers.clear();
                    done = true;
                } else m.leg++;
            }
            case TRADE -> {
                if (m.fairUntil > 0) {
                    // Mercador da feira longe dos jogadores: vende na feira (mercadoria de casa vai para a vila) e volta.
                    if (m.leg == 1 && here != null && home != null && here != home) {
                        Key item = home.stockpile().first(x -> home.stockpile().count(x) >= 16);
                        int n = item == null ? 0 : sim.stockOut(home, item, 8, StockReason.TRADED, now);
                        if (n > 0) sim.stockIn(here, item, n, StockReason.TRADED, now);
                        LivingWorld.LOG.info("Living World: nave {} (no papel) vende na feira de {}: {} {}", s.id, here.name(), n, item == null ? "-" : item.path());
                        ShipNews.tell(dev.aetherfall.lwe.sim.chronicle.NewsKind.TRADE_ROUTE, here.id(), "A nave mercante de " + ShipNews.town(s.home) + " passou a tarde na feira de " + here.name() + ".");
                        m.leg = 0;
                    } else done = true;
                } else {
                    m.leg = (m.leg + 1) % m.stops.size();
                    if (m.leg == 0) m.trips++;
                }
            }
            default -> { // patrulha e mercador: só seguem a rota
                m.leg = (m.leg + 1) % m.stops.size();
                if (m.leg == 0) m.trips++;
            }
        }
        if (done) {
            s.paperRest = now + REST;
            s.mission = null;
            s.target = null;
        } else s.target = m.stops.get(m.leg);
        AeroShips.dirty();
    }

    /** Um tiro acertou o registro {@code o}: bloco quebrado, às vezes um tripulante morto; estrago demais derruba. */
    private static void hit(ServerLevel level, ShipsData data, WorldSim sim, AeroShip o, long now) {
        int size = o.designPos.isEmpty() ? 300 : o.designPos.size();
        o.paperBroken.add(level.random.nextInt(size));
        if (level.random.nextFloat() < 0.08f && !o.crew.isEmpty())
            sim.personas().get(o.crew.get(level.random.nextInt(o.crew.size()))).ifPresent(p -> sim.killPersona(p, now));
        if (o.paperBroken.size() > Math.max(12, size * 0.15)) {
            for (UUID id : o.crew)
                sim.personas().get(id).ifPresent(p -> {
                    if (level.random.nextBoolean()) sim.killPersona(p, now);
                    else sim.movePersona(p, DimensionKeys.location(level, new Vec3(o.paperPos.x, p.location().y(), o.paperPos.z)));
                });
            data.ships.remove(o);
            LivingWorld.LOG.info("Living World: nave {} derrubada em combate no papel perto de {} {}", o.id, (int) o.paperPos.x, (int) o.paperPos.z);
            ShipNews.tell(dev.aetherfall.lwe.sim.chronicle.NewsKind.SHIP_LOST, o.home, "Uma nave de " + ShipNews.town(o.home) + " foi derrubada em combate no céu.");
        }
        AeroShips.dirty();
    }

    private static void movePeople(ServerLevel level, WorldSim sim, AeroShip s) {
        var loc = DimensionKeys.location(level, s.paperPos);
        for (UUID id : s.crew) sim.personas().get(id).filter(Persona::alive).ifPresent(p -> sim.movePersona(p, loc));
    }

    private static boolean playerNear(ServerLevel level, Vec3 p, double r) {
        for (ServerPlayer pl : level.players())
            if (!pl.isSpectator() && Math.hypot(pl.getX() - p.x, pl.getZ() - p.z) < r) return true;
        return false;
    }

    // ------------------------------------------------------------------ estaleiro

    @Nullable
    static String templateFor(Key faction) {
        return switch (faction.path()) {
            case "merchant_guild" -> "airship_villager";
            case "pillager_legion" -> "airship_pillager";
            case "mossfang_clan" -> "airship_goblin";
            default -> null;
        };
    }

    /** Cada vila que pode (tamanho, madeira, carvão, gente) constrói uma nave; no máximo uma por passada. */
    static boolean yard(ServerLevel level, ShipsData data, WorldSim sim, long now) {
        Key dim = DimensionKeys.dimension(level);
        for (Settlement v : sim.communities().settlements()) {
            if (v.abandoned() || v.faction().isEmpty() || !v.center().dimension().equals(dim)) continue;
            int cap = switch (v.tier()) {
                case HAMLET, VILLAGE -> 1;
                case TOWN -> 2;
                case CAPITAL -> 3;
                default -> 0;
            };
            String template = templateFor(v.faction().get());
            if (cap == 0 || template == null) continue;
            long have = data.ships.stream().filter(x -> v.id().equals(x.home) && x.state == AeroShip.State.CREWED).count();
            if (have >= cap) continue;
            var inv = v.stockpile();
            Key log = inv.first(k -> k.path().endsWith("_log") && inv.count(k) * 4 >= YARD_WOOD);
            Key planks = inv.first(k -> k.path().endsWith("_planks") && inv.count(k) >= YARD_WOOD);
            int coal = inv.count(ShipSupply.COAL) + inv.count(ShipSupply.CHARCOAL);
            if ((log == null && planks == null) || coal < YARD_COAL) continue;
            List<Persona> crew = pickCrew(sim, data, v);
            if (crew.size() < 3) continue;
            if (log != null) sim.stockOut(v, log, YARD_WOOD / 4, StockReason.BUILT, now);
            else sim.stockOut(v, planks, YARD_WOOD, StockReason.BUILT, now);
            AeroShip s = new AeroShip(data.nextId++, template, BlockPos.ZERO, BlockPos.ZERO, null, null, null, null, new ArrayList<>());
            s.paper = true;
            s.home = v.id();
            s.paperPos = new Vec3(v.center().x(), v.center().y() + 40, v.center().z());
            s.paperGuns = ShipLayout.load(level.getServer(), template).cannons().size();
            for (Persona p : crew) s.crew.add(p.id());
            for (int i = 0; i < 40 && ShipSupply.batch(sim, v, s, s.supply, now) > 0; i++) {}
            data.ships.add(s);
            data.setDirty();
            movePeople(level, sim, s);
            LweServer.get().ifPresent(LweServer::markDirty);
            LivingWorld.LOG.info("Living World: {} construiu a nave {} ({}); tripulação: {}", v.name(), s.id, template,
                    String.join(", ", crew.stream().map(Persona::name).toList()));
            ShipNews.tell(dev.aetherfall.lwe.sim.chronicle.NewsKind.SHIP, v.id(), v.name() + " terminou uma nave nova no estaleiro; " + crew.size() + " moradores embarcaram nela.");
            return true;
        }
        return false;
    }

    /** Até 4 moradores (ficam pelo menos 5 em casa) da facção da vila, que não sejam o líder nem já estejam numa nave; o mago entra por último. */
    private static List<Persona> pickCrew(WorldSim sim, ShipsData data, Settlement v) {
        List<UUID> taken = new ArrayList<>();
        for (AeroShip x : data.ships) taken.addAll(x.crew);
        List<Persona> plain = new ArrayList<>(), mages = new ArrayList<>();
        for (UUID id : v.residentList()) {
            if (taken.contains(id) || v.leader().map(id::equals).orElse(false)) continue;
            Persona p = sim.personas().get(id).orElse(null);
            if (p == null || !p.alive() || !p.faction().equals(v.faction())) continue;
            boolean mage = MagicService.isMage(p.profession().flatMap(sim.definitions()::profession));
            (mage ? mages : plain).add(p);
        }
        int room = Math.min(4, v.residentList().size() - 5); // a vila não fica vazia
        List<Persona> out = new ArrayList<>(plain.subList(0, Math.max(0, Math.min(plain.size(), room - (mages.isEmpty() ? 0 : 1)))));
        if (!mages.isEmpty() && out.size() < room) out.add(mages.get(0));
        return out;
    }
}
