package dev.minezinho.ward.smoke;

import com.mojang.authlib.GameProfile;
import dev.minezinho.ward.WardBlocks;
import dev.minezinho.ward.WardRecord;
import dev.minezinho.ward.WardService;
import dev.minezinho.ward.WardTotemBlock;
import dev.minezinho.ward.WardTotemBlockEntity;
import dev.minezinho.ward.spell.DonorManaColor;
import dev.minezinho.ward.spell.WardMana;
import dev.minezinho.ward.spell.WardSpells;
import dev.minezinho.ward.spell.ManaTransferHold;
import dev.minezinho.ward.spell.ManaTransferSpell;
import dev.minezinho.ward.spell.mixin.ManaDataAccessor;
import io.redspace.ironsspellbooks.api.events.ChangeManaEvent;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.registries.ItemRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.Consumer;

/** Opt-in isolated-server checks with real transformed Iron mana and NeoForge's standard fake connection. */
public final class ManaSmokeChecks {
    private static int assertions;
    public static int run(ServerLevel level) throws Exception {
        assertions = 0;
        long originalGameTime = level.getGameTime();
        BlockPos base = new BlockPos(0, 200, 0);
        level.getChunkAt(base);
        level.getChunkAt(base.offset(0, 0, -4));
        BlockState[] original = new BlockState[3];
        for (int i = 0; i < original.length; i++) original[i] = level.getBlockState(base.above(i));
        FakePlayer donor = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "WardManaDonor"));
        FakePlayer recipient = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "WardManaReceiver"));
        donor.setPos(.5, 200, -3.5); donor.setYRot(0); donor.setXRot(0);
        recipient.setPos(2.5, 200, -3.5);
        donor.getAttribute(AttributeRegistry.MAX_MANA).setBaseValue(500);
        recipient.getAttribute(AttributeRegistry.MAX_MANA).setBaseValue(100);
        MagicData send = MagicData.getPlayerMagicData(donor), receive = MagicData.getPlayerMagicData(recipient);
        send.setServerPlayer(donor); receive.setServerPlayer(recipient);
        require(send instanceof ManaDataAccessor && receive instanceof ManaDataAccessor, "real Iron MagicData is transformed by the accessor");
        int[] mode = {0}, debits = {0}, credits = {0}, nativeEvents = {0};
        float[] nested = {-1};
        Consumer<ChangeManaEvent> manaListener = event -> {
            if (event.getEntity() == donor && event.getNewMana() < event.getOldMana()) {
                debits[0]++;
                if (mode[0] == 1) event.setCanceled(true);
                if (mode[0] == 2) event.setNewMana(event.getNewMana() + 1);
                if (mode[0] == 5) nested[0] = WardMana.transfer(donor, recipient, 20);
            }
            if (event.getEntity() == recipient && event.getNewMana() > event.getOldMana()) {
                credits[0]++;
                if (mode[0] == 3) event.setCanceled(true);
                if (mode[0] == 4) event.setNewMana(event.getNewMana() + 1);
            }
        };
        Consumer<SpellOnCastEvent> castListener = event -> {
            if (event.getEntity() != donor || !event.getSpellId().equals("arcane_ward:mana_transfer")) return;
            nativeEvents[0]++;
            if (mode[0] == 6) event.setManaCost(-100);
        };
        NeoForge.EVENT_BUS.addListener(manaListener);
        NeoForge.EVENT_BUS.addListener(castListener);
        try {
            for (int i = 0; i < WardTotemBlock.HEIGHT; i++) level.setBlock(base.above(i), WardBlocks.TOTEM.get().defaultBlockState().setValue(WardTotemBlock.PART, i), 3);
            WardRecord ward = new WardRecord(base, donor.getUUID(), donor.getGameProfile().getName());
            ward.radius(8);
            WardService.get(level).put(ward);
            var spell = WardSpells.MANA_TRANSFER.get();
            require(SpellRegistry.getSpell("arcane_ward:mana_transfer") == spell, "mana transfer is in the native Iron registry");
            require(spell.getManaCost(1) == 0, "transfer has zero native fee and no mana-cost multiplier");
            require(spell.getMaxLevel() == 1 && !spell.requiresLearning(), "sharing is a simple level-one spell with no future skill-tree gate yet");

            raw(send, 100); raw(receive, 0);
            float deposited = WardMana.deposit(donor, base.above(1), 20);
            require(deposited == 20, "totem child position accepts the actual 20-mana deposit");
            require(send.getMana() == 80, "totem deposit debits exactly 20 from real Iron mana");
            require(ward.mana() > 19.9 && ward.mana() <= 20, "totem reserve receives the debit with only normal elapsed drain");
            require(debits[0] == 1, "deposit posts exactly one native debit event");
            BlockState powered = level.getBlockState(base);
            require(powered.getValue(WardTotemBlock.POWERED) && powered.getLightEmission() == 12,
                    "successful deposit activates the real base block and its level-12 vanilla light");
            require(level.getBlockEntity(base) instanceof WardTotemBlockEntity entity && entity.isPowered(),
                    "successful deposit synchronizes the real block entity's powered state");
            WardTotemBlockEntity crystal = (WardTotemBlockEntity) level.getBlockEntity(base);
            crystal.setPowered(false);
            require(!crystal.isPowered() && !level.getBlockState(base).getValue(WardTotemBlock.POWERED)
                    && level.getBlockState(base).getLightEmission() == 0, "inactive crystal emits no vanilla light");
            crystal.setPowered(true);
            require(crystal.isPowered() && level.getBlockState(base).getValue(WardTotemBlock.POWERED)
                    && level.getBlockState(base).getLightEmission() == 12, "reactivated crystal restores level-12 vanilla light");

            raw(send, 100); raw(receive, 95);
            float transferred = WardMana.transfer(donor, recipient, 20);
            require(transferred == 5, "player capacity accepts only the missing five mana");
            require(send.getMana() == 95 && receive.getMana() == 100, "real player balances conserve the five-mana capped transfer");
            require(credits[0] == 1, "player transfer posts one native credit event");
            require(WardMana.transfer(donor, recipient, 20) == 0 && send.getMana() == 95, "full player does not drain donor");
            require(WardMana.transfer(donor, donor, 20) == 0, "self-transfer is rejected");

            for (int rejected = 1; rejected <= 4; rejected++) {
                raw(send, 100); raw(receive, 0); mode[0] = rejected;
                require(WardMana.transfer(donor, recipient, 20) == 0, "native canceled/modified event rejects transaction mode " + rejected);
                require(send.getMana() == 100 && receive.getMana() == 0, "canceled/modified transaction changes neither balance mode " + rejected);
            }
            raw(send, 100); raw(receive, 0); mode[0] = 5;
            require(WardMana.transfer(donor, recipient, 20) == 20, "outer approved transaction completes");
            require(nested[0] == 0, "native-event reentrant transfer cannot duplicate credit");
            require(send.getMana() == 80 && receive.getMana() == 20, "only one transaction changed real balances");

            mode[0] = 0; raw(send, 100); raw(receive, .1f);
            WardMana.transfer(donor, recipient, 20);
            require((double) send.getMana() + receive.getMana() <= 100d + .1f, "real fractional Iron balances never create mana");
            require(100d - send.getMana() - ((double) receive.getMana() - .1f) < Math.ulp(receive.getMana()), "real fractional loss is less than one recipient ULP");

            raw(send, 100); mode[0] = 1;
            require(WardMana.deposit(donor, base, 20) == 0 && send.getMana() == 100, "canceled native debit cannot fund a ward");
            mode[0] = 0;
            donor.setPos(.5, 200, -30);
            require(WardMana.deposit(donor, base, 20) == 0, "remote deposit rejected");
            donor.setPos(.5, 200, -3.5);
            BlockPos wall = base.offset(0, 1, -2);
            BlockState oldWall = level.getBlockState(wall);
            level.setBlock(wall, Blocks.STONE.defaultBlockState(), 3);
            try { require(WardMana.deposit(donor, base, 20) == 0, "deposit through an opaque wall rejected"); }
            finally { level.setBlock(wall, oldWall, 3); }

            // Exercise native held dispatch with a real Iron book and real input leases.
            // The isolated clock advances only for cadence checks and is restored in finally.
            raw(send, 100);
            spell.castSpell(level, 1, donor, CastSource.SCROLL, false);
            require(send.getMana() == 100 && nativeEvents[0] == 0, "an inactive or forged native pulse cannot debit mana");
            spell.onCast(level, 1, donor, CastSource.SCROLL, send);
            require(send.getMana() == 100, "direct effect calls cannot bypass the live held channel");
            ItemStack book = new ItemStack(ItemRegistry.WIMPY_SPELL_BOOK.get());
            var pages = ISpellContainer.create(1, true, true).mutableCopy();
            pages.addSpellAtIndex(spell, 1, 0, true);
            ISpellContainer.set(book, pages.toImmutable());
            donor.setItemInHand(InteractionHand.MAIN_HAND, book);
            require(ManaTransferHold.holdingHand(donor) == InteractionHand.MAIN_HAND, "a real native one-spell book supports held right-click");
            require(!spell.attemptInitiateCast(book, 1, level, donor, CastSource.SPELLBOOK, false, "mainhand"),
                    "native key/use alone cannot start an unattended timed deposit");
            mode[0] = 6;
            ManaTransferHold.handle(donor, true, InteractionHand.MAIN_HAND);
            require(send.isCasting() && ManaTransferHold.active(donor), "validated held input starts the native Iron casting state");
            spell.castSpell(level, 1, donor, CastSource.SPELLBOOK, false);
            require(send.getMana() == 100, "negative native fee modification cannot create or transfer mana");
            ManaTransferHold.handle(donor, false, InteractionHand.MAIN_HAND);
            setFixtureTime(level, level.getGameTime() + ManaTransferHold.PULSE_TICKS);
            mode[0] = 0;
            ManaTransferHold.handle(donor, true, InteractionHand.MAIN_HAND);
            spell.castSpell(level, 1, donor, CastSource.SPELLBOOK, false);
            require(send.getMana() == 80, "validated held native pulse consumes donor's real mana exactly once");
            require(nativeEvents[0] == 2, "each authorized channel dispatch posts one native spell event");
            spell.castSpell(level, 1, donor, CastSource.SPELLBOOK, false);
            require(send.getMana() == 80 && nativeEvents[0] == 2, "replayed same-tick pulses cannot accelerate donation");
            ((ManaDataAccessor) send).arcaneWard$setCastDurationRemaining(10);
            spell.onServerCastTick(level, 1, donor, send);
            require(send.isCasting() && send.getCastDurationRemaining() == ManaTransferSpell.CHANNEL_WINDOW && send.getMana() == 80,
                    "held channel renews beyond its initial duration without a second mana fee");
            ManaTransferHold.handle(donor, false, InteractionHand.MAIN_HAND);
            require(!send.isCasting() && !ManaTransferHold.active(donor), "releasing right-click immediately ends the native channel");
            spell.castSpell(level, 1, donor, CastSource.SPELLBOOK, false);
            require(send.getMana() == 80, "a pulse arriving after release changes no balance");
            ManaTransferHold.handle(donor, true, InteractionHand.MAIN_HAND);
            spell.castSpell(level, 1, donor, CastSource.SPELLBOOK, false);
            require(send.getMana() == 80, "forged release/repress spam cannot reset the ten-tick cadence");
            ManaTransferHold.handle(donor, false, InteractionHand.MAIN_HAND);

            setFixtureTime(level, level.getGameTime() + ManaTransferHold.PULSE_TICKS);
            raw(send, 100); donor.getAbilities().instabuild = true;
            ManaTransferHold.handle(donor, true, InteractionHand.MAIN_HAND);
            spell.castSpell(level, 1, donor, CastSource.SPELLBOOK, false);
            require(send.getMana() == 80, "creative casting cannot donate free mana");
            donor.getAbilities().instabuild = false;
            setFixtureTime(level, level.getGameTime() + 10);
            ManaTransferHold.handle(donor, true, InteractionHand.MAIN_HAND);
            require(ManaTransferHold.active(donor), "held heartbeat renews the active input lease");
            setFixtureTime(level, level.getGameTime() + ManaTransferHold.LEASE_TICKS + 1);
            spell.onServerCastTick(level, 1, donor, send);
            require(!send.isCasting(), "lost or stale held packets stop the native spell without an unattended donation");
            ManaTransferHold.handle(donor, true, InteractionHand.MAIN_HAND);
            require(!send.isCasting(), "a heartbeat cannot restart an expired press");
            ManaTransferHold.handle(donor, false, InteractionHand.MAIN_HAND);

            raw(send, 100);
            ManaTransferHold.handle(donor, true, InteractionHand.MAIN_HAND);
            donor.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            spell.castSpell(level, 1, donor, CastSource.SPELLBOOK, false);
            require(send.getMana() == 100 && !send.isCasting(), "changing the held spell item invalidates its channel before another debit");
            ManaTransferHold.handle(donor, false, InteractionHand.MAIN_HAND);
            donor.setItemInHand(InteractionHand.MAIN_HAND, book);

            raw(send, 0);
            ManaTransferHold.handle(donor, true, InteractionHand.MAIN_HAND);
            require(!send.isCasting(), "empty real mana cannot start a donation");
            raw(send, 100);
            ManaTransferHold.handle(donor, true, InteractionHand.MAIN_HAND);
            require(!send.isCasting(), "regenerated mana cannot restart the same empty press");
            ManaTransferHold.handle(donor, false, InteractionHand.MAIN_HAND);

            donor.setXRot(-60);
            ManaTransferHold.handle(donor, true, InteractionHand.MAIN_HAND);
            require(!send.isCasting() && send.getMana() == 100, "aiming away from any target never starts or drains a channel");
            ManaTransferHold.handle(donor, false, InteractionHand.MAIN_HAND);
            donor.setXRot(0);

            ItemStack scroll = new ItemStack(ItemRegistry.SCROLL.get());
            ISpellContainer.createScrollContainer(spell, 1, scroll);
            donor.setItemInHand(InteractionHand.MAIN_HAND, scroll);
            setFixtureTime(level, level.getGameTime() + ManaTransferHold.PULSE_TICKS);
            ManaTransferHold.handle(donor, true, InteractionHand.MAIN_HAND);
            spell.castSpell(level, 1, donor, CastSource.SCROLL, false);
            require(send.getMana() == 80, "a held native scroll also transfers the caster's real mana");
            ManaTransferHold.handle(donor, false, InteractionHand.MAIN_HAND);
            require(scroll.isEmpty(), "native cancellation consumes the actual inventory scroll exactly once");
            donor.setItemInHand(InteractionHand.MAIN_HAND, book);

            require(level.addFreshEntity(recipient), "recipient is present in the real world for native spell raycasting");
            ward.allow(recipient.getUUID(), recipient.getGameProfile().getName());
            recipient.setPos(.5, 200, -1.5);
            raw(send, 100); raw(receive, 100);
            setFixtureTime(level, level.getGameTime() + ManaTransferHold.PULSE_TICKS);
            ManaTransferHold.handle(donor, true, InteractionHand.MAIN_HAND);
            spell.castSpell(level, 1, donor, CastSource.SPELLBOOK, false);
            require(send.getMana() == 100 && !send.isCasting(), "full targeted player stops the held channel without consuming donor mana");
            raw(receive, 0);
            ManaTransferHold.handle(donor, true, InteractionHand.MAIN_HAND);
            require(!send.isCasting(), "a full-target heartbeat cannot restart until release");
            ManaTransferHold.handle(donor, false, InteractionHand.MAIN_HAND);
            setFixtureTime(level, level.getGameTime() + ManaTransferHold.PULSE_TICKS);
            ManaTransferHold.handle(donor, true, InteractionHand.MAIN_HAND);
            spell.castSpell(level, 1, donor, CastSource.SPELLBOOK, false);
            require(send.getMana() == 80 && receive.getMana() == 20, "native held aiming transfers mana to another real targeted player");
            ManaTransferHold.handle(donor, false, InteractionHand.MAIN_HAND);
            recipient.setPos(2.5, 200, -3.5);

            WardService.addMana(level, base, Math.max(0, ward.capacity() - ward.mana() - 5));
            raw(send, 100);
            float capped = WardMana.deposit(donor, base, Float.MAX_VALUE);
            require(capped >= 4.9f && capped < 6, "oversized ward donation accepts only its remaining capacity");
            require(Math.abs(100d - send.getMana() - capped) <= Math.ulp(capped), "capped ward deposit debits its measured accepted amount");
            require(ward.mana() <= ward.capacity(), "real ward never exceeds configured mana capacity");

            if (ModList.get().isLoaded("arcanum")) verifyArcanum(level, donor, recipient);
            else require(DonorManaColor.rgb(donor) == DonorManaColor.FALLBACK, "standalone color fallback works without Arcanum");
            return assertions;
        } finally {
            ManaTransferHold.handle(donor, false, InteractionHand.MAIN_HAND);
            setFixtureTime(level, originalGameTime);
            NeoForge.EVENT_BUS.unregister(manaListener);
            NeoForge.EVENT_BUS.unregister(castListener);
            WardService.remove(level, base);
            for (int i = 0; i < original.length; i++) level.setBlock(base.above(i), original[i], 3);
            donor.discard(); recipient.discard();
            FakePlayerFactory.unloadLevel(level);
        }
    }

    private static void verifyArcanum(ServerLevel level, FakePlayer donor, FakePlayer recipient) throws Exception {
        Class<?> storeClass = Class.forName("dev.arcanum.irons.manacolor.ManaColorProfileStore");
        Object store = storeClass.getMethod("get", MinecraftServer.class).invoke(null, level.getServer());
        var colorFor = storeClass.getMethod("colorFor", UUID.class);
        var setColor = storeClass.getMethod("setColor", UUID.class, int.class);
        var clearColor = storeClass.getMethod("clearColor", UUID.class);
        OptionalInt donorOld = (OptionalInt) colorFor.invoke(store, donor.getUUID());
        OptionalInt recipientOld = (OptionalInt) colorFor.invoke(store, recipient.getUUID());
        try {
            setColor.invoke(store, donor.getUUID(), 0x2BAADB);
            setColor.invoke(store, recipient.getUUID(), 0xDF6C43);
            require(DonorManaColor.rgb(donor) == 0x2BAADB, "installed Arcanum API supplies donor's own mana RGB");
            require(DonorManaColor.rgb(recipient) == 0xDF6C43, "donor and recipient personal colors remain distinct");
            ItemStack originalHand = donor.getMainHandItem();
            ItemStack grimoire = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("arcanum", "grimoire")));
            require(grimoire.getItem() instanceof io.redspace.ironsspellbooks.item.SpellBook,
                    "installed Arcanum grimoire extends the supported native Iron spellbook");
            var pages = ISpellContainer.create(8, true, true).mutableCopy();
            pages.addSpellAtIndex(WardSpells.MANA_TRANSFER.get(), 1, 0, true);
            ISpellContainer.set(grimoire, pages.toImmutable());
            donor.setItemInHand(InteractionHand.MAIN_HAND, grimoire);
            try {
                require(ManaTransferHold.available(donor, InteractionHand.MAIN_HAND), "installed Arcanum grimoire channels the sharing spell through the native container");
                donor.setShiftKeyDown(true);
                require(ManaTransferHold.holdingHand(donor) == null, "sneaking preserves the installed Arcanum grimoire editor interaction");
            } finally { donor.setShiftKeyDown(false); donor.setItemInHand(InteractionHand.MAIN_HAND, originalHand); }
        } finally {
            if (donorOld.isPresent()) setColor.invoke(store, donor.getUUID(), donorOld.getAsInt());
            else clearColor.invoke(store, donor.getUUID());
            if (recipientOld.isPresent()) setColor.invoke(store, recipient.getUUID(), recipientOld.getAsInt());
            else clearColor.invoke(store, recipient.getUUID());
        }
    }
    private static void raw(MagicData data, float amount) { ((ManaDataAccessor) data).arcaneWard$setMana(amount); }
    private static void setFixtureTime(ServerLevel level, long gameTime) {
        // This isolated fixture runs only in the overworld and restores its original clock in finally.
        level.getServer().getWorldData().overworldData().setGameTime(gameTime);
    }
    private static void require(boolean valid, String description) {
        if (!valid) throw new AssertionError("Mana smoke: " + description);
        assertions++;
    }
    private ManaSmokeChecks() {}
}
