package dev.arcanum.irons.armedguard;

import com.google.gson.GsonBuilder;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import daripher.skilltree.capability.skill.PlayerSkillsProvider;
import daripher.skilltree.data.reloader.SkillsReloader;
import dev.arcanum.irons.nomanaskill.NoManaSkillRules;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.capabilities.magic.SyncedSpellData;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Development-only server/event integration. Never connects or inserts its players into a world. */
@EventBusSubscriber(modid = "arcanum")
public final class ArmedGuardRuntimeProbe {
    private static int checks;

    @SubscribeEvent
    public static void started(ServerStartedEvent event) {
        if (!Boolean.getBoolean("arcanum.armedGuardProbe")) return;
        checks = 0;
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("probe", "armed-guard-runtime");
        report.put("playersAddedToWorld", false);
        report.put("realNetworkConnections", false);
        try {
            MinecraftServer server = event.getServer();
            require(server.getPlayerList().getPlayers().isEmpty(), "Probe requires an isolated server with no connected players");

            ServerPlayer player = player(server, "GuardUseProbe");
            require(!(player instanceof FakePlayer), "Real ServerPlayer exercises eligibility, unlike FakePlayer");
            require(player.connection == null, "Probe player has no real connection");
            require(ArmedGuardModule.isEligibleWeapon(player.getMainHandItem()), "Tagged vanilla sword is a guard weapon");
            require(ArmedGuardModule.usesTwoHands(player.getMainHandItem()), "Vanilla sword uses the supported two-handed guard");
            require(ArmedGuardModule.canOwnUse(player), "Inert sword with empty offhand can own RMB");
            ItemStack pristine = player.getMainHandItem().copy();
            ItemStack worn = pristine.copy();
            worn.setDamageValue(1);
            require(ArmedGuardWeapons.sameWeaponIgnoringWear(pristine, worn), "Native durability cost preserves a held special");
            require(pristine.getDamageValue() == 0 && worn.getDamageValue() == 1, "Wear comparison leaves both real stacks untouched");
            worn.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Changed weapon"));
            require(!ArmedGuardWeapons.sameWeaponIgnoringWear(pristine, worn), "Changing another weapon component cancels ownership");
            require(!ArmedGuardWeapons.sameWeaponIgnoringWear(pristine, new ItemStack(Items.DIAMOND_SWORD)), "Changing the weapon type cancels ownership");
            ArmedGuardModule.held(player, true);
            require(ArmedGuardModule.isGuarding(player), "Held input starts a real server guard session");
            for (int i = 0; i < 20; i++) {
                NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickItem(player, InteractionHand.MAIN_HAND));
                require(ArmedGuardModule.isGuarding(player), "Repeated vanilla Item.use must not cancel guard, iteration " + i);
                ArmedGuardModule.held(player, true);
                require(ArmedGuardModule.isGuarding(player), "Held input remains renewable after inert Item.use, iteration " + i);
            }
            report.put("repeatedMainHandUseEvents", 20);
            var level = server.overworld();
            var pos = level.getSharedSpawnPos().above(20);
            for (int i = 0; i < 64 && !level.getBlockState(pos).isAir(); i++) pos = pos.above();
            require(level.getBlockState(pos).isAir() && level.getBlockEntity(pos) == null,
                "Interaction fixture uses an empty location with no existing block entity");
            var original = level.getBlockState(pos);
            try {
                level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
                require(ArmedGuardModule.canGuardAtBlock(player, pos), "Inert stone permits guard while looking at a block");
                for (InteractionHand hand : InteractionHand.values()) {
                    NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, hand, pos,
                        new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false)));
                    require(ArmedGuardModule.isGuarding(player), "Inert stone click preserves guard for native " + hand + " attempt");
                }
                for (var block : new net.minecraft.world.level.block.Block[]{Blocks.CHEST, Blocks.OAK_DOOR, Blocks.CRAFTING_TABLE}) {
                    level.setBlock(pos, block.defaultBlockState(), 2);
                    require(!ArmedGuardModule.canGuardAtBlock(player, pos),
                        "Protected native interaction override retains priority: " + BuiltInRegistries.BLOCK.getKey(block));
                    require(player.containerMenu == player.inventoryMenu,
                        "Interaction classifier does not execute or open a block menu");
                }
                level.setBlock(pos, Blocks.CHEST.defaultBlockState(), 2);
                NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, pos,
                    new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false)));
                require(!ArmedGuardModule.isGuarding(player), "Interactive chest click releases guard for block interaction");
            } finally {
                level.setBlock(pos, original, 2);
                require(level.getBlockState(pos).equals(original) && level.getBlockEntity(pos) == null,
                    "Interaction fixture restores the original empty block");
                report.put("interactionFixtureRestored", true);
            }
            report.put("rightClickItemPreservesGuard", true);
            report.put("inertBlockPreservesBothHands", true);
            report.put("interactiveBlockInterruptsGuard", true);

            ServerPlayer offhand = player(server, "GuardOffProbe");
            offhand.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.APPLE));
            require(!ArmedGuardModule.canOwnUse(offhand), "Offhand item retains its own RMB interaction");
            ArmedGuardModule.held(offhand, true);
            require(!ArmedGuardModule.isGuarding(offhand), "Offhand item prevents guard");

            ServerPlayer shifted = player(server, "GuardShiftProbe");
            shifted.setShiftKeyDown(true);
            require(!ArmedGuardModule.canOwnUse(shifted), "Shift preserves alternate item interaction");
            ArmedGuardModule.held(shifted, true);
            require(!ArmedGuardModule.isGuarding(shifted), "Shift prevents guard");

            ServerPlayer casting = player(server, "GuardCastProbe");
            // Attach a real native cast state without a livingEntity reference, so its setter sends no packets.
            MagicData magic = MagicData.getPlayerMagicData(casting);
            SyncedSpellData castState = new SyncedSpellData(casting.getId());
            magic.setSyncedData(castState);
            castState.setIsCasting(true, "irons_spellbooks:fireball", 1, "mainhand");
            require(magic.isCasting(), "Native spell state really is casting");
            ArmedGuardModule.held(casting, true);
            require(!ArmedGuardModule.isGuarding(casting), "Native casting prevents guard");
            castState.setIsCasting(false, "", 0, "");
            ArmedGuardModule.held(casting, true);
            require(ArmedGuardModule.isGuarding(casting), "Guard is eligible again after native casting ends");
            ArmedGuardModule.held(casting, false);

            ServerPlayer locked = player(server, "GuardLockedProbe");
            locked.getAttribute(ArmedGuardAttributes.ACCESS).setBaseValue(0);
            ArmedGuardModule.held(locked, true);
            require(!ArmedGuardModule.isGuarding(locked), "An unlearned guard cannot be activated");

            require(!ArmedGuardWeaponRules.eligible("hammer", false, false), "Hammer category is not a blade guard");
            require(!ArmedGuardWeaponRules.eligible("warhammer", false, false), "Warhammer category is not a blade guard");
            ServerPlayer blunt = player(server, "GuardBluntProbe");
            blunt.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.MACE));
            require(!ArmedGuardModule.isEligibleWeapon(blunt.getMainHandItem()), "Vanilla mace is excluded from blade guard");
            ArmedGuardModule.held(blunt, true);
            require(!ArmedGuardModule.isGuarding(blunt), "Blunt weapon cannot enter guard");
            int hammerItems = 0;
            for (var item : BuiltInRegistries.ITEM) {
                String path = BuiltInRegistries.ITEM.getKey(item).getPath();
                if (!path.endsWith("hammer") && !path.contains("hammer_")) continue;
                ItemStack stack = new ItemStack(item);
                require(!ArmedGuardModule.isEligibleWeapon(stack), "Registered hammer is excluded: " + BuiltInRegistries.ITEM.getKey(item));
                blunt.setItemInHand(InteractionHand.MAIN_HAND, stack);
                ArmedGuardModule.held(blunt, true);
                require(!ArmedGuardModule.isGuarding(blunt), "Registered hammer cannot guard: " + BuiltInRegistries.ITEM.getKey(item));
                hammerItems++;
            }
            report.put("registeredHammerItemsChecked", hammerItems);
            report.put("castingOffhandShiftAndBluntExcluded", true);

            ServerPlayer learner = player(server, "GuardSkillProbe");
            learner.getAttribute(ArmedGuardAttributes.ACCESS).setBaseValue(0);
            var skills = PlayerSkillsProvider.get(learner);
            skills.setSkillPoints(6);
            String[] nodes = {"armed_guard_unlock", "armed_guard_capacity_1", "armed_guard_capacity_2",
                "armed_guard_capacity_3", "armed_guard_recovery_1", "armed_guard_recovery_2"};
            for (String node : nodes) {
                var skill = SkillsReloader.getSkillById(ResourceLocation.fromNamespaceAndPath("arcanum_visual_bridge", node));
                require(skill != null, "Skill data is loaded: " + node);
                require(!NoManaSkillRules.requiresMana(skill), "Physical guard skill requires no mana: " + node);
                require(skills.learnSkill(skill), "Native capability spends a point for " + node);
                skill.learn(learner, true);
            }
            require(skills.getSkillPoints() == 0, "Six guard nodes cost exactly six native skill points");
            require(close(learner.getAttributeValue(ArmedGuardAttributes.ACCESS), 1), "Native unlock bonus grants access");
            require(close(learner.getAttributeValue(ArmedGuardAttributes.CAPACITY), 175), "Native capacity bonuses add to 175");
            require(close(learner.getAttributeValue(ArmedGuardAttributes.RECOVERY), 1.5), "Native recovery bonuses add to 1.5");
            ArmedGuardModule.held(learner, true);
            require(ArmedGuardModule.isGuarding(learner), "Learned native skill unlocks actual guard session");
            ArmedGuardModule.held(learner, false);
            require(!ArmedGuardModule.isGuarding(learner), "Release always ends guard");
            report.put("nativeSkillBonusesVerified", true);
            report.put("twoHandedSwordVerified", true);
            nativeCombat(learner, report);
            report.put("passed", true);
            LogUtils.getLogger().info("ARCANUM_ARMED_GUARD PASS checks={} repeatedUse=20 blockInteraction=true exclusions=true hammerItems={} skillLearn=true twoHandedSword=true", checks, hammerItems);
        } catch (Throwable failure) {
            report.put("passed", false);
            report.put("failure", failure.toString());
            LogUtils.getLogger().error("ARCANUM_ARMED_GUARD FAIL checks={}", checks, failure);
        } finally {
            report.put("checks", checks);
            try {
                Files.writeString(Path.of("armed-guard-runtime-probe.json"),
                    new GsonBuilder().setPrettyPrinting().create().toJson(report), StandardCharsets.UTF_8);
            } catch (Exception failure) {
                LogUtils.getLogger().error("ARCANUM_ARMED_GUARD could not write development report", failure);
            }
            event.getServer().execute(() -> event.getServer().halt(false));
        }
    }

    /** Actual native mob attacks; the negative-case sentinel prevents networking by an unconnected fixture. */
    private static void nativeCombat(ServerPlayer defender, Map<String, Object> report) throws ReflectiveOperationException {
        List<Map<String, Object>> sounds = new ArrayList<>();
        List<Map<String, Object>> attacks = new ArrayList<>();
        int[] auxiliaryCalls = {0};
        Consumer<PlayLevelSoundEvent.AtPosition> soundObserver = event -> {
            if (event.getLevel() != defender.level() || event.getPosition().distanceToSqr(defender.position()) > 9
                    || !event.getSound().value().getLocation().equals(SoundEvents.ANVIL_HIT.getLocation())) return;
            Map<String, Object> sound = new LinkedHashMap<>();
            sound.put("tick", defender.serverLevel().getGameTime());
            sound.put("id", event.getSound().value().getLocation().toString());
            sound.put("source", event.getSource().name());
            sound.put("volume", event.getNewVolume());
            sound.put("pitch", event.getNewPitch());
            sound.put("canceled", event.isCanceled());
            sound.put("valid", !event.isCanceled() && event.getSource() == SoundSource.PLAYERS
                && event.getNewVolume() >= .69f && Float.isFinite(event.getNewPitch())
                && event.getNewPitch() >= 1.69f && event.getNewPitch() <= 1.86f);
            sounds.add(sound);
        };
        Consumer<LivingIncomingDamageEvent> auxiliary = event -> {
            if (event.getEntity() != defender) return;
            auxiliaryCalls[0]++;
            // The guard must already have canceled positive cases at LOW. For negative cases,
            // observe the unblocked event, then stop it before connection-dependent damage effects.
            event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, PlayLevelSoundEvent.AtPosition.class, soundObserver);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, LivingIncomingDamageEvent.class, auxiliary);
        report.put("nativeCombatAttacks", attacks);
        report.put("guardSoundEvents", sounds);
        report.put("negativeDamagePreventedByProbeAfterObservation", true);
        try {
            clearSpawnProtection(defender);
            defender.setYRot(0);
            defender.setHealth(defender.getMaxHealth());
            ArmedGuardModule.held(defender, true);
            require(ArmedGuardModule.isGuarding(defender), "Learned guard is active for native combat");
            Zombie attacker = new Zombie(defender.serverLevel());
            attacker.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(4);
            attacker.setPos(defender.getX(), defender.getY(), defender.getZ() + 1.6);
            attacker.setYRot(180);
            long started = defender.serverLevel().getGameTime();
            for (int i = 0; i < 2; i++) {
                ArmedGuardModel.State before = model(defender);
                float health = defender.getHealth();
                int soundsBefore = sounds.size();
                int auxiliaryBefore = auxiliaryCalls[0];
                boolean accepted = attacker.doHurtTarget(defender);
                ArmedGuardModel.State after = model(defender);
                ArmedGuardStatePayload sent = lastPayload(defender);
                Map<String, Object> sample = new LinkedHashMap<>();
                sample.put("attackMethod", "Zombie.doHurtTarget");
                sample.put("tick", defender.serverLevel().getGameTime());
                sample.put("accepted", accepted);
                sample.put("healthBefore", health);
                sample.put("healthAfter", defender.getHealth());
                sample.put("loadBefore", before.load());
                sample.put("loadAfter", after.load());
                sample.put("blockSerial", after.blockSerial());
                sample.put("lastPayloadSerial", sent == null ? -1 : sent.blockSerial());
                sample.put("newClangEvents", sounds.size() - soundsBefore);
                sample.put("auxiliaryCalls", auxiliaryCalls[0] - auxiliaryBefore);
                attacks.add(sample);
                require(after.blockSerial() == before.blockSerial() + 1,
                    "Native mob hit " + i + " confirms a new block (a queued mob attack is not a pass)");
                require(after.load() > before.load(), "Native mob hit increases pressure " + i);
                require(defender.getHealth() == health, "Native mob hit preserves health " + i);
                require(auxiliaryCalls[0] == auxiliaryBefore, "Canceled block never reaches later auxiliary damage listener " + i);
                require(sounds.size() == soundsBefore + 1 && Boolean.TRUE.equals(sounds.getLast().get("valid")),
                    "Native mob hit emits one uncanceled audible metallic guard sound " + i);
                require(sent != null && sent.blockSerial() == after.blockSerial(),
                    "Urgent snapshot includes every native hit immediately, even within the same tick " + i);
            }
            require(defender.serverLevel().getGameTime() - started <= 2,
                "Two native attacks occurred in the same two-tick burst without resetting hit immunity");
            report.put("nativeMobAttackVerified", true);
            report.put("sameTwoTickBurstVerified", true);
            report.put("urgentServerSnapshotSerialVerified", true);
            report.put("realNetworkDeliveryVerified", false);
            report.put("soundEventEmissionVerified", true);
            report.put("clientAudibilityVerified", false);

            ArmedGuardModel.State beforeNegative = model(defender);
            int beforeSounds = sounds.size();
            int beforeAuxiliary = auxiliaryCalls[0];
            attacker.setPos(defender.getX(), defender.getY(), defender.getZ() - 1.6);
            attacker.doHurtTarget(defender);
            require(auxiliaryCalls[0] == beforeAuxiliary + 1, "Native rear attack passes the armed guard handler");
            defender.hurt(defender.damageSources().indirectMagic(attacker, attacker), 2);
            require(auxiliaryCalls[0] == beforeAuxiliary + 2, "Magic damage passes the armed guard handler");
            defender.hurt(defender.damageSources().fall(), 2);
            require(auxiliaryCalls[0] == beforeAuxiliary + 3, "Fall damage passes the armed guard handler");
            require(model(defender).equals(beforeNegative), "Rear, magic and fall sources add no block serial or pressure");
            require(sounds.size() == beforeSounds, "Rear, magic and fall sources emit no guard clang");
            report.put("rearMagicAndFallExcluded", true);
            report.put("laterAuxiliaryListenerSkippedAfterBlock", true);
        } finally {
            NeoForge.EVENT_BUS.unregister(soundObserver);
            NeoForge.EVENT_BUS.unregister(auxiliary);
            ArmedGuardModule.held(defender, false);
            report.put("temporaryCombatListenersRemoved", true);
        }
    }

    private static void clearSpawnProtection(ServerPlayer player) throws ReflectiveOperationException {
        Field protection = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
        protection.setAccessible(true);
        protection.setInt(player, 0);
        player.invulnerableTime = 0;
        player.hurtTime = 0;
        player.setInvulnerable(false);
    }

    private static Object session(ServerPlayer player) throws ReflectiveOperationException {
        Field sessions = ArmedGuardModule.class.getDeclaredField("SESSIONS");
        sessions.setAccessible(true);
        Object session = ((Map<?, ?>) sessions.get(null)).get(player.getUUID());
        require(session != null, "Native combat session exists");
        return session;
    }

    private static ArmedGuardModel.State model(ServerPlayer player) throws ReflectiveOperationException {
        Object session = session(player);
        Field model = session.getClass().getDeclaredField("model");
        model.setAccessible(true);
        return (ArmedGuardModel.State) model.get(session);
    }

    private static ArmedGuardStatePayload lastPayload(ServerPlayer player) throws ReflectiveOperationException {
        Object session = session(player);
        Field sent = session.getClass().getDeclaredField("lastPayload");
        sent.setAccessible(true);
        return (ArmedGuardStatePayload) sent.get(session);
    }

    private static ServerPlayer player(MinecraftServer server, String name) {
        var player = new ServerPlayer(server, server.overworld(), new GameProfile(UUID.randomUUID(), name), ClientInformation.createDefault());
        require(player.getAttribute(ArmedGuardAttributes.ACCESS) != null, "Guard player attributes were registered");
        player.getAttribute(ArmedGuardAttributes.ACCESS).setBaseValue(1);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        return player;
    }

    private static boolean close(double a, double b) { return Math.abs(a - b) < 1e-7; }
    private static void require(boolean condition, String message) {
        checks++;
        if (!condition) throw new IllegalStateException(message);
    }
    private ArmedGuardRuntimeProbe() {}
}
