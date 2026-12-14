package dev.aetherfall.lwe.talk;

import dev.aetherfall.lwe.entity.PersonaBody;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Liga a conversa, os pedidos e a crônica aos eventos do jogo (uma linha em {@code LivingWorld}). */
public final class TalkModule {
    private TalkModule() {}

    public static void register(IEventBus bus) {
        bus.addListener((PlayerInteractEvent.EntityInteract e) -> {
            if (e.getLevel().isClientSide() || !(e.getTarget() instanceof PersonaBody body)
                    || !(e.getEntity() instanceof ServerPlayer player) || player.isShiftKeyDown()) return;
            if (Talk.interact(player, body, e.getHand())) {
                e.setCancellationResult(InteractionResult.SUCCESS);
                e.setCanceled(true);
            }
        });
        bus.addListener((RegisterCommandsEvent e) -> {
            Requests.register(e.getDispatcher());
            ChronicleBook.register(e.getDispatcher());
        });
        bus.addListener((LivingDeathEvent e) -> Requests.onDeath(e));
        bus.addListener((ServerTickEvent.Post e) -> Requests.tick(e.getServer()));
        bus.addListener((ServerStoppedEvent e) -> {
            Talk.clear();
            Requests.clear();
            ChronicleBook.clear();
        });
    }
}
