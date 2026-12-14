package dev.arcanum.irons.staffs;

import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.events.SpellPreCastEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Qualquer magia do Iron's acende os cajados de quem conjura. NADA é escrito no item: mexer no item da mão durante a
 * conjuração faz o Iron's cancelar a magia (o "carrega e cancela"). O servidor só avisa quem está vendo; o brilho e o
 * giro são calculados no cliente ({@code StaffGlowClient}), que também vê sozinho as magias longas em andamento.
 */
public final class StaffGlowServer {
    /** Quanto tempo uma magia mantém o cristal aceso e girando rápido. */
    static final int CAST_TICKS = 24;
    /** Janela renovada enquanto uma magia longa ou contínua ainda está sendo conjurada. */
    static final int CHANNEL_TICKS = 10;
    /** Não renova por extensões menores que isto. */
    private static final int MIN_EXTENSION = 4;

    static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (SpellPreCastEvent event) -> {
            if (!event.isCanceled()) announce(event.getEntity());
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (SpellOnCastEvent event) -> announce(event.getEntity()));
    }

    private static void announce(Player player) {
        if (!(player instanceof ServerPlayer sp)) return;
        for (InteractionHand hand : InteractionHand.values()) {
            if (sp.getItemInHand(hand).getItem() instanceof ArcaneStaffItem) {
                PacketDistributor.sendToPlayersTrackingEntityAndSelf(sp, new StaffCastPayload(sp.getId()));
                return;
            }
        }
    }

    /** A janela {@code old} estendida até {@code now + ticks}, sem o cristal pular de ângulo. */
    public static StaffGlow extended(StaffGlow old, long now, int ticks) {
        long until = now + ticks;
        if (old != null && now <= old.until()) {
            if (until - old.until() < MIN_EXTENSION) return old;
            return new StaffGlow(old.start(), until, old.phase());
        }
        float phase = 0f;
        if (old != null) {
            // as voltas extras da janela que acabou entram na fase, para o cristal nunca pular
            phase = (float) ((old.phase() + (old.until() - old.start()) * StaffGlow.EXTRA_DEG_PER_TICK) % 360.0);
        }
        return new StaffGlow(now, until, phase);
    }

    public static int castTicks() { return CAST_TICKS; }
    public static int channelTicks() { return CHANNEL_TICKS; }

    private StaffGlowServer() { }
}
