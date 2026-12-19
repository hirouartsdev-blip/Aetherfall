package dev.aetherfall.lwe.entity.ai;

import com.mojang.datafixers.util.Pair;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.guard.GuardDuty;
import dev.aetherfall.lwe.sim.life.Activity;
import dev.aetherfall.lwe.sim.life.ProfessionDef;
import dev.aetherfall.lwe.sim.life.WorkKind;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldSim;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.tslat.smartbrainlib.api.core.behaviour.ExtendedBehaviour;
import net.tslat.smartbrainlib.util.BrainUtils;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Um passo da rotina: pergunta à simulação o que a Persona deve fazer agora e escolhe para onde
 * andar. Roda de tempos em tempos (não a cada tick) e só define o destino; quem anda é o
 * MoveToWalkTarget.
 *
 * <p>No trabalho, o coletor que recebeu uma árvore ({@link CivilianBody#treeTarget()}) vai até ela,
 * trabalha uns segundos e a derruba (com replantio, ver {@code WoodCutter}). Os outros ofícios vão até
 * o seu posto e fazem a animação de trabalho; o que produzem é contado pela simulação.
 */
public class RoutineStep extends ExtendedBehaviour<CivilianBody> {
    private static final List<Pair<MemoryModuleType<?>, MemoryStatus>> MEMORIES =
            List.of(Pair.of(MemoryModuleType.WALK_TARGET, MemoryStatus.REGISTERED));

    public RoutineStep() {
        cooldownForBetween(20, 40); // A2: menos tempo parado entre uma tarefa e outra
    }

    @Override
    protected List<Pair<MemoryModuleType<?>, MemoryStatus>> getMemoryRequirements() {
        return MEMORIES;
    }

    @Override
    protected boolean checkExtraStartConditions(ServerLevel level, CivilianBody body) {
        return body.persona().isPresent();
    }

    @Override
    protected void start(ServerLevel level, CivilianBody body, long gameTime) {
        WorldSim sim = body.sim().orElse(null);
        Persona p = body.persona().orElse(null);
        if (sim == null || p == null) return;
        // Festa ou travessura dos Goblins na casa de um jogador (item 13.3): a festa cuida do corpo.
        if (dev.aetherfall.lwe.goblin.PartyBody.step(level, body, sim, p, gameTime)) return;
        // Numa tropa de guerra, a rotina é marchar até o alvo (ou voltar para casa); quem luta é o alvo da IA.
        var band = sim.war().bandOf(p.id());
        if (band.isPresent()) {
            body.setActivity(Activity.WORK);
            if (body.getTarget() != null) return;
            sim.war().objective(band.get()).ifPresent(dest -> {
                Vec3 to = new Vec3(dest.x(), dest.y(), dest.z());
                if (band.get().phase() == dev.aetherfall.lwe.sim.war.Warband.Phase.BATTLE) {
                    walk(body, level, random(body, to, 10), 0.9f); // espalha-se pela vila procurando inimigos
                } else {
                    // Anda em etapas de até 24 blocos para o caminho caber no alcance do pathfinding.
                    Vec3 d = to.subtract(body.position());
                    double len = Math.sqrt(d.x * d.x + d.z * d.z);
                    Vec3 step = len <= 24 ? to : body.position().add(d.x / len * 24, 0, d.z / len * 24);
                    walk(body, level, step, 0.85f);
                }
            });
            return;
        }
        // Num grupo de mineração: ir até a mina, cavar (de dia ou de noite) e voltar. A escolta ronda o lugar.
        var expedition = sim.mining().of(p.id());
        if (expedition.isPresent()) {
            body.setActivity(Activity.WORK);
            if (body.getTarget() != null) return;
            expedition(body, level, sim, expedition.get(), gameTime);
            return;
        }
        // De mudança (fome ou refúgio): vai andando até a vila nova, em etapas, pelo chão (item 2.4).
        var moving = sim.life().destination(p.id());
        if (moving.isPresent()) {
            body.setActivity(Activity.WORK);
            dev.aetherfall.lwe.life.VillageLeisure.leave(body);
            if (body.getTarget() != null) return;
            Vec3 to = new Vec3(moving.get().x(), moving.get().y(), moving.get().z());
            Vec3 d = to.subtract(body.position());
            double len = Math.sqrt(d.x * d.x + d.z * d.z);
            long stalled = body.tripStalled(len, gameTime);
            if (stalled >= TRIP_STALL_TICKS && len > 24 && dev.aetherfall.lwe.life.Sight.of(body).mayHop()) {
                body.resetTrip(); // ninguém vendo e o caminho não anda: segue 24 blocos adiante
                hop(body, level, body.position().add(d.x / len * 24, 0, d.z / len * 24));
                return;
            }
            if (!dev.aetherfall.lwe.life.VillageLeisure.walkToward(body, level, to, 0.75f))
                walk(body, level, len <= 24 ? to : body.position().add(d.x / len * 24, 0, d.z / len * 24), 0.75f);
            return;
        }
        // Numa caravana ou patrulha: anda pela estrada até o destino e volta (área de economia, item 3.2).
        var caravan = sim.caravans().of(p.id());
        if (caravan.isPresent()) {
            body.setActivity(Activity.WORK);
            if (body.getTarget() != null) return;
            caravan(body, level, sim, caravan.get(), gameTime);
            return;
        }
        Activity activity = sim.activityOf(p, gameTime);
        // Lutando: não é hora de dormir (a luta manda; a rotina volta depois).
        if (activity == Activity.SLEEP && dev.aetherfall.lwe.combat.CombatBrain.fighting(body)) activity = Activity.WORK;
        Optional<Settlement> home = sim.homeOf(p);
        // Alerta do vigia com a ameaça perto da vila: quem não luta corre para casa (para a cama, como de noite), mas
        // não deita: fica de pé, abrigado.
        boolean sheltering = false;
        if (activity != Activity.SLEEP && !body.isFighter() && home.isPresent()) {
            Settlement h = home.get();
            double near = h.radius() + 48;
            if (dev.aetherfall.lwe.build.Lookout.alerted(h, gameTime)
                    .filter(t -> t.distanceToSqr(h.center().x(), h.center().y(), h.center().z()) < near * near).isPresent()) {
                activity = Activity.SLEEP;
                sheltering = true;
            }
        }
        body.setActivity(activity);
        // Saiu da folga e da refeição: levanta do banco e sai da roda de conversa.
        if (activity != Activity.LEISURE && activity != Activity.EAT) dev.aetherfall.lwe.life.VillageLeisure.leave(body);
        // Música em grupo (festa, feira, funeral, banquete dos ogros): quem participa vai para o seu lugar na roda.
        if (activity == Activity.SLEEP) dev.aetherfall.lwe.music.GroupMusic.leave(body);
        else if (dev.aetherfall.lwe.music.GroupMusic.step(body, level, gameTime)) {
            dev.aetherfall.lwe.culture.OgreLife.leave(body);
            return;
        }
        if (activity != Activity.WORK) dev.aetherfall.lwe.culture.OgreLife.leave(body);
        // Ogro numa caçada: segue a presa mesmo fora da vila (a caçada tem tempo e distância limitados).
        else if (home.isPresent() && dev.aetherfall.lwe.culture.OgreLife.hunting(body)
                && dev.aetherfall.lwe.culture.OgreLife.work(body, level, sim, home.get(), p, gameTime)) return;

        Vec3 anchor = home.map(s -> new Vec3(s.center().x(), s.center().y(), s.center().z())).orElse(body.position());
        double radius = home.map(Settlement::radius).orElse(12);
        // Item que um jogador largou na vila: vai lá, pega e guarda no estoque (pedido do dono, 2026-12-17).
        if (activity != Activity.SLEEP && body.pickupTarget() != null && home.isPresent()
                && dev.aetherfall.lwe.economy.Gleaner.fetch(body, level, sim, home.get(), gameTime)) return;
        if (activity == Activity.WORK && body.treeTarget() != null) {
            chop(body, level, gameTime);
            return;
        }
        if (anchor.distanceToSqr(body.position()) > radius * radius * 1.5) {
            walk(body, level, anchor, 0.9f); // longe de casa: volta
            return;
        }
        // Rede de segurança (item 1.6): parado 30 s sem motivo no trabalho ou na folga (caminho que não existe, destino
        // em cima de árvore, obra sem material): escolhe outro lugar da vila e vai, pelo chão.
        if ((activity == Activity.WORK || activity == Activity.LEISURE)
                && dev.aetherfall.lwe.life.IdleWatch.idleTicks(body, gameTime) > UNSTICK_TICKS) {
            dev.aetherfall.lwe.life.VillageLeisure.leave(body);
            double a = body.getRandom().nextDouble() * Math.PI * 2, r = 5 + body.getRandom().nextDouble() * Math.max(6, radius * 0.4);
            Vec3 base = body.getRandom().nextBoolean() ? body.position() : anchor;
            dev.aetherfall.lwe.life.VillageLeisure.walk(body, level, base.add(Math.cos(a) * r, 0, Math.sin(a) * r), 0.6f);
            return;
        }
        switch (activity) {
            case SLEEP -> {
                // De noite, para dentro de casa: cada um vai para uma cama das construções da vila. Sem cama
                // pronta, dormem juntos perto do centro (onde o guarda ronda).
                var bed = home.flatMap(h -> dev.aetherfall.lwe.build.BuildPlacer.bedFor(level, h, p.id()));
                if (body.isSleeping()) {
                    // Já deitado: fica (acordar é com o corpo, ver CivilianBody.wakeIfNeeded).
                } else if (bed.isPresent()) {
                    BlockPos bp = BlockPos.containing(bed.get());
                    // Altura exata da cama: a altura do terreno ali é a do telhado.
                    boolean far = bed.get().distanceToSqr(body.position()) > 2.25;
                    if (far && bedTaken(body, level, bp)) {
                        // Já tem alguém deitado nela: fica de pé no chão ao lado (sem ir e voltar até a cama).
                        standBeside(body, level, bp, spot(p.id(), anchor, radius * 0.2, 1));
                    } else if (far)
                        BrainUtils.setMemory(body, MemoryModuleType.WALK_TARGET, new WalkTarget(bed.get(), 0.8f, 1));
                    else {
                        body.getNavigation().stop();
                        // Chegou na cama: deita como o jogador (de noite; no alarme do vigia só se abriga, de pé).
                        if (sheltering || !body.lieInBed(bp)) standBeside(body, level, bp, spot(p.id(), anchor, radius * 0.2, 1));
                    }
                }
                // Sem cama pronta: de pé perto do centro (antes aparecia sentado no chão, "dormindo sentado").
                else goTo(body, level, spot(p.id(), anchor, radius * 0.2, 1), 0.6f);
            }
            case EAT -> {
                // Na vila: todos comem juntos, sentados em volta da fogueira/centro (VillageLeisure).
                if (home.isPresent()) dev.aetherfall.lwe.life.VillageLeisure.meal(body, level, sim, home.get(), p, gameTime);
                else if (!body.isEating() && p.needs().hunger() > 0.1f && sim.eat(p, gameTime) > 0) {
                    body.getNavigation().stop();
                    body.startEating(80);
                }
            }
            case WORK -> {
                WorkKind kind = sim.workNow(p, gameTime).orElse(WorkKind.HAUL); // numa vila pequena, todos ajudam na obra
                if (kind != WorkKind.FISH && body.fishing != null) dev.aetherfall.lwe.gather.Fisher.stop(body);
                if (kind == WorkKind.FISH && home.isPresent()
                        && dev.aetherfall.lwe.gather.Fisher.step(body, level, sim, home.get(), gameTime)) return;
                if (kind == WorkKind.HERD && home.isPresent()
                        && dev.aetherfall.lwe.gather.Herder.step(body, level, sim, home.get(), gameTime)) return;
                if (kind == WorkKind.BUILD && home.isPresent()) {
                    // No canteiro: fica na beira do lote, do lado do próximo bloco (quem põe é o BuildPlacer).
                    var site = dev.aetherfall.lwe.build.BuildPlacer.crewSpot(level, home.get(), p.id());
                    if (site.isPresent()) {
                        goTo(body, level, site.get(), 0.7f);
                        return;
                    }
                }
                if (kind == WorkKind.PATROL) {
                    if (home.isPresent()) patrol(body, level, sim, home.get(), p, gameTime);
                    else walk(body, level, random(body, anchor, radius), 0.6f);
                }
                // Ogro sem tarefa: caça em grupo ou pesca com lança (cultura ogra, item 13.4).
                else if (home.isPresent() && dev.aetherfall.lwe.culture.OgreLife.work(body, level, sim, home.get(), p, gameTime)) return;
                // Sem tarefa agora: não fica em pé parado num ponto (bug 18-1); anda em volta do seu canto da vila.
                else potter(body, level, spot(p.id(), anchor, radius * 0.6, 2));
            }
            case LEISURE -> {
                // Folga de verdade (bug 18-1 e item 2.2): passear, sentar no banco, conversar em roda, ficar no fogo.
                if (home.isPresent() && body.isChild()) dev.aetherfall.lwe.life.VillageLeisure.play(body, level, sim, home.get(), p, gameTime);
                else if (home.isPresent()) dev.aetherfall.lwe.life.VillageLeisure.leisure(body, level, sim, home.get(), p, gameTime);
                else if (body.getRandom().nextBoolean()) walk(body, level, random(body, anchor, radius * 0.5), 0.5f);
            }
        }
    }

    /** Outro corpo já está deitado nesta cama. */
    private static boolean bedTaken(CivilianBody body, ServerLevel level, BlockPos bed) {
        return !level.getEntitiesOfClass(CivilianBody.class, new net.minecraft.world.phys.AABB(bed).inflate(1.5),
                b -> b != body && b.getSleepingPos().filter(bed::equals).isPresent()).isEmpty();
    }

    /**
     * Cama ocupada (outro morador deitado nela) ou só se abrigando: fica de pé no chão ao lado da cama, em vez de ficar
     * em pé em cima dela. Sem lugar livre do lado, volta para perto do centro como quem não tem cama.
     */
    private static void standBeside(CivilianBody body, ServerLevel level, BlockPos bed, Vec3 fallback) {
        var st = level.getBlockState(bed);
        if (!(st.getBlock() instanceof net.minecraft.world.level.block.BedBlock)) return;
        BlockPos foot = bed.relative(st.getValue(net.minecraft.world.level.block.BedBlock.FACING).getOpposite());
        Vec3 best = null;
        double bd = Double.MAX_VALUE;
        for (BlockPos part : new BlockPos[] {bed, foot}) {
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                BlockPos q = part.relative(d);
                if (q.equals(bed) || q.equals(foot) || !level.hasChunkAt(q)) continue;
                if (!level.getBlockState(q).getCollisionShape(level, q).isEmpty()
                        || !level.getBlockState(q.above()).getCollisionShape(level, q.above()).isEmpty()
                        || !level.getBlockState(q.below()).isFaceSturdy(level, q.below(), net.minecraft.core.Direction.UP)) continue;
                Vec3 c = Vec3.atBottomCenterOf(q);
                double dd = c.distanceToSqr(body.position());
                if (dd < bd) { bd = dd; best = c; }
            }
        }
        if (best == null) { goTo(body, level, fallback, 0.6f); return; }
        double dx = best.x - body.getX(), dz = best.z - body.getZ();
        if (dx * dx + dz * dz > 0.09) BrainUtils.setMemory(body, MemoryModuleType.WALK_TARGET, new WalkTarget(best, 0.6f, 0));
    }

    private static void expedition(CivilianBody body, ServerLevel level, WorldSim sim,
                                   dev.aetherfall.lwe.sim.work.Expedition e, long now) {
        var dest = sim.mining().objective(e).orElse(null);
        if (dest == null) return;
        Vec3 to = new Vec3(dest.x(), dest.y(), dest.z());
        boolean atSite = e.phase() == dev.aetherfall.lwe.sim.work.Expedition.Phase.WORK
                && to.distanceToSqr(body.position()) <= 20 * 20;
        if (!atSite) {
            body.clearMineTarget();
            Vec3 d = to.subtract(body.position());
            double len = Math.sqrt(d.x * d.x + d.z * d.z);
            long stalled = body.tripStalled(len, now);
            if (stalled >= TRIP_STALL_TICKS && len > 24) {
                body.resetTrip();
                if (dev.aetherfall.lwe.life.Sight.of(body).mayHop()) {
                    // Ninguém vendo: o grupo achou outro caminho. Pula 24 blocos na direção da mina, no chão.
                    hop(body, level, body.position().add(d.x / len * 24, 0, d.z / len * 24));
                } else {
                    // Alguém vendo: desvia para um lado (rio, penhasco) antes de tentar de novo.
                    double side = body.getRandom().nextBoolean() ? 1 : -1;
                    walk(body, level, body.position().add((d.x / len * 8) - d.z / len * 16 * side, 0,
                            (d.z / len * 8) + d.x / len * 16 * side), 0.8f);
                }
                return;
            }
            // Passo que o caminho alcança de verdade (desvia de penhasco e lago); sem nenhum, o reto de antes.
            if (!dev.aetherfall.lwe.life.VillageLeisure.walkToward(body, level, to, 0.8f)) {
                Vec3 step = len <= 24 ? to : body.position().add(d.x / len * 24, 0, d.z / len * 24);
                walk(body, level, step, 0.8f);
            }
            return;
        }
        body.resetTrip();
        BlockPos site = BlockPos.containing(to);
        if (e.escorts().contains(body.persona().map(dev.aetherfall.lwe.sim.persona.Persona::id).orElse(null))) {
            if (body.getNavigation().isDone()) walkExact(body, random(body, to, 6), 0.6f);
            return;
        }
        BlockPos t = body.mineTarget();
        if (t == null) {
            var tool0 = dev.aetherfall.lwe.entity.HandWork.pickaxe(body.persona().flatMap(sim::homeOf).orElse(null));
            var pick = dev.aetherfall.lwe.gather.Miner.pick(level, sim, site, body.blockPosition(),
                    st -> dev.aetherfall.lwe.entity.HandWork.canHarvest(tool0, st));
            if (pick.isEmpty()) {
                if (body.getNavigation().isDone()) walkExact(body, random(body, to, 4), 0.6f);
                return;
            }
            body.assignMine(pick.get());
            t = pick.get();
        }
        if (Vec3.atCenterOf(t).distanceToSqr(body.getEyePosition()) > 4.5 * 4.5) {
            walkExact(body, Vec3.atBottomCenterOf(t), 0.75f);
            if (body.choppingSince() < 0) body.startChopping(now); // conta como tentativa: desiste se não chegar
            else if (now - body.choppingSince() > 400) body.clearMineTarget();
            return;
        }
        // Picareta na mão, olhando o bloco, batendo até rachar e quebrar (HandWork, como um jogador).
        var tool = dev.aetherfall.lwe.entity.HandWork.pickaxe(body.persona().flatMap(sim::homeOf).orElse(null));
        if (!dev.aetherfall.lwe.entity.HandWork.canHarvest(tool, level.getBlockState(t))) {
            body.clearMineTarget(); // precisa de picareta melhor do que a vila tem
            return;
        }
        final BlockPos target = t;
        if (body.handWork() == null || !body.handWork().pos().equals(t))
            body.startHandWork(dev.aetherfall.lwe.entity.HandWork.of(t, tool,
                    b -> dev.aetherfall.lwe.gather.Miner.mineBy(b, sim, e, target)));
    }

    /** Ticks sem chegar 2 blocos mais perto da mina antes de desviar (30 s). */
    /**
     * Caravana: o carroceiro vai na frente em passo de carroça; a escolta anda atrás dele (ou sozinha até o destino se
     * ele não tem corpo). Preso no caminho e ninguém vendo: acha outro caminho (como o grupo de mineração).
     */
    private static void caravan(CivilianBody body, ServerLevel level, WorldSim sim, dev.aetherfall.lwe.sim.caravan.Caravan c, long now) {
        var dest = sim.caravans().objective(c).orElse(null);
        if (dest == null) return;
        Vec3 to = new Vec3(dest.x(), dest.y(), dest.z());
        boolean driver = c.driver().isPresent() && c.driver().equals(body.personaId());
        if (!driver && c.driver().isPresent()) {
            var lead = dev.aetherfall.lwe.core.LweServer.get().flatMap(dev.aetherfall.lwe.core.LweServer::embodiment).flatMap(m -> m.body(c.driver().get())).orElse(null);
            if (lead != null && lead.isAlive() && lead.distanceToSqr(body) < 48 * 48) {
                // Escolta: atrás e do lado da carroça, olhando em volta.
                Vec3 behind = lead.position().subtract(to.subtract(lead.position()).normalize().scale(3))
                        .add(spot(body.personaId().orElse(new UUID(0, 0)), Vec3.ZERO, 4, 5));
                if (behind.distanceToSqr(body.position()) > 9) walk(body, level, behind, 0.8f);
                return;
            }
        }
        Vec3 d = to.subtract(body.position());
        double len = Math.sqrt(d.x * d.x + d.z * d.z);
        if (len < 4) {
            // Mercador na banca da feira (vida da vila): oferece a mercadoria a quem passa.
            if (sim.life().atFair(c)) dev.aetherfall.lwe.life.VillageLeisure.hawk(body, level, now);
            return;
        }
        long stalled = body.tripStalled(len, now);
        if (stalled >= TRIP_STALL_TICKS && len > 24) {
            body.resetTrip();
            if (dev.aetherfall.lwe.life.Sight.of(body).mayHop()) hop(body, level, body.position().add(d.x / len * 24, 0, d.z / len * 24));
            else {
                double side = body.getRandom().nextBoolean() ? 1 : -1;
                walk(body, level, body.position().add((d.x / len * 8) - d.z / len * 16 * side, 0,
                        (d.z / len * 8) + d.x / len * 16 * side), 0.7f);
            }
            return;
        }
        Vec3 step = len <= 24 ? to : body.position().add(d.x / len * 24, 0, d.z / len * 24);
        walk(body, level, step, driver ? 0.65f : 0.75f);
    }

    static final long TRIP_STALL_TICKS = 600;

    /** Põe o corpo no chão de outro ponto, só se aquele chunk já estiver carregado e for seco. */
    /** Desde quando cada morador está preso no subsolo (só em memória). */
    private static final java.util.Map<UUID, Long> UNDERGROUND = new java.util.HashMap<>();
    /** Tempo preso no subsolo antes de voltar para a superfície (30 s). */
    static final long CAVE_RESCUE_TICKS = 600;

    /**
     * Morador que caiu numa caverna embaixo da vila (teste no pack, 2026-12-16: Trigal nasceu numa floresta em cima de
     * uma caverna e 5 dos 8 moradores passaram dias presos 20 blocos abaixo, sem trabalhar nem minerar). Sem céu em
     * cima, mais de 6 blocos abaixo do chão, fora das construções (toca), por 30 s, e ninguém vendo: volta para o chão da vila. Quem está
     * num grupo de mineração (dentro da mina de propósito) ou numa tropa não conta.
     */
    public static boolean rescue(CivilianBody body, ServerLevel level, WorldSim sim, Persona p, long now) {
        UUID id = p.id();
        Settlement home = sim.homeOf(p).orElse(null);
        // Em cima da copa de uma árvore (folha do Dynamic Trees), mais de 3 blocos acima do chão: também está preso.
        boolean canopy = home != null && body.onGround()
                && dev.aetherfall.lwe.build.BuildPlacer.tree(level.getBlockState(body.blockPosition().below()))
                && !level.getBlockState(body.blockPosition().below()).is(net.minecraft.tags.BlockTags.LOGS)
                && body.getY() > level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, body.getBlockX(), body.getBlockZ()) + 3;
        if (canopy) {
            long since = UNDERGROUND.computeIfAbsent(id, k -> now);
            if (now - since < CAVE_RESCUE_TICKS || !dev.aetherfall.lwe.life.Sight.of(body).mayHop()) return false;
            Vec3 dry = dev.aetherfall.lwe.life.VillageLeisure.dryGround(level, new Vec3(body.getX(),
                    level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, body.getBlockX(), body.getBlockZ()), body.getZ()));
            if (dry == null) return false;
            double oy = body.getY();
            body.getNavigation().stop();
            body.teleportTo(dry.x, dry.y, dry.z);
            UNDERGROUND.remove(id);
            dev.aetherfall.lwe.LivingWorld.LOG.info("Living World: {} desceu da copa de uma árvore ({} → {})", p.name(), (int) oy, (int) dry.y);
            return true;
        }
        boolean trapped = home != null && sim.mining().of(id).isEmpty() && sim.war().bandOf(id).isEmpty()
                && !level.canSeeSky(body.blockPosition().above())
                && home.buildings().stream().noneMatch(b -> b.sited() && body.getBlockX() >= b.x() - 1 && body.getBlockX() <= b.x() + b.sizeX()
                        && body.getBlockZ() >= b.z() - 1 && body.getBlockZ() <= b.z() + b.sizeZ()) // toca escavada dos Goblins
                && body.getY() < level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, body.getBlockX(), body.getBlockZ()) - 6
                && body.position().subtract(home.center().x(), body.getY(), home.center().z()).horizontalDistance() <= home.radius() * 1.5;
        if (home != null && body.getY() < home.center().y() - 6 && Boolean.getBoolean("lwe.debugRescue"))
            dev.aetherfall.lwe.LivingWorld.LOG.info("DEBUG resgate {}: trapped={} mining={} band={} sky={} y={} h={} cy={} dist={} r={} sight={}",
                    p.name(), trapped, sim.mining().of(id).isPresent(), sim.war().bandOf(id).isPresent(), level.canSeeSky(body.blockPosition().above()),
                    (int) body.getY(), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, body.getBlockX(), body.getBlockZ()), (int) home.center().y(),
                    (int) body.position().subtract(home.center().x(), body.getY(), home.center().z()).horizontalDistance(), home.radius(),
                    dev.aetherfall.lwe.life.Sight.of(body));
        if (!trapped) { UNDERGROUND.remove(id); return false; }
        long since = UNDERGROUND.computeIfAbsent(id, k -> now);
        if (now - since < CAVE_RESCUE_TICKS || !dev.aetherfall.lwe.life.Sight.of(body).mayHop()) return false;
        Vec3 spot = spot(id, new Vec3(home.center().x(), home.center().y(), home.center().z()), 3, 8);
        Vec3 dry = dev.aetherfall.lwe.life.VillageLeisure.dryGround(level, spot);
        // Na superfície (debaixo de copa de árvore a luz do céu não chega inteira, então não serve olhar o céu).
        if (dry == null || dry.y < level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(dry.x), (int) Math.floor(dry.z)) - 1) return false;
        double ox = body.getX(), oy = body.getY(), oz = body.getZ();
        body.getNavigation().stop();
        body.teleportTo(dry.x, dry.y, dry.z);
        if (dev.aetherfall.lwe.embodiment.EmbodimentManager.insideBlock(level, body)) { body.teleportTo(ox, oy, oz); return false; }
        UNDERGROUND.remove(id);
        dev.aetherfall.lwe.LivingWorld.LOG.info("Living World: {} saiu da caverna embaixo de {} ({} {} {} → {} {} {})", p.name(), home.name(),
                (int) ox, (int) oy, (int) oz, (int) dry.x, (int) dry.y, (int) dry.z);
        return true;
    }

    public static void hop(CivilianBody body, ServerLevel level, Vec3 target) {
        BlockPos column = BlockPos.containing(target);
        if (!level.hasChunk(column.getX() >> 4, column.getZ() >> 4)) return;
        // Altura com folhas: sem elas o corpo podia aparecer dentro de uma copa e sufocar (vilarejo de teste 7).
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, column.getX(), column.getZ());
        BlockPos ground = new BlockPos(column.getX(), y - 1, column.getZ());
        if (!level.getFluidState(ground).isEmpty()) {
            // Ponto na água (lago no caminho da mina): pula para a margem seca mais perto dele, se houver.
            Vec3 shore = dev.aetherfall.lwe.life.VillageLeisure.nearestShore(level, new Vec3(target.x, y, target.z), 24);
            if (shore == null || shore.distanceToSqr(target) > 32 * 32) return;
            hop(body, level, shore);
            return;
        }
        // Em cima de árvore, não. As folhas do Dynamic Trees não têm a etiqueta de folha do jogo: teste no pack (2026-12-16),
        // os mineiros de Trigal "pularam" para cima das copas dos abetos e ficaram lá dias, sem chegar à mina.
        if (dev.aetherfall.lwe.build.BuildPlacer.tree(level.getBlockState(ground))) return;
        double ox = body.getX(), oy = body.getY(), oz = body.getZ();
        body.getNavigation().stop();
        body.teleportTo(target.x, y, target.z);
        if (dev.aetherfall.lwe.embodiment.EmbodimentManager.insideBlock(level, body)) body.teleportTo(ox, oy, oz);
    }

    /** Anda até um ponto exato (dentro de caverna o ponto não está na superfície). */
    private static void walkExact(CivilianBody body, Vec3 target, float speed) {
        BlockPos column = BlockPos.containing(target);
        if (!body.level().hasChunk(column.getX() >> 4, column.getZ() >> 4)) return;
        BrainUtils.setMemory(body, MemoryModuleType.WALK_TARGET, new WalkTarget(target, speed, 1));
    }

    /** Segundos de machado antes de a árvore cair (2 passos de rotina, no mínimo). */
    static final long CHOP_TICKS = 60;

    private static void chop(CivilianBody body, ServerLevel level, long now) {
        BlockPos t = body.treeTarget();
        double dx = t.getX() + 0.5 - body.getX(), dz = t.getZ() + 0.5 - body.getZ();
        if (dx * dx + dz * dz > 9) {
            walk(body, level, Vec3.atBottomCenterOf(t), 0.75f);
            return;
        }
        // Machado na mão, batendo no pé da árvore até o tronco quebrar; aí a árvore cai inteira e é replantada.
        if (body.handWork() == null || !body.handWork().pos().equals(t)) {
            var home = body.sim().flatMap(w -> body.persona().flatMap(w::homeOf)).orElse(null);
            body.startHandWork(dev.aetherfall.lwe.entity.HandWork.of(t, dev.aetherfall.lwe.entity.HandWork.axe(home),
                    b -> dev.aetherfall.lwe.core.LweServer.get().flatMap(dev.aetherfall.lwe.core.LweServer::woodCutter)
                            .ifPresentOrElse(w -> w.fellBy(b, t), b::clearTreeTarget)));
        }
    }

    /**
     * Ronda: cada guarda segue o anel de pontos em volta da vila ({@link GuardDuty}), espaçado dos outros. Chegando ao
     * ponto, olha em volta por perto dele até a hora de seguir para o próximo.
     */
    private static void patrol(CivilianBody body, ServerLevel level, WorldSim sim, Settlement home, Persona p, long now) {
        List<UUID> guards = new java.util.ArrayList<>();
        for (UUID id : home.residentList()) {
            sim.personas().get(id).filter(Persona::alive)
                    .filter(g -> sim.professionOf(g).map(ProfessionDef::armed).orElse(false))
                    .filter(g -> !sim.isAway(g.id()))
                    .ifPresent(g -> guards.add(g.id()));
        }
        int index = GuardDuty.indexOf(p.id(), guards);
        if (index < 0) {
            walk(body, level, random(body, new Vec3(home.center().x(), home.center().y(), home.center().z()), home.radius()), 0.6f);
            return;
        }
        int point = GuardDuty.patrolPoint(index, guards.size(), now);
        double[] xz = GuardDuty.pointXZ(home.center().x(), home.center().z(), home.radius(), point);
        Vec3 at = new Vec3(xz[0], home.center().y(), xz[1]);
        if (at.distanceToSqr(body.position().x, at.y, body.position().z) > 9) walk(body, level, at, 0.6f);
        else if (body.getRandom().nextInt(3) == 0) walk(body, level, random(body, at, 3), 0.45f); // vigia em volta do ponto
    }

    /** Vai até o ponto, se ainda não estiver perto dele. */
    private static void goTo(CivilianBody body, ServerLevel level, Vec3 target, float speed) {
        if (target.distanceToSqr(body.position()) > 4) walk(body, level, target, speed);
        else body.getNavigation().stop();
    }

    /** Parado sem motivo por mais que isso (30 s): a rotina manda andar para outro lugar. */
    static final long UNSTICK_TICKS = 600;

    /**
     * Anda devagar em volta de {@code spot} (até 4 blocos), como um villager comum, em vez de ficar parado. O destino é
     * chão andável perto da altura de quem anda (não o topo do mapa, que podia ser uma copa ou um morro sem caminho).
     */
    private static void potter(CivilianBody body, ServerLevel level, Vec3 spot) {
        Vec3 near = new Vec3(spot.x, body.getY(), spot.z);
        if (near.distanceToSqr(body.position()) > 25) dev.aetherfall.lwe.life.VillageLeisure.walk(body, level, near, 0.7f);
        else if (!body.getNavigation().isInProgress() && body.getRandom().nextInt(3) == 0)
            dev.aetherfall.lwe.life.VillageLeisure.walk(body, level, random(body, near, 4), 0.5f);
    }

    public static void walk(CivilianBody body, ServerLevel level, Vec3 target, float speed) {
        BlockPos column = BlockPos.containing(target);
        // Nunca consultar a altura de um chunk descarregado: isso o carregaria (regra 16).
        if (!level.hasChunk(column.getX() >> 4, column.getZ() >> 4)) return;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
        // Destino em cima d'água (lago, rio): não vai. Era assim que moradores entravam na água e ficavam boiando
        // (bug 18-2). O pescador não passa por aqui: ele escolhe a beira da água sozinho (Fisher).
        if (!level.getFluidState(new BlockPos(column.getX(), y - 1, column.getZ())).isEmpty()) {
            // Em vez de ficar parado, vai até o chão seco mais perto no caminho até lá.
            dev.aetherfall.lwe.life.VillageLeisure.walk(body, level, target, speed);
            return;
        }
        BrainUtils.setMemory(body, MemoryModuleType.WALK_TARGET, new WalkTarget(new Vec3(target.x, y, target.z), speed, 1));
    }

    /** Ponto fixo de cada Persona no assentamento (onde dorme, onde trabalha). */
    static Vec3 spot(UUID persona, Vec3 anchor, double radius, int salt) {
        long h = persona.getMostSignificantBits() * 31 + persona.getLeastSignificantBits() + salt * 0x9E3779B97F4A7C15L;
        double angle = (h & 0xFFFF) / 65536.0 * Math.PI * 2;
        double dist = 3 + ((h >>> 16) & 0xFFFF) / 65536.0 * Math.max(1, radius - 3);
        return anchor.add(Math.cos(angle) * dist, 0, Math.sin(angle) * dist);
    }

    private static Vec3 random(CivilianBody body, Vec3 anchor, double radius) {
        double angle = body.getRandom().nextDouble() * Math.PI * 2;
        double dist = body.getRandom().nextDouble() * radius;
        return anchor.add(Math.cos(angle) * dist, 0, Math.sin(angle) * dist);
    }
}
