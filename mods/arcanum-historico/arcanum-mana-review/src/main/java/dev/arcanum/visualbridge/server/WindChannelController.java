package dev.arcanum.visualbridge.server;

import com.hollingsworth.arsnouveau.api.registry.SpellCasterRegistry;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.api.spell.SpellContext;
import com.hollingsworth.arsnouveau.api.spell.SpellResolver;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentAOE;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentAmplify;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentDampen;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentPierce;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectKnockback;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import dev.arcanum.visualbridge.common.WindRecipe;
import dev.arcanum.visualbridge.network.WindChannelPayload;
import dev.arcanum.visualbridge.network.WindStatePayload;
import dev.arcanum.visualbridge.physics.MagicPhysics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A server-owned channel entered by normal right-click use of a Touch -> Gust book. */
public final class WindChannelController {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ENABLED;
    public static final ModConfigSpec.DoubleValue BASE_FORCE;
    public static final ModConfigSpec.DoubleValue BASE_REACH;
    public static final ModConfigSpec.DoubleValue BASE_APERTURE;
    public static final ModConfigSpec.DoubleValue MIN_MANA_PER_SECOND;
    public static final ModConfigSpec.DoubleValue MANA_COST_MULTIPLIER;
    public static final ModConfigSpec.DoubleValue MOB_FORCE_MULTIPLIER;
    static {
        var builder = new ModConfigSpec.Builder();
        builder.push("windChannel");
        ENABLED = builder.comment("Allow holding normal spellbook use with a selected Ars Touch -> Gust spell.")
                .define("enabled", true);
        BASE_FORCE = builder.comment("Force in Sable simulation units (pixel-newtons); visual quality never changes this value.")
                .defineInRange("baseForce", 500.0, 100.0, 1000000.0);
        BASE_REACH = builder.comment("Length of the wind cone in blocks.")
                .defineInRange("baseReach", 12.0, 2.0, 32.0);
        BASE_APERTURE = builder.comment("Radius at the end of the wind cone in blocks.")
                .defineInRange("baseAperture", 2.0, 0.25, 6.0);
        MIN_MANA_PER_SECOND = builder.comment("Minimum Ars mana consumed per second, including creative players.")
                .defineInRange("minimumManaPerSecond", 5.0, 1.0, 1000.0);
        MANA_COST_MULTIPLIER = builder.comment("Multiply the selected Ars spell's resolve cost to obtain mana per second.")
                .defineInRange("manaCostMultiplier", 0.25, 0.1, 20.0);
        MOB_FORCE_MULTIPLIER = builder.comment("Native wind capacity, independent of Sable baseForce. Body volume and knockback resistance reduce response; horizontal wind has a bounded ground lift.")
                .defineInRange("mobForceMultiplier", 4.0, 0.25, 16.0);
        builder.pop();
        SPEC = builder.build();
    }

    private static final Map<UUID, Channel> CHANNELS = new HashMap<>();
    private static final int KEEPALIVE_TIMEOUT = 30;
    private static volatile long appliedTicks;
    private static volatile double totalManaDrained;
    private static volatile long stopCount;

