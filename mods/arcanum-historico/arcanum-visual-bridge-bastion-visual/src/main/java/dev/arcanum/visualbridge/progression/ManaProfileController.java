package dev.arcanum.visualbridge.progression;

import com.hollingsworth.arsnouveau.api.util.ManaUtil;
import com.hollingsworth.arsnouveau.common.event.ManaCapEvents;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import dev.arcanum.visualbridge.network.ManaProfilePayload;
import dev.arcanum.visualbridge.network.SpiritActionPayload;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class ManaProfileController {
    private record Reveal(long until, long nextAllowed) {}
    private static final Map<UUID, Reveal> REVEALS = new HashMap<>();
    private static final Map<UUID, Long> LAST_TOGGLE = new HashMap<>();
    public static void handle(SpiritActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator()) return;
            if (payload.action() == 0) toggle(player);
            else if (payload.action() == 1) reveal(player);
        });
    }
    public static void toggle(ServerPlayer player) {
        long now = player.getServer().overworld().getGameTime();
        if (now - LAST_TOGGLE.getOrDefault(player.getUUID(), Long.MIN_VALUE / 2) < 5) return;
        LAST_TOGGLE.put(player.getUUID(), now);
        var data = ManaOrigins.get(player.getServer()); var origin = data.ensure(player.getUUID());
        data.set(player.getUUID(), origin.visible(!origin.spiritVisible())); sync(player);
    }
    public static boolean reveal(ServerPlayer player) {
        if (!ManaOrigins.get(player.getServer()).ensure(player.getUUID()).hasMana()) return false;
        long now = player.getServer().overworld().getGameTime();
        Reveal previous = REVEALS.get(player.getUUID());
        if (previous != null && previous.nextAllowed > now) return false;
        REVEALS.put(player.getUUID(), new Reveal(now + ManaConfig.REVEAL_DURATION.get(),
                now + Math.max(ManaConfig.REVEAL_DURATION.get(), ManaConfig.REVEAL_COOLDOWN.get())));
        sync(player); return true;
    }
    public static ManaProfilePayload snapshot(ServerPlayer player) {
        var origin = ManaOrigins.get(player.getServer()).ensure(player.getUUID());
        var access = player.getAttribute(BridgeAttributes.MANA_ACCESS);
        if (access != null && access.getBaseValue() != (origin.hasMana() ? 1 : 0)) access.setBaseValue(origin.hasMana() ? 1 : 0);
        var mana = CapabilityRegistry.getMana(player);
        var reveal = REVEALS.get(player.getUUID());
        int remaining = reveal == null ? 0 : (int) Math.max(0, reveal.until - player.getServer().overworld().getGameTime());
        return new ManaProfilePayload(player.getUUID(), player.level().dimension().location(), origin.birthMana(), origin.color(),
                origin.affinity().name(), origin.tier().name(), mana.getMaxMana(), mana.getCurrentMana(), origin.hasMana() && origin.spiritVisible(),
                player.isAlive() && !player.isSpectator() ? remaining : 0, ManaConfig.REVEAL_DURATION.get(), ManaConfig.REVEAL_SCALE.get().floatValue());
    }
    public static void sync(ServerPlayer player) { PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, snapshot(player)); }
    @SubscribeEvent public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ManaOrigins.get(player.getServer()).ensure(player.getUUID()); ManaCapEvents.syncPlayerEvent(player); sync(player);
        }
    }
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) { REVEALS.remove(player.getUUID()); ManaCapEvents.syncPlayerEvent(player); sync(player); }
    }
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) sync(player);
    }
    @SubscribeEvent public static void tracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer watcher && event.getTarget() instanceof ServerPlayer target)
            PacketDistributor.sendToPlayer(watcher, snapshot(target));
    }
    @SubscribeEvent public static void tick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            var origin = ManaOrigins.get(player.getServer()).ensure(player.getUUID());
            var access = player.getAttribute(BridgeAttributes.MANA_ACCESS);
            if (access != null && access.getBaseValue() != (origin.hasMana() ? 1 : 0)) access.setBaseValue(origin.hasMana() ? 1 : 0);
            if (!origin.hasMana()) {
                var mana = CapabilityRegistry.getMana(player); mana.setMaxMana(0); mana.setMana(0);
            }
            if (player.tickCount % 20 == 0) sync(player);
        }
    }
    @SubscribeEvent public static void stop(ServerStoppedEvent event) { REVEALS.clear(); LAST_TOGGLE.clear(); }
    @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("arcanum")
            .then(Commands.literal("profile").executes(context -> {
                ServerPlayer player = context.getSource().getPlayerOrException();
                var p = snapshot(player);
                player.sendSystemMessage(Component.translatable("arcanum.profile", p.birthMana(),
                        String.format(java.util.Locale.ROOT, "%.1f", p.currentMana()), String.format(java.util.Locale.ROOT, "%.1f", p.maximumMana()),
                        Component.translatable("arcanum.school." + p.affinity().toLowerCase(java.util.Locale.ROOT)),
                        String.format("#%06X", p.color()), String.format(java.util.Locale.ROOT, "%.2f", ManaUtil.getManaRegen(player))));
                player.sendSystemMessage(Component.translatable("arcanum.origin.tier", Component.translatable("arcanum.mana_tier." + p.tier().toLowerCase(java.util.Locale.ROOT))));
                return 1;
            }))
            .then(Commands.literal("spirit")
                .then(Commands.literal("toggle").executes(context -> { toggle(context.getSource().getPlayerOrException()); return 1; }))
                .then(Commands.literal("reveal").executes(context -> reveal(context.getSource().getPlayerOrException()) ? 1 : 0)))
            .then(Commands.literal("origin").requires(source -> source.hasPermission(2))
                .then(Commands.literal("reset").executes(context -> {
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    var data = ManaOrigins.get(player.getServer());
                    if (!data.ensure(player.getUUID()).hasMana()) { context.getSource().sendFailure(Component.translatable("arcanum.origin.no_mana_permanent")); return 0; }
                    data.reset(player.getUUID()); data.ensure(player.getUUID());
                    ManaCapEvents.syncPlayerEvent(player); sync(player); return 1;
                }))
                .then(Commands.literal("mana").then(Commands.argument("value", IntegerArgumentType.integer(0, ManaOrigin.MAX_SAFE_MANA)).executes(context -> {
                    ServerPlayer player = context.getSource().getPlayerOrException(); var data = ManaOrigins.get(player.getServer());
                    var origin = data.ensure(player.getUUID());
                    if (!origin.hasMana()) { context.getSource().sendFailure(Component.translatable("arcanum.origin.no_mana_permanent")); return 0; }
                    int value = IntegerArgumentType.getInteger(context, "value");
                    data.set(player.getUUID(), new ManaOrigin(value, origin.color(), origin.affinity(), value > 0 && origin.spiritVisible(),
                            value == 0 ? ManaTier.NO_MANA : origin.tier()));
                    ManaCapEvents.syncPlayerEvent(player); sync(player); return 1;
                })))));
    }
    private ManaProfileController() {}
}
