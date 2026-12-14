package dev.arcanum.irons.tuning;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.arcanum.irons.item.ArcanumItems;
import dev.arcanum.irons.manacolor.ManaCastColorCarrier;
import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.ManaColorProfileStore;
import dev.arcanum.irons.manacolor.FireballManaColorEligibility;
import dev.arcanum.irons.nativefireball.NativeFireballTuningCarrier;
import io.redspace.ironsspellbooks.api.events.ChangeManaEvent;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.util.Utils;
import io.redspace.ironsspellbooks.entity.spells.fireball.MagicFireball;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.api.spells.SpellData;
import io.redspace.ironsspellbooks.capabilities.magic.SpellContainer;
import io.redspace.ironsspellbooks.registries.ComponentRegistry;
import io.redspace.ironsspellbooks.registries.EntityRegistry;
import io.netty.buffer.Unpooled;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** Opt-in isolated-server assertions. Does not run in ordinary profiles or imply visual gameplay QA. */
public final class NativeBookRuntimeProbe {
    private static int assertions;
    public static void run(ServerLevel world) {
        assertions = 0;
        FakePlayer player = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "ArcanumProbe"));
        var position = world.getSharedSpawnPos().above(20);
        world.getChunkAt(position);
        player.setPos(position.getX() + .5, position.getY(), position.getZ() + .5);
        player.getAttribute(AttributeRegistry.MAX_MANA).setBaseValue(2000);
        MagicData magic = MagicData.getPlayerMagicData(player);
        magic.setServerPlayer(player);
        var nativeSpell = SpellRegistry.FIREBALL_SPELL.get();
        ItemStack equipped = ArcanumItems.pilotGrimoire();
        ItemStack held = ArcanumItems.pilotGrimoire();
        require(ISpellContainer.get(held).getSpellAtIndex(0).getSpell() == nativeSpell, "starter is native Fireball");
        var tuned = TuningService.initializeBook(held).withSpell(TuningCatalog.NATIVE_FIREBALL_ID,
                new SpellParameters(Map.of("size", 2.0, "speed", 1.5, "range", .5)));
        held.set(ArcanumTuningComponents.SPELL_TUNING.get(), tuned);
        Utils.setPlayerSpellbookStack(player, equipped);
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        require(TuningService.editorBook(player) == held && Utils.getPlayerSpellbookStack(player) == equipped,
                "held and equipped books are distinguishable");
        require(TuningBookEquipment.equip(player, held), "explicit Curios equip succeeds");
        require(Utils.getPlayerSpellbookStack(player) == held && player.getMainHandItem() == equipped,
                "both exact books preserved after swap");

        List<MagicFireball> spawned = new ArrayList<>();
        int[] events = {0}, debits = {0};
        boolean[] cancelDebit = {false}, reenter = {true};
        Consumer<EntityJoinLevelEvent> join = e -> {
            if (e.getEntity() instanceof MagicFireball fireball && fireball.getOwner() == player) spawned.add(fireball);
        };
        Consumer<SpellOnCastEvent> cast = e -> {
            if (e.getEntity() != player) return;
            events[0]++;
            if (reenter[0]) nativeSpell.onCast(world, 1, player, CastSource.SCROLL, magic);
        };
        Consumer<ChangeManaEvent> mana = e -> {
            if (e.getEntity() == player && e.getNewMana() < e.getOldMana()) {
                debits[0]++;
                if (cancelDebit[0]) e.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(join);
        NeoForge.EVENT_BUS.addListener(cast);
        NeoForge.EVENT_BUS.addListener(mana);
        try {
            magic.setMana(1000);
            int base = nativeSpell.getManaCost(1);
            int quoted = TuningCatalog.quote(TuningCatalog.NATIVE_FIREBALL_ID, base, tuned.getSpell(TuningCatalog.NATIVE_FIREBALL_ID));
            require(quoted == base * 2, "quote matches tuned formula");
            require(nativeSpell.attemptInitiateCast(ItemStack.EMPTY, 1, world, player, CastSource.SPELLBOOK, false, "spellbook"),
                    "native book initiation succeeds");
            require(TuningService.currentCast(player).bookId().equals(tuned.bookId()), "cast uses edited/equipped book UUID");
            finishTimer(magic);
            nativeSpell.castSpell(world, 1, player, CastSource.SPELLBOOK, false);
            require(events[0] == 1 && debits[0] == 1 && spawned.size() == 1, "one event/debit/projectile; reentry harmless");
            require(magic.getMana() == 1000 - quoted, "displayed quote equals actual debit");
            MagicFireball projectile = spawned.getFirst();
            var carrier = (NativeFireballTuningCarrier) projectile;
            require(carrier.arcanum$isTunedFireball() && carrier.arcanum$getSizeMultiplier() == 2f
                    && carrier.arcanum$getSpeedMultiplier() == 1.5f && carrier.arcanum$getRangeMultiplier() == .5f,
                    "native entity received all three parameters");
            require(Math.abs(projectile.getSpeed() - 1.725f) < .0001f && projectile.getBbWidth() == 2f,
                    "native physical speed and dimensions changed");
            require(((ManaCastColorCarrier) projectile).arcanum$getManaCastColor().orElseThrow().casterId().equals(player.getUUID()),
                    "native book RGB snapshot belongs to caster");
            require(FireballManaColorEligibility.snapshot(projectile).isPresent(), "native book passes fire art eligibility");
            nativeSpell.onServerCastComplete(world, 1, player, magic, false);

            magic.setMana(quoted - 1);
            require(!nativeSpell.attemptInitiateCast(ItemStack.EMPTY, 1, world, player, CastSource.SPELLBOOK, false, "spellbook"),
                    "insufficient tuned mana fails at initiation");
            require(TuningService.currentCast(player) == null, "rejected initiation releases snapshot");

            magic.setMana(1000);
            cancelDebit[0] = true;
            int debitBaseline = debits[0]; // The insufficient-mana setup above also posts ChangeManaEvent.
            require(nativeSpell.attemptInitiateCast(ItemStack.EMPTY, 1, world, player, CastSource.SPELLBOOK, false, "spellbook"), "cancel-payment setup");
            finishTimer(magic);
            nativeSpell.castSpell(world, 1, player, CastSource.SPELLBOOK, false);
            require(magic.getMana() == 1000 && spawned.size() == 1 && debits[0] == debitBaseline + 1,
                    "cancelled native ChangeManaEvent grants no free projectile");
            nativeSpell.onServerCastComplete(world, 1, player, magic, false);
            cancelDebit[0] = false;
            reenter[0] = false;

            // Exercises the original scroll cast method; item consumption/UI remain a separate client check.
            nativeSpell.castSpell(world, 1, player, CastSource.SCROLL, false);
            require(spawned.size() == 2 && magic.getMana() == 1000, "scroll method retains native no-mana behavior");
            require(!((NativeFireballTuningCarrier) spawned.getLast()).arcanum$isTunedFireball(), "scroll ignores book tuning");
            require(((ManaCastColorCarrier) spawned.getLast()).arcanum$getManaCastColor().isPresent(), "scroll has personal RGB");
            require(FireballManaColorEligibility.snapshot(spawned.getLast()).isPresent(), "native scroll passes fire art eligibility");

            verifyLegacyFireballMigration(world, player, magic);
            verifyNativeColorIsolation(world, player, spawned.getFirst());
            LogUtils.getLogger().info("ARCANUM_NATIVE_BOOK_PROBE PASS quote={} debit={} assertions={} visual=false", quoted, quoted, assertions);
        } finally {
            NeoForge.EVENT_BUS.unregister(join);
            NeoForge.EVENT_BUS.unregister(cast);
            NeoForge.EVENT_BUS.unregister(mana);
            spawned.forEach(MagicFireball::discard);
            TuningService.clearPlayer(player.getUUID());
        }
    }

    /** Uses actual item-component and native container codecs, not a fabricated retired spell class. */
    private static void verifyLegacyFireballMigration(ServerLevel world, FakePlayer player, MagicData magic) {
        var nativeSpell = SpellRegistry.FIREBALL_SPELL.get();
        require(!SpellRegistry.REGISTRY.containsKey(LegacyFireballMigration.LEGACY_ID), "own Fireball is not registered");
        require(!BuiltInRegistries.ENTITY_TYPE.containsKey(ResourceLocation.fromNamespaceAndPath("arcanum", "fireball_projectile")),
                "own Fireball projectile is not registered");
        require(SpellRegistry.getSpell(LegacyFireballMigration.LEGACY_ID) == nativeSpell
                && SpellRegistry.getSpell(LegacyFireballMigration.LEGACY_ID.toString()) == nativeSpell,
                "both legacy lookup readers resolve native Fireball");
        var ops = world.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        ItemStack template = ArcanumItems.pilotGrimoire();
        int level = Math.min(2, nativeSpell.getMaxLevel());
        CompoundTag savedBook = (CompoundTag) ItemStack.CODEC.encodeStart(ops, template).getOrThrow();
        CompoundTag components = savedBook.getCompound("components");
        CompoundTag rawContainer = components.getCompound(ComponentRegistry.SPELL_CONTAINER.getId().toString());
        CompoundTag rawSlot = rawContainer.getList("data", Tag.TAG_COMPOUND).getCompound(0);
        rawSlot.putString("id", LegacyFireballMigration.LEGACY_ID.toString());
        rawSlot.putInt("level", level);
        rawSlot.putBoolean("locked", true);
        UUID bookId = UUID.randomUUID();
        CompoundTag rawTuning = new CompoundTag();
        rawTuning.putInt("schemaVersion", BookSpellTuning.CURRENT_SCHEMA);
        rawTuning.putUUID("bookId", bookId);
        rawTuning.putInt("revision", 17);
        CompoundTag savedParameters = new CompoundTag();
        var legacyParameters = new SpellParameters(Map.of("size", 2.0, "speed", 1.5, "range", .5));
        savedParameters.put(LegacyFireballMigration.LEGACY_ID.toString(),
                SpellParameters.CODEC.encodeStart(NbtOps.INSTANCE, legacyParameters).getOrThrow());
        rawTuning.put("spells", savedParameters);
        components.put(ArcanumTuningComponents.SPELL_TUNING.getId().toString(), rawTuning);

        ItemStack migrated = ItemStack.CODEC.parse(ops, savedBook).getOrThrow();
        var container = ISpellContainer.get(migrated);
        var data = container.getSpellAtIndex(0);
        require(data.getSpell() == nativeSpell && data.getLevel() == level && data.isLocked(),
                "saved item decodes legacy ID to native while preserving level/slot/lock");
        require(container.getMaxSpellCount() == 8 && container.isSpellWheel() && container.mustEquip(),
                "migration preserves native container flags");
        var tuning = migrated.get(ArcanumTuningComponents.SPELL_TUNING.get());
        require(tuning.bookId().equals(bookId) && tuning.revision() == 17
                && tuning.getSpell(LegacyFireballMigration.NATIVE_ID).equals(legacyParameters)
                && !tuning.spells().containsKey(LegacyFireballMigration.LEGACY_ID),
                "saved item migrates exact tuning and preserves book identity/revision");
        CompoundTag roundTrip = (CompoundTag) ItemStack.CODEC.encodeStart(ops, migrated).getOrThrow();
        String persistedId = roundTrip.getCompound("components")
                .getCompound(ComponentRegistry.SPELL_CONTAINER.getId().toString())
                .getList("data", Tag.TAG_COMPOUND).getCompound(0).getString("id");
        require(LegacyFireballMigration.NATIVE_ID.toString().equals(persistedId), "re-saving writes only native spell ID");
        require(!LegacyStarterBookMigration.upgrade(migrated), "already decoded migration is idempotent");

        // Both original slot records survive an ambiguous book; neither level/lock is discarded.
        CompoundTag duplicateContainer = rawContainer.copy();
        CompoundTag secondSlot = rawSlot.copy();
        secondSlot.putString("id", LegacyFireballMigration.NATIVE_ID.toString());
        secondSlot.putInt("index", 3);
        secondSlot.putInt("level", 1);
        secondSlot.putBoolean("locked", false);
        duplicateContainer.getList("data", Tag.TAG_COMPOUND).add(secondSlot);
        var duplicates = SpellContainer.CODEC.parse(NbtOps.INSTANCE, duplicateContainer).getOrThrow();
        require(duplicates.getActiveSpellCount() == 2
                && duplicates.getSpellAtIndex(0).getSpell() == nativeSpell
                && duplicates.getSpellAtIndex(3).getSpell() == nativeSpell
                && duplicates.getSpellAtIndex(0).getLevel() == level
                && duplicates.getSpellAtIndex(3).getLevel() == 1
                && duplicates.getSpellAtIndex(0).isLocked() && !duplicates.getSpellAtIndex(3).isLocked(),
                "old/native conflict preserves both native slots and all original metadata");
        ISpellContainer.set(migrated, duplicates);
        require(TuningSpellAccess.resolve(player, migrated, LegacyFireballMigration.NATIVE_ID).getLevel() == level,
                "duplicate page access resolves the highest retained base level");
        require(TuningSpellAccess.resolve(player, migrated, LegacyFireballMigration.NATIVE_ID,
                nativeSpell.getLevelFor(1, player)).getLevel() == 1,
                "lower-level duplicate remains authorized for its native effective level");
        require(TuningSpellAccess.resolve(player, migrated, LegacyFireballMigration.NATIVE_ID, Integer.MAX_VALUE) == null,
                "unavailable effective level cannot borrow another slot's authorization");
        ISpellContainer.set(migrated, container);
        var wire = new FriendlyByteBuf(Unpooled.buffer());
        try {
            wire.writeResourceLocation(LegacyFireballMigration.LEGACY_ID);
            wire.writeInt(level);
            wire.writeBoolean(true);
            var networked = SpellData.readFromBuffer(wire);
            require(networked.getSpell() == nativeSpell && networked.getLevel() == level && networked.isLocked(),
                    "old native network SpellData also migrates before registry lookup");
        } finally { wire.release(); }

        // Prove a migrated real book reaches the existing native payment/snapshot/effect pipeline.
        Utils.setPlayerSpellbookStack(player, migrated);
        TuningService.clearPlayer(player.getUUID());
        List<MagicFireball> spawned = new ArrayList<>();
        Consumer<EntityJoinLevelEvent> join = event -> {
            if (event.getEntity() instanceof MagicFireball fireball && fireball.getOwner() == player) spawned.add(fireball);
        };
        NeoForge.EVENT_BUS.addListener(join);
        try {
            magic.setMana(1000);
            int quoted = TuningCatalog.quote(LegacyFireballMigration.NATIVE_ID, nativeSpell.getManaCost(level), legacyParameters);
            require(nativeSpell.attemptInitiateCast(ItemStack.EMPTY, level, world, player, CastSource.SPELLBOOK, false, "spellbook"),
                    "migrated book starts native cast");
            require(TuningService.currentCast(player).bookId().equals(bookId)
                    && TuningService.currentCast(player).parameters().equals(legacyParameters),
                    "migrated book cast snapshot retains tuning and physical book identity");
            finishTimer(magic);
            nativeSpell.castSpell(world, level, player, CastSource.SPELLBOOK, false);
            require(spawned.size() == 1 && magic.getMana() == 1000 - quoted, "migrated book creates one native paid effect");
            var carrier = (NativeFireballTuningCarrier) spawned.getFirst();
            require(carrier.arcanum$getSizeMultiplier() == 2f && carrier.arcanum$getSpeedMultiplier() == 1.5f
                    && carrier.arcanum$getRangeMultiplier() == .5f, "migrated settings reach native entity backend");
            nativeSpell.onServerCastComplete(world, level, player, magic, false);

            ISpellContainer.set(migrated, duplicates);
            magic.setMana(1000);
            int lowerQuote = TuningCatalog.quote(LegacyFireballMigration.NATIVE_ID, nativeSpell.getManaCost(1), legacyParameters);
            require(nativeSpell.attemptInitiateCast(ItemStack.EMPTY, 1, world, player, CastSource.SPELLBOOK, false, "spellbook"),
                    "lower-level preserved conflict slot starts a valid native cast");
            finishTimer(magic);
            nativeSpell.castSpell(world, 1, player, CastSource.SPELLBOOK, false);
            require(spawned.size() == 2 && magic.getMana() == 1000 - lowerQuote,
                    "conflicting lower-level slot creates one effect at its own native quoted cost");
            nativeSpell.onServerCastComplete(world, 1, player, magic, false);
        } finally {
            NeoForge.EVENT_BUS.unregister(join);
            spawned.forEach(MagicFireball::discard);
            TuningService.clearPlayer(player.getUUID());
        }
    }

    private static void verifyNativeColorIsolation(ServerLevel world, FakePlayer player, MagicFireball projectile) {
        var carrier = (ManaCastColorCarrier) projectile;
        ManaCastColor color = carrier.arcanum$getManaCastColor().orElseThrow();
        require(color.casterId().equals(player.getUUID())
                && color.rgb() == ManaColorProfileStore.get(world.getServer()).colorFor(player.getUUID()).orElseThrow(),
                "native Fireball captures authoritative caster RGB");
        var replica = new MagicFireball(EntityRegistry.MAGIC_FIREBALL.get(), world);
        replica.getEntityData().assignValues(projectile.getEntityData().getNonDefaultValues());
        require(((ManaCastColorCarrier) replica).arcanum$getManaCastColor().orElseThrow().equals(color),
                "native synchronized entity data retains caster and RGB");
        CompoundTag saved = projectile.saveWithoutId(new CompoundTag());
        replica.load(saved);
        require(((ManaCastColorCarrier) replica).arcanum$getManaCastColor().orElseThrow().equals(color),
                "native NBT retains immutable cast color");
        var mob = EntityType.COW.create(world);
        var uncolored = new MagicFireball(world, mob);
        require(((ManaCastColorCarrier) uncolored).arcanum$getManaCastColor().isEmpty()
                && FireballManaColorEligibility.snapshot(uncolored).isEmpty(), "mob-owned native Fireball retains original art");
        ((ManaCastColorCarrier) uncolored).arcanum$setManaCastColor(color);
        require(FireballManaColorEligibility.snapshot(uncolored).isEmpty(), "owner mismatch rejects another caster's color");
        require(FireballManaColorEligibility.snapshot(EntityType.ARROW.create(world)).isEmpty(), "unrelated projectile retains original art");
    }
    private static void finishTimer(MagicData magic) { while (magic.getCastDurationRemaining() > 0) magic.handleCastDuration(); }
    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException("Native book probe: " + message);
        assertions++;
    }
    private NativeBookRuntimeProbe() { }
}
