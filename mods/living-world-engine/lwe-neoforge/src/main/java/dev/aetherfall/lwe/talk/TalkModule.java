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

    static void landmarks(net.minecraft.server.MinecraftServer server) {
        dev.aetherfall.lwe.core.LweServer.get().flatMap(dev.aetherfall.lwe.core.LweServer::sim).ifPresent(sim ->
                sim.exploration().setLandmarks(() -> {
                    java.util.List<dev.aetherfall.lwe.sim.explore.ExplorationService.Landmark> out = new java.util.ArrayList<>();
                    for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                        var pos = p.getRespawnPosition();
                        if (pos == null) continue;
                        var level = server.getLevel(p.getRespawnDimension());
                        if (level == null) continue;
                        out.add(new dev.aetherfall.lwe.sim.explore.ExplorationService.Landmark("player_base",
                                "a casa de " + p.getGameProfile().getName(),
                                dev.aetherfall.lwe.world.DimensionKeys.location(level, net.minecraft.world.phys.Vec3.atCenterOf(pos)),
                                java.util.Optional.of(p.getUUID())));
                    }
                    return out;
                }));
    }

    public static void register(IEventBus bus) {
        bus.addListener((PlayerInteractEvent.EntityInteract e) -> {
            if (e.getLevel().isClientSide() || !(e.getTarget() instanceof PersonaBody body)
                    || !(e.getEntity() instanceof ServerPlayer player)) return;
            if (Conversations.busy(player)) {
                // Já está numa conversa (ou um NPC está vindo): o clique não abre outra.
                e.setCancellationResult(InteractionResult.SUCCESS);
                e.setCanceled(true);
                return;
            }
            boolean used = player.isShiftKeyDown() ? Talk.thoughts(player, body, e.getHand()) : Talk.interact(player, body, e.getHand());
            if (used) {
                e.setCancellationResult(InteractionResult.SUCCESS);
                e.setCanceled(true);
            }
        });
        bus.addListener((RegisterCommandsEvent e) -> {
            Requests.register(e.getDispatcher());
            ChronicleBook.register(e.getDispatcher());
            Justice.register(e.getDispatcher());
            ConvoCommands.register(e.getDispatcher());
            Conversation.register(e.getDispatcher());
        });
        bus.addListener((LivingDeathEvent e) -> Requests.onDeath(e));
        // Conversa automática: limpeza em todos os casos de segurança (nunca deixa o jogador preso numa conversa).
        bus.addListener((LivingDeathEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer sp) Conversations.onPlayerGone(sp, dev.aetherfall.lwe.sim.talk.ConversationBook.EndReason.DEATH);
            else if (!e.getEntity().level().isClientSide()) Conversations.onNpcGone(e.getEntity());
        });
        bus.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer sp) Conversations.onPlayerGone(sp, dev.aetherfall.lwe.sim.talk.ConversationBook.EndReason.DISCONNECT);
        });
        bus.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer sp) Conversations.onPlayerGone(sp, dev.aetherfall.lwe.sim.talk.ConversationBook.EndReason.DIMENSION);
        });
        bus.addListener((net.neoforged.neoforge.event.tick.EntityTickEvent.Post e) -> {
            if (!e.getEntity().level().isClientSide()) Conversations.afterNpcTick(e.getEntity());
        });
        bus.addListener((net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent e) -> {
            if (!e.getLevel().isClientSide()) Conversations.onNpcGone(e.getEntity()); // NPC removido ou descarregado
        });
        // Falas dos NPCs (data/<mod>/livingworld_dialogue/*.json).
        bus.addListener((net.neoforged.neoforge.event.AddReloadListenerEvent e) -> e.addListener(new Dialogue.Loader()));
        bus.addListener((ServerTickEvent.Post e) -> {
            Requests.tick(e.getServer());
            Justice.tick(e.getServer());
            Talk.tick(e.getServer().overworld().getGameTime());
            Conversations.tick(e.getServer());
            HouseLooks.tick(e.getServer());
            Bubble.tick(e.getServer());
        });
        bus.addListener((net.neoforged.neoforge.event.entity.EntityJoinLevelEvent e) -> {
            if (!e.getLevel().isClientSide() && Bubble.stale(e.getEntity())) e.setCanceled(true);
        });
        // Casas dos jogadores (ponto de renascer: cama ou âncora) que os exploradores podem achar.
        bus.addListener((net.neoforged.neoforge.event.server.ServerStartedEvent e) -> landmarks(e.getServer()));
        bus.addListener((ServerStoppedEvent e) -> {
            Talk.clear();
            Requests.clear();
            ChronicleBook.clear();
            Justice.clear();
            Dialogue.clear();
            Conversations.clear();
            GreetScript.clear();
            Bubble.clear();
        });
    }
}
