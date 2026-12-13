package dev.aetherfall.lwe.ship.aero;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.build.Building;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A tripulação em terra numa vila: em vez de ficar rodando em volta da corda, cada um vai fazer alguma coisa
 * pela vila — leva a carga até o centro (nave de carga), visita as casas, conversa com os moradores, olha a
 * praça — sem se afastar demais da corda (a nave não sai sem eles). Quando a nave chama, {@link #forget} larga
 * tudo e cada um vai direto para a corda.
 */
final class ShipShoreLife {
    private ShipShoreLife() {}

    /** Até onde da corda a tripulação passeia na vila. */
    private static final double RANGE = 40;

    private static final class Errand {
        Vec3 to;
        @Nullable Vec3 look;
        String what;
        long started, until = Long.MAX_VALUE;
        boolean arrived, carrying;
    }

    private static final Map<UUID, Errand> ERRANDS = new HashMap<>();
    /** Quem já levou a carga nesta parada (uma caixa por pessoa a cada pouso). */
    private static final Set<UUID> CARRIED = new HashSet<>();

    /** Um passo da vida em terra. Falso quando não há vila por perto (aí o chamador decide). */
    static boolean tick(ServerLevel level, AeroShip ship, UUID id, CivilianBody b, Vec3 foot, long now) {
        Settlement s = village(level, foot);
        if (s == null) return false;
        Errand e = ERRANDS.get(id);
        if (e == null || now >= e.until) {
            if (e != null && e.carrying) b.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            e = pick(level, ship, s, id, b, foot, now);
            if (e == null) { ERRANDS.remove(id); return false; }
            ERRANDS.put(id, e);
            LivingWorld.LOG.info("Living World: nave {}: {} {} ({} blocos)", ship.id, b.getName().getString(), e.what,
                    (int) Math.sqrt(b.position().distanceToSqr(e.to)));
        }
        if (!e.arrived) {
            b.setDutyWalk(e.to, null);
            if (b.distanceToPostSqr() < 2.0 && Math.abs(b.getY() - e.to.y) < 2) {
                e.arrived = true;
                e.until = now + 140 + level.random.nextInt(240);
                if (e.carrying) {
                    // Deixa a caixa na praça.
                    b.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
                    b.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                    e.carrying = false;
                }
            } else if (now - e.started > 900) {
                e.until = now; // não achou caminho: escolhe outra coisa
            }
            return true;
        }
        // Chegou: fica ali olhando (a casa, a praça ou quem está conversando com ele), de vez em quando muda o olhar.
        Vec3 look = e.look;
        LivingEntity mate = nearestLocal(level, ship, b, 6);
        if (mate != null && (e.what.startsWith("vai conversar") || level.random.nextInt(3) == 0)) look = mate.getEyePosition();
        b.setDutyWalk(e.to, look);
        if (mate != null && mate instanceof AbstractVillager v && now % 60 == 0) v.getLookControl().setLookAt(b, 30, 30);
        return true;
    }

    /** A nave chamou de volta (ou a pessoa voltou a bordo): larga o que estava fazendo. */
    static void forget(UUID id, @Nullable CivilianBody b) {
        Errand e = ERRANDS.remove(id);
        if (e != null && e.carrying && b != null) b.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
    }

    /** Nova parada: todo mundo pode levar carga de novo. */
    static void landed(AeroShip ship) {
        for (UUID id : ship.crew) CARRIED.remove(id);
    }

    @Nullable
    private static Errand pick(ServerLevel level, AeroShip ship, Settlement s, UUID id, CivilianBody b, Vec3 foot, long now) {
        Vec3 center = ground(level, s.center().x(), s.center().z());
        List<Errand> options = new ArrayList<>();
        // Nave de carga: primeiro cada um leva uma caixa até a praça.
        if (ship.mission != null && ship.mission.kind == ShipMission.Kind.CARGO && center != null && !CARRIED.contains(id)) {
            Vec3 drop = near(level, center, 3, foot);
            if (drop != null) {
                CARRIED.add(id);
                Errand e = errand(drop, center, "leva uma caixa da carga até a praça de " + s.name(), now);
                e.carrying = true;
                b.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BARREL));
                return e;
            }
        }
        // Visitar uma casa: fica na frente dela, olhando.
        List<Building> built = s.buildings();
        for (int i = 0; i < 4 && !built.isEmpty(); i++) {
            Building h = built.get(level.random.nextInt(built.size()));
            double hx = h.x() + h.sizeX() / 2.0, hz = h.z() + h.sizeZ() / 2.0;
            double r = Math.max(h.sizeX(), h.sizeZ()) / 2.0 + 1.5;
            double a = level.random.nextDouble() * Math.PI * 2;
            Vec3 at = ground(level, hx + Math.cos(a) * r, hz + Math.sin(a) * r);
            if (at != null && within(at, foot)) {
                options.add(errand(at, new Vec3(hx, at.y + 1.5, hz), "vai ver uma casa da vila", now));
                break;
            }
        }
        // Conversar com um morador.
        LivingEntity local = nearestLocal(level, ship, b, 24);
        if (local != null && within(local.position(), foot)) {
            Vec3 at = near(level, local.position(), 1.5, foot);
            if (at != null) options.add(errand(at, local.getEyePosition(), "vai conversar com " + local.getName().getString(), now));
        }
        // Dar uma volta pela praça.
        if (center != null) {
            Vec3 at = near(level, center, 6, foot);
            if (at != null) options.add(errand(at, center.add(0, 1.5, 0), "passeia pela praça de " + s.name(), now));
        }
        if (options.isEmpty()) return null;
        return options.get(level.random.nextInt(options.size()));
    }

    private static Errand errand(Vec3 to, @Nullable Vec3 look, String what, long now) {
        Errand e = new Errand();
        e.to = to;
        e.look = look;
        e.what = what;
        e.started = now;
        return e;
    }

    private static boolean within(Vec3 p, Vec3 foot) {
        double dx = p.x - foot.x, dz = p.z - foot.z;
        return dx * dx + dz * dz <= RANGE * RANGE;
    }

    /** Um lugar de pé, em chão seco, a até {@code r} blocos de {@code c} e perto da corda. */
    @Nullable
    private static Vec3 near(ServerLevel level, Vec3 c, double r, Vec3 foot) {
        for (int i = 0; i < 8; i++) {
            double a = level.random.nextDouble() * Math.PI * 2, d = level.random.nextDouble() * r;
            Vec3 at = ground(level, c.x + Math.cos(a) * d, c.z + Math.sin(a) * d);
            if (at != null && within(at, foot)) return at;
        }
        return null;
    }

    /** O chão em (x, z), se dá para ficar de pé ali (sem água, sem copa de árvore). */
    @Nullable
    private static Vec3 ground(ServerLevel level, double x, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        if (!level.isLoaded(new BlockPos(bx, 64, bz))) return null;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
        BlockState under = level.getBlockState(new BlockPos(bx, y - 1, bz));
        if (!under.getFluidState().isEmpty() || under.getBlock() instanceof LeavesBlock) return null;
        if (!level.getBlockState(new BlockPos(bx, y, bz)).getFluidState().isEmpty()) return null;
        return new Vec3(bx + 0.5, y, bz + 0.5);
    }

    /** Um morador (não da tripulação) perto de {@code b}. */
    @Nullable
    private static LivingEntity nearestLocal(ServerLevel level, AeroShip ship, CivilianBody b, double r) {
        LivingEntity best = null;
        double bd = r * r;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(b.blockPosition()).inflate(r),
                x -> x != b && x.isAlive() && (x instanceof AbstractVillager || x instanceof CivilianBody))) {
            if (e instanceof CivilianBody cb && cb.personaId().map(ship.crew::contains).orElse(false)) continue;
            double d = e.distanceToSqr(b);
            if (d < bd) { bd = d; best = e; }
        }
        return best;
    }

    @Nullable
    private static Settlement village(ServerLevel level, Vec3 foot) {
        var dim = DimensionKeys.dimension(level);
        return LweServer.get().flatMap(LweServer::sim).flatMap(sim -> sim.communities().settlements().stream()
                .filter(s -> s.center().dimension().equals(dim) && !s.abandoned())
                .filter(s -> {
                    double dx = s.center().x() - foot.x, dz = s.center().z() - foot.z;
                    double r = s.radius() + 30;
                    return dx * dx + dz * dz <= r * r;
                }).findFirst()).orElse(null);
    }
}
