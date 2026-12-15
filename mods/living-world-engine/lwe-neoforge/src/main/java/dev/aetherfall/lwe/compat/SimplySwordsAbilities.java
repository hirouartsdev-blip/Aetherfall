package dev.aetherfall.lwe.compat;

import dev.aetherfall.lwe.entity.CivilianBody;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.sweenus.simplyswords.api.SimplySwordsAPI;
import net.sweenus.simplyswords.api.WeaponAbilityActivationSource;
import net.sweenus.simplyswords.api.WeaponAbilityContext;

/**
 * Chamadas à API do Simply Swords. Só é carregada com o mod instalado (quem chama é {@link SimplySwordsCompat}).
 * Assinaturas conferidas com {@code javap} no jar 1.70.2.
 */
final class SimplySwordsAbilities {
    private SimplySwordsAbilities() {}

    static void postHit(CivilianBody attacker, LivingEntity target, float damage) {
        SimplySwordsAPI.applyEntityWeaponPostHit(attacker.getMainHandItem(), attacker, target, damage);
    }

    static void tryActive(CivilianBody b, ServerLevel level) {
        LivingEntity t = b.getTarget();
        if (t == null || !t.isAlive() || b.distanceToSqr(t) > 10 * 10) return;
        long now = level.getGameTime();
        if (now < b.combat.nextAbilityTick()) return;
        b.combat.nextAbility(now + 100 + b.getRandom().nextInt(100));
        var ctx = WeaponAbilityContext.of(level, b.getMainHandItem(), b, null, t, InteractionHand.MAIN_HAND, WeaponAbilityActivationSource.MOB);
        if (SimplySwordsAPI.canActivateWeaponAbility(ctx) && SimplySwordsAPI.tryActivateWeaponAbility(ctx)) {
            b.swing(InteractionHand.MAIN_HAND);
            dev.aetherfall.lwe.LivingWorld.LOG.debug("Living World: {} usou a habilidade de {}", b.getName().getString(), b.getMainHandItem());
        }
    }
}
