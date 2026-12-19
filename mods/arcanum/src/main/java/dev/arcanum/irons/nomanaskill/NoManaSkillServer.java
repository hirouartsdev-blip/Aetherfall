package dev.arcanum.irons.nomanaskill;

import daripher.skilltree.capability.skill.IPlayerSkills;
import daripher.skilltree.capability.skill.PlayerSkillsProvider;
import daripher.skilltree.config.ServerConfig;
import daripher.skilltree.exp.ExpHelper;
import daripher.skilltree.network.message.SyncPlayerSkillsMessage;
import dev.arcanum.irons.manabirth.ManaBirthController;
import dev.arcanum.irons.manabirth.ManaBirthConfig;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Per-player skill restriction and XP exchange; operator point grants retain their exact amount. */
public final class NoManaSkillServer {
    private static final String CREDIT_KEY = "ArcanumNoManaSkillRoundingCredit";
    private static final Map<UUID, NoManaSkillStatePayload> LAST_SENT = new HashMap<>();

    public static void register() {
        NeoForge.EVENT_BUS.addListener(NoManaSkillServer::login);
        NeoForge.EVENT_BUS.addListener(NoManaSkillServer::respawn);
        NeoForge.EVENT_BUS.addListener(NoManaSkillServer::clonePlayer);
        NeoForge.EVENT_BUS.addListener(NoManaSkillServer::dimension);
        NeoForge.EVENT_BUS.addListener(NoManaSkillServer::logout);
        NeoForge.EVENT_BUS.addListener(NoManaSkillServer::tick);
        NeoForge.EVENT_BUS.addListener(NoManaSkillServer::stop);
    }

    public static boolean isWithoutMana(ServerPlayer player) {
        // An unavailable legacy profile is pending recovery, not proof that the player was born without mana.
        return ManaBirthController.profileFor(player).map(profile -> !profile.hasMana()).orElse(false);
    }

    public static boolean buyPoint(ServerPlayer player) {
        IPlayerSkills capability = PlayerSkillsProvider.get(player);
        int level = capability.getPlayerSkills().size() + capability.getSkillPoints();
        if (!ServerConfig.enable_exp_exchange || level >= ServerConfig.max_skill_points || level < 0) {
            sync(player, true);
            return false;
        }
        var quote = SkillPointCost.quote(ServerConfig.getSkillPointCost(level),
                ManaBirthController.pointGainMultiplier(), roundingCredit(player));
        if (ExpHelper.getPlayerExp(player) < quote.experience()) {
            sync(player, true);
            return false;
        }
        player.giveExperiencePoints(-quote.experience());
        capability.grantSkillPoints(1);
        persisted(player).putDouble(CREDIT_KEY, quote.nextCredit());
        PacketDistributor.sendToPlayer(player, new SyncPlayerSkillsMessage(player));
        sync(player, true);
        return true;
    }

    public static void reconcileSkills(ServerPlayer player) {
        if (!isWithoutMana(player)) return;
        IPlayerSkills capability = PlayerSkillsProvider.get(player);
        var removed = capability.getPlayerSkills().stream().filter(NoManaSkillRules::requiresMana).toList();
        if (removed.isEmpty()) return;
        for (var skill : removed) {
            skill.remove(player);
            capability.getPlayerSkills().remove(skill);
        }
        capability.grantSkillPoints(removed.size());
        CompoundTag audit = new CompoundTag();
        ListTag removedIds = new ListTag();
        removed.forEach(skill -> removedIds.add(StringTag.valueOf(skill.getId().toString())));
        audit.put("removedSkills", removedIds);
        audit.putInt("refundedPoints", removed.size());
        audit.putLong("gameTime", player.level().getGameTime());
        CompoundTag saved = persisted(player);
        saved.put("ArcanumNoManaLastSkillRefund", audit);
        saved.putInt("ArcanumNoManaTotalRefundedPoints", saved.getInt("ArcanumNoManaTotalRefundedPoints") + removed.size());
        PacketDistributor.sendToPlayer(player, new SyncPlayerSkillsMessage(player));
    }

    public static double roundingCredit(ServerPlayer player) {
        double credit = persisted(player).getDouble(CREDIT_KEY);
        return Double.isFinite(credit) && credit >= 0 && credit < 1 ? credit : 0;
    }

    private static CompoundTag persisted(ServerPlayer player) {
        CompoundTag data = player.getPersistentData();
        if (!data.contains(Player.PERSISTED_NBT_TAG, 10)) data.put(Player.PERSISTED_NBT_TAG, new CompoundTag());
        return data.getCompound(Player.PERSISTED_NBT_TAG);
    }

    public static void sync(ServerPlayer player, boolean force) {
        var birth = ManaBirthController.profileFor(player);
        if (birth.isEmpty()) return;
        boolean mana = birth.orElseThrow().hasMana();
        var state = new NoManaSkillStatePayload(mana, mana ? 1 : ManaBirthController.pointGainMultiplier(),
                mana ? 0 : roundingCredit(player), mana ? 0 : ManaBirthConfig.NO_MANA_DAMAGE_BONUS.get(),
                mana ? 0 : ManaBirthConfig.NO_MANA_SPEED_BONUS.get());
        if (force || !state.equals(LAST_SENT.get(player.getUUID()))) {
            LAST_SENT.put(player.getUUID(), state);
            PacketDistributor.sendToPlayer(player, state);
        }
        // Correct the native UI's predicted deduction even when a purchase is rejected.
        if (force) player.connection.send(new ClientboundSetExperiencePacket(
                player.experienceProgress, player.totalExperience, player.experienceLevel));
    }

    private static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) { reconcileSkills(player); sync(player, true); }
    }
    private static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) { reconcileSkills(player); sync(player, true); }
    }
    private static void clonePlayer(PlayerEvent.Clone event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        CompoundTag old = event.getOriginal().getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        CompoundTag saved = persisted(player);
        for (String key : new String[]{CREDIT_KEY, "ArcanumNoManaLastSkillRefund", "ArcanumNoManaTotalRefundedPoints"})
            if (old.contains(key)) saved.put(key, old.get(key).copy());
    }
    private static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) { reconcileSkills(player); sync(player, true); }
    }
    private static void logout(PlayerEvent.PlayerLoggedOutEvent event) { LAST_SENT.remove(event.getEntity().getUUID()); }
    private static void tick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.tickCount % 20 == 0) {
            reconcileSkills(player);
            sync(player, false);
        }
    }
    private static void stop(ServerStoppedEvent event) { LAST_SENT.clear(); }
    private NoManaSkillServer() {}
}
