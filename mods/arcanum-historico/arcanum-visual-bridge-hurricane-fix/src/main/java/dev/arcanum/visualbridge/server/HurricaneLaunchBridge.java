package dev.arcanum.visualbridge.server;

import com.hollingsworth.arsnouveau.common.entity.EntityProjectileSpell;
import dev.arcanum.visualbridge.common.spell.EffectHurricane;
import dev.arcanum.visualbridge.common.spell.HurricaneParameters;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/** Turns the recipe's actual Hurricane glyph into one travelling, growing field at launch time. */
public final class HurricaneLaunchBridge {
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void projectileJoined(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof EntityProjectileSpell projectile)
                || projectile.resolver() == null || projectile.resolver().spell == null) return;
        var spell = projectile.resolver().spell;
        int hurricaneIndex = -1;
        for (int i = 0; i < spell.size(); i++) {
            if (spell.get(i) == EffectHurricane.INSTANCE) { hurricaneIndex = i; break; }
        }
        if (hurricaneIndex < 0) return;
        var caster = projectile.resolver().spellContext.getUnwrappedCaster();
        if (caster == null || caster.level() != level || !caster.isAlive()
                // Ars Split emits several projectiles for the same resolver; only
                // the first one launches a field for this cast lineage.
                || TornadoController.hasFieldForCast(projectile.resolver())) return;

        var atHurricane = projectile.resolver().spellContext.clone();
        atHurricane.setCurrentIndex(hurricaneIndex + 1);
        var stats = new com.hollingsworth.arsnouveau.api.spell.SpellStats.Builder()
                .setAugments(spell.getAugments(hurricaneIndex, caster))
                .addItemsFromEntity(caster).build(EffectHurricane.INSTANCE, null, level, caster,
                        atHurricane);
        HurricaneParameters parameters = HurricaneParameters.from(stats).forCaster(caster);
        HurricaneSpellProfile profile = HurricaneSpellProfile.from(spell, caster, level, projectile.resolver().spellContext);

        Vec3 direction = projectile.getDeltaMovement();
        if (direction.lengthSqr() < 1.0e-6) direction = caster.getLookAngle();
        direction = direction.normalize();
        Vec3 origin = caster.position().add(0, caster.getBbHeight() * 0.70, 0)
                .add(direction.scale(0.35));
        double distance = Mth.clamp(18 + parameters.radius() * 1.2, 18, 40);
        int travelTicks = Mth.clamp((int) Math.ceil(distance / HurricaneConfig.TRAVEL_SPEED.get()), 18, 240);
        TornadoController.launchForward(level, caster, origin, direction, distance, travelTicks, profile.elements(),
                profile.fireDurationTicks(), projectile.getId(), projectile.resolver(), parameters.power(),
                parameters.radius(), parameters.height(), parameters.duration());
    }

    private HurricaneLaunchBridge() {}
}
