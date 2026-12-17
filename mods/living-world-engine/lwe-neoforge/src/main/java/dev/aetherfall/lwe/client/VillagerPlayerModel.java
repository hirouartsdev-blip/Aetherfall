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
        } else if (hands == CivilianBody.HANDS_SIT && limbAmount < 0.05f) {
            // Sentado no banco ou no chão (lazer da vila): pernas para a frente, mãos nas coxas; come sentado também.
            rightLeg.xRot = -86 * d;
            leftLeg.xRot = -86 * d;
            rightLeg.yRot = 9 * d;
            leftLeg.yRot = -9 * d;
            rightArm.xRot = (e.isEating() ? -95 + 8 * Mth.sin(age * 0.5f) : -32) * d;
            rightArm.yRot = (e.isEating() ? -25 : 0) * d;
            leftArm.xRot = -32 * d;
        } else if (hands == CivilianBody.HANDS_TALK) {
            // Conversa: a mão direita gesticula, a cabeça acompanha.
            float t = age * 0.25f;
            rightArm.xRot = (-35 - 15 * Mth.sin(t)) * d;
            rightArm.yRot = (-10 + 12 * Mth.sin(t * 0.7f)) * d;
            rightArm.zRot = 8 * d;
            head.xRot += 3 * Mth.sin(t * 1.5f) * d;
        } else if (hands == CivilianBody.HANDS_PLAY) {
            // Com instrumento do Immersive Melodies na mão, a animação é a do próprio mod (a mesma do jogador), feita
            // dentro do super.setupAnim: aqui não se mexe em nada. Sem o mod, a pose de dedilhar um alaúde.
            if (!instrument(e)) {
                float t = age * 0.9f;
                rightArm.xRot = (-30 + 10 * Mth.sin(t)) * d;
                rightArm.yRot = -35 * d;
                leftArm.xRot = -55 * d;
                leftArm.yRot = 40 * d;
                head.xRot += 10 * d;
            }
        } else if (hands == CivilianBody.HANDS_DANCE && limbAmount < 0.05f) {
            // Dança: braços para cima e para os lados no ritmo, pernas alternando, corpo balançando.
            float t = age * 0.45f;
            rightArm.zRot = (110 + 25 * Mth.sin(t)) * d;
            leftArm.zRot = -(110 + 25 * Mth.sin(t + Mth.PI)) * d;
            rightLeg.xRot = -25 * Math.max(0, Mth.sin(t)) * d;
            leftLeg.xRot = -25 * Math.max(0, -Mth.sin(t)) * d;
            body.yRot = 10 * Mth.sin(t * 0.5f) * d;
            head.zRot = 8 * Mth.sin(t) * d;
        } else if (hands == CivilianBody.HANDS_CLAP) {
            // Palmas na frente do peito.
            float c = Mth.abs(Mth.sin(age * 0.5f));
            rightArm.xRot = -70 * d;
            leftArm.xRot = -70 * d;
            rightArm.yRot = (-10 - 25 * c) * d;
            leftArm.yRot = (10 + 25 * c) * d;
        } else if (hands == CivilianBody.HANDS_LAUGH) {
            // Rindo: cabeça para trás, mão na barriga, ombros sacudindo.
            float t = age * 1.4f;
            head.xRot = (-20 + 4 * Mth.sin(t)) * d;
            rightArm.xRot = (-30 + 5 * Mth.sin(t)) * d;
            rightArm.yRot = 35 * d;
            leftArm.zRot = (-8 + 3 * Mth.sin(t)) * d;
            body.xRot = 3 * Mth.sin(t) * d;
        } else if (e.isEating()) {
            rightArm.xRot = (-95 + 8 * Mth.sin(age * 0.5f)) * d;
            rightArm.yRot = -25 * d;
            head.xRot = 10 * d;
        }
        if (e.activity().orElse(null) == Activity.SLEEP && limbAmount < 0.05f && hands == 0) {
            // Dorme sentado no chão, cabeça caída.
            rightLeg.xRot = -80 * d;
            leftLeg.xRot = -80 * d;
            rightLeg.yRot = 15 * d;
            leftLeg.yRot = -15 * d;
            head.xRot = 30 * d;
        }
        hat.copyFrom(head);
        jacket.copyFrom(body);
        leftSleeve.copyFrom(leftArm);
        rightSleeve.copyFrom(rightArm);
        leftPants.copyFrom(leftLeg);
        rightPants.copyFrom(rightLeg);
    }

    /** Segura um instrumento do Immersive Melodies (a animação de tocar é a do mod). */
    static boolean instrument(CivilianBody e) {
        for (var s : e.getHandSlots()) {
            if (s.isEmpty()) continue;
            var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem());
            if (id.getNamespace().equals("immersive_melodies")) return true;
        }
        return false;
    }
}
