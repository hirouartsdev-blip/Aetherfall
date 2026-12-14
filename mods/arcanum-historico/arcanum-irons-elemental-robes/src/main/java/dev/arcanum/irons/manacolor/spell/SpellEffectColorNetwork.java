package dev.arcanum.irons.manacolor.spell;

import dev.arcanum.irons.manacolor.ManaCastColor;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@EventBusSubscriber(modid = "arcanum", bus = EventBusSubscriber.Bus.MOD)
public final class SpellEffectColorNetwork {
    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToClient(SpellManaProfilePayload.TYPE, SpellManaProfilePayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> SpellCastColors.acceptClientProfile(payload.color())));
        registrar.playToClient(SpellEffectColorPayload.TYPE, SpellEffectColorPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> payload.apply(context.player().level())));
        registrar.playToClient(SpellCastColorPayload.TYPE, SpellCastColorPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(() -> {
                    if (context.player().level().dimension().location().equals(payload.dimension()) && SpellEffectColors.supports(payload.spell()))
                        SpellCastColors.acceptClient(payload.color().casterId(), payload.spell(), payload.color());
                }));
    }
    public static void sendTracking(Entity entity) {
        if (!entity.level().isClientSide && !(entity instanceof dev.arcanum.irons.manacolor.ManaCastColorCarrier))
            SpellEffectColors.particleColorFor(entity).ifPresent(color -> PacketDistributor.sendToPlayersTrackingEntity(entity, SpellEffectColorPayload.of(entity, color)));
    }
    public static void sendCast(ServerPlayer caster, net.minecraft.resources.ResourceLocation spell, ManaCastColor color) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(caster, new SpellCastColorPayload(caster.level().dimension().location(), spell, color));
    }
    private SpellEffectColorNetwork() { }
}
