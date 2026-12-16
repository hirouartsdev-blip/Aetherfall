package dev.aetherfall.lwe.client;

import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.life.Activity;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

/**
 * O modelo do jogador com as poses que só os nossos NPCs têm, por cima das poses do jogador: timão da nave (os braços
 * giram com o volante), corda (braços para cima, pernas puxando), manivela, comer, dormir sentado e pescar com as duas
 * mãos na vara. Andar, correr, golpe, escudo, arco, besta e luneta são os do próprio jogador.
 *
 * <p>Pacotes de modelo animado (EMF, como FA+Player) podem animar por cima destas poses: o que eles fazem vem depois.
 */
final class VillagerPlayerModel extends PlayerModel<CivilianBody> {
    VillagerPlayerModel(ModelPart root) {
        super(root, false);
    }

    @Override
    public void setupAnim(CivilianBody e, float limb, float limbAmount, float age, float headYaw, float headPitch) {
        // Sentado (banco, chão, dormindo sentado): a pose do próprio jogador sentado (a de montaria), e só parado de
        // verdade. Pedido do dono: as animações são as do jogador, e ele não pode andar na pose de sentado.
        boolean still = limbAmount < 0.05f && e.getDeltaMovement().horizontalDistanceSqr() < 1e-4;
        boolean seated = still && (e.hands() == CivilianBody.HANDS_SIT
                || e.activity().orElse(null) == Activity.SLEEP && e.hands() == 0);
        if (seated) riding = true;
        super.setupAnim(e, limb, limbAmount, age, headYaw, headPitch);
        float d = Mth.DEG_TO_RAD;
        byte hands = e.hands();
        if (e.onRope()) {
            float t = age * 0.35f;
            rightArm.xRot = (-160 + 15 * Mth.sin(t)) * d;
            leftArm.xRot = (-160 - 15 * Mth.sin(t)) * d;
            rightLeg.xRot = (-30 - 15 * Mth.sin(t)) * d;
            leftLeg.xRot = (-30 + 15 * Mth.sin(t)) * d;
        } else if (hands == CivilianBody.HANDS_HELM) {
            // Mãos no aro do timão; o volante girando leva uma mão para cima e a outra para baixo.
            float c = -e.helmTurn(0) * e.helmGrip(0);
            rightArm.xRot = (-75 - 16 * c) * d;
            leftArm.xRot = (-75 + 16 * c) * d;
            rightArm.yRot = (-10 - 8 * c) * d;
            leftArm.yRot = (10 - 8 * c) * d;
            body.yRot = -4 * c * d;
        } else if (hands == CivilianBody.HANDS_CRANK) {
            float t = age * 0.4f;
            rightArm.xRot = (-70 + 25 * Mth.sin(t)) * d;
            leftArm.xRot = (-70 + 25 * Mth.sin(t)) * d;
            rightArm.zRot = 12 * Mth.cos(t) * d;
            leftArm.zRot = -12 * Mth.cos(t) * d;
        } else if (hands == CivilianBody.HANDS_FISH) {
            // As duas mãos juntas na frente, segurando a vara no meio (pose de Villager).
            rightArm.xRot = -40 * d;
            leftArm.xRot = -40 * d;
            rightArm.yRot = -30 * d;
            leftArm.yRot = 30 * d;
        } else if (hands == CivilianBody.HANDS_SIT && seated && e.isEating()) {
            // Come sentado: só a mão com a comida (as pernas são as do jogador sentado).
            rightArm.xRot = (-95 + 8 * Mth.sin(age * 0.5f)) * d;
            rightArm.yRot = -25 * d;
        } else if (hands == CivilianBody.HANDS_TALK) {
            // Conversa: a mão direita gesticula, a cabeça acompanha.
            float t = age * 0.25f;
            rightArm.xRot = (-35 - 15 * Mth.sin(t)) * d;
            rightArm.yRot = (-10 + 12 * Mth.sin(t * 0.7f)) * d;
            rightArm.zRot = 8 * d;
            head.xRot += 3 * Mth.sin(t * 1.5f) * d;
        } else if (e.isEating()) {
            rightArm.xRot = (-95 + 8 * Mth.sin(age * 0.5f)) * d;
            rightArm.yRot = -25 * d;
            head.xRot = 10 * d;
        }
        if (seated && e.activity().orElse(null) == Activity.SLEEP) head.xRot = 30 * d; // cochilando sentado: cabeça caída
        hat.copyFrom(head);
        jacket.copyFrom(body);
        leftSleeve.copyFrom(leftArm);
        rightSleeve.copyFrom(rightArm);
        leftPants.copyFrom(leftLeg);
        rightPants.copyFrom(rightLeg);
    }
}
