package dev.aetherfall.lwe.ship.aero;

import dev.aetherfall.lwe.core.LweConfig;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * O vigia: fica na proa com a luneta, varrendo o horizonte. Quando avista uma ameaça, toca o alarme (os
 * artilheiros voltam para os canhões) e fica olhando para ela. O alarme dura enquanto ele ainda vê o inimigo
 * e mais um tempo depois. Sem vigia vivo, os artilheiros só percebem ameaças bem mais perto.
 */
final class ShipLookout {
    /** Quanto tempo o alarme continua depois de o inimigo sumir de vista (ticks). */
    static final int ALARM_TICKS = 600;
    /** Sem luneta, um artilheiro de folga só percebe ameaças até aqui. */
    static final int NAKED_EYE = 24;

    private ShipLookout() {}

    static void tick(ServerLevel level, AeroShip ship, SubLevelAccess body, CivilianBody lookout, long now) {
        ShipCrew.hold(lookout, new ItemStack(Items.SPYGLASS));
        Vec3 stand = ShipCrew.at(level, ship, ship.lookout);
        // Para onde olhar sem alarme: à frente da nave, varrendo devagar 40° para cada lado.
        var pose = body.logicalPose();
        Vec3 c = new Vec3(ship.lookout.getX() + 0.5, ship.lookout.getY() + 1.5, ship.lookout.getZ() + 0.5);
        Vec3 ahead = pose.transformPosition(c.add(ship.bowLocal())).subtract(pose.transformPosition(c)).normalize();
        double sweep = Math.toRadians(40 * Math.sin(now / 80.0));
        Vec3 dir = new Vec3(ahead.x * Math.cos(sweep) - ahead.z * Math.sin(sweep), -0.15, ahead.x * Math.sin(sweep) + ahead.z * Math.cos(sweep));
        Vec3 eye = lookout.getEyePosition();
        Vec3 look = eye.add(dir.scale(20));

        // A tripulação é tratada a cada 5 ticks (em qualquer fase), então o intervalo é contado, não um múltiplo.
        if (now - ship.lastWatch >= 20) {
            ship.lastWatch = now;
            LivingEntity seen = spot(level, ship, lookout, eye, LweConfig.LOOKOUT_RANGE.get());
            if (seen != null) {
                if (now >= ship.alarmUntil || !seen.getUUID().equals(ship.alarmTarget)) {
                    // Alarme novo: sino e aviso.
                    level.playSound(null, eye.x, eye.y, eye.z, SoundEvents.BELL_BLOCK, SoundSource.NEUTRAL, 1.5f, 1.2f);
                    ship.combat = String.format(java.util.Locale.ROOT, "%s avistou %s a %.0f blocos!",
                            lookout.getName().getString(), seen.getName().getString(), seen.distanceTo(lookout));
                    dev.aetherfall.lwe.LivingWorld.LOG.info("Living World: nave {}: {}", ship.id, ship.combat);
                }
                ship.alarmTarget = seen.getUUID();
                ship.alarmUntil = now + ALARM_TICKS;
            }
        }
        if (now < ship.alarmUntil && ship.alarmTarget != null) {
            var t = level.getEntity(ship.alarmTarget);
            if (t != null && t.isAlive()) {
                look = t.getEyePosition();
                // Inimigo já avistado: o vigia acompanha com a luneta enquanto ele estiver no alcance,
                // mesmo que o casco ou o balão tampem a vista por um momento durante as curvas.
                double r = LweConfig.LOOKOUT_RANGE.get();
                if (t.distanceToSqr(eye) <= r * r) ship.alarmUntil = Math.max(ship.alarmUntil, now + 100);
            }
        }
        // Sem alarme o vigia não fica plantado: baixa a luneta, anda até a amurada do outro lado, olha de lá e volta.
        java.util.UUID lid = lookout.personaId().orElse(lookout.getUUID());
        if (now >= ship.alarmUntil) {
            if (ShipLife.lookoutWander(level, ship, lookout, lid, now)) return;
        } else {
        }
        if (ShipLife.station(level, ship, lookout, ship.lookout, look)) lookout.setDuty(stand, look);
    }

    /** Sem vigia: o primeiro artilheiro percebe ameaças perto, a olho nu. */
    static void selfWatch(ServerLevel level, AeroShip ship, SubLevelAccess body, CivilianBody gunner, long now) {
        if (now - ship.lastWatch < 20) return;
        ship.lastWatch = now;
        LivingEntity seen = spot(level, ship, gunner, gunner.getEyePosition(), NAKED_EYE);
        if (seen != null) {
            ship.alarmTarget = seen.getUUID();
            ship.alarmUntil = now + ALARM_TICKS;
        }
    }

    /** A ameaça mais perto que dá para ver (linha livre de blocos do mundo); no máximo 6 testes de visão. */
    @Nullable
    static LivingEntity spot(ServerLevel level, AeroShip ship, CivilianBody who, Vec3 eye, int range) {
        Set<UUID> crew = new HashSet<>(ship.crew);
        java.util.List<LivingEntity> found = new java.util.ArrayList<>();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, eye).inflate(range), who::isThreat)) {
            if (e instanceof CivilianBody cb && cb.personaId().map(crew::contains).orElse(false)) continue;
            if (e.distanceToSqr(eye) > (double) range * range) continue;
            found.add(e);
        }
        // Primeiro quem está no ar (em outra nave); quem caiu e está no chão só se não houver nave inimiga à vista.
        // Antes a nave gastava as balas num tripulante inimigo caído no mato, com a nave dele ali do lado.
        found.sort(java.util.Comparator.<LivingEntity>comparingInt(e -> onGroundBelow(level, e) ? 1 : 0)
                .thenComparingDouble(e -> e.distanceToSqr(eye)));
        for (int i = 0; i < Math.min(6, found.size()); i++) {
            LivingEntity e = found.get(i);
            // A linha de visão começa 2,5 blocos à frente do olho, para a amurada da própria nave não tampar a vista.
            Vec3 to = e.getEyePosition();
            Vec3 from = eye.add(to.subtract(eye).normalize().scale(2.5));
            if (level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, who)).getType() == HitResult.Type.MISS)
                return e;
        }
        return null;
    }

    /** De pé no terreno do mundo (não no convés de uma nave, cujos blocos ficam no plot do Sable). */
    static boolean onGroundBelow(ServerLevel level, LivingEntity e) {
        net.minecraft.core.BlockPos below = net.minecraft.core.BlockPos.containing(e.getX(), e.getY() - 0.2, e.getZ());
        return e.onGround() && !level.getBlockState(below).getCollisionShape(level, below).isEmpty();
    }
}
