package dev.aetherfall.lwe.build;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.embodiment.EmbodimentManager;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.build.BuildingFunction;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Vigia da torre: com uma torre de vigia pronta e um guarda com corpo (jogador por perto), o guarda anda até a torre,
 * escala por fora até o alto e fica lá. De cima ele enxerga ameaças até {@link #RANGE} blocos, inclusive voando
 * (monstros voadores, tripulação inimiga de nave). Ao avistar, toca o sino e a vila entra em alerta: os guardas vão
 * para cima do que chegar perto e quem não luta corre para casa (ver {@link #alerted}).
 *
 * <p>Só funciona com corpos (perto de jogador): longe, a vila é simulada sem vigia. Não carrega chunk; procura só
 * entidades já carregadas. Não olha linha de visão (a torre é alta; o custo de raios para 150 blocos não compensa).
 */
public final class Lookout {
    /** Alcance da vista lá de cima. */
    public static final double RANGE = 150;
    /** Ameaça a menos disto da vila (além do raio) faz os guardas irem lutar e os outros se abrigarem. */
    static final double CLOSE = 48;
    /** Quanto dura o alerta depois da última vez que o vigia viu a ameaça. */
    static final long ALERT_TICKS = 20 * 30;

    private final WorldSim sim;
    private final Map<UUID, UUID> lookouts = new HashMap<>();   // vila -> persona no posto
    private final Map<UUID, Long> alertUntil = new HashMap<>();
    private final Map<UUID, Vec3> threatAt = new HashMap<>();
    private final Map<UUID, Long> lastBell = new HashMap<>();
    /** A arma que o vigia guardou para segurar a luneta (devolvida quando ele sai do posto). */
    private static final Map<UUID, net.minecraft.world.item.ItemStack> stashed = new HashMap<>();

    public Lookout(MinecraftServer server, WorldSim sim, BudgetScheduler scheduler) {
        this.sim = sim;
        scheduler.register("livingworld:lookout", 10, 5, (now, budget) -> pass(server, now, budget));
    }

    /** Para teste: sem agenda. */
    Lookout(WorldSim sim) {
        this.sim = sim;
    }

    /** A vila está em alerta (o vigia viu algo perto) e onde. */
    public static Optional<Vec3> alerted(Settlement s, long now) {
        return LweServer.get().flatMap(LweServer::lookout).flatMap(l -> {
            Long until = l.alertUntil.get(s.id());
            return until != null && until >= now ? Optional.ofNullable(l.threatAt.get(s.id())) : Optional.empty();
        });
    }

    /**
     * Alerta vindo de fora do vigia (fera grande vista perto da vila, ver {@code beast.BeastWorld}): a vila fica em
     * alerta do mesmo jeito, com ou sem torre.
     */
    public static void raise(Settlement s, Vec3 at, long now) {
        LweServer.get().flatMap(LweServer::lookout).ifPresent(l -> {
            l.alertUntil.put(s.id(), now + ALERT_TICKS);
            l.threatAt.put(s.id(), at);
        });
    }

    /** Onde a ameaça foi vista, enquanto dura o alerta (para o teste e o comando de info). */
    public Optional<Vec3> alertOf(Settlement s, long now) {
        Long until = alertUntil.get(s.id());
        return until != null && until >= now ? Optional.ofNullable(threatAt.get(s.id())) : Optional.empty();
    }

    /** O vigia de agora, se houver. */
    public Optional<UUID> lookoutOf(Settlement s) {
        return Optional.ofNullable(lookouts.get(s.id()));
    }

    private boolean pass(MinecraftServer server, long now, Budget budget) {
        EmbodimentManager bodies = LweServer.get().flatMap(LweServer::embodiment).orElse(null);
        if (bodies == null) return true;
        for (Settlement s : sim.communities().settlements()) {
            if (!budget.hasTime()) break;
            ServerLevel level = server.getLevel(DimensionKeys.levelKey(s.center().dimension()));
            if (level != null) tick(level, s, bodies, now, now % 40 == 0);
        }
        return true;
    }

    /** Um passo da vila: escolhe e leva o vigia ao alto; se {@code scan}, olha em volta. */
    void tick(ServerLevel level, Settlement s, EmbodimentManager bodies, long now, boolean scan) {
        Optional<Vec3[]> tower = s.abandoned() ? Optional.empty() : tower(level, s);
        CivilianBody guard = lookoutBody(s, bodies, tower.isPresent());
        if (tower.isEmpty() || guard == null) return;
        step(guard, tower.get()[0], tower.get()[1], s, now);
        if (scan && guard.position().distanceToSqr(tower.get()[0]) < 0.5) scan(level, s, guard, tower.get()[0], now);
    }

    /** Leva o vigia: anda até o pé da torre, escala por fora até o alto, passa para o topo e fica olhando. */
    void step(CivilianBody guard, Vec3 top, Vec3 base, Settlement s, long now) {
        Vec3 high = new Vec3(base.x, top.y + 0.2, base.z);
        boolean onTop = guard.position().distanceToSqr(top) < 0.5;
        if (guard.getTarget() != null && !onTop) {    // lutando no chão: larga a subida, luta, depois volta
            release(guard);
            return;
        }
        if (onTop) {
            guard.setClimb(null);
            Vec3 look = Optional.ofNullable(threatAt.get(s.id())).filter(t -> alertUntil.getOrDefault(s.id(), -1L) >= now)
                    .orElse(top.add(Math.cos(now / 80.0) * 10, 0, Math.sin(now / 80.0) * 10)); // sem nada: vira devagar
            guard.setDuty(top, look);
            spyglass(guard, true);
        } else if (guard.getY() > top.y - 0.3 && (guard.onRope() || guard.isNoGravity())) {
            guard.setOnRope(null);                 // passou da beirada: entra no alto
            guard.setDuty(top, top);
            guard.setClimb(top);
        } else if (guard.onRope() || guard.position().distanceToSqr(new Vec3(base.x, guard.getY(), base.z)) < 0.6) {
            guard.setDuty(high, top);              // agarrado na parede, sobe
            guard.setClimb(high);
            guard.setOnRope(new Vec3(top.x, guard.getY(), top.z));
        } else {
            guard.setDutyWalk(base, top);          // anda até o pé da torre pelo caminho (nada de atravessar o morro)
        }
        if (!onTop) spyglass(guard, false);
    }

    /**
     * No alto, a luneta na mão principal (o modelo faz a pose de luneta de quem segura uma); fora dele, a arma de
     * volta. A arma fica guardada enquanto isso, para não sumir.
     */
    static void spyglass(CivilianBody b, boolean use) {
        var hand = b.getMainHandItem();
        if (use && !hand.is(net.minecraft.world.item.Items.SPYGLASS)) {
            stashed.put(b.getUUID(), hand.copy());
            b.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SPYGLASS));
            b.setDropChance(net.minecraft.world.entity.EquipmentSlot.MAINHAND, 0f);
        } else if (!use && hand.is(net.minecraft.world.item.Items.SPYGLASS) && stashed.containsKey(b.getUUID())) {
            b.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, stashed.remove(b.getUUID()));
        }
    }

    void scan(ServerLevel level, Settlement s, CivilianBody guard, Vec3 top, long now) {
        AABB box = new AABB(top.x - RANGE, top.y - 80, top.z - RANGE, top.x + RANGE, top.y + 120, top.z + RANGE);
        LivingEntity seen = null;
        double best = RANGE * RANGE;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, guard::isThreat)) {
            double d = e.distanceToSqr(top);
            if (d < best) { best = d; seen = e; }
        }
        if (seen == null) return;
        final LivingEntity threat = seen;
        boolean fresh = alertUntil.getOrDefault(s.id(), -1L) < now;
        alertUntil.put(s.id(), now + ALERT_TICKS);
        threatAt.put(s.id(), seen.position());
        if (fresh || now - lastBell.getOrDefault(s.id(), -1000L) > 20 * 20) {
            lastBell.put(s.id(), now);
            level.playSound(null, BlockPos.containing(top), SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 2f, 1f);
            if (fresh) LivingWorld.LOG.info("Living World: o vigia de {} avistou {} a {} blocos{}", s.name(), seen.getName().getString(),
                    Math.round(Math.sqrt(best)), seen.getY() > top.y ? " (no alto)" : "");
        }
        // Guardas no chão vão para cima do que chegou perto (o que voa alto, só o alarme).
        Vec3 c = new Vec3(s.center().x(), s.center().y(), s.center().z());
        double near = s.radius() + CLOSE;
        if (seen.position().distanceToSqr(c) > near * near) return;
        for (UUID id : s.residentList()) {
            if (id.equals(lookouts.get(s.id()))) continue;
            LweServer.get().flatMap(LweServer::embodiment).flatMap(b -> b.body(id)).ifPresent(b -> {
                if (b instanceof CivilianBody cb && cb.isFighter() && cb.getTarget() == null && !cb.onDuty()
                        && threat.getY() < cb.getY() + 6) cb.setTarget(threat);
            });
        }
    }

    /** Topo da torre pronta {pé no alto, pé no chão do lado de fora}, se houver. */
    Optional<Vec3[]> tower(ServerLevel level, Settlement s) {
        for (Building b : s.buildings()) {
            if (b.stage() != Building.Stage.DONE || !b.sited() || b.placed() < b.steps()) continue;
            var plan = sim.blueprints().plan(b.plan());
            if (plan.isEmpty() || plan.get().def().function() != BuildingFunction.WATCHTOWER) continue;
            var bp = LweServer.get().flatMap(x -> x.blueprintBlocks(b.plan()));
            if (bp.isEmpty() || !BuildPlacer.loaded(level, b.x() - 2, b.z() - 2, b.sizeX() + 4, b.sizeZ() + 4)) continue;
            Optional<Vec3[]> t = top(level, b, bp.get().size().getY());
            if (t.isPresent()) return t;
        }
        return Optional.empty();
    }

    /** O ponto mais alto onde dá para ficar de pé (perto do meio) e a coluna de fora mais perto dele. */
    static Optional<Vec3[]> top(ServerLevel level, Building b, int height) {
        int bestY = Integer.MIN_VALUE;
        double bestMid = Double.MAX_VALUE;
        BlockPos best = null;
        double mx = b.x() + b.sizeX() / 2.0, mz = b.z() + b.sizeZ() / 2.0;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = b.x(); x < b.x() + b.sizeX(); x++) for (int z = b.z(); z < b.z() + b.sizeZ(); z++) {
            for (int y = b.y() + height + 1; y > b.y() + 2; y--) {
                var st = level.getBlockState(p.set(x, y, z));
                if (st.isAir()) continue;
                if (!st.isFaceSturdy(level, p, net.minecraft.core.Direction.UP)) break;
                if (!level.getBlockState(p.set(x, y + 1, z)).getCollisionShape(level, p).isEmpty()
                        || !level.getBlockState(p.set(x, y + 2, z)).getCollisionShape(level, p).isEmpty()) break;
                double mid = (x + 0.5 - mx) * (x + 0.5 - mx) + (z + 0.5 - mz) * (z + 0.5 - mz);
                if (y > bestY || y == bestY && mid < bestMid) { bestY = y; bestMid = mid; best = new BlockPos(x, y, z); }
                break;
            }
        }
        if (best == null || bestY < b.y() + 4) return Optional.empty();   // baixa demais para ser torre
        // Pé da torre: coluna de fora no lado mais perto do topo.
        int dx = best.getX() - b.x() <= b.x() + b.sizeX() - 1 - best.getX() ? -1 : 1;
        int dz = best.getZ() - b.z() <= b.z() + b.sizeZ() - 1 - best.getZ() ? -1 : 1;
        int ox = dx < 0 ? b.x() - 1 : b.x() + b.sizeX(), oz = dz < 0 ? b.z() - 1 : b.z() + b.sizeZ();
        boolean xSide = Math.abs(ox - best.getX()) <= Math.abs(oz - best.getZ());
        int bx = xSide ? ox : best.getX(), bz = xSide ? best.getZ() : oz;
        int by = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
        return Optional.of(new Vec3[]{Vec3.atBottomCenterOf(best.above()), new Vec3(bx + 0.5, by, bz + 0.5)});
    }

    /** O guarda de vigia: mantém o mesmo enquanto ele vive e tem corpo; senão, escolhe outro (e solta o antigo). */
    private CivilianBody lookoutBody(Settlement s, EmbodimentManager bodies, boolean wanted) {
        UUID cur = lookouts.get(s.id());
        CivilianBody body = cur == null ? null : bodies.body(cur).filter(b -> b instanceof CivilianBody).map(b -> (CivilianBody) b)
                .filter(b -> b.isAlive() && b.isFighter()).orElse(null);
        if (!wanted) {
            if (body != null) release(body);
            lookouts.remove(s.id());
            return null;
        }
        if (body != null) return body;
        lookouts.remove(s.id());
        // Não pega guarda de expedição, de tropa ou de nave.
        for (UUID id : s.residentList()) {
            Persona p = sim.personas().get(id).filter(Persona::alive).orElse(null);
            if (p == null || sim.mining().of(id).isPresent() || sim.war().bandOf(id).isPresent()) continue;
            var b = bodies.body(id).filter(x -> x instanceof CivilianBody).map(x -> (CivilianBody) x).orElse(null);
            if (b == null || !b.isFighter() || b.onDuty()) continue;
            lookouts.put(s.id(), id);
            return b;
        }
        return null;
    }

    private static void release(CivilianBody b) {
        spyglass(b, false);
        b.setClimb(null);
        b.setDuty(null, null);
    }
}
