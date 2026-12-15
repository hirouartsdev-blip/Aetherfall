package dev.aetherfall.mana.clientcheck;

import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import dev.aetherfall.mana.ManaSync;
import dev.aetherfall.mana.client.ClientManaState;
import dev.aetherfall.mana.client.ManaTooltips;
import dev.aetherfall.mana.ManaConfig;
import dev.aetherfall.mana.mixin.ClientMagicDataAccess;
import io.netty.buffer.Unpooled;
import io.redspace.ironsspellbooks.player.ClientMagicData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.registries.MobEffectRegistry;
import io.redspace.ironsspellbooks.registries.PotionRegistry;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Isolated client acceptance addon. Never included in the distributable economy JAR. */
@Mod(value = "aetherfall_mana_clientcheck", dist = Dist.CLIENT)
public final class ManaClientCheck {
    private final long started = System.nanoTime();
    private final List<Map<String, Object>> checks = new ArrayList<>();
    private boolean hidden, done;
    private int loadedTicks;

    public ManaClientCheck() { NeoForge.EVENT_BUS.addListener(this::tick); }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var minecraft = Minecraft.getInstance();
        try {
            // Hide only this newly launched, isolated test client; no existing app is controlled.
            if (!hidden && Boolean.parseBoolean(System.getProperty("aetherfall.mana.hideTestClient", "true"))) {
                GLFW.glfwHideWindow(minecraft.getWindow().getWindow());
                minecraft.options.pauseOnLostFocus = false;
                hidden = true;
            }
            if (System.nanoTime() - started > 360_000_000_000L) throw new AssertionError("Isolated client startup timed out");
            if (minecraft.screen instanceof BackupConfirmScreen screen) {
                var field = BackupConfirmScreen.class.getDeclaredField("onProceed");
                field.setAccessible(true);
                // This screen belongs exclusively to the copied development world.
                ((BackupConfirmScreen.Listener) field.get(screen)).proceed(true, false);
                return;
            }
            if (minecraft.player == null || minecraft.level == null || minecraft.getOverlay() != null) return;
            if (++loadedTicks < 60) return;
            done = true;
            run(minecraft);
            writeReport(minecraft, "PASS", null);
            Files.writeString(minecraft.gameDirectory.toPath().resolve("CLIENT-PASS.txt"),
                    "PASS: " + checks.size() + " client assertions; precise authoritative mana, native HUD integer convention, sequencing and payload codec.\n",
                    StandardCharsets.UTF_8);
            LogUtils.getLogger().info("[MANA_CLIENT_CHECK] PASS: {} assertions", checks.size());
            minecraft.stop();
        } catch (Throwable failure) {
            done = true;
            LogUtils.getLogger().error("[MANA_CLIENT_CHECK] FAIL", failure);
            try {
                writeReport(minecraft, "FAIL", failure);
                Files.writeString(minecraft.gameDirectory.toPath().resolve("CLIENT-FAIL.txt"), failure.toString(), StandardCharsets.UTF_8);
            } catch (Exception writeFailure) { failure.addSuppressed(writeFailure); }
            minecraft.stop();
        }
    }

    private void run(Minecraft minecraft) {
        check("actual_server_snapshot_arrived",ClientManaState.hasSnapshot(),"Integrated server sent the registered precise payload before injected client checks");
        var playerId = minecraft.player.getUUID();
        long sequence = Long.MAX_VALUE - 10;
        var first = new ManaSync.Snapshot(playerId, sequence, 123.456, 400);
        ClientManaState.receive(first);
        var nativeData = ClientMagicDataAccess.aetherfall$getPlayerMagicData();
        check("precise_snapshot_double", ClientManaState.mana() == 123.456, "Client cache retains the exact double value 123.456");
        check("precise_snapshot_maximum", ClientManaState.maximum() == 400, "Snapshot maximum is 400 without mutating player attributes");
        check("native_data_fraction", Math.abs(nativeData.getMana() - 123.456) < 0.00001,
                "Native private MagicData has float=" + nativeData.getMana());
        check("native_hud_integer", ClientMagicData.getPlayerMana() == 123,
                "Iron's native integer getter truncates positive fractional mana to 123; accounting remains fractional");

        ClientManaState.receive(new ManaSync.Snapshot(playerId, sequence - 1, 1, 400));
        check("out_of_order_ignored", ClientManaState.mana() == 123.456, "An older sequence cannot overwrite the balance");
        ClientManaState.receive(new ManaSync.Snapshot(playerId, sequence, 2, 400));
        check("duplicate_sequence_ignored", ClientManaState.mana() == 123.456, "A duplicate sequence cannot credit or debit again");
        ClientManaState.receive(new ManaSync.Snapshot(java.util.UUID.randomUUID(), sequence + 1, 3, 400));
        check("foreign_player_ignored", ClientManaState.mana() == 123.456, "Another player's snapshot is ignored");

        ClientMagicData.setMana(123);
        check("native_same_integer_keeps_fraction", Math.abs(nativeData.getMana() - 123.456) < 0.00001,
                "The actual native setMana(int) mixin restores the already-authoritative fraction");
        ClientMagicData.setMana(122);
        check("native_debit_drops_stale_fraction", nativeData.getMana() == 122 && ClientManaState.mana() == 0,
                "A changed native integer invalidates the old precise cache instead of restoring spent mana");
        ClientManaState.receive(new ManaSync.Snapshot(playerId, sequence + 1, 122.25, 400));
        check("following_precise_snapshot_restores_fraction", nativeData.getMana() == 122.25f
                        && ClientManaState.mana() == 122.25,
                "The next authoritative snapshot installs the new fractional balance");

        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), minecraft.level.registryAccess());
        try {
            ManaSync.Snapshot.CODEC.encode(buffer, first);
            var decoded = ManaSync.Snapshot.CODEC.decode(buffer);
            check("payload_codec_round_trip", first.equals(decoded), "UUID, sequence, double balance and maximum round-trip without truncation");
            check("payload_codec_consumes_exact_bytes", !buffer.isReadable(), "No unread payload bytes remain");
        } finally { buffer.release(); }

        boolean invalidRejected = false;
        try { new ManaSync.Snapshot(playerId, sequence, Double.NaN, 400); }
        catch (IllegalArgumentException expected) { invalidRejected = true; }
        check("non_finite_snapshot_rejected", invalidRejected, "NaN cannot enter the client mana cache");
        tooltips(minecraft);
    }

    private void tooltips(Minecraft minecraft) {
        int[] values = {ManaConfig.POTION_I.get(), ManaConfig.POTION_II.get(), ManaConfig.POTION_III.get(), ManaConfig.POTION_IV.get()};
        for (int level = 0; level < 4; level++) {
            var potion = potion(Items.POTION, level);
            var tooltip = potion.getTooltipLines(Item.TooltipContext.of(minecraft.level), minecraft.player, TooltipFlag.NORMAL);
            check("potion_tooltip_level_" + (level + 1), argument(tooltip, "potion").equals(Integer.toString(values[level])),
                    "Real ItemTooltipEvent reports the server-configured recovery of " + values[level] + " mana");
        }
        var splash = new ArrayList<Component>(); ManaTooltips.append(potion(Items.SPLASH_POTION, 1), splash);
        check("splash_tooltip_recovery_cap", argument(splash, "potion_splash").equals(Integer.toString(values[1])), "Splash describes the maximum and impact-distance reduction");
        var cloud = new ArrayList<Component>(); ManaTooltips.append(potion(Items.LINGERING_POTION, 1), cloud);
        check("cloud_tooltip_half_intensity", Double.parseDouble(argument(cloud, "potion_cloud")) == values[1] * 0.5,
                "Vanilla cloud instant effects use half intensity");
        check("cloud_tooltip_once", has(cloud, "cloud_once"), "Tooltip states one recovery exposure per player and cloud");

        var combined = new ItemStack(Items.POTION);
        combined.set(DataComponents.POTION_CONTENTS, new PotionContents(java.util.Optional.of(PotionRegistry.INSTANT_MANA_TWO),
                java.util.Optional.empty(), List.of(new MobEffectInstance(MobEffectRegistry.INSTANT_MANA, 1, 0))));
        var combinedLines = new ArrayList<Component>(); ManaTooltips.append(combined, combinedLines);
        check("potion_tooltip_includes_base_and_custom_effects", Double.parseDouble(argument(combinedLines, "potion")) == values[0] + values[1],
                "PotionContents.getAllEffects includes both registered potion effects and custom component effects");

        var hourglass = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("chronomancy:hourglass_of_focus")));
        var hourglassLines = new ArrayList<Component>();
        hourglassLines.add(Component.translatable("item.chronomancy.hourglass_of_focus.effect"));
        ManaTooltips.append(hourglass, hourglassLines);
        check("hourglass_tooltip_corrected", !hourglass.is(Items.AIR) && has(hourglassLines, "hourglass_disabled")
                        && hourglassLines.stream().noneMatch(line -> line.getContents() instanceof TranslatableContents t
                                && t.getKey().equals("item.chronomancy.hourglass_of_focus.effect")),
                "The disabled full-refill notice replaces the identifiable native refill promise");
        var gluttony = new ItemStack(Items.POTION);
        gluttony.set(DataComponents.POTION_CONTENTS, new PotionContents(java.util.Optional.empty(), java.util.Optional.empty(),
                List.of(new MobEffectInstance(MobEffectRegistry.GLUTTONY, 100))));
        var gluttonyLines = new ArrayList<Component>(); ManaTooltips.append(gluttony, gluttonyLines);
        check("gluttony_tooltip_disabled_conversion", has(gluttonyLines, "gluttony_disabled"), "Food-to-mana disabled notice is visible for the effect");

        var equipment = new ItemStack(Items.STICK);
        equipment.set(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.builder().add(AttributeRegistry.MANA_REGEN,
                new AttributeModifier(ResourceLocation.parse("aetherfall_mana:client_tooltip_probe"), 0.5,
                        AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND).build());
        var gearLines = new ArrayList<Component>(); ManaTooltips.append(equipment, gearLines); ManaTooltips.append(equipment, gearLines);
        check("legacy_regen_tooltip_current_rules", has(gearLines, "regen_legacy"), "Legacy equipment regeneration does not promise a faster eight-hour recovery");
        check("tooltip_notice_not_duplicated", gearLines.stream().filter(line -> line.getContents() instanceof TranslatableContents t
                        && t.getKey().equals("tooltip.aetherfall_mana.regen_legacy")).count() == 1,
                "A correction is added once even when a tooltip is rebuilt");
    }

    private ItemStack potion(Item item, int amplifier) {
        var stack = new ItemStack(item);
        stack.set(DataComponents.POTION_CONTENTS, new PotionContents(java.util.Optional.empty(), java.util.Optional.empty(),
                List.of(new MobEffectInstance(MobEffectRegistry.INSTANT_MANA, 1, amplifier))));
        return stack;
    }

    private boolean has(List<Component> lines, String suffix) {
        return lines.stream().anyMatch(line -> line.getContents() instanceof TranslatableContents t
                && t.getKey().equals("tooltip.aetherfall_mana." + suffix));
    }

    private String argument(List<Component> lines, String suffix) {
        return lines.stream().filter(line -> line.getContents() instanceof TranslatableContents t
                        && t.getKey().equals("tooltip.aetherfall_mana." + suffix))
                .map(line -> ((TranslatableContents) line.getContents()).getArgs()[0].toString()).findFirst().orElse("");
    }

    private void check(String id, boolean passed, String detail) {
        var row = new LinkedHashMap<String, Object>();
        row.put("id", id); row.put("passed", passed); row.put("detail", detail); checks.add(row);
        if (!passed) throw new AssertionError(id + ": " + detail);
    }

    private void writeReport(Minecraft minecraft, String result, Throwable failure) throws Exception {
        var report = new LinkedHashMap<String, Object>();
        report.put("result", result);
        report.put("environment", "Isolated client, copied development world, no production files or remote player state changed");
        report.put("checks", checks);
        report.put("native_hud_convention", "Iron's 3.16.3 getPlayerMana returns int: positive values truncate toward zero. The ledger and precise payload preserve fractions; native MagicData retains float precision.");
        report.put("server_authority", "Tests replace local client snapshots only; no mana, attribute, clock or gameplay mutation request is sent to the server.");
        if (minecraft.player != null) report.put("player_uuid", minecraft.player.getUUID().toString());
        if (failure != null) {
            var text = new StringWriter(); failure.printStackTrace(new PrintWriter(text)); report.put("error", text.toString());
        }
        Path output = Path.of(System.getProperty("aetherfall.mana.clientReport", "../audit/runtime-client-tests.json"));
        Files.createDirectories(output.toAbsolutePath().getParent());
        Files.writeString(output, new GsonBuilder().setPrettyPrinting().create().toJson(report), StandardCharsets.UTF_8);
    }
}
