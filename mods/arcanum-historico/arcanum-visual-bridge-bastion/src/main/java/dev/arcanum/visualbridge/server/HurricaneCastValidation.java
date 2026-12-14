package dev.arcanum.visualbridge.server;

import com.hollingsworth.arsnouveau.api.event.SpellCastEvent;
import com.hollingsworth.arsnouveau.api.spell.SpellStats;
import com.hollingsworth.arsnouveau.common.util.PortUtil;
import dev.arcanum.visualbridge.common.spell.EffectHurricane;
import dev.arcanum.visualbridge.common.spell.HurricaneParameters;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;

/** Uses Ars' cancellable pre-cast hook: locked settings are refused before casting and paying mana. */
public final class HurricaneCastValidation {
    @SubscribeEvent public static void casting(SpellCastEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer player)) return;
        int level = HurricaneMastery.get(player.getServer()).level(player.getUUID());
        for (int i = 0; i < event.spell.size(); i++) {
            if (event.spell.get(i) != EffectHurricane.INSTANCE) continue;
            var stats = new SpellStats.Builder().setAugments(event.spell.getAugments(i, player))
                    .addItemsFromEntity(player).build(EffectHurricane.INSTANCE, null, player.level(), player, event.context);
            var parameters = HurricaneParameters.from(stats).forCaster(player);
            if (parameters.allowedAt(level)) continue;
            event.setCanceled(true);
            PortUtil.sendMessageNoSpam(player, Component.literal("Este furacão exige maestria " + parameters.requiredMastery()
                    + "/20. Atual: " + level + "/20. Reduza área, força ou duração; nenhuma mana foi cobrada."));
            return;
        }
    }
    private HurricaneCastValidation() {}
}
