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
import net.minecraft.world.phys.Vec3;
import dev.aetherfall.lwe.compat.AeronauticsCompat;

/**
 * Bala de canhão: cai com a gravidade, fere quem acerta e explode. Se acertar uma nave (Create Aeronautics)
 * que não seja a de quem atirou, quebra um bloco dela, no máximo um por bala. A explosão só quebra blocos se o
 * administrador ligar {@code ships.cannonBreaksBlocks}. O dono é o artilheiro: quem for atingido sabe quem atirou.
 */
public class Cannonball extends ThrowableItemProjectile {
    /** Gravidade por tick (a flecha usa 0,05). */
    public static final double GRAVITY = 0.04;
    private int life;
    /** A nave de onde a bala saiu (nunca é atingida por ela). Só com o Create Aeronautics. */
    @org.jetbrains.annotations.Nullable private java.util.UUID ownShip;
    private boolean shipChecked;

    /** A nave de onde a bala sai: ela nunca é atingida pela própria bala. */
    public void setOwnShip(@org.jetbrains.annotations.Nullable java.util.UUID ship) {
        this.ownShip = ship;
        this.shipChecked = ship != null;
    }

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
        Vec3 before = position();
        super.tick();
        if (isRemoved()) return;
        if (level() instanceof ServerLevel sl && LweConfig.CANNON_DAMAGES_SHIPS.get() && AeronauticsCompat.present()) {
            if (!shipChecked) {
                shipChecked = true;
                if (getOwner() != null) ownShip = dev.aetherfall.lwe.ship.aero.ShipDamage.shipOf(getOwner());
            }
            var hit = dev.aetherfall.lwe.ship.aero.ShipDamage.probe(sl, before, position(), ownShip);
            if (hit != null) {
                // Acertou uma nave: quebra um bloco dela (no máximo um por bala) e explode ali.
                dev.aetherfall.lwe.ship.aero.ShipDamage.breakBlock(sl, hit);
                setPos(hit.world());
                explode();
                return;
            }
        }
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
        explode();
    }

    private void explode() {
        level().explode(this, getX(), getY(), getZ(), LweConfig.CANNON_EXPLOSION.get().floatValue(), false,
                LweConfig.CANNON_BREAKS_BLOCKS.get() ? Level.ExplosionInteraction.TNT : Level.ExplosionInteraction.NONE);
        discard();
    }
}
