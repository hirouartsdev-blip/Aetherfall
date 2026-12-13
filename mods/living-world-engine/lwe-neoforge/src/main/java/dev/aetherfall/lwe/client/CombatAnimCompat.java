package dev.aetherfall.lwe.client;

import bmc_re.better_mob_combat.api.MobAnimationAccess;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.kosmx.playerAnim.api.TransformType;
import dev.kosmx.playerAnim.api.layered.AnimationStack;
import dev.kosmx.playerAnim.core.util.Vec3f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.GeoModel;

/**
 * Golpes do Better Combat nos modelos GeckoLib (Goblin e Ogro), pedido do dono: "faz lá, der pra fazer com um nível
 * de qualidade equivalente".
 *
 * <p>O Better Mob Combat (MIT, no pack) toca em cada mob a animação do Better Combat do golpe atual, numa pilha do
 * Player Animator (MIT) feita para o corpo do jogador. Aqui lemos essa pilha pela API pública dos dois mods
 * ({@link MobAnimationAccess#bmc$getAnimationStack()}, {@code AnimationStack.get3DTransform}) e passamos cada parte do
 * corpo do jogador (cabeça, tronco, braços com a dobra do cotovelo, pernas) para o osso equivalente dos nossos modelos.
 * Só as partes que a animação mexe são trocadas; o resto continua com as nossas animações.
 *
 * <p>Esta classe só é carregada quando o Better Mob Combat e o Player Animator estão instalados
 * ({@code LweClient.COMBAT_ANIM}); sem eles, nenhuma classe deles é tocada.
 */
final class CombatAnimCompat {
    /** Valor de "não mexido": a animação devolve o padrão quando não anima a parte. */
    private static final Vec3f UNSET = new Vec3f(Float.NaN, Float.NaN, Float.NaN);

    private CombatAnimCompat() {}

    /** Aplica o golpe atual (se houver) nos ossos. Chamado depois das nossas animações, a cada quadro. */
    static void apply(GeoModel<CivilianBody> model, CivilianBody e, float partial) {
        if (!(e instanceof MobAnimationAccess access) || !access.bmc$isAttackAnimationActive()) return;
        AnimationStack stack = access.bmc$getAnimationStack();
        if (stack == null || !stack.isActive()) return;
        stack.setupAnim(partial);
        part(model, stack, partial, "head", "head", null);
        part(model, stack, partial, "body", "torso", null);
        part(model, stack, partial, "rightArm", "arm_r", "forearm_r");
        part(model, stack, partial, "leftArm", "arm_l", "forearm_l");
        part(model, stack, partial, "rightLeg", "leg_r", null);
        part(model, stack, partial, "leftLeg", "leg_l", null);
    }

    private static void part(GeoModel<CivilianBody> model, AnimationStack stack, float partial, String part, String boneName, String lower) {
        GeoBone bone = model.getAnimationProcessor().getBone(boneName);
        if (bone == null) return;
        Vec3f rot = stack.get3DTransform(part, TransformType.ROTATION, partial, UNSET);
        if (!Float.isNaN(rot.getX())) {
            // Corpo do jogador (Y para baixo) para o GeckoLib: X e Y trocam de sinal, Z fica.
            bone.setRotX(-rot.getX());
            bone.setRotY(-rot.getY());
            bone.setRotZ(rot.getZ());
        }
        if (lower == null) return;
        GeoBone low = model.getAnimationProcessor().getBone(lower);
        Vec3f bend = stack.get3DTransform(part, TransformType.BEND, partial, UNSET);
        // Dobra do cotovelo (eixo, quanto): no nosso modelo, o antebraço dobra para a frente.
        if (low != null && !Float.isNaN(bend.getY())) low.setRotX(Math.abs(bend.getY()));
    }
}
