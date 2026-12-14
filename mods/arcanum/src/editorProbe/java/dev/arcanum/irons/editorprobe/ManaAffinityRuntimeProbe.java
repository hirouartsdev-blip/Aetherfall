package dev.arcanum.irons.editorprobe;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.arcanum.irons.manacolor.ManaAffinity;
import dev.arcanum.irons.manacolor.ManaColorProfileStore;
import dev.arcanum.irons.manacolor.spell.SpellEffectColors;
import dev.arcanum.irons.manacolor.spell.SpellManaProfilePayload;
import dev.arcanum.irons.manafamiliar.ManaFamiliarController;
import dev.arcanum.irons.manafamiliar.ManaFamiliarProfilePayload;
import io.netty.buffer.Unpooled;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import java.util.UUID;

/** Check the real server's familiar/profile/cast boundaries; not included in production. */
@EventBusSubscriber(modid = "arcanum")
public final class ManaAffinityRuntimeProbe {
    @SubscribeEvent public static void started(ServerStartedEvent event) {
        if (!Boolean.getBoolean("arcanum.manaAffinityProbe")) return;
        try {
            var server = event.getServer();
            var player = new FakePlayer(server.overworld(), new GameProfile(UUID.randomUUID(), "ManaAffinityProbe"));
            var profiles = ManaColorProfileStore.get(server);
            int checked = 0;
            for (var affinity : ManaAffinity.ALL) {
                profiles.setAffinity(player.getUUID(), affinity);
                var familiar = ManaFamiliarController.snapshot(player).orElseThrow();
                var cast = SpellEffectColors.capture(player).orElseThrow();
                require(familiar.rgb() == affinity.rgb() && cast.rgb() == familiar.rgb(), "Color mismatch for " + affinity);
                require(cast.casterId().equals(familiar.player()), "Owner mismatch for " + affinity);
                RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), server.registryAccess());
                try {
                    ManaFamiliarProfilePayload.STREAM_CODEC.encode(buf, familiar);
                    require(ManaFamiliarProfilePayload.STREAM_CODEC.decode(buf).equals(familiar), "Familiar codec mismatch");
                    buf.clear();
                    var spellProfile = new SpellManaProfilePayload(cast);
                    SpellManaProfilePayload.STREAM_CODEC.encode(buf, spellProfile);
                    require(SpellManaProfilePayload.STREAM_CODEC.decode(buf).equals(spellProfile), "Spell codec mismatch");
                } finally { buf.release(); }
                profiles.setAffinity(player.getUUID(), ManaAffinity.NATURE);
                require(cast.rgb() == affinity.rgb(), "Existing snapshot recolored by a later choice");
                checked++;
            }
            LogUtils.getLogger().info("ARCANUM_MANA_AFFINITY_SERVER PASS affinities={} familiarMatchesSpells=true codecs=true frozenSnapshots=true", checked);
        } catch (Throwable failure) { LogUtils.getLogger().error("ARCANUM_MANA_AFFINITY_SERVER FAIL", failure); }
        finally { event.getServer().execute(() -> event.getServer().halt(false)); }
    }
    private static void require(boolean value, String message) { if (!value) throw new IllegalStateException(message); }
    private ManaAffinityRuntimeProbe() { }
}
