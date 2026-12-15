package dev.arcanum.irons.spells;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;

/**
 * Inert type marker retained only until the independently maintained color gate drops its
 * retired instanceof branch. No registry, constructor call, renderer or spell can spawn it.
 */
@Deprecated(forRemoval = true)
public abstract class ArcanumFireballEntity extends Projectile {
    protected ArcanumFireballEntity(EntityType<? extends Projectile> type, Level level) {
        super(type, level);
    }
}
