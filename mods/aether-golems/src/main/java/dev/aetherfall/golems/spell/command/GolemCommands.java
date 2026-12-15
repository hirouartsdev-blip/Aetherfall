package dev.aetherfall.golems.spell.command;

import dev.aetherfall.golems.GolemConfig;
import dev.aetherfall.golems.entity.GolemCoreEntity;
import dev.aetherfall.golems.golem.GolemBody;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.List;

/** Quais golens obedecem a um comando: o que o mago está olhando, o que ele está montando, ou todos os dele por perto. */
final class GolemCommands {
    private GolemCommands() {}

    static List<GolemCoreEntity> owned(ServerLevel level, LivingEntity caster) {
        double r = GolemConfig.COMMAND_RANGE.get();
        return level.getEntitiesOfClass(GolemCoreEntity.class, new AABB(caster.position(), caster.position()).inflate(r),
                c -> c.getBody() != null && c.getBody().state() != GolemBody.State.COLLAPSING
                        && caster.getUUID().equals(ownerId(c)));
    }

    private static @Nullable java.util.UUID ownerId(GolemCoreEntity c) {
        var o = io.redspace.ironsspellbooks.capabilities.magic.SummonManager.getOwner(c);
        return o == null ? null : o.getUUID();
    }

    /** O golem para onde o mago aponta: o tronco mais perto da linha de visão (até 4 blocos de distância da linha). */
    static @Nullable GolemCoreEntity lookedAt(ServerLevel level, LivingEntity caster) {
        Vec3 eye = caster.getEyePosition(), look = caster.getLookAngle();
        GolemCoreEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (GolemCoreEntity c : owned(level, caster)) {
            Vec3 to = c.position().subtract(eye);
            double along = to.dot(look);
            if (along < 0) continue;
            double perp = to.subtract(look.scale(along)).length();
            if (perp > 4.5 + along * 0.08) continue;
            if (perp < bestScore) { bestScore = perp; best = c; }
        }
        return best;
    }

    /** O golem em cujo corpo o mago está (em cima do ombro, da cabeça…). */
    static @Nullable GolemCoreEntity ridden(ServerLevel level, LivingEntity caster) {
        for (GolemCoreEntity c : owned(level, caster)) {
            Vector3d r = c.getBody().root();
            double dx = caster.getX() - r.x, dz = caster.getZ() - r.z;
            if (dx * dx + dz * dz < 8 * 8 && caster.getY() > r.y - 4 && caster.getY() < r.y + 10) return c;
        }
        return null;
    }

    /** Montado → esse; olhando para um → esse; senão todos os acordados por perto. */
    static List<GolemCoreEntity> chosen(ServerLevel level, LivingEntity caster, boolean preferRidden) {
        if (preferRidden) {
            GolemCoreEntity r = ridden(level, caster);
            if (r != null) return List.of(r);
        }
        GolemCoreEntity l = lookedAt(level, caster);
        if (l != null) return List.of(l);
        return owned(level, caster).stream().filter(c -> c.getBody().isAwake()).toList();
    }
}
