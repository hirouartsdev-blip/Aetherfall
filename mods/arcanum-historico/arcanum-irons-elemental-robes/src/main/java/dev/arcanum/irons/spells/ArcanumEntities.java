package dev.arcanum.irons.spells;

import io.redspace.ironsspellbooks.entity.spells.fireball.MagicFireball;
import io.redspace.ironsspellbooks.registries.EntityRegistry;
import net.minecraft.world.entity.EntityType;

import java.util.function.Supplier;

/**
 * Temporary source compatibility for the independently maintained color eligibility gate.
 * This class registers no entity. Remove it with the retired gate branch during integration.
 */
@Deprecated(forRemoval = true)
public final class ArcanumEntities {
    public static final Supplier<EntityType<MagicFireball>> FIREBALL = EntityRegistry.MAGIC_FIREBALL;
    private ArcanumEntities() { }
}
