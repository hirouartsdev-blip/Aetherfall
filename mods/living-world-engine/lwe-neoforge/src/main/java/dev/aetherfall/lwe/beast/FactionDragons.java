package dev.aetherfall.lwe.beast;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.build.Lookout;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.threat.ThreatBook;
import dev.aetherfall.lwe.sim.threat.ThreatService;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Field;
import java.util.Optional;

/**
 * O dragão de uma facção no mundo de verdade (aprovado pelo dono: "uma capital pode ter um dragão guardião", e pedido
 * de 2026-12-15: "uma facção conseguir ter um dragão, mas BEM difícil").
 *
 * <ul>
 *   <li>Só existe depois que uma expedição venceu o dragão de um ninho e trouxe o ovo (raro) e o ovo chocou na vila
 *       ({@link ThreatService#expedition}).</li>
 *   <li>Com jogador perto, o dragão aparece domado (sem dono jogador), no tamanho do estágio, e no modo de patrulha da
 *       versão "hiro" do Ice and Fire do dono ({@code hiroTamedMode = TAMED_HOME_PATROL}, {@code hiroHomePatrolCenter}
 *       no centro da vila): ele ronda a vila e ataca monstros sozinho.</li>
 *   <li>Quando o sino toca, ele recebe como alvo o inimigo da vila (soldado de outra facção, fera, tripulação de nave
 *       inimiga), que a patrulha do mod sozinha não ataca.</li>
 *   <li>Se ele morre, a facção perde o dragão (fica na crônica). Longe dos jogadores ele vale na defesa em números.</li>
 * </ul>
 * Campos e métodos do Ice and Fire por reflexão, conferidos no jar do pack (hiro-flight.3): {@code setAgeInDays(int)},
 * {@code setGender(boolean)}, {@code setVariant(String)}, {@code hiroTamedMode}, {@code hiroHomePatrolCenter}.
 */
final class FactionDragons {
    private FactionDragons() {}

    static final int TAMED_HOME_PATROL = 1;
    /** O último dragão visto de cada facção (para saber se ele sumiu por ter morrido). */
    private static final java.util.Map<java.util.UUID, java.lang.ref.WeakReference<Entity>> seen = new java.util.HashMap<>();

    /** Um passo da vila com jogador perto. */
    static void tick(ServerLevel level, Settlement s, ThreatBook.FactionDragon d, long now) {
        if (!d.hatched(now) || d.dead) return;
        Entity e = d.entity.map(level::getEntity).orElse(null);
        BlockPos home = DimensionKeys.blockPos(s.center());
        if (e == null && d.entity.isPresent()) {
            // Sumiu do mundo: morto (removido como KILLED) ou só num chunk descarregado (não cria outro).
            var last = seen.get(d.entity.get());
            Entity old = last == null ? null : last.get();
            if (old != null && old.getRemovalReason() == Entity.RemovalReason.KILLED) {
                d.dead = true;
                BeastWorld.get().ifPresent(BeastWorld::markDirty);
                LivingWorld.LOG.info("Living World: 🐉 o dragão de {} morreu", s.name());
            }
            return;
        }
        if (e == null) {
            e = spawn(level, s, d, home);
            if (e == null) return;
            d.entity = Optional.of(e.getUUID());
            BeastWorld.get().ifPresent(BeastWorld::markDirty);
        }
        if (!(e instanceof Mob dragon)) return;
        seen.put(dragon.getUUID(), new java.lang.ref.WeakReference<>(dragon));
        // Dragão do Ice and Fire morto vira corpo caído (isModelDead) em vez de sumir: a facção perdeu o dragão.
        if (!dragon.isAlive() || Boolean.TRUE.equals(invoke(dragon, "isModelDead"))) {
            d.dead = true;
            BeastWorld.get().ifPresent(BeastWorld::markDirty);
            LivingWorld.LOG.info("Living World: 🐉 o dragão de {} morreu", s.name());
            return;
        }
        if (now % 200 == 0) grow(dragon, d.stage(now));
        // Guerra: a tropa da vila está lutando no alvo; o dragão vai junto e ataca os moradores de lá.
        var sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        var band = sim == null ? null : sim.war().book().bandFrom(s.id()).orElse(null);
        if (band != null && band.phase() == dev.aetherfall.lwe.sim.war.Warband.Phase.BATTLE) {
            set(dragon, "hiroTamedMode", 0); // sai da ronda (senão a patrulha puxa de volta para casa)
            if (now % 20 == 0 && (dragon.getTarget() == null || !dragon.getTarget().isAlive())) {
                LivingEntity foe = sim.communities().settlement(band.target()).map(t -> defenderNear(level, t, dragon)).orElse(null);
                if (foe != null) {
                    dragon.setTarget(foe);
                    LivingWorld.LOG.info("Living World: 🐉 o dragão de {} ataca {} na batalha", s.name(), foe.getName().getString());
                }
            }
            return;
        }
        set(dragon, "hiroTamedMode", TAMED_HOME_PATROL);
        set(dragon, "hiroHomePatrolCenter", home);
        // No alarme: vai para cima do inimigo da vila.
        if (now % 20 == 0 && Lookout.alerted(s, now).isPresent() && (dragon.getTarget() == null || !dragon.getTarget().isAlive())) {
            LivingEntity foe = enemyNear(level, s);
            if (foe != null) {
                dragon.setTarget(foe);
                LivingWorld.LOG.info("Living World: 🐉 o dragão de {} parte para cima de {}", s.name(), foe.getName().getString());
            }
        }
    }

