package dev.arcanum.irons.nativeportal;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.arcanum.irons.item.ArcanumItems;
import dev.arcanum.irons.tuning.ArcanumTuningComponents;
import dev.arcanum.irons.tuning.SpellParameters;
import dev.arcanum.irons.tuning.TuningCatalog;
import dev.arcanum.irons.tuning.TuningService;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.util.Utils;
import io.redspace.ironsspellbooks.capabilities.magic.PortalManager;
import io.redspace.ironsspellbooks.entity.spells.portal.PortalData;
import io.redspace.ironsspellbooks.entity.spells.portal.PortalEntity;
import io.redspace.ironsspellbooks.registries.EntityRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** Opt-in isolated-server acceptance; never runs in the user's ordinary Minecraft profile. */
public final class PortalRuntimeProbe {
    public static void run(ServerLevel world) {
        FakePlayer player = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "ArcanumPortalProbe"));
        BlockPos rawSpawn = world.getSharedSpawnPos().above(20);
        BlockPos spawn = new BlockPos((rawSpawn.getX() & ~15) + 8, rawSpawn.getY(), (rawSpawn.getZ() & ~15) + 8);
        world.getChunkAt(spawn);
        // Both real raycast targets stay in the already active spawn chunk. A fake player
        // at ServerStarted does not promote remote chunks into the entity lookup like a real player.
        BlockPos firstTarget = spawn.offset(0, 1, 5), secondTarget = spawn.offset(0, 1, -5);
        var firstOriginal = world.getBlockState(firstTarget);
        var secondOriginal = world.getBlockState(secondTarget);
        world.setBlock(firstTarget, Blocks.STONE.defaultBlockState(), 3);
        world.setBlock(secondTarget, Blocks.STONE.defaultBlockState(), 3);
        player.setPos(spawn.getX() + .5, spawn.getY(), spawn.getZ() + .5);
        player.setYRot(0);
        player.getAttribute(AttributeRegistry.MAX_MANA).setBaseValue(2000);
        MagicData magic = MagicData.getPlayerMagicData(player);
        magic.setServerPlayer(player);
        var spell = SpellRegistry.PORTAL_SPELL.get();
        ItemStack book = ArcanumItems.pilotGrimoire();
        var slots = ISpellContainer.get(book).mutableCopy();
        slots.removeSpellAtIndex(0);
        slots.addSpellAtIndex(spell, 1, 0, true);
        ISpellContainer.set(book, slots.toImmutable());
        var tuning = TuningService.initializeBook(book).withSpell(TuningCatalog.NATIVE_PORTAL_ID,
                new SpellParameters(Map.of("size", 2.0)));
        book.set(ArcanumTuningComponents.SPELL_TUNING.get(), tuning);
        Utils.setPlayerSpellbookStack(player, book);
        List<PortalEntity> portals = new ArrayList<>();
        List<Pig> subjects = new ArrayList<>();
        Consumer<EntityJoinLevelEvent> join = event -> {
            if (event.getEntity() instanceof PortalEntity portal && player.getUUID().equals(portal.getOwnerUUID())) portals.add(portal);
        };
        NeoForge.EVENT_BUS.addListener(join);
        try {
            magic.setMana(1000);
            int baseMana = spell.getManaCost(1);
            require(TuningCatalog.quote(TuningCatalog.NATIVE_PORTAL_ID, baseMana, tuning.getSpell(TuningCatalog.NATIVE_PORTAL_ID)) == baseMana,
                    "size keeps the native quote");
            require(spell.attemptInitiateCast(ItemStack.EMPTY, 1, world, player, CastSource.SPELLBOOK, false, "spellbook"), "first placement initiates");
            require(PortalCastBridge.prepared(player) != null, "first placement owns frozen book snapshot");
            finishTimer(magic);
            spell.castSpell(world, 1, player, CastSource.SPELLBOOK, false);
            spell.onServerCastComplete(world, 1, player, magic, false);
            require(portals.size() == 1, "native first entity spawned once");
            PortalEntity first = portals.getFirst();
            require(((PortalSizeCarrier) first).arcanum$isTunedPortal() && ((PortalSizeCarrier) first).arcanum$getPortalSize() == 2f,
                    "first entity receives book size");
            require(Math.abs(first.getBbWidth() - 1.6f) < .0001f && first.getBbHeight() == 4f, "physical box scales with opening");
            require(magic.getMana() == 1000 - baseMana, "native first debit retained");

            // Changing the book between placements cannot create a differently sized second opening.
            book.set(ArcanumTuningComponents.SPELL_TUNING.get(), tuning.withSpell(TuningCatalog.NATIVE_PORTAL_ID,
                    new SpellParameters(Map.of("size", 3.0))));
            player.setYRot(180);
            require(spell.attemptInitiateCast(ItemStack.EMPTY, 1, world, player, CastSource.SPELLBOOK, false, "spellbook"), "second native recast initiates");
            require(PortalCastBridge.prepared(player) == null, "recast does not read changed book tuning");
            finishTimer(magic);
            spell.castSpell(world, 1, player, CastSource.SPELLBOOK, false);
            spell.onServerCastComplete(world, 1, player, magic, false);
            require(portals.size() == 2 && ((PortalSizeCarrier) portals.getLast()).arcanum$getPortalSize() == 2f,
                    "second opening inherits frozen first size");
            require(magic.getMana() == 1000 - baseMana, "native recast has no second mana debit");
            PortalEntity second = portals.getLast();
            PortalData pair = PortalManager.INSTANCE.getPortalData(first);
            LogUtils.getLogger().info("ARCANUM_PORTAL_PAIR_DIAGNOSTIC samePair={} firstConnected={} secondConnected={} firstLookup={} secondLookup={} pos1={} pos2={}",
                    pair == PortalManager.INSTANCE.getPortalData(second), first.getPortalConnected(), second.getPortalConnected(),
                    world.getEntity(first.getUUID()) == first, world.getEntity(second.getUUID()) == second,
                    pair == null ? null : pair.globalPos1, pair == null ? null : pair.globalPos2);
            require(pair == PortalManager.INSTANCE.getPortalData(second) && first.getPortalConnected() && second.getPortalConnected(),
                    "native pairing and connection remain intact");

            PortalData restoredPair = new PortalData();
            restoredPair.deserializeNBT(world.registryAccess(), pair.serializeNBT(world.registryAccess()));
            require(((PortalSizeCarrier) restoredPair).arcanum$getPortalSize() == 2f
                    && restoredPair.portalEntityId1.equals(pair.portalEntityId1) && restoredPair.portalEntityId2.equals(pair.portalEntityId2),
                    "pair NBT keeps size and both identities");
            CompoundTag entityNbt = new CompoundTag();
            first.saveWithoutId(entityNbt);
            PortalEntity restoredEntity = new PortalEntity(EntityRegistry.PORTAL.get(), world);
            restoredEntity.load(entityNbt);
            require(((PortalSizeCarrier) restoredEntity).arcanum$getPortalSize() == 2f && restoredEntity.getBbHeight() == 4f,
                    "entity NBT restores dimensions");
            PortalEntity synchronizedEntity = new PortalEntity(EntityRegistry.PORTAL.get(), world);
            synchronizedEntity.getEntityData().assignValues(first.getEntityData().getNonDefaultValues());
            require(((PortalSizeCarrier) synchronizedEntity).arcanum$getPortalSize() == 2f && synchronizedEntity.getBbHeight() == 4f,
                    "spawn data refreshes replica dimensions");

            // The subject lies beyond the original 2-block height but inside the enlarged opening.
            Pig subject = new Pig(EntityType.PIG, world);
            subject.setPos(first.getX(), first.getY() + 2.5, first.getZ());
            subjects.add(subject);
            world.getChunkAt(subject.blockPosition());
            require(world.addFreshEntity(subject), "teleport subject spawns");
            AABB nativeBox = new AABB(first.getX() - .4, first.getY(), first.getZ() - .4,
                    first.getX() + .4, first.getY() + 2, first.getZ() + .4);
            require(!nativeBox.intersects(subject.getBoundingBox()) && first.getBoundingBox().intersects(subject.getBoundingBox()),
                    "subject enters only the enlarged detection area");
            first.checkForEntitiesToTeleport();
            // The installed Sable compatibility addon adds its native half-block clearance.
            double destinationClearance = net.neoforged.fml.ModList.get().isLoaded("ironssablecompat") ? .5 : 0;
            require(Math.abs(subject.getX() - pair.globalPos2.pos().x) < .0001
                    && Math.abs(subject.getZ() - pair.globalPos2.pos().z) < .0001
                    && Math.abs(subject.getY() - pair.globalPos2.pos().y - 2.6 - destinationClearance) < .0001,
                    "enlarged area actually teleports and preserves native vertical offset");

            PortalData ordinaryPair = new PortalData();
            ordinaryPair.setPortalDuration(20);
            PortalEntity ordinary = new PortalEntity(world, ordinaryPair);
            require(!((PortalSizeCarrier) ordinary).arcanum$isTunedPortal() && ordinary.getBbWidth() == .8f && ordinary.getBbHeight() == 2f,
                    "untagged native portals retain dimensions");
            PortalManager.INSTANCE.removePortalData(ordinary.getUUID());
            LogUtils.getLogger().info("ARCANUM_PORTAL_PROBE PASS size=2.0 nativeMana={} secondMana=0 pairFrozen=true persistence=true sync=true enlargedTeleport=true visual=false", baseMana);
        } finally {
            NeoForge.EVENT_BUS.unregister(join);
            subjects.forEach(Pig::discard);
            portals.forEach(PortalEntity::discard);
            TuningService.clearPlayer(player.getUUID());
            world.setBlock(firstTarget, firstOriginal, 3);
            world.setBlock(secondTarget, secondOriginal, 3);
        }
    }
    private static void finishTimer(MagicData magic) { while (magic.getCastDurationRemaining() > 0) magic.handleCastDuration(); }
    private static void require(boolean condition, String message) { if (!condition) throw new IllegalStateException("Portal probe: " + message); }
    private PortalRuntimeProbe() { }
}
