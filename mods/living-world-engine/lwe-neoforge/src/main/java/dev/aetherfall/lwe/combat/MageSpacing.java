package dev.aetherfall.lwe.combat;

import dev.aetherfall.lwe.entity.CivilianBody;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Mago longe da briga (pedido do dono: "todos os magos devem tentar manter distância"). O mago fica a
 * {@link #MIN}–{@link #MAX} blocos do alvo e recua se qualquer inimigo chegar a menos de {@link #DANGER}. Com golem aliado
 * em campo, fica atrás do golem, longe do espaço dele. Com a parede de escudos dos seus por perto, nunca passa da linha:
 * fica pelo menos {@link #BEHIND_LINE} blocos atrás dela (a linha protege o mago, não o contrário).
 */
public final class MageSpacing {
    public static final double DANGER = 10, MIN = 14, MAX = 20, BEHIND_LINE = 4;

    private MageSpacing() {}

    /** Cuida da posição do mago; devolve true se cuidou (o código antigo de posição não roda). */
    public static boolean position(CivilianBody b, LivingEntity target) {
        if (!dev.aetherfall.lwe.core.LweConfig.COMBAT_TACTICS.get() || b.onDuty() || !(b.level() instanceof ServerLevel level)) return false;
        if (b.tickCount % 10 != 0) return true;
        // Inimigo perto demais (qualquer um): recua.
        LivingEntity close = null;
        double cd = DANGER * DANGER;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, b.getBoundingBox().inflate(DANGER, 4, DANGER),
                e -> e != b && e.isAlive() && ShieldReflex.hostile(b, e) && !GolemSupport.isGolem(e))) {
            double d = e.distanceToSqr(b);
            if (d < cd) {
                cd = d;
                close = e;
            }
        }
        LivingEntity golem = GolemSupport.friendlyGolem(b, 40);
        Vec3 to = null;
        if (golem != null) {
            // Com golem aliado: atrás dele, longe do espaço dele.
            Vec3 spot = GolemSupport.behind(golem, target.position(), GolemSupport.BEHIND);
            if (spot.distanceToSqr(b.position()) > 4 * 4) to = spot;
        }
        if (close != null) {
            Vec3 away = b.position().subtract(close.position()).multiply(1, 0, 1);
            if (away.lengthSqr() < 1e-3) away = new Vec3(1, 0, 0);
            to = b.position().add(away.normalize().scale(8));
        } else if (to == null) {
            double d = Math.sqrt(Math.pow(target.getX() - b.getX(), 2) + Math.pow(target.getZ() - b.getZ(), 2)); // pelo chão
            if (d > MAX || !b.hasLineOfSight(target) && !GolemSupport.isGolem(target)) to = target.position().add(b.position().subtract(target.position()).normalize().scale(MAX - 2));
            else if (d < MIN) to = target.position().add(b.position().subtract(target.position()).multiply(1, 0, 1).normalize().scale(MIN + 2));
        }
        // Atrás da parede de escudos dos seus (menos se o perigo já está atrás dela: aí foge para onde der).
        var line = dev.aetherfall.lwe.combat.formation.SquadManager.lineOf(b, 30);
        if (line != null && (close == null || line.ahead(close.position()) > 0)) {
            Vec3 want = to != null ? to : b.position();
            Vec3 safe = line.behind(want, BEHIND_LINE);
            if (safe != want) to = safe;
            if (to != null && to.distanceToSqr(b.position()) < 1.5 * 1.5) to = null;
        }
        if (to != null) b.getNavigation().moveTo(to.x, to.y, to.z, close != null ? 1.25 : 1.05);
        else if (b.getNavigation().isInProgress()) b.getNavigation().stop();
        return true;
    }
}
