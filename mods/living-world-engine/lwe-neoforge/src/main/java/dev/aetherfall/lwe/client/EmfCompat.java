package dev.aetherfall.lwe.client;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.entity.CivilianBody;

import java.util.function.Function;

/**
 * Integração opcional com o Entity Model Features (EMF, LGPL-3.0, no pack): os pacotes de modelo animado do jogador
 * (FA+Player, Fresh Moves) animam também os Villagers, que usam o modelo do jogador. Nas poses que só os nossos NPCs
 * têm (timão da nave, corda, manivela, pesca, comendo, sentado no banco), essas animações pausam e vale a nossa pose.
 *
 * <p>Usa só a API pública do EMF ({@code EMFAnimationApi.registerPauseCondition}), chamada por reflexão: o mod não
 * depende do EMF e, sem ele, nada disto roda.
 */
final class EmfCompat {
    private EmfCompat() {}

    static void register() {
        if (!net.neoforged.fml.ModList.get().isLoaded("entity_model_features")) return;
        try {
            Class<?> api = Class.forName("traben.entity_model_features.EMFAnimationApi");
            Function<Object, Boolean> pause = e -> e instanceof CivilianBody c && ownPose(c);
            api.getMethod("registerPauseCondition", Function.class).invoke(null, pause);
            LivingWorld.LOG.info("Living World: poses próprias dos Villagers ligadas ao EMF");
        } catch (Throwable t) {
            LivingWorld.LOG.warn("Living World: não consegui ligar ao EMF (as poses próprias podem ser cobertas pelas animações do pacote)", t);
        }
    }

    /** O NPC está numa pose que só os nossos NPCs têm. */
    static boolean ownPose(CivilianBody c) {
        byte h = c.hands();
        // Sentado no banco: o pacote só conhece o "sentado" de quem está montado (is_riding), então desenharia as pernas
        // em pé com o corpo descido até o assento (pernas enterradas). Sentado, vale a pose do jogador sentado.
        return c.onRope() || c.isEating() || h == CivilianBody.HANDS_HELM || h == CivilianBody.HANDS_CRANK || h == CivilianBody.HANDS_FISH
                || VillagerPlayerModel.seated(c);
    }
}
