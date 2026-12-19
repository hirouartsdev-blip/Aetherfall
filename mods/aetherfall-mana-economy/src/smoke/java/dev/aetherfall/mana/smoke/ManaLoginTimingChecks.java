package dev.aetherfall.mana.smoke;

import dev.aetherfall.mana.ManaEconomy;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.registries.ItemRegistry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import java.util.UUID;
import java.util.ArrayList;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.world.level.storage.LevelResource;
import java.util.concurrent.atomic.AtomicLong;

/** Native player NBT omits transient equipment attributes; the journal must survive that login gap. */
public final class ManaLoginTimingChecks {
    private static final ArrayList<String> PASSES = new ArrayList<>();
    public static int run(MinecraftServer server) throws Exception {
        PASSES.clear();
        int result = runCase(server, false) + runCase(server, true) + runPendingRecovery(server);
        Files.writeString(Path.of("../audit/runtime-login-timing-tests.json"),
                new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(PASSES));
        return result;
    }
    private static int runPendingRecovery(MinecraftServer server) throws Exception {
        var now = new AtomicLong(System.currentTimeMillis());
        ManaEconomy.testClock(now::get);
        var id = UUID.randomUUID();
        var original = ManaTestPlayers.create(server, id, "LoginPending", 100);
        var donor = ManaTestPlayers.create(server, "LoginReadyDonor", 400);
        net.minecraft.server.level.ServerPlayer pending = null, returned = null;
        try {
            ManaEconomy.restore(original, 10, "pending login fixture");
            ManaEconomy.restore(donor, 20, "pending login donor fixture");
            ManaEconomy.close(original);
            server.getPlayerList().remove(original);
            pending = ManaTestPlayers.createUnopened(server, id, "LoginPending", 100);
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(pending));
            check(ManaEconomy.loginPending(pending)
                            && MagicData.getPlayerMagicData(pending).getMana() == 0,
                    "incomplete login hides spendable mana until both equipment phases finish");
            io.redspace.ironsspellbooks.registries.MobEffectRegistry.INSTANT_MANA.get()
                    .applyInstantenousEffect(null, null, pending, 0, 1);
            check(dev.minezinho.ward.spell.WardMana.transfer(donor, pending, 5) == 0
                            && ManaEconomy.snapshot(donor).balance == 20,
                    "Ward cannot debit a ready donor to credit a pending-login recipient");
            // Disconnect before either equipment phase. The consumed potion must
            // remain credited in the journal and be applied only once next time.
            ManaEconomy.close(pending);
            server.getPlayerList().remove(pending);
            returned = ManaTestPlayers.createUnopened(server, id, "LoginPending", 100);
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(returned));
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(returned));
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(returned));
            check(ManaEconomy.snapshot(returned).balance == 12,
                    "potion consumed during pending login survives early logout and restores exactly two");
            ManaEconomy.close(returned);
            ManaEconomy.open(returned);
            check(ManaEconomy.snapshot(returned).balance == 12,
                    "reopening after pending potion credit cannot grant the same credit twice");
            return 4;
        } finally {
            ManaEconomy.close(original);
            ManaEconomy.close(donor);
            server.getPlayerList().remove(donor);
            if (pending != null) {
                ManaEconomy.close(pending);
                server.getPlayerList().remove(pending);
            }
            if (returned != null) {
                ManaEconomy.close(returned);
                server.getPlayerList().remove(returned);
            }
            ManaEconomy.testClock(System::currentTimeMillis);
        }
    }
    private static int runCase(MinecraftServer server, boolean firstInstall) throws Exception {
        var now = new AtomicLong(System.currentTimeMillis());
        ManaEconomy.testClock(now::get);
        var id = UUID.randomUUID();
        var original = ManaTestPlayers.create(server, id, "LoginManaGear", 100);
        net.minecraft.server.level.ServerPlayer returned = null;
        try {
            var armor = new ItemStack(Items.DIAMOND_CHESTPLATE);
            armor.set(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.builder().add(
                    AttributeRegistry.MAX_MANA,
                    new AttributeModifier(ResourceLocation.parse("aetherfall_mana:test_login_armor"),
                            200, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.CHEST).build());
            original.setItemSlot(EquipmentSlot.CHEST, armor);
            var update = LivingEntity.class.getDeclaredMethod("detectEquipmentUpdates");
            update.setAccessible(true);
            update.invoke(original);
            var curios = top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(original).orElseThrow();
            curios.setEquippedCurio("ring", 0, new ItemStack(ItemRegistry.MANA_RING.get()));
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(original));
            ManaEconomy.settle(original);
            check(original.getAttributeValue(AttributeRegistry.MAX_MANA) == 400,
                    "native armor and mana ring raise maximum from 100 to 400");
            MagicData.getPlayerMagicData(original).setMana(400);
            ManaEconomy.adopt(original);
            var saved = new CompoundTag();
            original.saveWithoutId(saved);
            ManaEconomy.close(original);
            server.getPlayerList().remove(original);
            if (firstInstall) {
                // Random test UUID inside the isolated harness world, never a production player.
                Files.delete(server.getWorldPath(LevelResource.ROOT)
                        .resolve("data/aetherfall-mana").resolve(id + ".json"));
            }

            returned = ManaTestPlayers.createUnopened(server, id, "LoginManaGear", 100);
            returned.load(saved);
            check(returned.getAttributeValue(AttributeRegistry.MAX_MANA) == 100,
                    "NBT loads armor before its transient maximum-mana modifier");
            check(!returned.getItemBySlot(EquipmentSlot.CHEST).isEmpty(),
                    "returned native player already has the saved armor equipped");
            NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(returned));
            // ServerPlayer.tick/EntityPost restores Curios before connection.doTick restores armor.
            NeoForge.EVENT_BUS.post(new EntityTickEvent.Post(returned));
            check(returned.getAttributeValue(AttributeRegistry.MAX_MANA) == 200,
                    "first entity-post tick restores Curios but is still too early for armor");
            update.invoke(returned);
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(returned));
            ManaEconomy.open(returned);
            check(returned.getAttributeValue(AttributeRegistry.MAX_MANA) == 400,
                    "first equipment update restores the full legitimate maximum");
            check(ManaEconomy.snapshot(returned).balance == 400,
                    (firstInstall ? "first installation without journal" : "reconnect with journal")
                    + " must not clamp saved 400 mana to the temporary naked maximum 100");
            return 6;
        } finally {
            ManaEconomy.close(original);
            if (returned != null) {
                ManaEconomy.close(returned);
                server.getPlayerList().remove(returned);
            }
            ManaEconomy.testClock(System::currentTimeMillis);
        }
    }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        PASSES.add(message);
        System.out.println("[MANA_LOGIN_TIMING_PASS] " + message);
    }
    private ManaLoginTimingChecks() {}
}
