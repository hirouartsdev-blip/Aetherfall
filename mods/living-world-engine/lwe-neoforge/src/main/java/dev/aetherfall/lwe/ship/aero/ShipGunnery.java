package dev.aetherfall.lwe.ship.aero;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweConfig;
import dev.aetherfall.lwe.entity.Cannonball;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * O artilheiro: de pé atrás da culatra, escolhe um alvo dentro do arco do canhão, calcula a mira com a queda
 * da bala e dispara quando o canhão está carregado e há balas a bordo. O canhão não gira (é um bloco fixo
 * na nave); o arco de mira é o quanto o artilheiro consegue mexer o cano.
 */
final class ShipGunnery {
    /** Velocidade da bala na boca, em blocos por tick. */
    static final double SPEED = 2.2;
    /** Arco de mira: até 70° para cada lado, de 65° para baixo (alvos no chão, embaixo da nave) a 30° para cima. */
    static final double MAX_YAW = 70, MIN_PITCH = -65, MAX_PITCH = 30;

    private ShipGunnery() {}

    static void tick(ServerLevel level, AeroShip ship, SubLevelAccess body, AeroShip.Cannon cannon, CivilianBody gunner, long now) {
        if (gunner.distanceToPostSqr() > 1.0) return; // ainda indo para o canhão
        long reload = LweConfig.CANNON_RELOAD_SECONDS.get() * 20L;
        if (now - cannon.lastShot < reload) return;
        if (ship.ammo <= 0) return;

        var pose = body.logicalPose();
        Vec3 c = new Vec3(cannon.pos.getX() + 0.5, cannon.pos.getY() + 0.55, cannon.pos.getZ() + 0.5);
        Vec3 f = new Vec3(cannon.facing.getStepX(), 0, cannon.facing.getStepZ());
        Vec3 muzzle = pose.transformPosition(c.add(f.scale(1.15)).add(0, 0.2, 0));
        Vec3 forward = pose.transformPosition(c.add(f)).subtract(pose.transformPosition(c)).normalize();
        Vec3 shipVel = AeroShips.velocity(body).scale(1 / 20.0);

        Vec3 aim = null;
        String what;
        if (ship.fireAt != null && now < ship.fireUntil) {
            aim = solve(muzzle, ship.fireAt, forward);
            what = "o ponto pedido";
        } else {
            ship.fireAt = null;
            // Primeiro o inimigo que o vigia apontou, se estiver no arco deste canhão; se não, outro à vista.
            LivingEntity t = null;
            int range = LweConfig.CANNON_RANGE.get();
            if (ship.alarmTarget != null && level.getEntity(ship.alarmTarget) instanceof LivingEntity a && a.isAlive()
                    && a.distanceToSqr(muzzle) <= (double) range * range
                    && solve(muzzle, a.position().add(0, a.getBbHeight() * 0.5, 0), forward) != null) t = a;
            if (t == null) t = pickTarget(level, ship, gunner, muzzle, forward);
            if (t == null) return;
            // Mira adiantada: onde o alvo vai estar quando a bala chegar.
            double flight = muzzle.distanceTo(t.position()) / SPEED;
            Vec3 lead = t.position().add(0, t.getBbHeight() * 0.5, 0).add(t.getDeltaMovement().multiply(1, 0, 1).scale(flight));
            aim = solve(muzzle, lead, forward);
            what = t.getName().getString();
        }
        if (aim == null) return;

        Cannonball ball = new Cannonball(level, gunner);
        AeroShips.body(level, ship).ifPresent(b -> ball.setOwnShip(b.getUniqueId()));
        ball.setPos(muzzle.x, muzzle.y, muzzle.z);
        Vec3 v = aim.scale(SPEED).add(shipVel);
        ball.setDeltaMovement(v.add(level.random.triangle(0, 0.03), level.random.triangle(0, 0.03), level.random.triangle(0, 0.03)));
        level.addFreshEntity(ball);
        cannon.lastShot = now;
        ship.ammo--;
        AeroShips.dirty();
        gunner.triggerAnim("action", "attack");
        level.playSound(null, muzzle.x, muzzle.y, muzzle.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, 1.6f, 1.5f);
        level.sendParticles(ParticleTypes.CLOUD, muzzle.x, muzzle.y, muzzle.z, 8, 0.15, 0.15, 0.15, 0.03);
        level.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 4, 0.05, 0.05, 0.05, 0.02);
        ship.combat = gunner.getName().getString() + " disparou em " + what + " (" + ship.ammo + " balas)";
        LivingWorld.LOG.debug("Living World: nave {} disparou em {}", ship.id, what);
    }

    /** Alvo: o mais perto entre as ameaças que o artilheiro reconhece, dentro do arco e com linha livre. */
    @Nullable
    private static LivingEntity pickTarget(ServerLevel level, AeroShip ship, CivilianBody gunner, Vec3 muzzle, Vec3 forward) {
        int range = LweConfig.CANNON_RANGE.get();
        Set<UUID> crew = new HashSet<>(ship.crew);
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(muzzle, muzzle).inflate(range),
                e -> gunner.isThreat(e))) {
            if (e instanceof CivilianBody cb && cb.personaId().map(crew::contains).orElse(false)) continue;
            double d = e.distanceToSqr(muzzle);
            if (d >= bestD || d < 9) continue; // perto demais: a explosão pegaria a própria nave
            Vec3 to = e.position().add(0, e.getBbHeight() * 0.5, 0);
            if (solve(muzzle, to, forward) == null) continue;
            if (level.clip(new ClipContext(muzzle, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, gunner)).getType() != HitResult.Type.MISS)
                continue;
            best = e;
            bestD = d;
        }
        return best;
    }

    /**
     * Direção de tiro (unitária) para acertar {@code target} com a bala saindo a {@link #SPEED} e caindo com
     * {@link Cannonball#GRAVITY} (trajetória baixa). Nulo se está fora de alcance ou fora do arco do canhão.
     */
    @Nullable
    static Vec3 solve(Vec3 muzzle, Vec3 target, Vec3 forward) {
        Vec3 d = target.subtract(muzzle);
        double x = Math.sqrt(d.x * d.x + d.z * d.z), y = d.y;
        if (x < 0.5) return null;
        double v2 = SPEED * SPEED, g = Cannonball.GRAVITY;
        // A resistência do ar (0,99 por tick) encurta o tiro; o fator compensa em média nas distâncias de uso.
        double drag = 1 + x / 400;
        double disc = v2 * v2 - g * (g * x * x * drag + 2 * y * v2);
        if (disc < 0) return null;
        double pitch = Math.atan((v2 - Math.sqrt(disc)) / (g * x * drag));
        double yawTo = Math.atan2(-d.x, d.z), yawFwd = Math.atan2(-forward.x, forward.z);
        double dyaw = Mth.wrapDegrees(Math.toDegrees(yawTo - yawFwd));
        double pdeg = Math.toDegrees(pitch);
        if (Math.abs(dyaw) > MAX_YAW || pdeg < MIN_PITCH || pdeg > MAX_PITCH) return null;
        double h = Math.cos(pitch);
        return new Vec3(d.x / x * h, Math.sin(pitch), d.z / x * h);
    }
}
