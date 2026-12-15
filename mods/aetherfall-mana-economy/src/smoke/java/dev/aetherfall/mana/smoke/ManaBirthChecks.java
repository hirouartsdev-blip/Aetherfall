package dev.aetherfall.mana.smoke;

import dev.aetherfall.mana.ManaEconomy;
import dev.arcanum.irons.manabirth.ManaBirthConfig;
import dev.arcanum.irons.manabirth.ManaBirthController;
import dev.arcanum.irons.manabirth.ManaBirthDistribution;
import dev.arcanum.irons.manabirth.ManaBirthProfiles;
import dev.arcanum.irons.manabirth.ManaBirthTier;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.command.ManaCommand;
import io.redspace.ironsspellbooks.registries.MobEffectRegistry;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/** Native permanent NO_MANA identity must survive the economy and every tested gain path. */
public final class ManaBirthChecks {
    private static final ArrayList<String> PASSES = new ArrayList<>();

    public static int run(MinecraftServer server) throws Exception {
        PASSES.clear();
        var now = new AtomicLong(System.currentTimeMillis());
        ManaEconomy.testClock(now::get);
        var id = UUID.randomUUID();
        var profiles = ManaBirthProfiles.get(server);
        var configured = ManaBirthConfig.distribution();
        var exclusivelyNoMana = new ManaBirthDistribution(1, 0, 0, 0, 0,
                configured.weak(), configured.common(), configured.high(), configured.exceptional());
        var birth = profiles.ensure(id, false, 0, exclusivelyNoMana, new Random(1)).orElseThrow();
        ServerPlayer player = null;
        try {
            check(!birth.hasMana() && birth.tier() == ManaBirthTier.NO_MANA && !birth.legacy(),
                    "new native birth profile is permanently NO_MANA without a legacy fallback");
            // Helper requests a normal reserve, but ensure must preserve the UUID's existing identity.
            player = ManaTestPlayers.create(server, id, "PermanentNoMana", 100);
            ManaBirthController.apply(player, profiles.profileFor(id).orElseThrow());
            check(!profiles.profileFor(id).orElseThrow().hasMana()
                            && player.getAttributeValue(AttributeRegistry.MAX_MANA) == 0,
                    "helper cannot replace an existing NO_MANA profile with a mana-bearing profile");
            now.addAndGet(28_800_000L);
            ManaEconomy.testClock(now::get);
            ManaEconomy.settle(player);
            zero(player, "eight real hours of online recovery cannot create mana for NO_MANA birth");
            MobEffectRegistry.INSTANT_MANA.get().applyInstantenousEffect(null, null, player, 3, 1);
            zero(player, "native tier-IV mana potion cannot create mana for NO_MANA birth");

            var changeMana = ManaCommand.class.getDeclaredMethod("changeMana", CommandSourceStack.class,
                    Collection.class, int.class, boolean.class);
            changeMana.setAccessible(true);
            changeMana.invoke(null, server.createCommandSourceStack(), List.of(player), 100, true);
            zero(player, "native mana set 100 command preserves the NO_MANA birth restriction");
            ManaEconomy.close(player);
            ManaEconomy.open(player);
            check(!ManaBirthController.hasMana(player)
                            && profiles.profileFor(id).orElseThrow().equals(birth)
                            && ManaEconomy.snapshot(player).balance == 0,
                    "journal reopen preserves the identical permanent NO_MANA birth profile and zero balance");
            Files.writeString(Path.of("../audit/runtime-birth-tests.json"),
                    new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(PASSES));
            return PASSES.size();
        } finally {
            if (player != null) {
                ManaEconomy.close(player);
                server.getPlayerList().remove(player);
            }
            ManaEconomy.testClock(System::currentTimeMillis);
        }
    }

    private static void zero(ServerPlayer player, String message) {
        check(ManaEconomy.snapshot(player).balance == 0
                        && MagicData.getPlayerMagicData(player).getMana() == 0
                        && player.getAttributeValue(AttributeRegistry.MAX_MANA) == 0, message);
    }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        PASSES.add(message);
        System.out.println("[MANA_BIRTH_PASS] " + message);
    }
    private ManaBirthChecks() {}
}
