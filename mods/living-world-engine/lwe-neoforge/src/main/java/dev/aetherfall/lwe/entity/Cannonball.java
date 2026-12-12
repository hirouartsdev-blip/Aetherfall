package dev.aetherfall.lwe.entity;

import dev.aetherfall.lwe.block.LweBlocks;
import dev.aetherfall.lwe.core.LweConfig;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Bala de canhão: cai com a gravidade, fere quem acerta e explode. A explosão só quebra blocos se o
 * administrador ligar {@code ships.cannonBreaksBlocks}. O dono é o artilheiro: quem for atingido sabe quem atirou.
 */
public class Cannonball extends ThrowableItemProjectile {
    /** Gravidade por tick (a flecha usa 0,05). */
    public static final double GRAVITY = 0.04;
    private int life;

    public Cannonball(EntityType<? extends Cannonball> type, Level level) {
        super(type, level);
    }

    public Cannonball(Level level, LivingEntity shooter) {
        super(LweEntities.CANNONBALL.get(), shooter, level);
    }

    @Override
    protected Item getDefaultItem() {
        return LweBlocks.CANNONBALL.get();
    }

    @Override
    protected double getDefaultGravity() {
        return GRAVITY;
    }

    @Override
    public void tick() {
        super.tick();
        if (level() instanceof ServerLevel sl) {
            if (++life > 200) discard(); // nunca fica voando para sempre
            else if (life % 2 == 0) sl.sendParticles(ParticleTypes.SMOKE, getX(), getY(), getZ(), 1, 0, 0, 0, 0);
        }
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        super.onHitEntity(hit);
        Entity target = hit.getEntity();
        target.hurt(damageSources().thrown(this, getOwner()), LweConfig.CANNON_DAMAGE.get().floatValue());
    }

    @Override
    protected void onHit(HitResult hit) {
        super.onHit(hit);
        if (level().isClientSide) return;
        level().explode(this, getX(), getY(), getZ(), LweConfig.CANNON_EXPLOSION.get().floatValue(), false,
                LweConfig.CANNON_BREAKS_BLOCKS.get() ? Level.ExplosionInteraction.TNT : Level.ExplosionInteraction.NONE);
        discard();
    }
}