    public static void handle(WindChannelPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) request(player, payload.active(), payload.hand());
    }

    /** Must run on the server thread, as do the registered payload and tick handlers. */
    public static void request(ServerPlayer player, boolean active) {
        request(player, active, InteractionHand.MAIN_HAND);
    }

    public static void request(ServerPlayer player, boolean active, InteractionHand hand) {
        if (!active) {
            stop(player);
            return;
        }
        var previous = CHANNELS.get(player.getUUID());
        if (previous != null) {
            if (previous.hand == hand) previous.lastKeepalive = player.getServer().getTickCount();
            else stop(player);
            return;
        }
        if (!ENABLED.get() || !player.isAlive() || player.isSpectator()) {
            sendInactive(player);
            return;
        }
        var selection = selectedWindSpell(player, hand);
        if (selection == null) {
            player.displayClientMessage(Component.translatable("message.arcanum_visual_bridge.wind_recipe"), true);
            sendInactive(player);
            return;
        }
        var resolver = new SpellResolver(SpellContext.fromEntity(selection.spell, player, selection.stack));
        if (!resolver.canCast(player) || resolver.postEvent().isCanceled()) {
            sendInactive(player);
            return;
        }
        int gust = selection.spell.unsafeList().indexOf(EffectKnockback.INSTANCE);
        int amplify = selection.spell.getBuffsAtIndex(gust, player, AugmentAmplify.INSTANCE);
        int dampen = selection.spell.getBuffsAtIndex(gust, player, AugmentDampen.INSTANCE);
        int aoe = selection.spell.getBuffsAtIndex(gust, player, AugmentAOE.INSTANCE);
        int pierce = selection.spell.getBuffsAtIndex(gust, player, AugmentPierce.INSTANCE);
        double strength = clamp((1.0 + 0.5 * amplify - 0.5 * dampen)
                * dev.arcanum.visualbridge.progression.BridgeAttributes.value(player,
                        dev.arcanum.visualbridge.progression.BridgeAttributes.WIND_POWER, 1), 0.25, 3.0);
        double force = BASE_FORCE.get() * strength;
        double reach = clamp(BASE_REACH.get() + 2.0 * pierce, 2.0, 32.0);
        double aperture = clamp(BASE_APERTURE.get() + 0.6 * aoe, 0.25, 6.0);
        double manaPerTick = Math.max(MIN_MANA_PER_SECOND.get(),
                resolver.getResolveCost() * MANA_COST_MULTIPLIER.get()) / 20.0;
        var channel = new Channel(player, selection, manaPerTick, force, reach, aperture,
                strength * MOB_FORCE_MULTIPLIER.get());
        CHANNELS.put(player.getUUID(), channel);
        sendState(channel, true);
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        // Stop can remove channels; iterate over a snapshot to keep the lifecycle explicit.
        for (var channel : new ArrayList<>(CHANNELS.values())) {
            var player = channel.player;
            if (player.getServer() != event.getServer()) continue;
            if (!ENABLED.get() || !player.isAlive() || player.isRemoved() || player.isSpectator()
                    || !player.serverLevel().dimension().location().equals(channel.dimension)
                    || event.getServer().getTickCount() - channel.lastKeepalive > KEEPALIVE_TIMEOUT
                    || !channel.matches(selectedWindSpell(player, channel.hand))) {
                stop(player);
                continue;
            }
            var mana = CapabilityRegistry.getMana(player);
            if (mana == null || !Double.isFinite(mana.getCurrentMana())
                    || mana.getCurrentMana() + 1.0e-9 < channel.manaPerTick) {
                stop(player);
                continue;
            }
            Vec3 direction = player.getLookAngle();
            if (!finite(direction) || direction.lengthSqr() < 1.0e-8) {
                stop(player);
                continue;
            }
            // Fractional debit avoids rounding each individual tick up to a full mana unit.
            double before = mana.getCurrentMana();
            mana.removeMana(channel.manaPerTick);
            totalManaDrained += Math.max(0.0, before - mana.getCurrentMana());
            MagicPhysics.wind(player, player.getEyePosition(), direction.normalize(),
                    channel.reach, channel.aperture, channel.force, channel.mobStrength);
            appliedTicks++;
            channel.ticks++;
            if (channel.ticks % 5 == 0) mana.syncToClient(player);
            if (channel.ticks % 10 == 0) sendState(channel, true);
        }
    }

    public static void stop(ServerPlayer player) {
        var channel = CHANNELS.remove(player.getUUID());
        MagicPhysics.stop(player);
        if (channel != null) {
            stopCount++;
            var mana = CapabilityRegistry.getMana(player);
            if (mana != null) mana.syncToClient(player);
            // A dimension change must also clear the old world's tracked visual state.
            PacketDistributor.sendToAllPlayers(new WindStatePayload(channel.dimension, player.getId(),
                    false, 0.0f, (float) channel.reach, (float) channel.aperture));
        } else {
            sendInactive(player);
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) stop(player);
    }

    @SubscribeEvent
    public static void dimensionChanged(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) stop(player);
    }

    @SubscribeEvent
    public static void serverStopped(ServerStoppedEvent event) {
        CHANNELS.values().removeIf(channel -> {
            if (channel.player.getServer() != event.getServer()) return false;
            MagicPhysics.stop(channel.player);
            return true;
        });
    }

    public static boolean isActive(ServerPlayer player) { return CHANNELS.containsKey(player.getUUID()); }
    public static long appliedTicks() { return appliedTicks; }
    public static double totalManaDrained() { return totalManaDrained; }
    public static long stopCount() { return stopCount; }

    private static Selection selectedWindSpell(ServerPlayer player, InteractionHand hand) {
        if (hand == null) return null;
        ItemStack stack = player.getItemInHand(hand);
        if (!WindRecipe.isWindBook(stack)) return null;
        var caster = SpellCasterRegistry.from(stack);
        Spell spell = caster.getSpell();
        List<ResourceLocation> recipe = spell.unsafeList().stream().map(part -> part.getRegistryName()).toList();
        return new Selection(hand, stack, caster.getCurrentSlot(), spell, recipe);
    }

    private static void sendState(Channel channel, boolean active) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(channel.player, new WindStatePayload(
                channel.dimension, channel.player.getId(), active, (float) channel.force,
                (float) channel.reach, (float) channel.aperture));
    }

    private static void sendInactive(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, new WindStatePayload(player.serverLevel().dimension().location(),
                player.getId(), false, 0.0f, 0.0f, 0.0f));
    }

    private static boolean finite(Vec3 value) {
        return Double.isFinite(value.x) && Double.isFinite(value.y) && Double.isFinite(value.z);
    }
    private static double clamp(double value, double minimum, double maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }

    private record Selection(InteractionHand hand, ItemStack stack, int slot, Spell spell,
                             List<ResourceLocation> recipe) {}
    private static final class Channel {
        final ServerPlayer player;
        final InteractionHand hand;
        final Item item;
        final int slot;
        final List<ResourceLocation> recipe;
        final ResourceLocation dimension;
        final double manaPerTick;
        final double force;
        final double reach;
        final double aperture;
        final double mobStrength;
        int lastKeepalive;
        int ticks;

        Channel(ServerPlayer player, Selection selection, double manaPerTick,
                double force, double reach, double aperture, double mobStrength) {
            this.player = player;
            hand = selection.hand;
            item = selection.stack.getItem();
            slot = selection.slot;
            recipe = List.copyOf(selection.recipe);
            dimension = player.serverLevel().dimension().location();
            this.manaPerTick = manaPerTick;
            this.force = force;
            this.reach = reach;
            this.aperture = aperture;
            this.mobStrength = mobStrength;
            lastKeepalive = player.getServer().getTickCount();
        }

        boolean matches(Selection selection) {
            return selection != null && selection.hand == hand && selection.stack.getItem() == item
                    && selection.slot == slot && selection.recipe.equals(recipe);
        }
    }
    private WindChannelController() {}
}
