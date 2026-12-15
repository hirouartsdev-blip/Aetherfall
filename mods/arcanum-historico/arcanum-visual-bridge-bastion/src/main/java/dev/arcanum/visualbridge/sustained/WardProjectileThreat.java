package dev.arcanum.visualbridge.sustained;

import com.hollingsworth.arsnouveau.api.perk.PerkAttributes;
import com.hollingsworth.arsnouveau.api.spell.AbstractEffect;
import com.hollingsworth.arsnouveau.api.spell.IDamageEffect;
import com.hollingsworth.arsnouveau.api.spell.SpellStats;
import com.hollingsworth.arsnouveau.common.entity.EntityProjectileSpell;
import com.hollingsworth.arsnouveau.common.entity.IceShardEntity;
import io.redspace.ironsspellbooks.entity.spells.AbstractMagicProjectile;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.LargeFireball;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.SmallFireball;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.entity.projectile.WitherSkull;

/** Known native damage inputs. Never casts a foreign spell or fabricates a damage event. */
public final class WardProjectileThreat {
    public static double damage(Projectile projectile) {
        double damage;
        if (projectile instanceof AbstractArrow arrow) {
            damage = Math.ceil(Math.max(0, arrow.getBaseDamage()) * projectile.getDeltaMovement().length());
            if (arrow.isCritArrow()) damage += Math.floor(damage / 2) + 2;
        } else if (projectile instanceof IceShardEntity shard) damage = shard.baseDamage;
        else if (projectile instanceof AbstractMagicProjectile magic) damage = magic.getDamage();
        else if (projectile instanceof EntityProjectileSpell spell) damage = arsDamage(spell);
        else if (projectile instanceof SmallFireball) damage = 5;
        else if (projectile instanceof LargeFireball) damage = 6;
        else if (projectile instanceof WitherSkull) damage = 8;
        else if (projectile instanceof ThrowableProjectile) damage = 1;
        else return Double.NaN;
        return Double.isFinite(damage) ? Math.clamp(damage, 1, 200) : Double.NaN;
    }

    private static double arsDamage(EntityProjectileSpell projectile) {
        var resolver = projectile.resolver();
        if (resolver == null) return Double.NaN;
        var caster = resolver.spellContext.getUnwrappedCaster();
        if (caster == null) return Double.NaN;
        double damage = 0;
        var parts = resolver.spell.unsafeList();
        for (int index = 0; index < parts.size(); index++) {
            if (!(parts.get(index) instanceof AbstractEffect effect) || !(effect instanceof IDamageEffect)
                    || effect.DAMAGE == null) continue;
            var context = resolver.spellContext.clone();
            context.setCurrentIndex(index + 1);
            var stats = new SpellStats.Builder().setAugments(resolver.spell.getAugments(index, caster))
                    .addItemsFromEntity(caster).build(effect, null, projectile.level(), caster, context);
            double nativeBase = effect.DAMAGE.get();
            if (effect.AMP_VALUE != null) nativeBase += effect.AMP_VALUE.get() * stats.getAmpMultiplier();
            nativeBase += stats.getDamageModifier();
            if (caster.getAttributes().hasAttribute(PerkAttributes.SPELL_DAMAGE_BONUS))
                nativeBase += caster.getAttributeValue(PerkAttributes.SPELL_DAMAGE_BONUS);
            damage += Math.max(0, nativeBase);
        }
        // Ignite/freeze and utility recipes still pay a minimum interception fee.
        return Math.max(1, damage);
    }
    private WardProjectileThreat() { }
}
