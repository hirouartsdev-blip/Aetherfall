package io.redspace.ironsspellbooks.loot;

import io.redspace.ironsspellbooks.api.util.Utils;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Map.Entry;
import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.LootParams.Builder;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public class BossLootHandler {
   private static final String PARTICIPANTS_TAG = "boss_loot_participants";
   private static final String PARTICIPANT_ID_TAG = "id";
   private static final String PREPARED_DROPS_TAG = "boss_loot_prepared";
   private static final String PREPARED_DROP_ITEM_TAG = "item";
   private static final String PREPARED_DROP_TARGET_TAG = "target";
   private static final double PLAYER_TARGETING_RANGE_SQR = 16384.0;
   private final List<UUID> participantIds = new ArrayList<>();
   private final List<BossLootHandler.PreparedDrop> preparedDrops = new ArrayList<>();

   public void setParticipants(List<UUID> participantIds) {
      this.participantIds.clear();
      this.participantIds.addAll(participantIds);
   }

   public void setParticipantsFromPlayers(List<? extends Player> players) {
      this.participantIds.clear();

      for (Player player : players) {
         this.participantIds.add(player.getUUID());
      }
   }

   public void prepareDrops(
      Mob mob, ServerLevel serverLevel, DamageSource damageSource, boolean attackedRecently, boolean ominous, @Nullable ServerPlayer lastDamagePlayer
   ) {
      this.preparedDrops.clear();
      ResourceKey<LootTable> rootLootTable = mob.getLootTable();
      ResourceKey<LootTable> perPlayerLootTable = ResourceKey.create(Registries.LOOT_TABLE, rootLootTable.location().withSuffix("_per_player"));
      ResourceKey<LootTable> ominousLootTable = ResourceKey.create(Registries.LOOT_TABLE, rootLootTable.location().withSuffix("_ominous"));
      ResourceKey<LootTable> perPlayerOminousLootTable = ResourceKey.create(Registries.LOOT_TABLE, rootLootTable.location().withSuffix("_per_player_ominous"));
      LootTable sharedLoot = serverLevel.getServer().reloadableRegistries().getLootTable(rootLootTable);
      LootTable sharedOminousLoot = serverLevel.getServer().reloadableRegistries().getLootTable(ominousLootTable);
      LootTable perPlayer = serverLevel.getServer().reloadableRegistries().getLootTable(perPlayerLootTable);
      LootTable perPlayerOminous = serverLevel.getServer().reloadableRegistries().getLootTable(perPlayerOminousLootTable);
      List<ItemStack> sharedDrops = new ArrayList<>();
      LootParams sharedParams = createLootParams(serverLevel, mob, damageSource, attackedRecently ? lastDamagePlayer : null);
      sharedLoot.getRandomItems(sharedParams, sharedDrops::add);
      if (ominous) {
         sharedOminousLoot.getRandomItems(sharedParams, sharedDrops::add);
      }

      int effectivePerPlayerCount = Math.max(1, this.participantIds.size());
      Map<UUID, List<ItemStack>> perPlayerDrops = new LinkedHashMap<>();

      for (int i = 0; i < effectivePerPlayerCount; i++) {
         UUID participantId = null;
         ServerPlayer contextPlayer = null;
         if (!this.participantIds.isEmpty()) {
            participantId = this.participantIds.get(i);
            if (serverLevel.getPlayerByUUID(participantId) instanceof ServerPlayer serverPlayer) {
               contextPlayer = serverPlayer;
            }
         }

         LootParams participantParams = createLootParams(serverLevel, mob, damageSource, contextPlayer);
         List<ItemStack> rolledForParticipant = new ArrayList<>();
         perPlayer.getRandomItems(participantParams, rolledForParticipant::add);
         if (ominous) {
            perPlayerOminous.getRandomItems(participantParams, rolledForParticipant::add);
         }

         if (participantId == null) {
            sharedDrops.addAll(rolledForParticipant);
         } else {
            perPlayerDrops.computeIfAbsent(participantId, uuid -> new ArrayList<>()).addAll(rolledForParticipant);
         }
      }

      for (ItemStack itemStack : sharedDrops) {
         this.preparedDrops.add(new BossLootHandler.PreparedDrop(itemStack, null));
      }

      for (Entry<UUID, List<ItemStack>> entry : perPlayerDrops.entrySet()) {
         for (ItemStack itemStack : entry.getValue()) {
            this.preparedDrops.add(new BossLootHandler.PreparedDrop(itemStack, entry.getKey()));
         }
      }
   }

   public void spawnPreparedDrops(Mob mob) {
      if (mob.level() instanceof ServerLevel serverLevel) {
         for (BossLootHandler.PreparedDrop preparedDrop : this.preparedDrops) {
            ItemEntity itemEntity = new ItemEntity(
               serverLevel, mob.getX(), mob.getY() + (double)mob.getBbHeight() * 0.5, mob.getZ(), preparedDrop.itemStack.copy()
            );
            itemEntity.setPickUpDelay(20);
            if (preparedDrop.targetPlayer != null) {
               Player player = serverLevel.getPlayerByUUID(preparedDrop.targetPlayer);
               if (player != null && player.distanceToSqr(mob) <= 16384.0 && Utils.hasLineOfSight(serverLevel, mob, player, false)) {
                  itemEntity.setThrower(player);
                  Vec3 targetPos = player.position().add(0.0, (double)player.getBbHeight() * 0.5, 0.0);
                  Vec3 launchMotion = computeLaunchVelocity(itemEntity.position(), targetPos);
                  itemEntity.setDeltaMovement(launchMotion);
               }
            }

            serverLevel.addFreshEntity(itemEntity);
         }

         this.preparedDrops.clear();
      }
   }

   public void save(CompoundTag tag, Provider registries) {
      ListTag participants = new ListTag();

      for (UUID participantId : this.participantIds) {
         CompoundTag participantTag = new CompoundTag();
         participantTag.putUUID("id", participantId);
         participants.add(participantTag);
      }

      tag.put("boss_loot_participants", participants);
      ListTag preparedDropTags = new ListTag();

      for (BossLootHandler.PreparedDrop preparedDrop : this.preparedDrops) {
         CompoundTag dropTag = new CompoundTag();
         dropTag.put("item", preparedDrop.itemStack.save(registries));
         if (preparedDrop.targetPlayer != null) {
            dropTag.putUUID("target", preparedDrop.targetPlayer);
         }

         preparedDropTags.add(dropTag);
      }

      tag.put("boss_loot_prepared", preparedDropTags);
   }

   public void load(CompoundTag tag, Provider registries) {
      this.participantIds.clear();

      for (Tag participantTagRaw : tag.getList("boss_loot_participants", 10)) {
         CompoundTag participantTag = (CompoundTag)participantTagRaw;
         if (participantTag.hasUUID("id")) {
            this.participantIds.add(participantTag.getUUID("id"));
         }
      }

      this.preparedDrops.clear();

      for (Tag dropTagRaw : tag.getList("boss_loot_prepared", 10)) {
         CompoundTag dropTag = (CompoundTag)dropTagRaw;
         ItemStack stack = ItemStack.parseOptional(registries, dropTag.getCompound("item"));
         if (!stack.isEmpty()) {
            UUID targetPlayer = dropTag.hasUUID("target") ? dropTag.getUUID("target") : null;
            this.preparedDrops.add(new BossLootHandler.PreparedDrop(stack, targetPlayer));
         }
      }
   }

   private static LootParams createLootParams(ServerLevel serverLevel, Mob mob, DamageSource damageSource, @Nullable ServerPlayer damagePlayer) {
      Builder builder = new Builder(serverLevel)
         .withParameter(LootContextParams.THIS_ENTITY, mob)
         .withParameter(LootContextParams.ORIGIN, mob.position())
         .withParameter(LootContextParams.DAMAGE_SOURCE, damageSource)
         .withOptionalParameter(LootContextParams.ATTACKING_ENTITY, damageSource.getEntity())
         .withOptionalParameter(LootContextParams.DIRECT_ATTACKING_ENTITY, damageSource.getDirectEntity());
      if (damagePlayer != null) {
         builder = builder.withParameter(LootContextParams.LAST_DAMAGE_PLAYER, damagePlayer).withLuck(damagePlayer.getLuck());
      }

      return builder.create(LootContextParamSets.ENTITY);
   }

   private static Vec3 computeLaunchVelocity(Vec3 start, Vec3 target) {
      target = target.add(Utils.getRandomVec3(0.25));
      Vec3 horizontal = target.subtract(start).multiply(1.0, 0.0, 1.0);
      double horizontalSpeed = horizontal.length() / 20.0 * 0.8F;
      double distance = horizontal.length();
      double ticks = distance / horizontalSpeed;
      double y1 = target.y - start.y;
      double g = 0.04;
      double verticalSpeed = (y1 + 0.5 * g * ticks * ticks) / ticks;
      return horizontal.normalize().scale(horizontalSpeed).add(0.0, verticalSpeed, 0.0);
   }

   private static record PreparedDrop(ItemStack itemStack, @Nullable UUID targetPlayer) {
   }
}
