package dev.aetherfall.lwe.gather;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.build.BuildingFunction;
import dev.aetherfall.lwe.sim.economy.AnimalDef;
import dev.aetherfall.lwe.sim.economy.Herd;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Animais da vila no mundo.
 *
 * <p><b>Captura com guia:</b> perto de um jogador, o criador de uma vila que tem estábulo pronto e ainda não tem
 * um casal de alguma espécie procura um animal selvagem dessa espécie por perto, vai até ele, põe a guia e leva
 * até o estábulo. Lá solta o animal, que passa a ser da vila (marca salva no animal) e entra no rebanho.
 *
 * <p><b>Rebanho e animais de verdade:</b> o rebanho é contado na simulação (nascer, abater). Quando há um
 * jogador perto do estábulo, os animais marcados ali seguem a conta: se a vila abateu, some um; se nasceu,
 * aparece um (no máximo {@link #SHOWN} de cada espécie, para não encher o mundo de bichos). Se alguém matar um
 * animal da vila, ele sai do rebanho.
 *
 * <p>Animais com nome, presos em guia de outra pessoa, ou de outra vila nunca são pegos. Só em chunks
 * carregados.
 */
public final class Herder {
    public static final String TAG = "livingworld_herd";
    /** Animais de cada espécie que aparecem de verdade no estábulo (o resto do rebanho fica só na conta). */
    static final int SHOWN = 4;
    static final double SEARCH = 32;
    static final double PLAYER_NEAR = 64;
    static final double PEN_AREA = 12;

    private final MinecraftServer server;
    private final WorldSim sim;

    public Herder(MinecraftServer server, WorldSim sim, BudgetScheduler scheduler) {
        this.server = server;
        this.sim = sim;
        scheduler.register("livingworld:herds", 200, 29, this::slice);
    }

    // ------------------------------------------------------------------ consultas

    /** Centro do estábulo pronto da vila, se houver. */
    public static Optional<BlockPos> pen(WorldSim sim, Settlement s) {
        for (Building b : s.buildings()) {
            if (b.stage() != Building.Stage.DONE || !b.sited()) continue;
            var plan = sim.blueprints().plan(b.plan()).orElse(null);
            if (plan == null || plan.def().function() != BuildingFunction.PEN) continue;
            return Optional.of(new BlockPos(b.x() + b.sizeX() / 2, b.y(), b.z() + b.sizeZ() / 2));
        }
        return Optional.empty();
    }

    public static Optional<UUID> ownerOf(Entity e) {
        var tag = e.getPersistentData();
        if (!tag.hasUUID(TAG)) return Optional.empty();
        return Optional.of(tag.getUUID(TAG));
    }

    public static boolean isVillageAnimal(Entity e) {
        return e.getPersistentData().hasUUID(TAG);
    }

    /** Espécies de animal que a vila quer capturar agora (sem casal, com lugar no cercado). */
    public static List<Key> wanted(WorldSim sim, Settlement s) {
        List<Key> out = new java.util.ArrayList<>();
        for (AnimalDef a : sim.foodBook().animals()) {
            Herd h = s.farm().herdOrCreate(a.id());
            if (h.adults() < 2 && !h.full()) out.add(a.id());
        }
        return out;
    }

    static Optional<EntityType<?>> type(Key id) {
        return BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.fromNamespaceAndPath(id.namespace(), id.path()));
    }

    /** Animal selvagem da espécie mais perto de {@code from}. */
    public static Optional<Animal> findWild(ServerLevel level, Vec3 from, Key id) {
        Optional<EntityType<?>> t = type(id);
        if (t.isEmpty()) return Optional.empty();
        AABB box = new AABB(from, from).inflate(SEARCH, 12, SEARCH);
        return level.getEntitiesOfClass(Animal.class, box, a -> a.getType() == t.get() && wild(a)).stream()
                .min(Comparator.comparingDouble(a -> a.distanceToSqr(from)));
    }

    /** Selvagem: adulto, sem nome, sem guia, sem dono, de nenhuma vila. */
    public static boolean wild(Animal a) {
        return a.isAlive() && !a.isBaby() && !a.hasCustomName() && !a.isLeashed() && !isVillageAnimal(a)
                && !(a instanceof net.minecraft.world.entity.OwnableEntity o && o.getOwnerUUID() != null);
    }

    // ------------------------------------------------------------------ o criador com corpo

    /**
     * Um passo do criador. Devolve se está ocupado capturando (a rotina não faz mais nada).
     */
    public static boolean step(CivilianBody body, ServerLevel level, WorldSim sim, Settlement home, long now) {
        Optional<BlockPos> pen = pen(sim, home);
        Animal a = body.captureTarget();
        if (pen.isEmpty()) {
            if (a != null) release(body, a);
            return false;
        }
        if (a == null) {
            if (body.getRandom().nextInt(4) != 0) return false;   // procura de vez em quando, não a cada passo
            for (Key want : wanted(sim, home)) {
                Optional<Animal> found = findWild(level, body.position(), want);
                if (found.isEmpty()) continue;
                body.assignCapture(found.get(), now);
                return true;
            }
            return false;
        }
        if (!a.isAlive() || a.level() != level || a.distanceToSqr(body) > 48 * 48 || now - body.captureSince() > 2400
                || a.isLeashed() && a.getLeashHolder() != body) {
            release(body, a);
            return false;
        }
        if (!a.isLeashed()) {
            body.walkExactlyTo(a.position(), 0.8f);
            if (a.distanceToSqr(body) < 2.5 * 2.5) {
                a.setLeashedTo(body, true);
                body.triggerAnim("action", "attack");
            }
            return true;
        }
        Vec3 to = Vec3.atBottomCenterOf(pen.get());
        if (body.position().distanceToSqr(to) > 3 * 3) {
            body.walkExactlyTo(to, 0.6f);   // devagar, para o bicho acompanhar
            return true;
        }
        deliver(a, home, sim, body, now);
        return true;
    }

    private static void release(CivilianBody body, Animal a) {
        if (a.isLeashed() && a.getLeashHolder() == body) a.dropLeash(true, false);
        body.clearCapture();
    }

    private static void deliver(Animal a, Settlement home, WorldSim sim, CivilianBody body, long now) {
        a.dropLeash(true, false);
        // A guia deixa o bicho alguns passos atrás: ele entra no estábulo andando.
        a.getNavigation().moveTo(body.getX(), body.getY(), body.getZ(), 1.0);
        a.getPersistentData().putUUID(TAG, home.id());
        a.setPersistenceRequired();
        body.clearCapture();
        ResourceLocation id = EntityType.getKey(a.getType());
        sim.herdCaptured(home, new Key(id.getNamespace(), id.getPath()), now);
        LivingWorld.LOG.info("Living World: 🐄 {} levou um {} para o estábulo de {}", body.getName().getString(), id.getPath(), home.name());
    }

    // ------------------------------------------------------------------ rebanho visível

    private boolean slice(long tick, Budget budget) {
        for (Settlement s : sim.communities().settlements()) {
            if (!budget.hasTime()) return false;
            sync(s, tick);
        }
        return true;
    }

    /** Os animais de verdade no estábulo seguem a conta do rebanho (só com jogador perto). */
    public int sync(Settlement s, long now) {
        Optional<BlockPos> pen = pen(sim, s);
        if (pen.isEmpty()) return 0;
        ServerLevel level = server.getLevel(DimensionKeys.levelKey(s.center().dimension()));
        if (level == null) return 0;
        BlockPos p = pen.get();
        if (!level.isPositionEntityTicking(p)) return 0;
        if (!level.hasNearbyAlivePlayer(p.getX(), p.getY(), p.getZ(), PLAYER_NEAR)) return 0;
        AABB box = new AABB(p).inflate(PEN_AREA + 36, 16, PEN_AREA + 36);
        Map<EntityType<?>, List<Animal>> mine = new HashMap<>();
        for (Animal a : level.getEntitiesOfClass(Animal.class, box, a -> ownerOf(a).filter(s.id()::equals).isPresent())) {
            mine.computeIfAbsent(a.getType(), k -> new java.util.ArrayList<>()).add(a);
        }
        int changed = 0;
        for (AnimalDef def : sim.foodBook().animals()) {
            Optional<EntityType<?>> t = type(def.id());
            if (t.isEmpty()) continue;
            Herd h = s.farm().herdOrCreate(def.id());
            List<Animal> here = mine.getOrDefault(t.get(), List.of());
            int shouldShow = Math.min(SHOWN, h.total());
            if (here.size() > Math.max(shouldShow, h.total())) {
                // A vila abateu na conta: some um do estábulo (a carne já entrou no estoque).
                here.get(here.size() - 1).discard();
                changed++;
            } else if (here.size() < shouldShow) {
                Entity e = t.get().create(level);
                if (e instanceof Animal a) {
                    a.moveTo(p.getX() + 0.5, p.getY() + 0.1, p.getZ() + 0.5, level.random.nextFloat() * 360, 0);
                    a.finalizeSpawn(level, level.getCurrentDifficultyAt(p), MobSpawnType.BREEDING, null);
                    a.getPersistentData().putUUID(TAG, s.id());
                    a.setPersistenceRequired();
                    level.addFreshEntity(a);
                    changed++;
                }
            }
        }
        return changed;
    }

    /** Alguém matou um animal da vila no mundo: ele sai do rebanho. */
    public void onDeath(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof Animal a)) return;
        ownerOf(a).flatMap(id -> sim.communities().settlement(id)).ifPresent(s -> {
            ResourceLocation id = EntityType.getKey(a.getType());
            sim.herdLost(s, new Key(id.getNamespace(), id.getPath()), a.level().getGameTime());
        });
    }
}