    static Entity spawn(ServerLevel level, Settlement s, ThreatBook.FactionDragon d, BlockPos home) {
        var type = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.fromNamespaceAndPath("iceandfire", d.variant + "_dragon"));
        if (type.isEmpty() || !level.isLoaded(home)) return null;
        Entity e = type.get().create(level);
        if (!(e instanceof TamableAnimal dragon)) return null;
        dragon.moveTo(home.getX() + 0.5, home.getY() + 12, home.getZ() + 0.5, level.random.nextFloat() * 360f, 0f);
        dragon.setTame(true, false);
        call(dragon, "setVariant", String.class, d.color);
        call(dragon, "setGender", boolean.class, level.random.nextBoolean());
        grow(dragon, d.stage(level.getGameTime()));
        dragon.setPersistenceRequired();
        level.addFreshEntity(dragon);
        LivingWorld.LOG.info("Living World: 🐉 o dragão de {} saiu do ovo e ronda a vila", s.name());
        return dragon;
    }

    /** Idade do Ice and Fire pelo estágio (cada estágio do mod dura 25 dias de idade do dragão). */
    static void grow(Mob dragon, int stage) {
        int days = 25 * Math.max(0, stage - 1) + 5;
        Object cur = invoke(dragon, "getAgeInDays");
        if (cur instanceof Integer i && i >= days) return;
        call(dragon, "setAgeInDays", int.class, days);
    }

    /** Um morador com corpo da vila atacada, perto do dragão (o mais perto). */
    static LivingEntity defenderNear(ServerLevel level, Settlement target, Mob dragon) {
        LivingEntity best = null;
        double bd = 160 * 160;
        for (var id : target.residentList()) {
            var b = LweServer.get().flatMap(LweServer::embodiment).flatMap(m -> m.body(id)).orElse(null);
            if (!(b instanceof CivilianBody cb) || !cb.isAlive() || cb.level() != level) continue;
            double dd = cb.distanceToSqr(dragon);
            if (dd < bd) { bd = dd; best = cb; }
        }
        return best;
    }

    /** O inimigo mais perto da vila: o que um morador dela trataria como ameaça. */
    static LivingEntity enemyNear(ServerLevel level, Settlement s) {
        CivilianBody judge = null;
        for (var id : s.residentList()) {
            var b = LweServer.get().flatMap(LweServer::embodiment).flatMap(m -> m.body(id)).orElse(null);
            if (b instanceof CivilianBody cb && cb.isAlive()) { judge = cb; break; }
        }
        if (judge == null) return null;
        final CivilianBody j = judge;
        double r = s.radius() + 64;
        Vec3 c = new Vec3(s.center().x(), s.center().y(), s.center().z());
        LivingEntity best = null;
        double bd = r * r;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(r, 80, r), x -> x != j && j.isThreat(x))) {
            double dd = e.distanceToSqr(c);
            if (dd < bd) { bd = dd; best = e; }
        }
        return best;
    }

    // ------------------------------------------------------------------ reflexão

    private static void set(Object o, String field, Object value) {
        try {
            Field f = o.getClass().getField(field);
            if (!java.util.Objects.equals(f.get(o), value)) f.set(o, value);
        } catch (ReflectiveOperationException | RuntimeException e) {
            // Ice and Fire sem as mudanças "hiro": o dragão fica só domado, sem a patrulha
        }
    }

    private static void call(Object o, String name, Class<?> arg, Object value) {
        try {
            o.getClass().getMethod(name, arg).invoke(o, value);
        } catch (ReflectiveOperationException | RuntimeException e) {
            LivingWorld.LOG.debug("Living World: {} não existe neste Ice and Fire", name);
        }
    }

    private static Object invoke(Object o, String name) {
        try {
            return o.getClass().getMethod(name).invoke(o);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }
}
