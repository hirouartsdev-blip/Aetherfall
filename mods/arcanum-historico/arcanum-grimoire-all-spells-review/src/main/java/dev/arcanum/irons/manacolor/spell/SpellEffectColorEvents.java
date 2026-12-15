package dev.arcanum.irons.manacolor.spell;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = "arcanum")
public final class SpellEffectColorEvents {
    @SubscribeEvent public static void spawned(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide) SpellEffectColors.attachOnSpawn(event.getEntity());
    }
    @SubscribeEvent public static void tracked(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer) {
            if (event.getTarget() instanceof ServerPlayer caster)
                SpellEffectColors.capture(caster).ifPresent(color -> PacketDistributor.sendToPlayer(viewer, new SpellManaProfilePayload(color)));
            if (!(event.getTarget() instanceof dev.arcanum.irons.manacolor.ManaCastColorCarrier))
                SpellEffectColors.particleColorFor(event.getTarget()).ifPresent(color ->
                        PacketDistributor.sendToPlayer(viewer, SpellEffectColorPayload.of(event.getTarget(), color)));
        }
    }
    @SubscribeEvent public static void loggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer joining)) return;
        for (ServerPlayer caster : joining.server.getPlayerList().getPlayers())
            SpellEffectColors.capture(caster).ifPresent(color -> PacketDistributor.sendToPlayer(joining, new SpellManaProfilePayload(color)));
        SpellEffectColors.capture(joining).ifPresent(color -> PacketDistributor.sendToAllPlayers(new SpellManaProfilePayload(color)));
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) { SpellCastColors.clear(event.getEntity().getUUID()); }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) { SpellCastColors.clearAll(); SpellSummonColors.clear(); }
    private SpellEffectColorEvents() { }
}
