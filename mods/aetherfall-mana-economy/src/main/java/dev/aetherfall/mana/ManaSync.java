package dev.aetherfall.mana;

import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.network.SyncManaPacket;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/** The native integer packet is followed by a precise, server-owned snapshot. */
public final class ManaSync {
    private static final AtomicLong SEQUENCE = new AtomicLong();
    private static Consumer<Snapshot> client = ignored -> {};

    public static void register(IEventBus bus) {
        bus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1")
                .playToClient(Snapshot.TYPE, Snapshot.CODEC,
                        (payload, context) -> context.enqueueWork(() -> client.accept(payload))));
        if (FMLEnvironment.dist == Dist.CLIENT) dev.aetherfall.mana.client.ClientManaState.register();
    }

    public static void clientReceiver(Consumer<Snapshot> receiver) { client = receiver; }

    public static void send(ServerPlayer player, double mana, double maximum) {
        if (player == null || player.connection == null || !Double.isFinite(mana)
                || !Double.isFinite(maximum) || maximum < 0) return;
        double bounded = Math.clamp(mana, 0, maximum);
        PacketDistributor.sendToPlayer(player, new SyncManaPacket(MagicData.getPlayerMagicData(player)),
                new Snapshot(player.getUUID(), SEQUENCE.incrementAndGet(), bounded, maximum));
    }

    public record Snapshot(UUID player, long sequence, double mana, double maximum) implements CustomPacketPayload {
        public static final Type<Snapshot> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath("aetherfall_mana", "precise_mana"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Snapshot> CODEC = StreamCodec.of(
                (buffer, value) -> {
                    buffer.writeUUID(value.player); buffer.writeLong(value.sequence);
                    buffer.writeDouble(value.mana); buffer.writeDouble(value.maximum);
                }, buffer -> new Snapshot(buffer.readUUID(), buffer.readLong(), buffer.readDouble(), buffer.readDouble()));
        public Snapshot {
            if (player == null || sequence < 0 || !Double.isFinite(mana) || !Double.isFinite(maximum)
                    || maximum < 0 || mana < 0 || mana > maximum) throw new IllegalArgumentException("Invalid mana snapshot");
        }
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    private ManaSync() {}
}
