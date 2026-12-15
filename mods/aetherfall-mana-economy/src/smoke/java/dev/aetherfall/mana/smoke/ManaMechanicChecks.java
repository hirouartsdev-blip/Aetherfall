package dev.aetherfall.mana.smoke;

import dev.aetherfall.mana.ManaEconomy;
import dev.minezinho.ward.WardBlocks;
import dev.minezinho.ward.WardConfig;
import dev.minezinho.ward.WardRecord;
import dev.minezinho.ward.WardService;
import dev.minezinho.ward.WardTotemBlock;
import dev.minezinho.ward.spell.WardMana;
import dev.minezinho.ward.spell.WardSpells;
import io.redspace.ironsspellbooks.api.events.ChangeManaEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.effect.GluttonyEffect;
import io.redspace.ironsspellbooks.registries.MobEffectRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/** Isolated runtime checks against transformed dependencies, never part of the production JAR. */
public final class ManaMechanicChecks {
    private static int assertions;
    private static final java.util.List<String> PASSES=new java.util.ArrayList<>();
    public static int run(MinecraftServer server) {
        assertions = 0;PASSES.clear();
        AtomicLong now = new AtomicLong(System.currentTimeMillis());
        ManaEconomy.testClock(now::get);
        var donor = ManaTestPlayers.create(server, "ManaMechanicDonor", 400);
        var recipient = ManaTestPlayers.create(server, "ManaMechanicReceiver", 100);
        var level = server.overworld();
        BlockPos base = new BlockPos(0, 200, 0);
        level.getChunkAt(base);
        level.getChunkAt(base.offset(0, 0, -4));
        BlockState[] old = new BlockState[WardTotemBlock.HEIGHT];
        for (int i = 0; i < old.length; i++) old[i] = level.getBlockState(base.above(i));
        double originalCapacity = WardConfig.CAPACITY.get();
        int[] mode = {0};
        Consumer<ChangeManaEvent> approvals = event -> {
            if (event.getEntity() == donor && event.getNewMana() < event.getOldMana()) {
                if (mode[0] == 1) event.setCanceled(true);
                if (mode[0] == 2) event.setNewMana(event.getNewMana() + 1);
            }
            if (event.getEntity() == recipient && event.getNewMana() > event.getOldMana()) {
                if (mode[0] == 3) event.setCanceled(true);
                if (mode[0] == 4) event.setNewMana(event.getNewMana() + 1);
            }
        };
        NeoForge.EVENT_BUS.addListener(approvals);
        try {
            var instant = MobEffectRegistry.INSTANT_MANA.get();
            for (int amplifier = 0; amplifier < 4; amplifier++) {
                set(donor, 0);
                instant.applyInstantenousEffect(null, null, donor, amplifier, 1);
                equal(balance(donor), (amplifier + 1) * 2, "native mana potion " + (amplifier + 1));
            }
            set(donor, .25f);
            instant.applyInstantenousEffect(null, null, donor, 3, .5);
            equal(balance(donor), 4.25, "half-strength splash keeps fractions");
            set(donor, 0);
            var cloud = new net.minecraft.world.entity.AreaEffectCloud(level, 0, 200, -3);
            instant.applyInstantenousEffect(cloud, null, donor, 3, .5);
            equal(balance(donor), 4, "lingering cloud grants one half-strength exposure");
            instant.applyInstantenousEffect(cloud, null, donor, 3, .5);
            equal(balance(donor), 4, "same cloud cannot repeatedly restore the same player");
            var cloudTag = new net.minecraft.nbt.CompoundTag();
            cloud.saveWithoutId(cloudTag);
            var reloadedCloud = new net.minecraft.world.entity.AreaEffectCloud(level, 0, 200, -3);
            reloadedCloud.load(cloudTag);
            instant.applyInstantenousEffect(reloadedCloud, null, donor, 3, .5);
            equal(balance(donor), 4, "saved and reloaded cloud retains used player marker");
            set(recipient, 0);
            instant.applyInstantenousEffect(cloud, null, recipient, 3, .5);
            equal(balance(recipient), 4, "cloud limits each player independently");
            var secondCloud = new net.minecraft.world.entity.AreaEffectCloud(level, 0, 200, -3);
            instant.applyInstantenousEffect(secondCloud, null, donor, 3, .5);
            equal(balance(donor), 8, "a different consumed cloud grants its own exposure");
            set(donor, 399.5f);
            instant.applyInstantenousEffect(null, null, donor, 3, 1);
            equal(balance(donor), 400, "potion limited to missing capacity");
            set(donor, 0);
            donor.addEffect(new MobEffectInstance(MobEffectRegistry.GLUTTONY, 600, 3));
            var food = new ItemStack(Items.COOKED_BEEF);
            GluttonyEffect.finishEating(new LivingEntityUseItemEvent.Finish(donor, food, 0, ItemStack.EMPTY));
            equal(balance(donor), 0, "Gluttony food listener grants no extra mana");
            check(donor.hasEffect(MobEffectRegistry.GLUTTONY), "Gluttony effect remains installed");
            check(food.getFoodProperties(donor).nutrition() == 8, "food nutrition unchanged");
            donor.removeEffect(MobEffectRegistry.GLUTTONY);

            for (int i = 0; i < old.length; i++)
                level.setBlock(base.above(i), WardBlocks.TOTEM.get().defaultBlockState().setValue(WardTotemBlock.PART, i), 3);
            var ward = new WardRecord(base, donor.getUUID(), donor.getGameProfile().getName());
            ward.radius(8);
            ward.setEnabled(false);
            WardService.get(level).put(ward);
            donor.setPos(.5, 200, -3.5);
            recipient.setPos(2.5, 200, -3.5);
            check(WardSpells.MANA_TRANSFER.get().getManaCost(1) == 0, "Ward native fee remains zero");
            set(donor, 100);
            equal(WardMana.deposit(donor, base.above(1), 20), 20, "native altar receives exactly 20");
            equal(balance(donor), 80, "altar debit committed to new ledger");
            equal(ward.mana(), 20, "disabled native bank conserves its complete deposit");
            // Use an actual loaded ManaCostAffix and an actual channel state.
            var sword = new ItemStack(Items.DIAMOND_SWORD);
            // A school-specific affix is eligible only on gear with that native
            // school attribute; a plain vanilla sword silently filters it out.
            var attributes = net.minecraft.world.item.component.ItemAttributeModifiers.builder();
            sword.getAttributeModifiers().modifiers().forEach(entry ->
                    attributes.add(entry.attribute(), entry.modifier(), entry.slot()));
            attributes.add(io.redspace.ironsspellbooks.api.registry.AttributeRegistry.ENDER_SPELL_POWER,
                    new net.minecraft.world.entity.ai.attributes.AttributeModifier(
                            ResourceLocation.parse("aetherfall_mana:smoke_ender_upgrade"), .1,
                            net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_BASE),
                    net.minecraft.world.entity.EquipmentSlotGroup.MAINHAND);
            sword.set(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS, attributes.build());
            sword.set(dev.shadowsoffire.apotheosis.Apoth.Components.RARITY,
                    dev.shadowsoffire.apotheosis.loot.RarityRegistry.INSTANCE.holder(ResourceLocation.parse("apotheosis:mythic")));
            var discount = dev.shadowsoffire.apotheosis.affix.AffixRegistry.INSTANCE.holder(
                    ResourceLocation.parse("irons_apothic:elemental/school_ender/mana_cost"));
            check(discount.isBound(), "real Ender mana-cost affix is loaded");
            dev.shadowsoffire.apotheosis.affix.AffixHelper.setAffixes(sword,
                    dev.shadowsoffire.apotheosis.affix.ItemAffixes.EMPTY.toBuilder().put(discount, 1).build());
            check(!dev.shadowsoffire.apotheosis.affix.AffixHelper.getAffixes(sword).isEmpty(),
                    "Ender mana-cost affix is eligible on an actual Ender-upgraded sword");
            donor.setItemInHand(InteractionHand.MAIN_HAND, sword);
            var casting = MagicData.getPlayerMagicData(donor);
            casting.initiateCast(WardSpells.MANA_TRANSFER.get(), 1, 1200,
                    io.redspace.ironsspellbooks.api.spells.CastSource.SPELLBOOK, "mainhand");
            var handler = new dev.muon.irons_apothic.affix.AffixEventHandler();
            var normalDebit = new ChangeManaEvent(donor, casting, 100, 80);
            handler.onChangeMana(normalDebit);
            check(normalDebit.getNewMana() > 80, "ordinary affix discount is preserved outside Ward transaction");
            set(donor, 100);
            equal(WardMana.deposit(donor, base, 20), 20, "active donation with discount affix still transfers full twenty");
            equal(balance(donor), 80, "discount affix cannot reduce a bank donation debit");
            equal(ward.mana(), 40, "discount affix never mints bank mana");
            casting.resetCastingState();
            donor.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            now.addAndGet(1000);
            ManaEconomy.testClock(now::get);
            equal(balance(donor), 80 + 400d / 28800, "settling after donation cannot restore spent mana");
            for (int rejected = 1; rejected <= 2; rejected++) {
                set(donor, 100);
                mode[0] = rejected;
                equal(WardMana.deposit(donor, base, 20), 0, "rejected altar approval mode " + rejected);
                equal(balance(donor), 100, "rejected altar debit refunded/not spent " + rejected);
                equal(ward.mana(), 40, "rejected altar cannot receive free credit " + rejected);
            }
            mode[0] = 0;
            WardConfig.CAPACITY.set(45d);
            set(donor, 100);
            equal(WardMana.deposit(donor, base, 20), 5, "altar partial capacity accepts only five");
            equal(balance(donor), 95, "only accepted partial deposit is paid");
            equal(ward.mana(), 45, "altar cannot exceed capacity");
            equal(WardMana.deposit(donor, base, 20), 0, "full altar does not debit donor");
            equal(balance(donor), 95, "full altar leaves donor balance unchanged");
            WardConfig.CAPACITY.set(originalCapacity);

            for (int rejected = 1; rejected <= 4; rejected++) {
                set(donor, 100); set(recipient, 0);
                mode[0] = rejected;
                equal(WardMana.transfer(donor, recipient, 20), 0, "rejected player transfer mode " + rejected);
                equal(balance(donor), 100, "rejected transfer preserves donor " + rejected);
                equal(balance(recipient), 0, "rejected transfer preserves recipient " + rejected);
            }
            mode[0] = 0;
            set(donor, 100); set(recipient, 95);
            equal(WardMana.transfer(donor, recipient, 20), 5, "player partial capacity accepts five");
            equal(balance(donor), 95, "player transfer donor ledger paid once");
            equal(balance(recipient), 100, "player transfer recipient ledger credited once");
            equal(WardMana.transfer(donor, recipient, 20), 0, "full player does not debit donor");
            set(donor, 100); set(recipient, .1f);
            double sumBefore = balance(donor) + balance(recipient);
            WardMana.transfer(donor, recipient, 20);
            check(balance(donor) + balance(recipient) <= sumBefore + 1e-10, "fractional transfer never mints mana");
            MagicData.getPlayerMagicData(donor).addMana(5);
            check(balance(donor) > 84.9, "explicit refund is preserved rather than scaled as regeneration");
            set(donor, 0);
            ManaEconomy.restore(donor, .1, "precision fixture");
            double canonicalBefore = balance(donor), bankBefore = ward.mana();
            check((double)MagicData.getPlayerMagicData(donor).getMana() <= canonicalBefore,
                    "published native float never exceeds canonical fractional balance");
            WardMana.deposit(donor, base, 20);
            double canonicalDebit = canonicalBefore - balance(donor);
            double bankGain = ward.mana() - bankBefore;
            check(bankGain > 0 && bankGain <= canonicalDebit,
                    "depositing all fractional mana cannot mint rounding mana: gain=" + bankGain + " debit=" + canonicalDebit);
            try{java.nio.file.Files.writeString(java.nio.file.Path.of("../audit/runtime-mana-mechanics-tests.json"),new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(PASSES));}
            catch(java.io.IOException error){throw new java.io.UncheckedIOException(error);}
            return assertions;
        } finally {
            mode[0] = 0;
            NeoForge.EVENT_BUS.unregister(approvals);
            WardConfig.CAPACITY.set(originalCapacity);
            WardService.remove(level, base);
            for (int i = 0; i < old.length; i++) level.setBlock(base.above(i), old[i], 3);
            ManaEconomy.close(donor);
            ManaEconomy.close(recipient);
            server.getPlayerList().remove(donor);
            server.getPlayerList().remove(recipient);
            ManaEconomy.testClock(System::currentTimeMillis);
        }
    }
    private static void set(ServerPlayer player, float amount) {
        // Establish this fixture after any intentional clock advance. A player
        // not touched by that advance must settle before its balance is reset;
        // otherwise the next transfer legitimately adds the elapsed recovery.
        ManaEconomy.settle(player);
        MagicData.getPlayerMagicData(player).setMana(amount);
        ManaEconomy.adopt(player);
    }
    private static double balance(ServerPlayer player) { return ManaEconomy.snapshot(player).balance; }
    private static void equal(double actual, double expected, String name) {
        check(Math.abs(actual - expected) < 1e-5, name + " actual=" + actual + " expected=" + expected);
    }
    private static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
        assertions++;
        PASSES.add(name);
        System.out.println("[MANA_MECHANICS_PASS] " + name);
    }
    private ManaMechanicChecks() {}
}
