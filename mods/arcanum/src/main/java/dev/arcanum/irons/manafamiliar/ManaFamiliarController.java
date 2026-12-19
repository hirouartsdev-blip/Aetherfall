package dev.arcanum.irons.manafamiliar;

import dev.arcanum.irons.manacolor.ManaColorProfileStore;
import dev.arcanum.irons.manabirth.ManaBirthController;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Server controller for UUID-bound toggle/reveal behavior; it never mutates mana. */
public final class ManaFamiliarController {
    private static final int REVEAL_DURATION = 100;
    private static final int REVEAL_COOLDOWN = 200;
    private static final float REVEAL_SCALE_LIMIT = 8.0F;
    private record Reveal(long until, long nextAllowed) {}
    private static final Map<UUID, Reveal> REVEALS = new HashMap<>();
    private static final Map<UUID, Long> LAST_TOGGLE = new HashMap<>();
    private static final class Idle {
        Vec3 previous;
        float yaw, pitch;
        int ticks;
        boolean allowed;
        boolean emptyHands;
    }
    private static final Map<UUID, Idle> IDLE = new HashMap<>();

    public static void handle(ManaFamiliarActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator()) return;
            if (payload.action() == ManaFamiliarActionPayload.TOGGLE) toggle(player);
            else if (payload.action() == ManaFamiliarActionPayload.REVEAL) reveal(player);
        });
    }

    public static Optional<ManaFamiliarProfilePayload> snapshot(ServerPlayer player) {
        var server = player.getServer();
        if (server == null) return Optional.empty();
        UUID playerId = player.getUUID();
        var birth = ManaBirthController.profileFor(player);
        if (birth.isEmpty()) return Optional.empty();
        var preferences = ManaFamiliarPreferenceStore.get(server);
        preferences.setEligible(playerId, birth.get().hasMana());
        var preference = preferences.preferenceFor(playerId);
        var rgb = ManaColorProfileStore.get(server).ensureColor(playerId);
        if (preference.isEmpty() || rgb.isEmpty()) return Optional.empty();

        var magic = MagicData.getPlayerMagicData(player);
        double maximum = Math.max(0, player.getAttributeValue(AttributeRegistry.MAX_MANA));
        double current = Math.clamp(magic.getMana(), 0, maximum);
        var saved = preference.orElseThrow();
        Reveal reveal = REVEALS.get(playerId);
        Idle idle = IDLE.get(playerId);
        int remaining = saved.eligible() && reveal != null
                ? (int) Math.clamp(reveal.until() - server.overworld().getGameTime(), 0, REVEAL_DURATION)
                : 0;
        return Optional.of(new ManaFamiliarProfilePayload(playerId, player.level().dimension().location(), rgb.getAsInt(),
                maximum, current, saved.eligible(), saved.eligible() && saved.visible(), remaining,
                REVEAL_DURATION, REVEAL_SCALE_LIMIT, birth.get().birthMana(),
                idle == null ? 0 : idle.ticks, idle != null && idle.allowed));
    }

    public static void sync(ServerPlayer player) {
        snapshot(player).ifPresent(payload -> PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, payload));
    }

    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) sync(player);
    }

    public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            REVEALS.remove(player.getUUID());
            IDLE.remove(player.getUUID());
            sync(player);
        }
    }

    public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) { IDLE.remove(player.getUUID()); sync(player); }
    }

    public static void tracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer watcher && event.getTarget() instanceof ServerPlayer target)
            snapshot(target).ifPresent(payload -> PacketDistributor.sendToPlayer(watcher, payload));
    }

    public static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Idle idle = IDLE.computeIfAbsent(player.getUUID(), ignored -> new Idle());
        boolean moved = idle.previous == null || idle.previous.distanceToSqr(player.position()) > 0.000025
                || Math.abs(net.minecraft.util.Mth.wrapDegrees(player.getYRot() - idle.yaw)) > 3
                || Math.abs(player.getXRot() - idle.pitch) > 3;
        var preference = ManaFamiliarPreferenceStore.get(player.server).preferenceFor(player.getUUID()).orElse(null);
        var reveal = REVEALS.get(player.getUUID());
        boolean revealing = reveal != null && reveal.until() > player.server.overworld().getGameTime();
        boolean emptyHands = player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty();
        boolean allowed = preference != null && preference.eligible() && preference.visible() && !revealing
                && player.isAlive() && !player.isSpectator() && player.onGround() && !player.isPassenger()
                && !player.isFallFlying() && !player.isSwimming() && !player.isInWaterOrBubble()
                && !player.isSleeping() && !player.isCrouching() && !player.isUsingItem() && !player.swinging
                && player.hurtTime == 0 && !MagicData.getPlayerMagicData(player).isCasting();
        boolean interrupted = moved || !allowed || idle.emptyHands != emptyHands;
        idle.ticks = interrupted ? 0 : idle.ticks + 1;
        // A hand occupied by an item can still receive the greeting, but cannot host the petting pose.
        if (!emptyHands) idle.ticks = Math.min(idle.ticks, 799);
        if (idle.ticks >= 1_000_000) idle.ticks = 800 + (idle.ticks - 800) % 900;
        boolean wasAllowed = idle.allowed;
        idle.allowed = allowed;
        idle.previous = player.position(); idle.yaw = player.getYRot(); idle.pitch = player.getXRot();
        idle.emptyHands = emptyHands;
        if (player.tickCount % 20 == 0 || wasAllowed && !allowed) sync(player);
    }

    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        REVEALS.remove(event.getEntity().getUUID());
        LAST_TOGGLE.remove(event.getEntity().getUUID());
        IDLE.remove(event.getEntity().getUUID());
    }

    public static void stop(ServerStoppedEvent event) {
        REVEALS.clear();
        LAST_TOGGLE.clear();
        IDLE.clear();
    }

    private static void toggle(ServerPlayer player) {
        long now = player.getServer().overworld().getGameTime();
        if (now - LAST_TOGGLE.getOrDefault(player.getUUID(), Long.MIN_VALUE / 2) < 5) return;
        LAST_TOGGLE.put(player.getUUID(), now);
        var store = ManaFamiliarPreferenceStore.get(player.getServer());
        var current = store.preferenceFor(player.getUUID()).orElse(null);
        if (current == null || !current.eligible()) return;
        if (store.setVisible(player.getUUID(), !current.visible())) sync(player);
    }

    private static void reveal(ServerPlayer player) {
        var preference = ManaFamiliarPreferenceStore.get(player.getServer()).preferenceFor(player.getUUID()).orElse(null);
        if (preference == null) return;
        if (!preference.eligible()) {
            player.displayClientMessage(Component.translatable("arcanum.spirit.no_mana"), true);
            return;
        }
        long now = player.getServer().overworld().getGameTime();
        Reveal previous = REVEALS.get(player.getUUID());
        if (previous != null && previous.nextAllowed() > now) return;
        REVEALS.put(player.getUUID(), new Reveal(now + REVEAL_DURATION,
                now + Math.max(REVEAL_DURATION, REVEAL_COOLDOWN)));
        IDLE.remove(player.getUUID());
        ManaBirthController.profileFor(player).ifPresent(profile -> player.displayClientMessage(
                Component.translatable("arcanum.spirit.birth_potential", profile.birthMana()), true));
        sync(player);
    }

    private ManaFamiliarController() {}
}
