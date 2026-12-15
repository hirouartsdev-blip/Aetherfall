package dev.arcanum.irons.tuning;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.arcanum.irons.item.ArcanumItems;
import dev.arcanum.irons.manacolor.ManaCastColorCarrier;
import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.ManaColorProfileStore;
import dev.arcanum.irons.manacolor.FireballManaColorEligibility;
import dev.arcanum.irons.nativefireball.NativeFireballTuningCarrier;
import dev.arcanum.irons.spells.ArcanumSpellRegistry;
import dev.arcanum.irons.spells.ArcanumEntities;
import dev.arcanum.irons.spells.ArcanumFireballEntity;
import io.redspace.ironsspellbooks.api.events.ChangeManaEvent;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.util.Utils;
import io.redspace.ironsspellbooks.entity.spells.fireball.MagicFireball;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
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

            ItemStack legacy = ArcanumItems.pilotGrimoire();
            var oldSlots = ISpellContainer.get(legacy).mutableCopy();
            int legacyLevel = Math.min(2, nativeSpell.getMaxLevel());
            require(oldSlots.removeSpellAtIndex(0) && oldSlots.addSpellAtIndex(ArcanumSpellRegistry.FIREBALL.get(), legacyLevel, 0, true),
                    "legacy starter setup");
            ISpellContainer.set(legacy, oldSlots.toImmutable());
            require(LegacyStarterBookMigration.upgrade(legacy), "legacy starter upgrades in-place, oldId="
                    + ISpellContainer.get(legacy).getSpellAtIndex(0).getSpell().getSpellResource()
                    + " nativeMaxLevel=" + nativeSpell.getMaxLevel());
            require(ISpellContainer.get(legacy).getSpellAtIndex(0).getSpell() == nativeSpell
                    && ISpellContainer.get(legacy).getSpellAtIndex(0).getLevel() == legacyLevel
                    && ISpellContainer.get(legacy).getSpellAtIndex(0).isLocked(), "migration preserves level/slot/lock");
            require(!LegacyStarterBookMigration.upgrade(legacy), "migration idempotent");
            verifyOwnBookColor(world, player, magic);
            LogUtils.getLogger().info("ARCANUM_NATIVE_BOOK_PROBE PASS quote={} debit={} assertions={} visual=false", quoted, quoted, assertions);
        } finally {
            NeoForge.EVENT_BUS.unregister(join);
            NeoForge.EVENT_BUS.unregister(cast);
            NeoForge.EVENT_BUS.unregister(mana);
            spawned.forEach(MagicFireball::discard);
            TuningService.clearPlayer(player.getUUID());
        }
    }

    /** Exercises the legacy own spell still present in old books; visual client rendering remains separate QA. */
    private static void verifyOwnBookColor(ServerLevel world, FakePlayer player, MagicData magic) {
        var ownSpell = ArcanumSpellRegistry.FIREBALL.get();
        ItemStack ownBook = ArcanumItems.pilotGrimoire();
        var slots = ISpellContainer.get(ownBook).mutableCopy();
        require(slots.removeSpellAtIndex(0) && slots.addSpellAtIndex(ownSpell, 1, 0, true), "own book setup");
        ISpellContainer.set(ownBook, slots.toImmutable());
        TuningService.initializeBook(ownBook);
        Utils.setPlayerSpellbookStack(player, ownBook);
        List<ArcanumFireballEntity> spawned = new ArrayList<>();
        Consumer<EntityJoinLevelEvent> join = event -> {
            if (event.getEntity() instanceof ArcanumFireballEntity fireball && fireball.getOwner() == player) spawned.add(fireball);
        };
        NeoForge.EVENT_BUS.addListener(join);
        try {
            magic.setMana(1000);
            require(ownSpell.attemptInitiateCast(ItemStack.EMPTY, 1, world, player, CastSource.SPELLBOOK, false, "spellbook"),
                    "legacy own book initiation succeeds");
            finishTimer(magic);
            ownSpell.castSpell(world, 1, player, CastSource.SPELLBOOK, false);
            require(spawned.size() == 1, "own book creates exactly one own projectile");
            ArcanumFireballEntity projectile = spawned.getFirst();
            ManaCastColor color = projectile.arcanum$getManaCastColor().orElseThrow();
            require(color.casterId().equals(player.getUUID())
                    && color.rgb() == ManaColorProfileStore.get(world.getServer()).colorFor(player.getUUID()).orElseThrow(),
                    "own book captured authoritative caster RGB");
            require(FireballManaColorEligibility.snapshot(projectile).orElseThrow().equals(color),
                    "own book passes renderer/trail/impact eligibility");
            var replica = new ArcanumFireballEntity(ArcanumEntities.FIREBALL.get(), world);
            replica.getEntityData().assignValues(projectile.getEntityData().getNonDefaultValues());
            require(replica.arcanum$getManaCastColor().orElseThrow().equals(color), "own spawn entity data carries RGB and caster UUID");
            CompoundTag saved = projectile.saveWithoutId(new CompoundTag());
            replica.load(saved);
            require(replica.arcanum$getManaCastColor().orElseThrow().equals(color), "own NBT round trip retains exact color snapshot");
            saved.getCompound("ArcanumManaCastColor").putInt("rgb", -1);
            replica.load(saved);
            require(replica.arcanum$getManaCastColor().isEmpty(), "malformed own saved RGB safely falls back");
            ownSpell.onServerCastComplete(world, 1, player, magic, false);

            var mob = EntityType.COW.create(world);
            var uncolored = new ArcanumFireballEntity(ArcanumEntities.FIREBALL.get(), world);
            uncolored.configure(mob, 1, 1, 1, 1, 1);
            require(uncolored.arcanum$getManaCastColor().isEmpty() && FireballManaColorEligibility.snapshot(uncolored).isEmpty(),
                    "mob-owned own Fireball retains original art without inventing a player color");
            uncolored.arcanum$setManaCastColor(color);
            require(FireballManaColorEligibility.snapshot(uncolored).isEmpty(), "owner mismatch rejects another caster's color");
            require(FireballManaColorEligibility.snapshot(EntityType.ARROW.create(world)).isEmpty(), "unrelated projectile retains original art");
        } finally {
            NeoForge.EVENT_BUS.unregister(join);
            spawned.forEach(ArcanumFireballEntity::discard);
            TuningService.clearPlayer(player.getUUID());
        }
    }
    private static void finishTimer(MagicData magic) { while (magic.getCastDurationRemaining() > 0) magic.handleCastDuration(); }
    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException("Native book probe: " + message);
        assertions++;
    }
    private NativeBookRuntimeProbe() { }
}
