package dev.arcanum.visualbridge.server;

import com.hollingsworth.arsnouveau.common.entity.EntityProjectileSpell;
import dev.arcanum.visualbridge.network.CastGesturePayload;
import dev.arcanum.visualbridge.visual.VisualProfile;
import dev.arcanum.visualbridge.visual.ElementalStyle;
import dev.arcanum.visualbridge.visual.SpellVisualKey;
import dev.arcanum.visualbridge.visual.VisualProfiles;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.Map;
import java.util.WeakHashMap;

/** Reports an actual projectile launch; never cancels, schedules or delays a cast. */
public final class CastGestureBridge {
    private static final Map<ServerPlayer, Long> LAST_CAST = new WeakHashMap<>();
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void projectileJoined(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof EntityProjectileSpell projectile)
                || !(projectile.getOwner() instanceof ServerPlayer player)) return;
        var profile = VisualProfiles.forProjectile(projectile);
        if (profile.isEmpty() || !SpellVisualKey.supported(profile.get().visualKey())) return;
        long tick = level.getGameTime();
        if (LAST_CAST.getOrDefault(player, Long.MIN_VALUE) == tick) return;
        LAST_CAST.put(player, tick);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player,
                new CastGesturePayload(level.dimension().location(), player.getId()));
    }
    private CastGestureBridge() {}
}
