package dev.arcanum.irons.manabirth;

import dev.arcanum.irons.manacolor.ManaColorProfileStore;
import dev.arcanum.irons.manafamiliar.ManaFamiliarPreferenceStore;
import io.redspace.ironsspellbooks.api.events.ChangeManaEvent;
import io.redspace.ironsspellbooks.api.events.SpellPreCastEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.nio.file.Files;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

/** One birth reserve, server-authoritative casting eligibility, and idempotent physical compensation. */
public final class ManaBirthController {
    public static final ResourceLocation PHYSICAL_DAMAGE = ResourceLocation.fromNamespaceAndPath("arcanum", "no_mana_physical_damage");
    public static final ResourceLocation PHYSICAL_SPEED = ResourceLocation.fromNamespaceAndPath("arcanum", "no_mana_physical_speed");
    public static final ResourceLocation EMPTY_RESERVE = ResourceLocation.fromNamespaceAndPath("arcanum", "no_mana_empty_reserve");

    public static void register(ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, ManaBirthConfig.SPEC, "arcanum-mana-birth-server.toml");
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ManaBirthController::login);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ManaBirthController::clonePlayer);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ManaBirthController::respawn);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ManaBirthController::dimension);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ManaBirthController::tick);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, ManaBirthController::preCast);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ManaBirthController::changeMana);
    }

    public static Optional<ManaBirthProfile> profileFor(ServerPlayer player) {
        var server = player.getServer();
        if (server == null) return Optional.empty();
        var store = ManaBirthProfiles.get(server);
        var saved = store.profileFor(player.getUUID());
        if (saved.isPresent()) return saved;
        var nativeReserve = player.getAttribute(AttributeRegistry.MAX_MANA);
        double base = nativeReserve == null ? 100 : nativeReserve.getBaseValue();
        var preference = ManaFamiliarPreferenceStore.get(server).preferenceFor(player.getUUID());
        boolean previousNoMana = preference.isPresent() && !preference.orElseThrow().eligible();
        if (previousNoMana) base = 0;
        boolean existingPlayer = previousNoMana || player instanceof FakePlayer
                || Files.isRegularFile(server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(player.getUUID() + ".dat"))
                || ManaColorProfileStore.get(server).colorFor(player.getUUID()).isPresent();
        return store.ensure(player.getUUID(), existingPlayer, base, ManaBirthConfig.distribution(), ThreadLocalRandom.current());
    }

    public static boolean hasMana(ServerPlayer player) {
        return profileFor(player).map(ManaBirthProfile::hasMana).orElse(false);
    }

    public static double pointGainMultiplier() {
        return ManaBirthConfig.NO_MANA_POINT_GAIN_MULTIPLIER.get();
    }

    /** Also used by acceptance probes; modifiers have stable IDs and never stack after reconnects. */
    public static void apply(ServerPlayer player, ManaBirthProfile profile) {
        boolean hasMana = profile.hasMana();
        var maximum = player.getAttribute(AttributeRegistry.MAX_MANA);
        if (maximum != null) {
            maximum.setBaseValue(profile.baseMana());
            updateModifier(maximum, EMPTY_RESERVE, !hasMana, -1);
        }
        updateModifier(player.getAttribute(Attributes.ATTACK_DAMAGE), PHYSICAL_DAMAGE,
                !hasMana, ManaBirthConfig.NO_MANA_DAMAGE_BONUS.get());
        updateModifier(player.getAttribute(Attributes.MOVEMENT_SPEED), PHYSICAL_SPEED,
                !hasMana, ManaBirthConfig.NO_MANA_SPEED_BONUS.get());
        var magic = MagicData.getPlayerMagicData(player);
        float limit = hasMana ? (float) Math.max(0, player.getAttributeValue(AttributeRegistry.MAX_MANA)) : 0;
        if (!Float.isFinite(magic.getMana()) || magic.getMana() > limit || magic.getMana() < 0)
            magic.setMana(Math.clamp(Float.isFinite(magic.getMana()) ? magic.getMana() : 0, 0, limit));
    }

    private static void updateModifier(AttributeInstance attribute, ResourceLocation id, boolean wanted, double amount) {
        if (attribute == null) return;
        if (!wanted || amount == 0) {
            attribute.removeModifier(id);
            return;
        }
        var modifier = new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        if (!modifier.equals(attribute.getModifier(id))) attribute.addOrReplacePermanentModifier(modifier);
    }

    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) profileFor(player).ifPresent(profile -> apply(player, profile));
    }

    public static void clonePlayer(PlayerEvent.Clone event) {
        if (event.getEntity() instanceof ServerPlayer player) profileFor(player).ifPresent(profile -> apply(player, profile));
    }

    public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) profileFor(player).ifPresent(profile -> apply(player, profile));
    }

    public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) profileFor(player).ifPresent(profile -> apply(player, profile));
    }

    public static void tick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.tickCount % 20 == 0)
            profileFor(player).ifPresent(profile -> apply(player, profile));
    }

    public static void preCast(SpellPreCastEvent event) {
        // Includes scrolls, spellbooks, tuned grimoire spells and all registered Iron's addons.
        if (event.getEntity() instanceof ServerPlayer player && !hasMana(player)) event.setCanceled(true);
    }

    public static void changeMana(ChangeManaEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !hasMana(player)) event.setNewMana(0);
    }

    private ManaBirthController() {}
}
