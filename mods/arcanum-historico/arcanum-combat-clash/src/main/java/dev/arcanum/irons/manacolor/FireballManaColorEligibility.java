package dev.arcanum.irons.manacolor;

import dev.arcanum.irons.spells.ArcanumEntities;
import dev.arcanum.irons.spells.ArcanumFireballEntity;
import io.redspace.ironsspellbooks.entity.spells.fireball.MagicFireball;
import io.redspace.ironsspellbooks.registries.EntityRegistry;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;

import java.util.Optional;

/** Shared server/client gate for Fireball art; unrelated projectile types cannot inherit this material. */
public final class FireballManaColorEligibility {
    public static Optional<ManaCastColor> snapshot(Entity entity) {
        boolean supported = entity instanceof ArcanumFireballEntity
                && entity.getType() == ArcanumEntities.FIREBALL.get()
                || entity instanceof MagicFireball && entity.getType() == EntityRegistry.MAGIC_FIREBALL.get();
        if (!supported || !(entity instanceof Projectile projectile)
                || !(entity instanceof ManaCastColorCarrier carrier)) return Optional.empty();
        ManaCastColor color = carrier.arcanum$getManaCastColor().orElse(null);
        Entity owner = projectile.getOwner();
        return color == null || owner != null && !owner.getUUID().equals(color.casterId())
                ? Optional.empty() : Optional.of(color);
    }

    private FireballManaColorEligibility() { }
}
