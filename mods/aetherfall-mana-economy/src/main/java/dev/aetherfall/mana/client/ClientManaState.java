package dev.aetherfall.mana.client;

import dev.aetherfall.mana.ManaSync;
import dev.aetherfall.mana.core.ManaAccount;
import dev.aetherfall.mana.mixin.ClientMagicDataAccess;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;

/** No local regeneration or prediction: only authoritative packets update this cache. */
public final class ClientManaState {
    private static ManaSync.Snapshot current;

    public static void register() {
        ManaSync.clientReceiver(ClientManaState::receive);
        ManaTooltips.register();
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> current = null);
    }

    public static void receive(ManaSync.Snapshot snapshot) {
        var player = Minecraft.getInstance().player;
        if (player == null || !player.getUUID().equals(snapshot.player())
                || current != null && current.sequence() >= snapshot.sequence()) return;
        current = snapshot;
        ClientMagicDataAccess.aetherfall$getPlayerMagicData().setMana(ManaAccount.publishableFloat(snapshot.mana()));
    }

    /** An unchanged native integer packet must not erase the already received fractional part. */
    public static void afterNativeSync(int value) {
        var player = Minecraft.getInstance().player;
        if (current == null || player == null || !player.getUUID().equals(current.player())) return;
        if ((int) current.mana() == value) {
            ClientMagicDataAccess.aetherfall$getPlayerMagicData().setMana(ManaAccount.publishableFloat(current.mana()));
        } else {
            // A native debit may arrive before its following precise packet. Never restore an old balance.
            current = null;
        }
    }

    public static double mana() { return current == null ? 0 : current.mana(); }
    public static boolean hasSnapshot() { return current != null; }
    public static double maximum() { return current == null ? 0 : current.maximum(); }
    private ClientManaState() {}
}
