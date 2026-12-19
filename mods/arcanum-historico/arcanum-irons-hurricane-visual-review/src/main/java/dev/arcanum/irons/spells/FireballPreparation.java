package dev.arcanum.irons.spells;

import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.util.ParticleHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Growing Iron's fire/smoke at the launch origin during native LONG preparation. */
public final class FireballPreparation {
    /** Shared shoulder-height muzzle for the charge and the launched model's centre. */
    public static Vec3 origin(LivingEntity caster) {
        return caster.getEyePosition().subtract(0, .35, 0).add(caster.getLookAngle().normalize());
    }

    public static void tick(ServerLevel level, LivingEntity caster, MagicData magic, double size) {
        if (magic == null || !magic.isCasting() || !magic.getCastingSpellId().equals(ArcanumSpellRegistry.FIREBALL_ID.toString())
                || !Double.isFinite(size) || size <= 0) return;
        double progress = Math.clamp(magic.getCastCompletionPercent(), 0, 1);
        double radius = size * (.08 + .42 * progress);
        Vec3 forward = caster.getLookAngle().normalize();
        Vec3 right = forward.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1.0e-6) right = new Vec3(1, 0, 0);
        right = right.normalize();
        Vec3 up = right.cross(forward).normalize();
        Vec3 origin = origin(caster);
        double phase = level.getGameTime() * .35;
        for (int point = 0; point < 6; point++) {
            double angle = phase + Math.PI * 2 * point / 6;
            Vec3 position = origin.add(right.scale(Math.cos(angle) * radius)).add(up.scale(Math.sin(angle) * radius));
            level.sendParticles(ParticleHelper.FIERY_SMOKE, position.x, position.y, position.z, 1, 0, 0, 0, 0);
        }
        if ((level.getGameTime() & 1) == 0)
            level.sendParticles(ParticleHelper.FIRE_EMITTER, origin.x, origin.y, origin.z, 1, radius * .15, radius * .15, radius * .15, 0);
    }
    private FireballPreparation() { }
}
